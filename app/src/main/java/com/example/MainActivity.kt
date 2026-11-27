package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.notifications.SyncNotificationManager
import com.example.core.util.Formatters
import com.example.data.local.CustomFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.preferences.UserPreferencesStore
import com.example.data.preferences.UserSettings
import com.example.data.remote.GooglePhotosTokenManager
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.GoogleSignInHelper
import com.example.ui.cloud.CloudAndHistoryScreen
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.ErrorLogInspectorDialog
import com.example.ui.components.FoldersVisualSheet
import com.example.ui.components.ManageFolderDialog
import com.example.ui.components.MediaAccessAssistantSheet
import com.example.ui.components.MultiFolderAssignSheet
import com.example.ui.components.SliderPresentationOverlay
import com.example.ui.gallery.GalleryExternalPreset
import com.example.ui.gallery.GalleryScreen
import com.example.ui.metrics.MetricsDashboardScreen
import com.example.ui.swipe.SwipeReviewScreen
import com.example.ui.theme.KuroGalleryTheme
import com.example.ui.trash.TrashScreen
import com.example.ui.viewer.MediaViewerModal
import com.example.ui.viewmodel.KuroGalleryViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private data class NavTabItem(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

class MainActivity : ComponentActivity() {

    private var pendingErrorIntent = mutableStateOf<Pair<String, String>?>(null)
    private var openCloudFromIntent = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntentExtras(intent)

        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val prefsStore = remember(context) { UserPreferencesStore(context.applicationContext) }
            val tokenManager = remember(prefsStore) { GooglePhotosTokenManager(prefsStore) }
            val loadedSettings by prefsStore.settingsFlow
                .map<UserSettings, UserSettings?> { it }
                .collectAsStateWithLifecycle(initialValue = null)
            val rootSettings = loadedSettings ?: UserSettings()

            val auth = Firebase.auth
            val currentUser by auth.authStateFlow()
                .collectAsStateWithLifecycle(initialValue = auth.currentUser)

            val user = currentUser
            if (loadedSettings == null) {
                KuroGalleryTheme(themeMode = rootSettings.themeMode) {}
            } else if (user == null && !rootSettings.localOnlyMode && !rootSettings.manualPhotosModeEnabled) {
                KuroGalleryTheme(themeMode = rootSettings.themeMode) {
                    AuthScreen(
                        onAuthSuccess = { },
                        onContinueLocalOnly = {
                            scope.launch { prefsStore.setLocalOnlyMode(true) }
                        },
                        onPlanBDirectOAuthToken = { token ->
                            tokenManager.saveDirectOAuthToken(token)
                        },
                        onPlanBValidateManualToken = { raw ->
                            tokenManager.validateAndSaveManualToken(raw).map { }
                        },
                        onPlanBAuthorized = {
                            openCloudFromIntent.value = true
                        }
                    )
                }
            } else {
                KuroMainShell(
                    cloudUserId = user?.uid,
                    userEmail = user?.email.orEmpty(),
                    initialSettingsLoaded = loadedSettings != null,
                    pendingErrorFromIntent = pendingErrorIntent.value,
                    openCloudRequested = openCloudFromIntent.value,
                    onClearIntentFlags = {
                        pendingErrorIntent.value = null
                        openCloudFromIntent.value = false
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIntentExtras(intent)
    }

    private fun consumeIntentExtras(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(SyncNotificationManager.EXTRA_OPEN_CLOUD_TAB, false)) {
            openCloudFromIntent.value = true
        }
        val errLog = intent.getStringExtra(SyncNotificationManager.EXTRA_ERROR_LOG)
        if (!errLog.isNullOrBlank()) {
            val title = intent.getStringExtra(SyncNotificationManager.EXTRA_ERROR_TITLE) ?: "Error de sincronización"
            pendingErrorIntent.value = title to errLog
        }
    }
}

@Composable
private fun KuroMainShell(
    cloudUserId: String?,
    userEmail: String,
    initialSettingsLoaded: Boolean,
    pendingErrorFromIntent: Pair<String, String>?,
    openCloudRequested: Boolean,
    onClearIntentFlags: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: KuroGalleryViewModel = viewModel(
        key = "kuro_main_shell",
        factory = KuroGalleryViewModel.provideFactory(cloudUserId)
    )

    LaunchedEffect(cloudUserId) {
        viewModel.onAuthStateChanged(cloudUserId)
    }

    val isCloudAuthenticated by viewModel.isCloudAuthenticated.collectAsStateWithLifecycle()
    val galleryItems by viewModel.galleryItems.collectAsStateWithLifecycle()
    val swipeDeck by viewModel.swipeDeck.collectAsStateWithLifecycle()
    val trashedItems by viewModel.trashedItems.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val transfers by viewModel.transferHistory.collectAsStateWithLifecycle()
    val metrics by viewModel.weeklyMetrics.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val realSettings by viewModel.loadedSettings.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val lastUndo by viewModel.lastUndo.collectAsStateWithLifecycle()
    val gpSession by viewModel.gpSession.collectAsStateWithLifecycle()
    val gpCloudItems by viewModel.gpCloudItems.collectAsStateWithLifecycle()
    val gpBusy by viewModel.gpBusy.collectAsStateWithLifecycle()
    val gpTokenState by viewModel.gpTokenState.collectAsStateWithLifecycle()
    val gpActiveToken by viewModel.gpActiveToken.collectAsStateWithLifecycle()
    val isManualPhotosMode by viewModel.isManualPhotosMode.collectAsStateWithLifecycle()
    val errorInspector by viewModel.errorInspector.collectAsStateWithLifecycle()

    // Entry screen: Tab 0 (Cuadrícula mensual de galería y carpetas organizadas)
    var selectedTab by remember { mutableIntStateOf(0) }
    var showSwipeSlider by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showFoldersPanel by remember { mutableStateOf(false) }
    var showSliderPresentation by remember { mutableStateOf(false) }
    var isPresentationReplay by remember { mutableStateOf(false) }
    var autoShownPresentationOnce by remember { mutableStateOf(false) }
    var showAccessAssistant by remember { mutableStateOf(false) }
    var externalFolderFilterId by remember { mutableStateOf<String?>(null) }
    var externalGalleryPreset by remember { mutableStateOf(GalleryExternalPreset.NONE) }
    var managingFolder by remember { mutableStateOf<CustomFolderEntity?>(null) }
    var assignFolderTargetIds by remember { mutableStateOf<Set<String>?>(null) }
    var activeViewerItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val snackbarHostState = remember { SnackbarHostState() }

    val triggerGoogleConnect: () -> Unit = {
        GoogleSignInHelper.onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                Toast.makeText(context, "Cuenta Google conectada", Toast.LENGTH_SHORT).show()
            },
            onAuthError = { msg ->
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            },
            scope = scope
        )
    }

    // Request POST_NOTIFICATIONS gracefully on Android 13+
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
    }

    val assistantSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importFromSafTree(treeUri)
        }
    }

    val assistantPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFromPhotoPicker(uris)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(realSettings) {
        val loaded = realSettings ?: return@LaunchedEffect
        if (!loaded.hasSeenSliderIntro && !autoShownPresentationOnce) {
            autoShownPresentationOnce = true
            isPresentationReplay = false
            showSliderPresentation = true
        }
    }

    LaunchedEffect(
        initialSettingsLoaded,
        realSettings,
        showSliderPresentation,
        galleryItems.size,
        isScanning
    ) {
        val loaded = realSettings ?: return@LaunchedEffect
        if (initialSettingsLoaded &&
            loaded.hasSeenSliderIntro &&
            !showSliderPresentation &&
            !loaded.hasPromptedMediaAccess &&
            loaded.savedTreeUris.isEmpty() &&
            galleryItems.isEmpty() &&
            !isScanning
        ) {
            showAccessAssistant = true
        }
    }

    LaunchedEffect(pendingErrorFromIntent, openCloudRequested) {
        if (openCloudRequested) {
            showSwipeSlider = false
            selectedTab = 2
        }
        if (pendingErrorFromIntent != null) {
            viewModel.showErrorInspector(pendingErrorFromIntent.first, pendingErrorFromIntent.second)
        }
        if (openCloudRequested || pendingErrorFromIntent != null) {
            onClearIntentFlags()
        }
    }

    LaunchedEffect(statusToast) {
        val msg = statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusToast()
    }

    val navItems = remember {
        listOf(
            NavTabItem(R.string.tab_gallery, Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary, "nav_gallery"),
            NavTabItem(R.string.tab_trash, Icons.Rounded.DeleteOutline, Icons.Outlined.DeleteOutline, "nav_trash"),
            NavTabItem(R.string.tab_cloud, Icons.Rounded.CloudSync, Icons.Outlined.CloudSync, "nav_cloud"),
            NavTabItem(R.string.tab_metrics, Icons.Rounded.Analytics, Icons.Outlined.Analytics, "nav_metrics")
        )
    }

    KuroGalleryTheme(themeMode = settings.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 680.dp
            val showChrome = activeViewerItem == null && !showSwipeSlider

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useNavRail && showChrome) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            navItems.forEachIndexed { index, item ->
                                val selected = selectedTab == index
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedTab = index },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(item.labelRes), maxLines = 1) },
                                    modifier = Modifier.testTag(item.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail && showChrome) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            navItems.forEachIndexed { index, item ->
                                val selected = selectedTab == index
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { selectedTab = index },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(item.labelRes), maxLines = 1) },
                                    modifier = Modifier.testTag(item.tag)
                                )
                            }
                        }
                    }

                    if (showSwipeSlider) {
                        SwipeReviewScreen(
                            deck = swipeDeck,
                            totalGalleryCount = galleryItems.size,
                            folders = folders,
                            performanceMode = settings.performanceMode,
                            lastUndo = lastUndo,
                            onSwipeKeep = viewModel::swipeKeep,
                            onSwipeTrash = viewModel::swipeTrash,
                            onUndo = viewModel::undoLastSwipe,
                            onReviewAll = viewModel::resetGalleryToSwipeDeck,
                            onQuickAssignFolder = { itemId, folderId ->
                                viewModel.assignItemsToFolders(setOf(itemId), setOf(folderId))
                            },
                            onOpenAssignSheet = { itemId -> assignFolderTargetIds = setOf(itemId) },
                            onOpenViewer = { activeViewerItem = it },
                            onGoToGallery = { showSwipeSlider = false },
                            onOpenPresentation = {
                                isPresentationReplay = true
                                showSliderPresentation = true
                            }
                        )
                    } else {
                        when (selectedTab) {
                            0 -> GalleryScreen(
                                items = galleryItems,
                                folders = folders,
                                performanceMode = settings.performanceMode,
                                isScanning = isScanning,
                                isCloudAuthenticated = isCloudAuthenticated,
                                pendingSwipeCount = swipeDeck.size,
                                networkStatus = networkStatus,
                                syncState = syncState,
                                onImportSafFolder = viewModel::importFromSafTree,
                                onImportPickerUris = viewModel::importFromPhotoPicker,
                                onOpenCreateFolder = { showCreateFolderDialog = true },
                                onManageFolder = { folder -> managingFolder = folder },
                                onOpenAssignFolders = { ids -> assignFolderTargetIds = ids },
                                onMoveSelectedToTrash = viewModel::moveSelectedToTrash,
                                onOpenSwipeTab = { showSwipeSlider = true },
                                onOpenViewer = { activeViewerItem = it },
                                onSyncNow = { viewModel.syncNow(notifyUser = true) },
                                onMetricRecorded = viewModel::recordThumbnailMetric,
                                onOpenFoldersPanel = { showFoldersPanel = true },
                                onRemoveFromFolder = viewModel::removeItemsFromFolder,
                                externalFolderFilterId = externalFolderFilterId,
                                onConsumeExternalFolderFilter = { externalFolderFilterId = null },
                                externalPreset = externalGalleryPreset,
                                onConsumeExternalPreset = { externalGalleryPreset = GalleryExternalPreset.NONE }
                            )

                            1 -> TrashScreen(
                                trashedItems = trashedItems,
                                performanceMode = settings.performanceMode,
                                onRestoreSelected = viewModel::restoreFromTrash,
                                onDeletePermanently = viewModel::permanentlyDeleteFromTrash,
                                onOpenViewer = { activeViewerItem = it }
                            )

                            2 -> CloudAndHistoryScreen(
                                isCloudAuthenticated = isCloudAuthenticated,
                                cloudItems = gpCloudItems,
                                gpSession = gpSession,
                                gpBusy = gpBusy,
                                transfers = transfers,
                                networkStatus = networkStatus,
                                syncState = syncState,
                                lastSyncMs = settings.lastSyncEpochMs,
                                encryptionEnabled = settings.encryptionEnabled,
                                onConnectGoogle = triggerGoogleConnect,
                                onSyncNow = { viewModel.syncNow(notifyUser = true) },
                                onStartGpPicker = viewModel::startGooglePhotosPickerSession,
                                onPollGpSession = viewModel::startPollingSession,
                                onDownloadSelectedGp = viewModel::downloadSelectedFromGooglePhotos,
                                onDeleteTransfer = viewModel::deleteTransferHistoryRecord,
                                onOpenViewer = { activeViewerItem = it },
                                onInspectError = viewModel::showErrorInspector,
                                isManualPhotosMode = isManualPhotosMode,
                                gpTokenState = gpTokenState,
                                managedAccessToken = gpActiveToken,
                                onDirectOAuthToken = { token -> viewModel.saveDirectOAuthGpToken(token) },
                                onValidateManualToken = { raw -> viewModel.validateAndSaveManualGpToken(raw) },
                                onDisconnectManualToken = viewModel::disconnectManualGpToken
                            )

                            3 -> MetricsDashboardScreen(
                                metrics = metrics,
                                settings = settings,
                                isCloudAuthenticated = isCloudAuthenticated,
                                userEmail = userEmail,
                                onSetPerformanceMode = viewModel::setPerformanceMode,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetWifiOnly = viewModel::setAutoSyncWifiOnly,
                                onSetEncryption = viewModel::setEncryptionEnabled,
                                onConnectGoogle = triggerGoogleConnect,
                                onSignOut = {
                                    viewModel.setLocalOnlyMode(true)
                                    GoogleSignInHelper.signOut(credentialManager, scope) {
                                        Toast.makeText(context, "Sesión cerrada (Modo solo local)", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                galleryItems = galleryItems,
                                onOpenHeaviestInGallery = {
                                    externalGalleryPreset = GalleryExternalPreset.HEAVIEST
                                    selectedTab = 0
                                },
                                onOpenDuplicatesInGallery = {
                                    externalGalleryPreset = GalleryExternalPreset.DUPLICATES
                                    selectedTab = 0
                                },
                                onOpenPhotosInGallery = {
                                    externalGalleryPreset = GalleryExternalPreset.PHOTOS
                                    selectedTab = 0
                                },
                                onOpenVideosInGallery = {
                                    externalGalleryPreset = GalleryExternalPreset.VIDEOS
                                    selectedTab = 0
                                },
                                onOpenSliderPresentation = {
                                    isPresentationReplay = true
                                    showSliderPresentation = true
                                }
                            )
                        }
                    }
                }
            }

            // Full-Screen Original Media Viewer
            val viewerItem = activeViewerItem
            if (viewerItem != null) {
                MediaViewerModal(
                    item = viewerItem,
                    onClose = { activeViewerItem = null },
                    onAssignFolder = { assignFolderTargetIds = setOf(viewerItem.id) },
                    onMoveToTrash = { viewModel.moveSelectedToTrash(setOf(viewerItem.id)) }
                )
            }

            // Automatic 1-tap Media Access Assistant (DCIM & Photo Picker)
            if (showAccessAssistant && !showSliderPresentation) {
                MediaAccessAssistantSheet(
                    notificationsGranted = notificationsGranted,
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onGrantDcimAccess = {
                        showAccessAssistant = false
                        viewModel.markMediaAccessPrompted()
                        assistantSafLauncher.launch(Formatters.defaultDcimInitialUri())
                    },
                    onOpenPhotoPicker = {
                        showAccessAssistant = false
                        viewModel.markMediaAccessPrompted()
                        assistantPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    onDismiss = {
                        showAccessAssistant = false
                        viewModel.markMediaAccessPrompted()
                    }
                )
            }

            // First-Launch Interactive Slider Presentation (and manual replay)
            if (showSliderPresentation) {
                SliderPresentationOverlay(
                    isReplay = isPresentationReplay,
                    onDismiss = {
                        showSliderPresentation = false
                        if (!isPresentationReplay) {
                            viewModel.markSliderIntroSeen()
                        }
                    }
                )
            }

            // Visual Folders Panel (cover thumbnails + MB/GB weight)
            if (showFoldersPanel) {
                FoldersVisualSheet(
                    folders = folders,
                    allItems = galleryItems,
                    performanceMode = settings.performanceMode,
                    onDismiss = { showFoldersPanel = false },
                    onSelectFolder = { picked ->
                        externalFolderFilterId = picked.id
                    },
                    onManageFolder = { folder -> managingFolder = folder },
                    onCreateFolder = { showCreateFolderDialog = true }
                )
            }

            // Create Folder Modal
            if (showCreateFolderDialog) {
                CreateFolderDialog(
                    onDismiss = { showCreateFolderDialog = false },
                    onCreate = viewModel::createFolder
                )
            }

            // Manage / Edit Color & Icon / Dual Delete Folder Modal
            val activeFolder = managingFolder
            if (activeFolder != null) {
                ManageFolderDialog(
                    folder = activeFolder,
                    onDismiss = { managingFolder = null },
                    onRename = { newName -> viewModel.renameFolder(activeFolder.id, newName) },
                    onDelete = { alsoTrashPhotos ->
                        viewModel.deleteFolder(activeFolder.id, alsoTrashPhotos)
                    },
                    onUpdateDetails = { newName, newColor, newIcon ->
                        viewModel.updateFolderDetails(activeFolder.id, newName, newColor, newIcon)
                    }
                )
            }

            // Multi-Folder Assignment Sheet
            val targetIds = assignFolderTargetIds
            if (targetIds != null) {
                MultiFolderAssignSheet(
                    folders = folders,
                    selectedItemCount = targetIds.size,
                    onDismiss = { assignFolderTargetIds = null },
                    onCreateNewFolderClick = { showCreateFolderDialog = true },
                    onConfirmAssign = { pickedFolderIds ->
                        viewModel.assignItemsToFolders(targetIds, pickedFolderIds)
                    }
                )
            }

            // Error Log Inspector & .log / .txt Exporter
            val err = errorInspector
            if (err != null) {
                ErrorLogInspectorDialog(
                    title = err.title,
                    logText = err.trace,
                    onDismiss = viewModel::dismissErrorInspector
                )
            }
        }
    }
}
