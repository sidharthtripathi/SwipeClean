package com.swipeclean.app.data.model

import android.net.Uri
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class SwipeDecision {
    KEEP,
    DELETE
}

enum class SortOrder(val label: String) {
    FIRST_TO_LAST("First to Last"),
    LAST_TO_FIRST("Last to First")
}

enum class ReviewScope {
    ALL,
    CURRENT_CONTEXT
}

data class PhotoItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val dateTakenMillis: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String
) {
    val yearMonth: YearMonth
        get() = Instant.ofEpochMilli(dateTakenMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .let { YearMonth.of(it.year, it.month) }

    val monthKey: String
        get() = yearMonth.toString() // e.g., "2026-12"

    val formattedDate: String
        get() {
            val localDate: LocalDate = Instant.ofEpochMilli(dateTakenMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
            return localDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
        }

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "$width × $height" else mimeType
}

data class FolderAlbum(
    val monthKey: String,
    val bucketName: String,
    val photos: List<PhotoItem>,
    val totalBytes: Long,
    val inspectedCount: Int,
    val queuedDeleteCount: Int
) {
    val remainingCount: Int get() = (photos.size - inspectedCount).coerceAtLeast(0)
    val coverPhoto: PhotoItem? get() = photos.firstOrNull()
    val progressFraction: Float
        get() = if (photos.isEmpty()) 1f else inspectedCount.toFloat() / photos.size.toFloat()
}

data class MonthBatch(
    val monthKey: String,
    val label: String,
    val photos: List<PhotoItem>,
    val folderNames: List<String>,
    val totalBytes: Long,
    val inspectedCount: Int,
    val queuedDeleteCount: Int
) {
    val progressFraction: Float
        get() = if (photos.isEmpty()) 1f else inspectedCount.toFloat() / photos.size.toFloat()
}

data class ReviewFolderGroup(
    val key: String,
    val monthKey: String,
    val monthLabel: String,
    val bucketName: String,
    val photos: List<PhotoItem>,
    val totalBytes: Long
)

data class SwipeHistoryEntry(
    val photoId: Long,
    val previousDecision: SwipeDecision?,
    val monthKey: String,
    val bucketName: String
)

fun formatMonthLabel(monthKey: String): String {
    return runCatching {
        val ym = YearMonth.parse(monthKey)
        ym.format(DateTimeFormatter.ofPattern("yyyy MMMM", Locale.getDefault()))
    }.getOrDefault(monthKey)
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.getDefault(), "%.2f GB", mb / 1024.0)
    } else if (mb >= 0.1) {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    } else {
        val kb = bytes / 1024.0
        String.format(Locale.getDefault(), "%.0f KB", kb)
    }
}
