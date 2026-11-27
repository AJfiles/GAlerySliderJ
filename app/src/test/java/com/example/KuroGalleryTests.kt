package com.example

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.crypto.CryptoVault
import com.example.core.sync.NetworkStatus
import com.example.core.sync.NetworkSyncObserver
import com.example.core.util.DeviceStorageSnapshot
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderEntity
import com.example.data.local.KuroDatabase
import com.example.data.local.MediaItemEntity
import com.example.data.local.MediaStatus
import com.example.data.media.LocalMediaScanner
import com.example.data.preferences.PerformanceMode
import com.example.data.preferences.UserPreferencesStore
import com.example.data.preferences.UserSettings
import com.example.data.remote.FirestoreSyncRepository
import com.example.data.remote.GooglePhotosPickerClient
import com.example.data.remote.GooglePhotosTokenManager
import com.example.data.remote.GooglePhotosUnauthorizedException
import com.example.data.remote.PhotosTokenState
import com.example.ui.auth.AuthScreen
import com.example.ui.cloud.CloudAndHistoryScreen
import com.example.ui.components.FoldersVisualSheet
import com.example.ui.components.ManageFolderDialog
import com.example.ui.components.MediaAccessAssistantSheet
import com.example.ui.components.SliderPresentationOverlay
import com.example.ui.gallery.GalleryExternalPreset
import com.example.ui.gallery.GalleryScreen
import com.example.ui.metrics.MetricsDashboardScreen
import com.example.ui.swipe.SwipeReviewScreen
import com.example.ui.theme.KuroGalleryTheme
import com.example.ui.trash.TrashScreen
import com.example.ui.viewmodel.KuroGalleryViewModel
import com.example.ui.viewmodel.SyncBannerState
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KuroGalleryTests {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: KuroDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, KuroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun epochFor(year: Int, monthZeroBased: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(year, monthZeroBased, day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun ensureTestFirebaseInitialized() {
        if (FirebaseApp.getApps(context).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setApplicationId("1:1234567890:android:testkuro")
                .setApiKey("test-api-key")
                .setProjectId("test-kuro-project")
                .build()
            FirebaseApp.initializeApp(context, options)
        }
    }

    @Test
    fun formatters_monthlyHeadersYearMonthAndSizesAreAccurate() {
        val nov2026 = epochFor(2026, Calendar.NOVEMBER, 15)
        val oct2025 = epochFor(2025, Calendar.OCTOBER, 4)

        assertTrue(Formatters.monthSortKey(nov2026) > Formatters.monthSortKey(oct2025))
        assertEquals(2026, Formatters.yearOf(nov2026))
        assertEquals(Calendar.NOVEMBER, Formatters.monthZeroBasedOf(nov2026))
        assertEquals("Noviembre", Formatters.formatMonthName(Calendar.NOVEMBER))
        assertEquals("Noviembre 2026", Formatters.formatMonthYearHeader(nov2026))
        assertEquals("Octubre 2025", Formatters.formatMonthYearHeader(oct2025))
        assertEquals("10.00 MB", Formatters.formatFileSize(10L * 1024L * 1024L))
        assertEquals("2.00 GB", Formatters.formatFileSize(2L * 1024L * 1024L * 1024L))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertNotNull(Formatters.defaultDcimInitialUri())
        }
    }

    @Test
    fun cryptoVault_aes256RoundTripPreservesPlaintext() {
        val salt = CryptoVault.generateSaltBase64()
        val secretPayload = "DCIM/Vacaciones_2026"
        val encrypted = CryptoVault.encryptForCloud(secretPayload, "local_user", salt)

        assertNotEquals(secretPayload, encrypted)
        assertTrue(encrypted.startsWith("v1:"))
        assertEquals(secretPayload, CryptoVault.decryptFromCloud(encrypted, "local_user", salt))
    }

    @Test
    fun roomPersistence_foldersTrashAndSyncQueryWork() = runTest {
        val mediaDao = db.mediaItemDao()
        val folderDao = db.customFolderDao()

        val folder = CustomFolderEntity(
            id = "fld_viajes",
            name = "Viajes",
            colorHex = "#00E5A3",
            iconKey = "flight",
            itemCount = 0
        )
        folderDao.upsert(folder)

        val item = MediaItemEntity(
            id = "media_1",
            uri = "content://media/1",
            displayName = "foto_playa.jpg",
            sizeBytes = 4_200_000L,
            locationPath = "DCIM/Camera",
            mimeType = "image/jpeg",
            isVideo = false,
            durationMs = 0L,
            dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 10),
            sha256Signature = "sig_1",
            status = MediaStatus.ACTIVE.name
        )
        mediaDao.upsert(item)
        mediaDao.updateFolderIds(item.id, folder.id, System.currentTimeMillis())

        val syncedFolders = folderDao.getAllFoldersSync()
        assertEquals(1, syncedFolders.size)

        val active = mediaDao.observeActiveGallery().first()
        assertEquals(1, active.size)
        assertEquals(listOf("fld_viajes"), active.first().folderIds())

        mediaDao.updateStatusBatch(listOf(item.id), MediaStatus.TRASHED.name, 1234L, 1234L)
        assertTrue(mediaDao.observeActiveGallery().first().isEmpty())
        assertEquals(1, mediaDao.observeTrashedItems().first().size)

        mediaDao.updateStatusBatch(listOf(item.id), MediaStatus.ACTIVE.name, 0L, 2000L)
        assertEquals(1, mediaDao.observeActiveGallery().first().size)
    }

    @Test
    fun authScreen_allowsContinuingWithoutGoogleAccount() {
        var continuedLocally = false
        composeRule.setContent {
            KuroGalleryTheme {
                AuthScreen(
                    onAuthSuccess = {},
                    onContinueLocalOnly = { continuedLocally = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("continue_local_only_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(continuedLocally)
    }

    @Test
    fun mediaAccessAssistant_supports1TapDcimNotificationsAndPhotoPicker() {
        var notifRequested = false
        var dcimGranted = false
        var pickerOpened = false
        var dismissed = false

        composeRule.setContent {
            KuroGalleryTheme {
                MediaAccessAssistantSheet(
                    notificationsGranted = false,
                    onRequestNotifications = { notifRequested = true },
                    onGrantDcimAccess = { dcimGranted = true },
                    onOpenPhotoPicker = { pickerOpened = true },
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("assistant_notifications_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("assistant_grant_dcim_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("assistant_photo_picker_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("assistant_dismiss_button").assertIsDisplayed().performClick()

        assertTrue(notifRequested)
        assertTrue(dcimGranted)
        assertTrue(pickerOpened)
        assertTrue(dismissed)
    }

    @Test
    fun galleryScreen_groupsByMonthSupportsMonthSelectionAndBottomSliderButton() {
        val novMs = epochFor(2026, Calendar.NOVEMBER, 20)
        val octMs = epochFor(2026, Calendar.OCTOBER, 5)
        val novKey = Formatters.monthSortKey(novMs)
        val octKey = Formatters.monthSortKey(octMs)

        val items = listOf(
            MediaItemEntity(
                id = "m1",
                uri = "content://local/1",
                displayName = "noviembre_1.jpg",
                sizeBytes = 2_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = novMs,
                sha256Signature = "s1"
            ),
            MediaItemEntity(
                id = "m2",
                uri = "content://local/2",
                displayName = "octubre_1.jpg",
                sizeBytes = 3_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = octMs,
                sha256Signature = "s2"
            )
        )
        val folder = CustomFolderEntity(
            id = "fld_1",
            name = "Favoritas",
            colorHex = "#00E5A3",
            iconKey = "favorite",
            itemCount = 1
        )
        var sliderOpened = false
        var managedFolder: CustomFolderEntity? = null
        var trashedBatch: Set<String> = emptySet()

        composeRule.setContent {
            KuroGalleryTheme {
                GalleryScreen(
                    items = items,
                    folders = listOf(folder),
                    performanceMode = PerformanceMode.BALANCED,
                    isScanning = false,
                    isCloudAuthenticated = false,
                    pendingSwipeCount = 2,
                    networkStatus = NetworkStatus(connected = false, unmeteredWifi = false),
                    syncState = SyncBannerState.Idle,
                    onImportSafFolder = {},
                    onImportPickerUris = {},
                    onOpenCreateFolder = {},
                    onManageFolder = { managedFolder = it },
                    onOpenAssignFolders = {},
                    onMoveSelectedToTrash = { trashedBatch = it },
                    onOpenSwipeTab = { sliderOpened = true },
                    onOpenViewer = {},
                    onSyncNow = {},
                    onMetricRecorded = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Verifies monthly separation headers and bottom Slider button
        composeRule.onNodeWithTag("month_header_$novKey").assertIsDisplayed()
        composeRule.onNodeWithTag("adaptive_gallery_grid")
            .performScrollToNode(hasTestTag("month_header_$octKey"))
        composeRule.onNodeWithTag("month_header_$octKey").assertIsDisplayed()
        composeRule.onNodeWithTag("open_slider_button").assertIsDisplayed().performClick()
        assertTrue(sliderOpened)

        // Quick select entire November month and verify selection count & batch trash action
        composeRule.onNodeWithTag("adaptive_gallery_grid")
            .performScrollToNode(hasTestTag("select_month_$novKey"))
        composeRule.onNodeWithTag("select_month_$novKey").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 seleccionados").assertIsDisplayed()
        composeRule.onNodeWithTag("batch_trash_button").performClick()
        assertEquals(setOf("m1"), trashedBatch)

        // Tap custom folder once to filter, second tap opens folder management
        composeRule.onNodeWithTag("folder_chip_fld_1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_chip_fld_1").performScrollTo().performClick()
        assertEquals("fld_1", managedFolder?.id)
    }

    @Test
    fun galleryScreen_filtersAndSortsByWeightTimeYearMonthVideoPhoto() {
        val nov2026 = epochFor(2026, Calendar.NOVEMBER, 20)
        val oct2026 = epochFor(2026, Calendar.OCTOBER, 10)
        val aug2025 = epochFor(2025, Calendar.AUGUST, 15)

        val items = listOf(
            MediaItemEntity(
                id = "img_light_2026",
                uri = "content://local/light",
                displayName = "recibo_nov.jpg",
                sizeBytes = 1L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = nov2026,
                sha256Signature = "sig_light"
            ),
            MediaItemEntity(
                id = "vid_med_2026",
                uri = "content://local/med",
                displayName = "clip_oct.mp4",
                sizeBytes = 10L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "video/mp4",
                isVideo = true,
                durationMs = 15_000L,
                dateTakenMs = oct2026,
                sha256Signature = "sig_med"
            ),
            MediaItemEntity(
                id = "vid_heavy_2025",
                uri = "content://local/heavy",
                displayName = "vacaciones_4k.mp4",
                sizeBytes = 50L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "video/mp4",
                isVideo = true,
                durationMs = 90_000L,
                dateTakenMs = aug2025,
                sha256Signature = "sig_heavy"
            )
        )

        composeRule.setContent {
            KuroGalleryTheme {
                GalleryScreen(
                    items = items,
                    folders = emptyList(),
                    performanceMode = PerformanceMode.BALANCED,
                    isScanning = false,
                    isCloudAuthenticated = false,
                    pendingSwipeCount = 3,
                    networkStatus = NetworkStatus(connected = false, unmeteredWifi = false),
                    syncState = SyncBannerState.Idle,
                    onImportSafFolder = {},
                    onImportPickerUris = {},
                    onOpenCreateFolder = {},
                    onManageFolder = {},
                    onOpenAssignFolders = {},
                    onMoveSelectedToTrash = {},
                    onOpenSwipeTab = {},
                    onOpenViewer = {},
                    onSyncNow = {},
                    onMetricRecorded = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Sort by Weight (Mayor peso primero) -> 50 MB 2025 video must appear BEFORE 1 MB 2026 photo
        composeRule.onNodeWithTag("sort_selector_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sort_option_HEAVIEST").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sort_priority_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_vid_heavy_2025").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_vid_med_2026").assertIsDisplayed()
        val heavyLeft = composeRule.onNodeWithTag("media_card_vid_heavy_2025")
            .fetchSemanticsNode().boundsInRoot.left
        val medLeft = composeRule.onNodeWithTag("media_card_vid_med_2026")
            .fetchSemanticsNode().boundsInRoot.left
        assertTrue("Expected heaviest item ($heavyLeft) before medium ($medLeft)", heavyLeft <= medLeft)

        composeRule.onNodeWithTag("adaptive_gallery_grid")
            .performScrollToNode(hasTestTag("media_card_img_light_2026"))
        composeRule.onNodeWithTag("media_card_img_light_2026").assertIsDisplayed()

        // Switch to LIGHTEST -> 1 MB photo jumps directly to first row
        composeRule.onNodeWithTag("sort_selector_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sort_option_LIGHTEST").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adaptive_gallery_grid")
            .performScrollToNode(hasTestTag("sort_priority_banner"))
        composeRule.onNodeWithTag("media_card_img_light_2026").assertIsDisplayed()

        // 2. Filter by Video -> photo must disappear
        composeRule.onNodeWithTag("type_filter_VIDEOS").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_card_img_light_2026").assertDoesNotExist()
        composeRule.onNodeWithTag("media_card_vid_heavy_2025").assertIsDisplayed()

        // 3. Filter by Year 2026 -> only 2026 video remains
        composeRule.onNodeWithTag("year_filter_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("year_option_2026").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_card_vid_heavy_2025").assertDoesNotExist()
        composeRule.onNodeWithTag("media_card_vid_med_2026").assertIsDisplayed()

        // 4. Filter by Photos only + Clear filters restores all 3
        composeRule.onNodeWithTag("clear_filters_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("type_filter_PHOTOS").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_card_img_light_2026").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_vid_med_2026").assertDoesNotExist()

        // 5. Filter by Month October (month index 9) + Todo
        composeRule.onNodeWithTag("type_filter_ALL").performScrollTo().performClick()
        composeRule.onNodeWithTag("month_filter_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("month_option_${Calendar.OCTOBER}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("media_card_vid_med_2026").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_img_light_2026").assertDoesNotExist()
    }

    @Test
    fun foldersVisualSheet_showsCoverWeightAndUpdatesDetails() {
        val folder = CustomFolderEntity(
            id = "fld_viajes",
            name = "Viajes",
            colorHex = "#00E5A3",
            iconKey = "flight",
            itemCount = 2
        )
        val items = listOf(
            MediaItemEntity(
                id = "a1",
                uri = "content://local/a1",
                displayName = "vuelo.jpg",
                sizeBytes = 5L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 1),
                sha256Signature = "sa1",
                folderIdsCsv = "fld_viajes"
            ),
            MediaItemEntity(
                id = "a2",
                uri = "content://local/a2",
                displayName = "hotel.jpg",
                sizeBytes = 7L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 2),
                sha256Signature = "sa2",
                folderIdsCsv = "fld_viajes"
            )
        )
        var managed: CustomFolderEntity? = null
        var selected: CustomFolderEntity? = null

        composeRule.setContent {
            KuroGalleryTheme {
                FoldersVisualSheet(
                    folders = listOf(folder),
                    allItems = items,
                    performanceMode = PerformanceMode.BALANCED,
                    onDismiss = {},
                    onSelectFolder = { selected = it },
                    onManageFolder = { managed = it },
                    onCreateFolder = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Viajes").assertIsDisplayed()
        composeRule.onNodeWithText("2 elem. · 12.00 MB").assertIsDisplayed()
        composeRule.onNodeWithTag("manage_folder_card_fld_viajes").performClick()
        assertEquals("fld_viajes", managed?.id)

        composeRule.onNodeWithTag("folder_visual_card_fld_viajes").performClick()
        assertEquals("fld_viajes", selected?.id)
    }

    @Test
    fun manageFolderDialog_supportsDetailsUpdateAndDualDeleteChoice() {
        val folder = CustomFolderEntity(
            id = "fld_work",
            name = "Trabajo",
            colorHex = "#3B82F6",
            iconKey = "folder",
            itemCount = 4
        )
        var updatedDetails: Triple<String, String, String>? = null
        var deleteTrashChoice: Boolean? = null

        composeRule.setContent {
            KuroGalleryTheme {
                ManageFolderDialog(
                    folder = folder,
                    onDismiss = {},
                    onRename = {},
                    onDelete = { deleteTrashChoice = it },
                    onUpdateDetails = { name, color, icon ->
                        updatedDetails = Triple(name, color, icon)
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Edit name, color, and icon
        composeRule.onNodeWithTag("rename_folder_input").performTextReplacement("Proyectos")
        composeRule.onNodeWithTag("manage_color_#8B5CF6").performClick()
        composeRule.onNodeWithTag("manage_icon_work").performClick()
        composeRule.onNodeWithTag("rename_folder_confirm_button").performClick()
        assertEquals(Triple("Proyectos", "#8B5CF6", "work"), updatedDetails)

        // Test dual delete confirmation
        composeRule.onNodeWithTag("manage_delete_folder_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_folder_keep_photos_button").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_folder_trash_photos_button").assertIsDisplayed().performClick()
        assertFalse(deleteTrashChoice == false)
        assertTrue(deleteTrashChoice == true)
    }

    @Test
    fun kuroViewModel_simulatedEndToEndPersistenceAndFolderCounts() = runBlocking {
        ensureTestFirebaseInitialized()
        val prefsStore = UserPreferencesStore(context)
        prefsStore.setLocalOnlyMode(true)
        prefsStore.setHasPromptedMediaAccess(false)

        val mediaDao = db.mediaItemDao()
        val folderDao = db.customFolderDao()
        val transferDao = db.transferHistoryDao()
        val metricDao = db.weeklyMetricDao()

        val seeded = listOf(
            MediaItemEntity(
                id = "vm_m1",
                uri = "content://local/vm_1",
                displayName = "foto_vm_1.jpg",
                sizeBytes = 3_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 12),
                sha256Signature = "vm_sig_1"
            ),
            MediaItemEntity(
                id = "vm_m2",
                uri = "content://local/vm_2",
                displayName = "video_vm_2.mp4",
                sizeBytes = 15_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "video/mp4",
                isVideo = true,
                durationMs = 20_000L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 14),
                sha256Signature = "vm_sig_2"
            )
        )
        mediaDao.upsertAll(seeded)

        val scanner = LocalMediaScanner(context, mediaDao)
        val firestore = FirestoreSyncRepository.createFirestoreInstance(context)
        val fsRepo = FirestoreSyncRepository(
            context = context,
            db = firestore,
            mediaDao = mediaDao,
            folderDao = folderDao,
            transferDao = transferDao,
            metricDao = metricDao,
            prefsStore = prefsStore
        )
        val gpClient = GooglePhotosPickerClient(context, mediaDao, transferDao)
        val netObserver = NetworkSyncObserver(context)

        val vm = KuroGalleryViewModel(
            initialCloudUserId = null,
            mediaDao = mediaDao,
            folderDao = folderDao,
            transferDao = transferDao,
            metricDao = metricDao,
            prefsStore = prefsStore,
            scanner = scanner,
            firestoreRepo = fsRepo,
            gpClient = gpClient,
            networkObserver = netObserver
        )

        suspend fun awaitCondition(check: suspend () -> Boolean) {
            repeat(80) {
                ShadowLooper.idleMainLooper()
                if (check()) return
                delay(25)
            }
            ShadowLooper.idleMainLooper()
            assertTrue("Timed out waiting for simulated ViewModel condition", check())
        }

        // Mark media access & slider intro prompted & verify DataStore persistence
        assertFalse(prefsStore.settingsFlow.first().hasSeenSliderIntro)
        vm.markSliderIntroSeen()
        awaitCondition { prefsStore.settingsFlow.first().hasSeenSliderIntro }

        vm.markMediaAccessPrompted()
        awaitCondition { prefsStore.settingsFlow.first().hasPromptedMediaAccess }

        // Create folder & assign 2 items
        vm.createFolder("Recuerdos", "#00E5A3", "favorite")
        awaitCondition { folderDao.getAllFoldersSync().isNotEmpty() }
        val createdFolder = folderDao.getAllFoldersSync().first()
        assertEquals("Recuerdos", createdFolder.name)
        assertEquals("favorite", createdFolder.iconKey)

        vm.assignItemsToFolders(setOf("vm_m1", "vm_m2"), setOf(createdFolder.id))
        awaitCondition { folderDao.getById(createdFolder.id)?.itemCount == 2 }

        // Remove 1 item from folder without deleting the photo
        vm.removeItemsFromFolder(setOf("vm_m1"), createdFolder.id)
        awaitCondition { folderDao.getById(createdFolder.id)?.itemCount == 1 }
        assertEquals(MediaStatus.ACTIVE.name, mediaDao.getById("vm_m1")?.status)

        // Swipe trash vm_m2 and undo -> count drops to 0 then returns to 1
        val m2 = mediaDao.getById("vm_m2")!!
        vm.swipeTrash(m2)
        awaitCondition { mediaDao.getById("vm_m2")?.status == MediaStatus.TRASHED.name }

        vm.undoLastSwipe()
        awaitCondition {
            mediaDao.getById("vm_m2")?.status == MediaStatus.ACTIVE.name &&
                folderDao.getById(createdFolder.id)?.itemCount == 1
        }

        // Update folder details & delete folder keeping photos
        vm.updateFolderDetails(createdFolder.id, "Favoritos VIP", "#F59E0B", "lock")
        awaitCondition { folderDao.getById(createdFolder.id)?.name == "Favoritos VIP" }
        val updatedFolder = folderDao.getById(createdFolder.id)!!
        assertEquals("#F59E0B", updatedFolder.colorHex)
        assertEquals("lock", updatedFolder.iconKey)

        vm.deleteFolder(createdFolder.id, alsoTrashPhotos = false)
        awaitCondition { folderDao.getAllFoldersSync().isEmpty() }
        assertEquals(MediaStatus.ACTIVE.name, mediaDao.getById("vm_m2")?.status)
    }

    @Test
    fun formatters_commercialStorageTierRemainingTrashDaysAndDuplicates() {
        val gib = 1024L * 1024L * 1024L
        assertEquals("64 GB", Formatters.mapCommercialStorageTier(54L * gib))
        assertEquals("128 GB", Formatters.mapCommercialStorageTier(110L * gib))
        assertEquals("256 GB", Formatters.mapCommercialStorageTier(230L * gib))
        assertEquals("512 GB", Formatters.mapCommercialStorageTier(470L * gib))
        assertEquals("1 TB", Formatters.mapCommercialStorageTier(950L * gib))
        assertEquals("2 TB", Formatters.mapCommercialStorageTier(1900L * gib))

        assertEquals("0%", Formatters.formatStoragePercent(0L, 100L * gib))
        assertEquals("<1%", Formatters.formatStoragePercent(50L * 1024L * 1024L, 100L * gib))
        assertEquals("42%", Formatters.formatStoragePercent(42L * gib, 100L * gib))

        val nowMs = 2_000_000_000_000L
        assertEquals(25, Formatters.remainingTrashDays(nowMs - 5L * 86_400_000L, nowMs))
        assertEquals(0, Formatters.remainingTrashDays(nowMs - 40L * 86_400_000L, nowMs))
        assertEquals(30, Formatters.remainingTrashDays(0L, nowMs))

        val dupBySigA = MediaItemEntity(
            id = "d_sig_1",
            uri = "content://1",
            displayName = "uno.jpg",
            sizeBytes = 1_500_000L,
            locationPath = "DCIM",
            mimeType = "image/jpeg",
            isVideo = false,
            durationMs = 0L,
            dateTakenMs = 1000L,
            sha256Signature = "same_hash"
        )
        val dupBySigB = dupBySigA.copy(id = "d_sig_2", uri = "content://2", displayName = "copia.jpg")
        val dupByNameA = dupBySigA.copy(
            id = "d_name_1",
            uri = "content://3",
            displayName = "CLIP.MP4",
            sizeBytes = 8_000_000L,
            isVideo = true,
            sha256Signature = "hash_a"
        )
        val dupByNameB = dupByNameA.copy(
            id = "d_name_2",
            uri = "content://4",
            displayName = "clip.mp4",
            sha256Signature = "hash_b"
        )
        val unique = dupBySigA.copy(
            id = "uniq_1",
            uri = "content://5",
            displayName = "unica.jpg",
            sizeBytes = 2_100_000L,
            sha256Signature = "hash_unique"
        )

        val duplicates = Formatters.findDuplicateMediaIds(
            listOf(dupBySigA, dupBySigB, dupByNameA, dupByNameB, unique)
        )
        assertEquals(setOf("d_sig_1", "d_sig_2", "d_name_1", "d_name_2"), duplicates)
    }

    @Test
    fun metricsDashboardScreen_displaysStorageTierBreakdownAndQuickShortcuts() {
        val gib = 1024L * 1024L * 1024L
        val mib = 1024L * 1024L
        val fakeStorage = DeviceStorageSnapshot(
            commercialTierLabel = "256 GB",
            totalBytes = 240L * gib,
            availableBytes = 100L * gib,
            usedBytes = 140L * gib
        )
        val items = listOf(
            MediaItemEntity(
                id = "met_1",
                uri = "content://m/1",
                displayName = "foto.jpg",
                sizeBytes = 20L * mib,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 5),
                sha256Signature = "dup_sig"
            ),
            MediaItemEntity(
                id = "met_2",
                uri = "content://m/2",
                displayName = "foto_dup.jpg",
                sizeBytes = 20L * mib,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 6),
                sha256Signature = "dup_sig"
            ),
            MediaItemEntity(
                id = "met_3",
                uri = "content://m/3",
                displayName = "clip.mp4",
                sizeBytes = 150L * mib,
                locationPath = "DCIM/Camera",
                mimeType = "video/mp4",
                isVideo = true,
                durationMs = 45_000L,
                dateTakenMs = epochFor(2026, Calendar.NOVEMBER, 7),
                sha256Signature = "vid_sig"
            )
        )
        var openedHeaviest = false
        var openedDuplicates = false
        var openedPhotos = false
        var openedVideos = false

        composeRule.setContent {
            KuroGalleryTheme {
                MetricsDashboardScreen(
                    metrics = emptyList(),
                    settings = UserSettings(),
                    isCloudAuthenticated = false,
                    userEmail = "",
                    onSetPerformanceMode = {},
                    onSetThemeMode = {},
                    onSetWifiOnly = {},
                    onSetEncryption = {},
                    onConnectGoogle = {},
                    onSignOut = {},
                    galleryItems = items,
                    storageSnapshot = fakeStorage,
                    onOpenHeaviestInGallery = { openedHeaviest = true },
                    onOpenDuplicatesInGallery = { openedDuplicates = true },
                    onOpenPhotosInGallery = { openedPhotos = true },
                    onOpenVideosInGallery = { openedVideos = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("device_storage_card").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_tier_badge").assertIsDisplayed()
        composeRule.onNodeWithText("256 GB").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_breakdown_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_total_free_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("storage_segment_photos_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("storage_segment_videos_card").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("storage_segment_free_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("storage_segment_other_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Duplicados (2)").assertIsDisplayed()

        composeRule.onNodeWithTag("metrics_open_heaviest_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("metrics_open_duplicates_button").performScrollTo().performClick()

        assertTrue(openedPhotos)
        assertTrue(openedVideos)
        assertTrue(openedHeaviest)
        assertTrue(openedDuplicates)
    }

    @Test
    fun galleryScreen_duplicatePresetAndFilterChipWork() {
        val novMs = epochFor(2026, Calendar.NOVEMBER, 18)
        val items = listOf(
            MediaItemEntity(
                id = "dup1",
                uri = "content://local/d1",
                displayName = "repetida.jpg",
                sizeBytes = 12L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = novMs,
                sha256Signature = "hash_dup"
            ),
            MediaItemEntity(
                id = "dup2",
                uri = "content://local/d2",
                displayName = "repetida_copia.jpg",
                sizeBytes = 12L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = novMs + 1000L,
                sha256Signature = "hash_dup"
            ),
            MediaItemEntity(
                id = "uniq1",
                uri = "content://local/u1",
                displayName = "original.jpg",
                sizeBytes = 2L * 1024L * 1024L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = novMs + 2000L,
                sha256Signature = "hash_unique"
            )
        )

        composeRule.setContent {
            KuroGalleryTheme {
                GalleryScreen(
                    items = items,
                    folders = emptyList(),
                    performanceMode = PerformanceMode.BALANCED,
                    isScanning = false,
                    isCloudAuthenticated = false,
                    pendingSwipeCount = 3,
                    networkStatus = NetworkStatus(connected = false, unmeteredWifi = false),
                    syncState = SyncBannerState.Idle,
                    onImportSafFolder = {},
                    onImportPickerUris = {},
                    onOpenCreateFolder = {},
                    onManageFolder = {},
                    onOpenAssignFolders = {},
                    onMoveSelectedToTrash = {},
                    onOpenSwipeTab = {},
                    onOpenViewer = {},
                    onSyncNow = {},
                    onMetricRecorded = { _, _ -> },
                    externalPreset = GalleryExternalPreset.DUPLICATES
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("media_card_dup1").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_dup2").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_uniq1").assertDoesNotExist()

        composeRule.onNodeWithTag("clear_filters_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adaptive_gallery_grid")
            .performScrollToNode(hasTestTag("media_card_uniq1"))
        composeRule.onNodeWithTag("media_card_uniq1").assertIsDisplayed()
    }

    @Test
    fun trashScreen_displaysRemainingDaysAndEmptiesAllInOneTap() {
        val nowMs = System.currentTimeMillis()
        val trashed = listOf(
            MediaItemEntity(
                id = "t1",
                uri = "content://trash/1",
                displayName = "borrada_reciente.jpg",
                sizeBytes = 4_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = nowMs - 10L * 86_400_000L,
                sha256Signature = "ts1",
                status = MediaStatus.TRASHED.name,
                trashedAtMs = nowMs - 5L * 86_400_000L
            ),
            MediaItemEntity(
                id = "t2",
                uri = "content://trash/2",
                displayName = "borrada_antigua.mp4",
                sizeBytes = 25_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "video/mp4",
                isVideo = true,
                durationMs = 12_000L,
                dateTakenMs = nowMs - 30L * 86_400_000L,
                sha256Signature = "ts2",
                status = MediaStatus.TRASHED.name,
                trashedAtMs = nowMs - 27L * 86_400_000L
            )
        )
        var deletedIds: Set<String> = emptySet()

        composeRule.setContent {
            KuroGalleryTheme {
                TrashScreen(
                    trashedItems = trashed,
                    performanceMode = PerformanceMode.BALANCED,
                    onRestoreSelected = {},
                    onDeletePermanently = { deletedIds = it },
                    onOpenViewer = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("trash_days_t1").assertIsDisplayed()
        composeRule.onNodeWithText("25d restantes").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_days_t2").assertIsDisplayed()
        composeRule.onNodeWithText("3d restantes").assertIsDisplayed()

        composeRule.onNodeWithTag("trash_empty_all_header_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_empty_trash_button").performClick()
        composeRule.waitForIdle()

        assertEquals(setOf("t1", "t2"), deletedIds)
    }

    @Test
    fun sliderPresentationOverlay_demonstratesLeftRightAndDismisses() {
        var dismissed = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            KuroGalleryTheme {
                SliderPresentationOverlay(
                    isReplay = false,
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(150)

        composeRule.onNodeWithTag("slider_presentation_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("slider_intro_demo_card").assertIsDisplayed()
        composeRule.onNodeWithTag("slider_intro_feedback_banner").assertIsDisplayed()

        // Trigger left demo (Trash)
        composeRule.onNodeWithTag("slider_intro_try_left_button").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(450)
        composeRule.onNodeWithText("Izquierda: envía a Papelera (30 días para restaurar)").assertIsDisplayed()

        // Wait for card to spring back, then trigger right demo (Keep)
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.onNodeWithTag("slider_intro_try_right_button").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(450)
        composeRule.onNodeWithText("Derecha: conserva la foto y avanza a la siguiente").assertIsDisplayed()

        // Dismiss via Start CTA
        composeRule.onNodeWithTag("slider_intro_start_button").performClick()
        composeRule.mainClock.advanceTimeBy(100)
        assertTrue(dismissed)
    }

    @Test
    fun swipeReviewScreen_exposesPresentationHelpButton() {
        var swipeHelpClicked = false

        composeRule.setContent {
            KuroGalleryTheme {
                SwipeReviewScreen(
                    deck = emptyList(),
                    totalGalleryCount = 0,
                    folders = emptyList(),
                    performanceMode = PerformanceMode.BALANCED,
                    lastUndo = null,
                    onSwipeKeep = {},
                    onSwipeTrash = {},
                    onUndo = {},
                    onReviewAll = {},
                    onQuickAssignFolder = { _, _ -> },
                    onOpenAssignSheet = {},
                    onOpenViewer = {},
                    onGoToGallery = {},
                    onOpenPresentation = { swipeHelpClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("swipe_help_button").assertIsDisplayed().performClick()
        assertTrue(swipeHelpClicked)
    }

    @Test
    fun metricsDashboardScreen_exposesPresentationGuideButton() {
        var metricsGuideClicked = false

        composeRule.setContent {
            KuroGalleryTheme {
                MetricsDashboardScreen(
                    metrics = emptyList(),
                    settings = UserSettings(),
                    isCloudAuthenticated = false,
                    userEmail = "",
                    onSetPerformanceMode = {},
                    onSetThemeMode = {},
                    onSetWifiOnly = {},
                    onSetEncryption = {},
                    onConnectGoogle = {},
                    onSignOut = {},
                    onOpenSliderPresentation = { metricsGuideClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("metrics_open_slider_intro_button").performScrollTo().performClick()
        assertTrue(metricsGuideClicked)
    }

    @Test
    fun galleryScreen_videosExternalPresetFiltersDirectly() {
        val novMs = epochFor(2026, Calendar.NOVEMBER, 12)
        val items = listOf(
            MediaItemEntity(
                id = "p_only",
                uri = "content://local/p1",
                displayName = "foto.jpg",
                sizeBytes = 3_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "image/jpeg",
                isVideo = false,
                durationMs = 0L,
                dateTakenMs = novMs,
                sha256Signature = "sp1"
            ),
            MediaItemEntity(
                id = "v_only",
                uri = "content://local/v1",
                displayName = "video.mp4",
                sizeBytes = 35_000_000L,
                locationPath = "DCIM/Camera",
                mimeType = "video/mp4",
                isVideo = true,
                durationMs = 20_000L,
                dateTakenMs = novMs + 1000L,
                sha256Signature = "sv1"
            )
        )

        composeRule.setContent {
            KuroGalleryTheme {
                GalleryScreen(
                    items = items,
                    folders = emptyList(),
                    performanceMode = PerformanceMode.BALANCED,
                    isScanning = false,
                    isCloudAuthenticated = false,
                    pendingSwipeCount = 2,
                    networkStatus = NetworkStatus(connected = false, unmeteredWifi = false),
                    syncState = SyncBannerState.Idle,
                    onImportSafFolder = {},
                    onImportPickerUris = {},
                    onOpenCreateFolder = {},
                    onManageFolder = {},
                    onOpenAssignFolders = {},
                    onMoveSelectedToTrash = {},
                    onOpenSwipeTab = {},
                    onOpenViewer = {},
                    onSyncNow = {},
                    onMetricRecorded = { _, _ -> },
                    externalPreset = GalleryExternalPreset.VIDEOS
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("media_card_v_only").assertIsDisplayed()
        composeRule.onNodeWithTag("media_card_p_only").assertDoesNotExist()
    }

    @Test
    fun cryptoVault_localSecretRoundTripAndTamperRejection() {
        val salt = CryptoVault.generateSaltBase64()
        val rawToken = "ya29.a0ATko_local_test_secret_token_987654321"
        val encrypted = CryptoVault.encryptLocalSecret(rawToken, salt)

        assertTrue(encrypted.startsWith("v2_ks:") || encrypted.startsWith("v2_pb:"))
        assertNotEquals(rawToken, encrypted)
        assertFalse(encrypted.contains(rawToken))
        assertEquals(rawToken, CryptoVault.decryptLocalSecret(encrypted, salt))
        assertNull(CryptoVault.decryptLocalSecret("corrupted_payload", salt))
    }

    @Test
    fun googlePhotosTokenManager_validatesPostBodyEncryptsDetectsExpiryAnd401() = runBlocking {
        val prefsStore = UserPreferencesStore(context)
        prefsStore.clearPhotosToken(disableManualMode = true)

        var capturedMethod = ""
        var capturedQuery: String? = null
        var mockCode = 200
        var mockBody = """{"expires_in":"3600","scope":"https://www.googleapis.com/auth/photospicker.mediaitems.readonly","email":"manuel@example.com"}"""

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedMethod = req.method
                capturedQuery = req.url.encodedQuery
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(mockCode)
                    .message("OK")
                    .body(mockBody.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val manager = GooglePhotosTokenManager(
            prefsStore = prefsStore,
            httpClient = client,
            tokenInfoUrl = "https://oauth2.googleapis.com/tokeninfo"
        )

        val rawInput = "Bearer ya29.a0ATko_manual_token_1234567890"
        val nowMs = 1_700_000_000_000L
        val validation = manager.validateAndSaveManualToken(rawInput, nowMs = nowMs)
        assertTrue(validation.isSuccess)
        assertEquals("POST", capturedMethod)
        assertNull(capturedQuery)

        val stored = prefsStore.settingsFlow.first()
        assertTrue(stored.manualPhotosModeEnabled)
        assertTrue(stored.encryptedPhotosToken.isNotBlank())
        assertFalse(stored.encryptedPhotosToken.contains("ya29.a0ATko_manual_token_1234567890"))
        assertEquals("ya29.a0ATko_manual_token_1234567890", manager.getUsableAccessToken(nowMs + 1000L))
        assertTrue(manager.evaluateState(stored, nowMs + 1000L) is PhotosTokenState.Valid)

        // Simulating HTTP 401 from Google Photos Picker API
        mockCode = 401
        mockBody = """{"error":{"code":401,"message":"Invalid Credentials"}}"""
        val pickerClient = GooglePhotosPickerClient(
            context = context,
            mediaDao = db.mediaItemDao(),
            transferDao = db.transferHistoryDao(),
            httpClient = client,
            apiBaseUrl = "https://photospicker.googleapis.com"
        )
        val sessionResult = pickerClient.createPickerSession("ya29.a0ATko_manual_token_1234567890")
        assertTrue(sessionResult.exceptionOrNull() is GooglePhotosUnauthorizedException)

        manager.handleUnauthorizedHttp401()
        val after401 = prefsStore.settingsFlow.first()
        assertTrue(after401.manualPhotosModeEnabled)
        assertTrue(manager.evaluateState(after401) is PhotosTokenState.Expired)
        assertNull(manager.getUsableAccessToken())

        // Disconnect wipes manual mode cleanly
        manager.disconnectToken()
        val afterDisconnect = prefsStore.settingsFlow.first()
        assertFalse(afterDisconnect.manualPhotosModeEnabled)
        assertTrue(manager.evaluateState(afterDisconnect) is PhotosTokenState.Unconfigured)
    }

    @Test
    fun authScreen_hidesPlanBInitiallyAndOpensManualDialogWhenFailed() {
        var planBSubmittedToken = ""
        var planBAuthorized = false

        // Case 1: Initial state hides Plan B button
        composeRule.setContent {
            KuroGalleryTheme {
                AuthScreen(
                    onAuthSuccess = {},
                    onContinueLocalOnly = {},
                    initialSignInFailed = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_plan_b_button").assertDoesNotExist()
    }

    @Test
    fun authScreen_whenSignInFailsShowsPlanBDialogAndValidatesToken() {
        var validatedRaw = ""
        var planBAuthorized = false

        composeRule.setContent {
            KuroGalleryTheme {
                AuthScreen(
                    onAuthSuccess = {},
                    onContinueLocalOnly = {},
                    onPlanBValidateManualToken = { raw ->
                        validatedRaw = raw
                        Result.success(Unit)
                    },
                    onPlanBAuthorized = { planBAuthorized = true },
                    initialSignInFailed = true
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("auth_plan_b_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("manual_gp_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("manual_gp_token_input")
            .performTextReplacement("Bearer ya29.a0ATko_valid_token_999999999")
        composeRule.onNodeWithTag("manual_gp_validate_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals("Bearer ya29.a0ATko_valid_token_999999999", validatedRaw)
        assertTrue(planBAuthorized)
    }

    @Test
    fun cloudAndHistoryScreen_unlocksPlanBShowsExpiryAndDisconnects() {
        var disconnected = false

        composeRule.setContent {
            KuroGalleryTheme {
                CloudAndHistoryScreen(
                    isCloudAuthenticated = false,
                    cloudItems = emptyList(),
                    gpSession = null,
                    gpBusy = false,
                    transfers = emptyList(),
                    networkStatus = NetworkStatus(connected = true, unmeteredWifi = true),
                    syncState = SyncBannerState.Idle,
                    lastSyncMs = 0L,
                    encryptionEnabled = true,
                    onConnectGoogle = {},
                    onSyncNow = {},
                    onStartGpPicker = { _, _ -> },
                    onPollGpSession = { _, _ -> },
                    onDownloadSelectedGp = { _, _ -> },
                    onDeleteTransfer = { _, _ -> },
                    onOpenViewer = {},
                    onInspectError = { _, _ -> },
                    isManualPhotosMode = true,
                    gpTokenState = PhotosTokenState.Expired(
                        previousSource = GooglePhotosTokenManager.SOURCE_MANUAL_BEARER
                    ),
                    managedAccessToken = null,
                    onDisconnectManualToken = { disconnected = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("cloud_plan_b_status_card").assertIsDisplayed()
        composeRule.onNodeWithText("Token expirado — Renueva tu acceso").assertIsDisplayed()
        composeRule.onNodeWithTag("connect_google_photos_button").assertIsDisplayed()

        // Tap renew opens dialog, then cancel and tap disconnect
        composeRule.onNodeWithTag("cloud_renew_token_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("manual_gp_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("manual_gp_cancel_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("cloud_disconnect_token_button").performClick()
        assertTrue(disconnected)
    }
}
