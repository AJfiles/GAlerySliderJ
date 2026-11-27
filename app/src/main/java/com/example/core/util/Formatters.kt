package com.example.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.data.local.MediaItemEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class DeviceStorageSnapshot(
    val commercialTierLabel: String,
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long
)

object Formatters {

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0.00 MB"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            val gb = mb / 1024.0
            String.format(Locale.US, "%.2f GB", gb)
        } else {
            String.format(Locale.US, "%.2f MB", mb)
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = (durationMs / 1000L).toInt()
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatDateGroup(epochMs: Long): String {
        val cal = Calendar.getInstance()
        val todayDay = cal.get(Calendar.DAY_OF_YEAR)
        val todayYear = cal.get(Calendar.YEAR)
        val itemCal = Calendar.getInstance().apply { timeInMillis = epochMs }
        val itemDay = itemCal.get(Calendar.DAY_OF_YEAR)
        val itemYear = itemCal.get(Calendar.YEAR)
        return when {
            todayYear == itemYear && todayDay == itemDay -> "Hoy"
            todayYear == itemYear && todayDay - itemDay == 1 -> "Ayer"
            else -> SimpleDateFormat("dd MMM yyyy", Locale("es", "ES")).format(Date(epochMs))
        }
    }

    fun monthSortKey(epochMs: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
        return cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
    }

    fun yearOf(epochMs: Long): Int {
        return Calendar.getInstance().apply { timeInMillis = epochMs }.get(Calendar.YEAR)
    }

    fun monthZeroBasedOf(epochMs: Long): Int {
        return Calendar.getInstance().apply { timeInMillis = epochMs }.get(Calendar.MONTH)
    }

    fun formatMonthName(monthZeroBased: Int): String {
        val esLocale = Locale("es", "ES")
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.MONTH, monthZeroBased.coerceIn(0, 11))
        }
        val raw = SimpleDateFormat("MMMM", esLocale).format(cal.time)
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(esLocale) else it.toString() }
    }

    fun formatMonthYearHeader(epochMs: Long): String {
        val esLocale = Locale("es", "ES")
        val raw = SimpleDateFormat("MMMM yyyy", esLocale).format(Date(epochMs))
        return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(esLocale) else it.toString() }
    }

    fun defaultDcimInitialUri(): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:DCIM"
            )
        } else {
            null
        }
    }

    fun formatTimestamp(epochMs: Long): String {
        return SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(epochMs))
    }

    fun currentWeekId(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return String.format(Locale.US, "%d-W%02d", year, week)
    }

    fun currentDayOfWeekIndexMonStart(): Int {
        val cal = Calendar.getInstance()
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            Calendar.SUNDAY -> 6
            else -> 0
        }
    }

    fun buildDiagnosticLog(title: String, rawError: String, contextInfo: Map<String, String> = emptyMap()): String {
        val sb = StringBuilder()
        sb.appendLine("=== KURO GALERIA DIAGNOSTIC LOG ===")
        sb.appendLine("Timestamp: ${formatTimestamp(System.currentTimeMillis())}")
        sb.appendLine("Event: $title")
        contextInfo.forEach { (k, v) -> sb.appendLine("$k: $v") }
        sb.appendLine("--- TRACE / PAYLOAD ---")
        sb.appendLine(rawError)
        sb.appendLine("===================================")
        return sb.toString()
    }

    fun shareLogFile(context: Context, logContent: String, extension: String): Intent {
        val safeExt = if (extension == "log") "log" else "txt"
        val logsDir = File(context.cacheDir, "logs").apply { mkdirs() }
        val file = File(logsDir, "kuro_diagnostic_${System.currentTimeMillis()}.$safeExt")
        file.writeText(logContent, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Kuro Galería Diagnostic .$safeExt")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun clampPercent(num: Int, denom: Int): Int {
        if (denom <= 0) return 100
        return ((num.toFloat() / denom.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun formatStoragePercent(partBytes: Long, totalBytes: Long): String {
        if (totalBytes <= 0L || partBytes <= 0L) return "0%"
        val pct = (partBytes.toDouble() / totalBytes.toDouble()) * 100.0
        return if (pct < 1.0) "<1%" else "${pct.roundToInt().coerceIn(1, 100)}%"
    }

    fun mapCommercialStorageTier(totalBytes: Long): String {
        if (totalBytes <= 0L) return "Desconocido"
        val gb = totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return when {
            gb >= 1500.0 -> "2 TB"
            gb >= 720.0 -> "1 TB"
            gb >= 360.0 -> "512 GB"
            gb >= 180.0 -> "256 GB"
            gb >= 85.0 -> "128 GB"
            gb >= 42.0 -> "64 GB"
            gb >= 20.0 -> "32 GB"
            else -> formatFileSize(totalBytes)
        }
    }

    fun readDeviceStorageSnapshot(): DeviceStorageSnapshot {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes.coerceAtLeast(0L)
            val available = stat.availableBytes.coerceIn(0L, total)
            val used = (total - available).coerceAtLeast(0L)
            DeviceStorageSnapshot(
                commercialTierLabel = mapCommercialStorageTier(total),
                totalBytes = total,
                availableBytes = available,
                usedBytes = used
            )
        }.getOrElse {
            DeviceStorageSnapshot(
                commercialTierLabel = "Local",
                totalBytes = 0L,
                availableBytes = 0L,
                usedBytes = 0L
            )
        }
    }

    fun remainingTrashDays(
        trashedAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        retentionDays: Int = 30
    ): Int {
        if (trashedAtMs <= 0L) return retentionDays
        val elapsedDays = ((nowMs - trashedAtMs).coerceAtLeast(0L) / 86_400_000L).toInt()
        return (retentionDays - elapsedDays).coerceIn(0, retentionDays)
    }

    fun findDuplicateMediaIds(items: List<MediaItemEntity>): Set<String> {
        if (items.size < 2) return emptySet()
        val bySig = items
            .filter { it.sha256Signature.isNotBlank() }
            .groupBy { it.sha256Signature }
            .values
            .filter { it.size > 1 }
            .flatten()
            .map { it.id }

        val byNameAndSize = items
            .filter { it.sizeBytes > 0L }
            .groupBy { "${it.displayName.lowercase(Locale.US)}_${it.sizeBytes}" }
            .values
            .filter { it.size > 1 }
            .flatten()
            .map { it.id }

        return (bySig + byNameAndSize).toSet()
    }
}
