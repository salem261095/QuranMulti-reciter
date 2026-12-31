package com.example.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

sealed interface SurahDownloadState {
    data object Bundled : SurahDownloadState
    data class Downloaded(val sizeBytes: Long) : SurahDownloadState
    data object NotDownloaded : SurahDownloadState
    data object Queued : SurahDownloadState
    data class Downloading(val progressPercent: Int) : SurahDownloadState
    data class Failed(val reason: String) : SurahDownloadState
}

sealed interface ActiveDownloadStatus {
    data object Queued : ActiveDownloadStatus
    data class Downloading(val progressPercent: Int) : ActiveDownloadStatus
    data class Failed(val reason: String) : ActiveDownloadStatus
}

data class BatchDownloadState(
    val isRunning: Boolean = false,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val currentSurahNumber: Int? = null,
    val currentSurahProgress: Int = 0
)

class DownloadRegistry {
    private val _activeStatuses = MutableStateFlow<Map<Int, ActiveDownloadStatus>>(emptyMap())
    val activeStatuses: StateFlow<Map<Int, ActiveDownloadStatus>> = _activeStatuses.asStateFlow()

    private val _batchState = MutableStateFlow(BatchDownloadState())
    val batchState: StateFlow<BatchDownloadState> = _batchState.asStateFlow()

    private val cancelledSurahs = ConcurrentHashMap.newKeySet<Int>()

    fun markQueued(surahNumber: Int) {
        cancelledSurahs.remove(surahNumber)
        _activeStatuses.update { it + (surahNumber to ActiveDownloadStatus.Queued) }
    }

    fun markDownloading(surahNumber: Int, progressPercent: Int) {
        _activeStatuses.update {
            it + (surahNumber to ActiveDownloadStatus.Downloading(progressPercent.coerceIn(0, 100)))
        }
    }

    fun markFailed(surahNumber: Int, reason: String) {
        _activeStatuses.update { it + (surahNumber to ActiveDownloadStatus.Failed(reason)) }
    }

    fun clearStatus(surahNumber: Int) {
        _activeStatuses.update { it - surahNumber }
    }

    fun requestCancelSurah(surahNumber: Int) {
        cancelledSurahs.add(surahNumber)
        _activeStatuses.update { it - surahNumber }
    }

    fun isSurahCancelled(surahNumber: Int): Boolean = cancelledSurahs.contains(surahNumber)

    fun clearCancellation(surahNumber: Int) {
        cancelledSurahs.remove(surahNumber)
    }

    fun updateBatch(state: BatchDownloadState) {
        _batchState.value = state
    }

    fun clearBatchAndQueued() {
        _batchState.value = BatchDownloadState()
        _activeStatuses.update { current ->
            current.filterValues { it is ActiveDownloadStatus.Failed }
        }
    }
}
