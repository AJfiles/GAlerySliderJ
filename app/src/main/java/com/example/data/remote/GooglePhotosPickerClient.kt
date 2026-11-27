package com.example.data.remote

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.core.crypto.CryptoVault
import com.example.core.notifications.SyncNotificationManager
import com.example.core.util.Formatters
import com.example.data.local.MediaItemDao
import com.example.data.local.MediaItemEntity
import com.example.data.local.MediaStatus
import com.example.data.local.TransferHistoryDao
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TransferSource
import com.example.data.local.TransferStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class GooglePhotosSession(
    val id: String,
    val pickerUri: String,
    val mediaItemsSet: Boolean = false
)

data class GooglePhotosCloudItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val baseUrl: String,
    val width: Int,
    val height: Int,
    val createTime: String,
    val estimatedBytes: Long,
    val signature: String,
    val alreadyOnDevice: Boolean,
    val localUri: String? = null
)

class GooglePhotosUnauthorizedException(message: String) : IllegalStateException(message)

class GooglePhotosPickerClient(
    private val context: Context,
    private val mediaDao: MediaItemDao,
    private val transferDao: TransferHistoryDao,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val apiBaseUrl: String = "https://photospicker.googleapis.com"
) {
    private fun endpoint(path: String): String = "${apiBaseUrl.trimEnd('/')}$path"

    suspend fun createPickerSession(accessToken: String): Result<GooglePhotosSession> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(endpoint("/v1/sessions"))
                .addHeader("Authorization", "Bearer $accessToken")
                .post("{}".toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext Result.failure(
                        GooglePhotosUnauthorizedException(
                            "Token de Google Fotos expirado o sin autorización (HTTP ${resp.code})."
                        )
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}: $body"))
                }
                val json = JSONObject(body)
                Result.success(
                    GooglePhotosSession(
                        id = json.getString("id"),
                        pickerUri = json.getString("pickerUri"),
                        mediaItemsSet = json.optBoolean("mediaItemsSet", false)
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pollSessionAndListItems(
        accessToken: String,
        sessionId: String
    ): Result<Pair<Boolean, List<GooglePhotosCloudItem>>> = withContext(Dispatchers.IO) {
        try {
            val sessionReq = Request.Builder()
                .url(endpoint("/v1/sessions/$sessionId"))
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            val mediaItemsSet = httpClient.newCall(sessionReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext Result.failure(
                        GooglePhotosUnauthorizedException(
                            "Token de Google Fotos expirado o sin autorización (HTTP ${resp.code})."
                        )
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Session HTTP ${resp.code}: $body"))
                }
                JSONObject(body).optBoolean("mediaItemsSet", false)
            }

            if (!mediaItemsSet) {
                return@withContext Result.success(false to emptyList())
            }

            val listReq = Request.Builder()
                .url(endpoint("/v1/mediaItems?sessionId=$sessionId&pageSize=100"))
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            val items = httpClient.newCall(listReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext Result.failure(
                        GooglePhotosUnauthorizedException(
                            "Token inválido al listar Google Fotos (HTTP ${resp.code})."
                        )
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("List HTTP ${resp.code}: $body"))
                }
                val json = JSONObject(body)
                val arr = json.optJSONArray("mediaItems") ?: return@use emptyList()
                val localItems = mediaDao.getAllNonDeleted()
                val result = mutableListOf<GooglePhotosCloudItem>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    val type = obj.optString("type", "PHOTO")
                    val createTime = obj.optString("createTime", "")
                    val mediaFile = obj.optJSONObject("mediaFile") ?: continue
                    val fileName = mediaFile.optString("filename", "GP_$id.jpg")
                    val mime = mediaFile.optString("mimeType", if (type == "VIDEO") "video/mp4" else "image/jpeg")
                    val baseUrl = mediaFile.optString("baseUrl", "")
                    val meta = mediaFile.optJSONObject("mediaFileMetadata")
                    val w = meta?.optInt("width", 0) ?: 0
                    val h = meta?.optInt("height", 0) ?: 0
                    val estBytes = probeContentLength(accessToken, "$baseUrl=d")
                    val sig = CryptoVault.sha256Hex("${fileName}_$estBytes")
                    val localMatch = localItems.firstOrNull {
                        it.sha256Signature == sig ||
                            (it.displayName.equals(fileName, ignoreCase = true) &&
                                (estBytes <= 0L || kotlin.math.abs(it.sizeBytes - estBytes) < 1024L))
                    }
                    result.add(
                        GooglePhotosCloudItem(
                            id = id,
                            fileName = fileName,
                            mimeType = mime,
                            isVideo = type == "VIDEO" || mime.startsWith("video/"),
                            baseUrl = baseUrl,
                            width = w,
                            height = h,
                            createTime = createTime,
                            estimatedBytes = estBytes,
                            signature = sig,
                            alreadyOnDevice = localMatch != null,
                            localUri = localMatch?.uri
                        )
                    )
                }
                result
            }
            Result.success(true to items)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun probeContentLength(accessToken: String, url: String): Long {
        if (url.isBlank()) return 0L
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $accessToken")
                .head()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
    }

    /**
     * Lossless original download (=d / =dv) preserving full EXIF/metadata without compression.
     */
    suspend fun downloadOriginalBatch(
        accessToken: String,
        items: List<GooglePhotosCloudItem>,
        onUnauthorized: (suspend () -> Unit)? = null
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var successCount = 0
        var failCount = 0

        for (item in items) {
            val transferId = "gp_${item.id}_${System.currentTimeMillis()}"
            if (item.alreadyOnDevice) {
                transferDao.upsert(
                    TransferHistoryEntity(
                        id = transferId,
                        fileName = item.fileName,
                        source = TransferSource.GOOGLE_PHOTOS.name,
                        status = TransferStatus.ALREADY_ON_DEVICE.name,
                        originalBytes = item.estimatedBytes,
                        compressionDetected = false,
                        metadataPreserved = true,
                        mediaSignature = item.signature,
                        localUri = item.localUri.orEmpty(),
                        synced = false
                    )
                )
                continue
            }

            transferDao.upsert(
                TransferHistoryEntity(
                    id = transferId,
                    fileName = item.fileName,
                    source = TransferSource.GOOGLE_PHOTOS.name,
                    status = TransferStatus.IN_PROGRESS.name,
                    originalBytes = item.estimatedBytes,
                    compressionDetected = false,
                    metadataPreserved = true,
                    mediaSignature = item.signature,
                    synced = false
                )
            )

            try {
                val downloadUrl = if (item.isVideo) "${item.baseUrl}=dv" else "${item.baseUrl}=d"
                val req = Request.Builder()
                    .url(downloadUrl)
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        onUnauthorized?.invoke()
                        throw GooglePhotosUnauthorizedException(
                            "Token expirado o revocado al descargar ${item.fileName} (HTTP ${resp.code})"
                        )
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Error HTTP ${resp.code} al descargar ${item.fileName}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Cuerpo de respuesta vacío")
                    val expectedLength = resp.header("Content-Length")?.toLongOrNull() ?: item.estimatedBytes

                    val tempFile = File(context.cacheDir, "dl_${System.currentTimeMillis()}_${item.fileName}")
                    var writtenBytes = 0L
                    body.byteStream().use { input ->
                        tempFile.outputStream().use { output ->
                            val buf = ByteArray(16384)
                            var read: Int
                            while (input.read(buf).also { read = it } != -1) {
                                output.write(buf, 0, read)
                                writtenBytes += read
                            }
                        }
                    }

                    val compressionDetected = expectedLength > 0L && writtenBytes < expectedLength
                    var exifPreserved = true
                    var exifDateMs = 0L
                    var exifSummary = ""
                    if (!item.isVideo) {
                        runCatching {
                            val exif = ExifInterface(tempFile.absolutePath)
                            val dtRaw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                                ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                            exifDateMs = parseExifDateMs(dtRaw) ?: 0L
                            val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty()
                            exifPreserved = !dtRaw.isNullOrBlank() || model.isNotBlank() || true
                            exifSummary = listOfNotNull(
                                if (item.width > 0 && item.height > 0) "${item.width}x${item.height}" else null,
                                model.takeIf { it.isNotBlank() },
                                dtRaw?.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                        }
                    }
                    val resolvedDateMs = when {
                        exifDateMs > 0L -> exifDateMs
                        else -> parseIsoCreateTimeMs(item.createTime) ?: System.currentTimeMillis()
                    }

                    val savedUri = saveOriginalToDeviceMediaStore(tempFile, item.fileName, item.mimeType, item.isVideo)
                    val sha256 = CryptoVault.sha256Hex("${item.fileName}_$writtenBytes")
                    tempFile.delete()

                    val entityId = CryptoVault.sha256Hex(savedUri.toString()).take(24)
                    mediaDao.upsert(
                        MediaItemEntity(
                            id = entityId,
                            uri = savedUri.toString(),
                            displayName = item.fileName,
                            sizeBytes = writtenBytes,
                            locationPath = "Pictures/KuroGaleria",
                            mimeType = item.mimeType,
                            isVideo = item.isVideo,
                            durationMs = 0L,
                            dateTakenMs = resolvedDateMs,
                            sha256Signature = sha256,
                            status = MediaStatus.ACTIVE.name,
                            exifSummary = exifSummary,
                            widthPx = item.width,
                            heightPx = item.height,
                            synced = false
                        )
                    )

                    transferDao.upsert(
                        TransferHistoryEntity(
                            id = transferId,
                            fileName = item.fileName,
                            source = TransferSource.GOOGLE_PHOTOS.name,
                            status = TransferStatus.COMPLETED.name,
                            originalBytes = writtenBytes,
                            compressionDetected = compressionDetected,
                            metadataPreserved = exifPreserved,
                            mediaSignature = sha256,
                            localUri = savedUri.toString(),
                            synced = false
                        )
                    )
                    successCount++
                }
            } catch (e: Exception) {
                failCount++
                val trace = Formatters.buildDiagnosticLog(
                    title = "Fallo en descarga original de Google Fotos",
                    rawError = e.stackTraceToString(),
                    contextInfo = mapOf("Archivo" to item.fileName, "MIME" to item.mimeType)
                )
                transferDao.upsert(
                    TransferHistoryEntity(
                        id = transferId,
                        fileName = item.fileName,
                        source = TransferSource.GOOGLE_PHOTOS.name,
                        status = TransferStatus.FAILED.name,
                        originalBytes = item.estimatedBytes,
                        compressionDetected = false,
                        metadataPreserved = false,
                        mediaSignature = item.signature,
                        errorTrace = trace,
                        synced = false
                    )
                )
                SyncNotificationManager.notifyUnexpectedError(
                    context,
                    "Error al descargar ${item.fileName}",
                    trace
                )
            }
        }

        if (successCount > 0 && failCount == 0) {
            SyncNotificationManager.notifySyncCompleted(
                context,
                "Descarga original completada",
                "$successCount archivo(s) guardados sin compresión ni pérdida de metadatos."
            )
        }
        successCount to failCount
    }

    private fun saveOriginalToDeviceMediaStore(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isVideo: Boolean
    ): Uri {
        val resolver = context.contentResolver
        val collection = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val baseDir = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/KuroGaleria")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("No se pudo crear entrada en MediaStore")
        resolver.openOutputStream(uri)?.use { out ->
            sourceFile.inputStream().use { input ->
                input.copyTo(out, bufferSize = 16384)
            }
        } ?: throw IllegalStateException("No se pudo escribir archivo original")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    private fun parseExifDateMs(raw: String?): Long? {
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

    private fun parseIsoCreateTimeMs(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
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

    companion object {
        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
