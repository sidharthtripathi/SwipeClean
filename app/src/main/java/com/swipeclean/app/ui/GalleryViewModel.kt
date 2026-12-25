package com.swipeclean.app.ui

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.swipeclean.app.data.model.FolderAlbum
import com.swipeclean.app.data.model.MonthBatch
import com.swipeclean.app.data.model.PhotoItem
import com.swipeclean.app.data.model.ReviewFolderGroup
import com.swipeclean.app.data.model.ReviewScope
import com.swipeclean.app.data.model.SortOrder
import com.swipeclean.app.data.model.SwipeDecision
import com.swipeclean.app.data.model.SwipeHistoryEntry
import com.swipeclean.app.data.model.formatMonthLabel
import com.swipeclean.app.data.repository.PhotoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GalleryUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val photos: List<PhotoItem> = emptyList(),
    /** In-memory staging map: photoId -> KEEP or DELETE. Never deletes immediately. */
    val decisions: Map<Long, SwipeDecision> = emptyMap(),
    val undoHistory: List<SwipeHistoryEntry> = emptyList(),
    val sortOrder: SortOrder = SortOrder.LAST_TO_FIRST,
    val reviewScope: ReviewScope = ReviewScope.ALL,
    val currentMonthKey: String? = null,
    val currentBucketName: String? = null,
    val pendingDeleteIds: Set<Long> = emptySet(),
    val freedBytesThisSession: Long = 0L,
    val statusBannerMessage: String? = null
) {
    val totalQueuedDeleteCount: Int
        get() = photos.count { decisions[it.id] == SwipeDecision.DELETE }

    val totalQueuedDeleteBytes: Long
        get() = photos.filter { decisions[it.id] == SwipeDecision.DELETE }.sumOf { it.sizeBytes }

    val totalLibraryBytes: Long
        get() = photos.sumOf { it.sizeBytes }

    val monthBatches: List<MonthBatch>
        get() = photos
            .groupBy { it.monthKey }
            .entries
            .sortedByDescending { it.key }
            .map { (monthKey, items) ->
                MonthBatch(
                    monthKey = monthKey,
                    label = formatMonthLabel(monthKey),
                    photos = items.sortedByDescending { it.dateTakenMillis },
                    folderNames = items.map { it.bucketName }.distinct().sorted(),
                    totalBytes = items.sumOf { it.sizeBytes },
                    inspectedCount = items.count { decisions.containsKey(it.id) },
                    queuedDeleteCount = items.count { decisions[it.id] == SwipeDecision.DELETE }
                )
            }

    fun foldersForMonth(monthKey: String): List<FolderAlbum> =
        photos
            .filter { it.monthKey == monthKey }
            .groupBy { it.bucketName }
            .entries
            .sortedByDescending { it.value.size }
            .map { (bucketName, items) ->
                FolderAlbum(
                    monthKey = monthKey,
                    bucketName = bucketName,
                    photos = items.sortedByDescending { it.dateTakenMillis },
                    totalBytes = items.sumOf { it.sizeBytes },
                    inspectedCount = items.count { decisions.containsKey(it.id) },
                    queuedDeleteCount = items.count { decisions[it.id] == SwipeDecision.DELETE }
                )
            }

    fun photosInFolderSorted(monthKey: String, bucketName: String): List<PhotoItem> {
        val list = photos.filter { it.monthKey == monthKey && it.bucketName == bucketName }
        return when (sortOrder) {
            SortOrder.FIRST_TO_LAST -> list.sortedBy { it.dateTakenMillis }
            SortOrder.LAST_TO_FIRST -> list.sortedByDescending { it.dateTakenMillis }
        }
    }

    fun remainingPhotosInFolder(monthKey: String, bucketName: String): List<PhotoItem> =
        photosInFolderSorted(monthKey, bucketName).filterNot { decisions.containsKey(it.id) }

    fun canUndoInFolder(monthKey: String, bucketName: String): Boolean =
        undoHistory.any { it.monthKey == monthKey && it.bucketName == bucketName }

    fun stagedDeletes(scope: ReviewScope = reviewScope): List<PhotoItem> =
        photos.filter { photo ->
            if (decisions[photo.id] != SwipeDecision.DELETE) return@filter false
            if (scope == ReviewScope.CURRENT_CONTEXT && currentMonthKey != null) {
                if (photo.monthKey != currentMonthKey) return@filter false
                if (currentBucketName != null && photo.bucketName != currentBucketName) return@filter false
            }
            true
        }

    fun reviewFolderGroups(scope: ReviewScope = reviewScope): List<ReviewFolderGroup> =
        stagedDeletes(scope)
            .groupBy { "${it.monthKey}::${it.bucketName}" }
            .entries
            .map { (key, items) ->
                val sample = items.first()
                ReviewFolderGroup(
                    key = key,
                    monthKey = sample.monthKey,
                    monthLabel = formatMonthLabel(sample.monthKey),
                    bucketName = sample.bucketName,
                    photos = items.sortedByDescending { it.dateTakenMillis },
                    totalBytes = items.sumOf { it.sizeBytes }
                )
            }
            .sortedWith(compareByDescending<ReviewFolderGroup> { it.monthKey }.thenBy { it.bucketName })
}

