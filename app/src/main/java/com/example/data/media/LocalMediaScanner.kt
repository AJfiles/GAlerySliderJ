package com.example.data.media

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import com.example.core.crypto.CryptoVault
import com.example.data.local.MediaItemDao
import com.example.data.local.MediaItemEntity
import com.example.data.local.MediaStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * High-performance SAF & Android Photo Picker media indexer.
 * Strictly excludes Android/data, Android/obb, .nomedia, and known game directories.
 */
class LocalMediaScanner(
    private val context: Context,
    private val mediaDao: MediaItemDao
) {

    private val excludedPathTokens = listOf(
        "/android/data",
        "/android/obb",
        "android/data",
        "android/obb",
        "/.thumbnails",
        "/.cache",
        "/gameloft",
        "/tencent",
        "/mihoyo",
        "/genshin",
        "/pubg",
        "/freefire",
        "/com.activision",
        "/com.supercell",
        "/com.roblox",
        "/com.mojang",
        "/unitycache",
        "/unreal"
    )

    private fun isExcludedPath(path: String): Boolean {
        val lower = path.lowercase()
        return excludedPathTokens.any { token -> lower.contains(token) }
    }

    suspend fun scanSafTree(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }.onFailure {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootFolderName = DocumentFile.fromTreeUri(context, treeUri)?.name ?: "Carpeta"
        if (isExcludedPath(rootDocId) || isExcludedPath(rootFolderName)) return@withContext 0

        val discovered = mutableListOf<MediaItemEntity>()
        val existingById = mediaDao.getAllNonDeleted().associateBy { it.id }

        val queue = ArrayDeque<Pair<String, String>>()
        queue.add(rootDocId to rootFolderName)

        while (queue.isNotEmpty() && discovered.size < 2500) {
            val (parentDocId, parentPath) = queue.removeFirst()
            if (isExcludedPath(parentPath) || isExcludedPath(parentDocId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            var hasNoMedia = false
            val subDirs = mutableListOf<Pair<String, String>>()
            val mediaCandidates = mutableListOf<MediaItemEntity>()

            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: "archivo"
                    val mime = cursor.getString(mimeIdx) ?: ""
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modified = cursor.getLong(modIdx).takeIf { it > 0L } ?: System.currentTimeMillis()

                    if (name.equals(".nomedia", ignoreCase = true)) {
                        hasNoMedia = true
                        break
                    }
                    val fullPath = "$parentPath/$name"
                    if (isExcludedPath(fullPath) || isExcludedPath(docId)) continue

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (!name.startsWith(".")) {
                            subDirs.add(docId to fullPath)
                        }
                    } else if (mime.startsWith("image/") || mime.startsWith("video/")) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val id = CryptoVault.sha256Hex(docUri.toString()).take(24)
                        val prev = existingById[id]
                        if (prev != null) {
                            mediaCandidates.add(prev)
                        } else {
                            val isVid = mime.startsWith("video/")
                            val signature = CryptoVault.sha256Hex("${name}_$size")
                            var resolvedDurationMs = 0L
                            var resolvedDateTakenMs: Long? = null
                            if (isVid) {
                                val (dur, vidDate) = extractVideoQuickInfo(docUri)
                                resolvedDurationMs = dur
                                resolvedDateTakenMs = vidDate
                            } else {
                                resolvedDateTakenMs = extractImageExifDateMs(docUri)
                            }
                            mediaCandidates.add(
                                MediaItemEntity(
                                    id = id,
                                    uri = docUri.toString(),
                                    displayName = name,
                                    sizeBytes = size,
                                    locationPath = parentPath,
                                    mimeType = mime,
                                    isVideo = isVid,
                                    durationMs = resolvedDurationMs,
                                    dateTakenMs = resolvedDateTakenMs ?: modified,
                                    sha256Signature = signature,
                                    status = MediaStatus.ACTIVE.name
                                )
                            )
                        }
                    }
                }
            }

            if (!hasNoMedia) {
                queue.addAll(subDirs)
                discovered.addAll(mediaCandidates)
            }
        }

        if (discovered.isNotEmpty()) {
            mediaDao.upsertAll(discovered)
        }
        discovered.size
    }

    suspend fun importPickerUris(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        val imported = mutableListOf<MediaItemEntity>()
        val existingById = mediaDao.getAllNonDeleted().associateBy { it.id }

        for (uri in uris) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val mime = context.contentResolver.getType(uri) ?: "image/*"
            var displayName = "media_${System.currentTimeMillis()}"
            var sizeBytes = 0L
            var providerDateTakenMs = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val takenCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                    val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val docModCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (nameCol >= 0) displayName = cursor.getString(nameCol) ?: displayName
                    if (sizeCol >= 0) sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    if (takenCol >= 0) {
                        val v = cursor.getLong(takenCol)
                        if (v > 0L) providerDateTakenMs = v
                    }
                    if (providerDateTakenMs <= 0L && docModCol >= 0) {
                        val v = cursor.getLong(docModCol)
                        if (v > 0L) providerDateTakenMs = v
                    }
                    if (providerDateTakenMs <= 0L && modCol >= 0) {
                        val v = cursor.getLong(modCol)
                        if (v > 0L) providerDateTakenMs = if (v < 10_000_000_000L) v * 1000L else v
                    }
                }
            }
            val isVid = mime.startsWith("video/")
            val id = CryptoVault.sha256Hex(uri.toString()).take(24)
            val prev = existingById[id]
            if (prev != null) {
                imported.add(prev)
                continue
            }
            val meta = inspectOriginalMetadata(uri, isVid)
            val resolvedDateTakenMs = when {
                meta.dateTakenMs > 0L -> meta.dateTakenMs
                providerDateTakenMs > 0L -> providerDateTakenMs
                else -> System.currentTimeMillis()
            }
            val signature = CryptoVault.sha256Hex("${displayName}_$sizeBytes")
            imported.add(
                MediaItemEntity(
                    id = id,
                    uri = uri.toString(),
                    displayName = displayName,
                    sizeBytes = sizeBytes,
                    locationPath = "Photo Picker / Galería",
                    mimeType = mime,
                    isVideo = isVid,
                    durationMs = meta.durationMs,
                    dateTakenMs = resolvedDateTakenMs,
                    sha256Signature = signature,
                    status = MediaStatus.ACTIVE.name,
                    exifSummary = meta.summary,
                    widthPx = meta.width,
                    heightPx = meta.height
                )
            )
        }
        if (imported.isNotEmpty()) {
            mediaDao.upsertAll(imported)
        }
        imported.size
    }

    data class MediaMetadataInfo(
        val width: Int = 0,
        val height: Int = 0,
        val durationMs: Long = 0L,
        val summary: String = "",
        val dateTakenMs: Long = 0L
    )

    private fun extractVideoQuickInfo(uri: Uri): Pair<Long, Long?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L) ?: 0L
            val dateMs = parseVideoMetadataDate(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
            )
            duration to dateMs
        } catch (_: Exception) {
            0L to null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractImageExifDateMs(uri: Uri): Long? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                parseExifDate(
                    exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                )
            }
        }.getOrNull()
    }

    private fun parseExifDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val patterns = listOf("yyyy:MM:dd HH:mm:ss", "yyyy-MM-dd HH:mm:ss")
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).parse(raw.trim())?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return null
    }

    private fun parseVideoMetadataDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val patterns = listOf("yyyyMMdd'T'HHmmss.SSS'Z'", "yyyyMMdd'T'HHmmss'Z'", "yyyyMMdd'T'HHmmss")
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    if (p.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }.parse(raw.trim())?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return null
    }

    suspend fun inspectOriginalMetadata(uri: Uri, isVideo: Boolean): MediaMetadataInfo = withContext(Dispatchers.IO) {
        if (isVideo) {
            val retriever = MediaMetadataRetriever()
            return@withContext try {
                retriever.setDataSource(context, uri)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                val dateMs = parseVideoMetadataDate(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)) ?: 0L
                val mbps = if (bitrate > 0) String.format(Locale.US, "%.1f Mbps", bitrate / 1_000_000.0) else "Original"
                MediaMetadataInfo(
                    width = w,
                    height = h,
                    durationMs = duration,
                    summary = "${w}x${h} · $mbps",
                    dateTakenMs = dateMs
                )
            } catch (_: Exception) {
                MediaMetadataInfo()
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            return@withContext try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                    val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: ""
                    val date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                        ?: ""
                    val dateMs = parseExifDate(date) ?: 0L
                    val latLong = exif.latLong
                    val gpsText = if (latLong != null) {
                        String.format(Locale.US, "%.4f, %.4f", latLong[0], latLong[1])
                    } else ""
                    val parts = listOfNotNull(
                        if (w > 0 && h > 0) "${w}x${h}" else null,
                        model.takeIf { it.isNotBlank() },
                        date.takeIf { it.isNotBlank() },
                        gpsText.takeIf { it.isNotBlank() }?.let { "GPS $it" }
                    )
                    MediaMetadataInfo(
                        width = w,
                        height = h,
                        durationMs = 0L,
                        summary = parts.joinToString(" · "),
                        dateTakenMs = dateMs
                    )
                } ?: MediaMetadataInfo()
            } catch (_: Exception) {
                MediaMetadataInfo()
            }
        }
    }

    suspend fun deletePhysicalDocument(uriString: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(uriString)
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
    }
}