class GalleryViewModel(
    private val repository: PhotoRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    fun loadPhotos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { repository.loadAllPhotos() }
                .onSuccess { list ->
                    _uiState.update { state ->
                        val validIds = list.mapTo(mutableSetOf()) { it.id }
                        state.copy(
                            isLoading = false,
                            photos = list,
                            decisions = state.decisions.filterKeys { it in validIds },
                            undoHistory = state.undoHistory.filter { it.photoId in validIds }
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Unable to read photos from device"
                        )
                    }
                }
        }
    }

    fun selectMonth(monthKey: String) {
        _uiState.update { it.copy(currentMonthKey = monthKey, currentBucketName = null) }
    }

    fun selectFolder(monthKey: String, bucketName: String) {
        _uiState.update { it.copy(currentMonthKey = monthKey, currentBucketName = bucketName) }
    }

    fun setSortOrder(order: SortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun setReviewScope(scope: ReviewScope) {
        _uiState.update { it.copy(reviewScope = scope) }
    }

    fun swipePhoto(photo: PhotoItem, decision: SwipeDecision) {
        _uiState.update { state ->
            val prev = state.decisions[photo.id]
            val entry = SwipeHistoryEntry(
                photoId = photo.id,
                previousDecision = prev,
                monthKey = photo.monthKey,
                bucketName = photo.bucketName
            )
            state.copy(
                decisions = state.decisions + (photo.id to decision),
                undoHistory = state.undoHistory + entry
            )
        }
    }

    fun undoLastInFolder(monthKey: String, bucketName: String) {
        _uiState.update { state ->
            val idx = state.undoHistory.indexOfLast {
                it.monthKey == monthKey && it.bucketName == bucketName
            }
            if (idx < 0) return@update state
            val entry = state.undoHistory[idx]
            val updatedDecisions = state.decisions.toMutableMap().apply {
                if (entry.previousDecision == null) remove(entry.photoId)
                else put(entry.photoId, entry.previousDecision)
            }
            val updatedHistory = state.undoHistory.toMutableList().apply { removeAt(idx) }
            state.copy(
                decisions = updatedDecisions,
                undoHistory = updatedHistory,
                statusBannerMessage = "Undid last swipe"
            )
        }
    }

    /** Removes a single photo from the deletion queue (marks as KEEP). */
    fun removeFromDeletionList(photoId: Long) {
        _uiState.update { state ->
            state.copy(
                decisions = state.decisions + (photoId to SwipeDecision.KEEP),
                statusBannerMessage = "Removed from deletion list"
            )
        }
    }

    /** Keeps every staged photo in a folder group. */
    fun keepEntireGroup(monthKey: String, bucketName: String) {
        _uiState.update { state ->
            val updated = state.decisions.toMutableMap()
            var rescued = 0
            for (photo in state.photos) {
                if (photo.monthKey == monthKey &&
                    photo.bucketName == bucketName &&
                    updated[photo.id] == SwipeDecision.DELETE
                ) {
                    updated[photo.id] = SwipeDecision.KEEP
                    rescued++
                }
            }
            state.copy(
                decisions = updated,
                statusBannerMessage = if (rescued > 0) "Kept $rescued photos from $bucketName" else null
            )
        }
    }

    fun resetFolder(monthKey: String, bucketName: String) {
        _uiState.update { state ->
            val folderIds = state.photos
                .filter { it.monthKey == monthKey && it.bucketName == bucketName }
                .mapTo(mutableSetOf()) { it.id }
            state.copy(
                decisions = state.decisions.filterKeys { it !in folderIds },
                undoHistory = state.undoHistory.filterNot { it.photoId in folderIds },
                statusBannerMessage = "Folder reset for re-inspection"
            )
        }
    }

    /**
     * Initiates permanent deletion for the current review scope.
     * On Android 11+ (API 30+), returns an IntentSender for MediaStore.createDeleteRequest
     * so the user confirms deletion once through the OS system dialog.
     * On Android 8–10, deletes directly and updates state immediately.
     */
    fun requestPermanentDelete(scope: ReviewScope = _uiState.value.reviewScope): IntentSender? {
        val targets = _uiState.value.stagedDeletes(scope)
        if (targets.isEmpty()) return null
        val targetIds = targets.mapTo(mutableSetOf()) { it.id }

        val sender = repository.createBatchDeleteIntentSender(targets)
        if (sender != null) {
            _uiState.update { it.copy(pendingDeleteIds = targetIds) }
            return sender
        }

        // Legacy API 26–29 fallback
        viewModelScope.launch {
            repository.deleteLegacyPhotos(targets)
            finalizeDeletedIds(targetIds)
        }
        return null
    }

    fun onBatchDeleteResult(approved: Boolean) {
        val pending = _uiState.value.pendingDeleteIds
        if (approved && pending.isNotEmpty()) {
            finalizeDeletedIds(pending)
        } else {
            _uiState.update {
                it.copy(
                    pendingDeleteIds = emptySet(),
                    statusBannerMessage = "Deletion cancelled — photos kept safely"
                )
            }
        }
    }

    private fun finalizeDeletedIds(deletedIds: Set<Long>) {
        _uiState.update { state ->
            val freed = state.photos.filter { it.id in deletedIds }.sumOf { it.sizeBytes }
            val count = state.photos.count { it.id in deletedIds }
            state.copy(
                photos = state.photos.filterNot { it.id in deletedIds },
                decisions = state.decisions.filterKeys { it !in deletedIds },
                undoHistory = state.undoHistory.filterNot { it.photoId in deletedIds },
                pendingDeleteIds = emptySet(),
                freedBytesThisSession = state.freedBytesThisSession + freed,
                statusBannerMessage = "Deleted $count photos"
            )
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    class Factory(private val repository: PhotoRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GalleryViewModel(repository) as T
        }
    }
}
