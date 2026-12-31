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
    private val _activeStatuses = MutableStateFlow<Map<String, Map<Int, ActiveDownloadStatus>>>(emptyMap())
    val activeStatuses: StateFlow<Map<String, Map<Int, ActiveDownloadStatus>>> = _activeStatuses.asStateFlow()

    private val _batchStates = MutableStateFlow<Map<String, BatchDownloadState>>(emptyMap())
    val batchStates: StateFlow<Map<String, BatchDownloadState>> = _batchStates.asStateFlow()

    private val cancelledSurahs = ConcurrentHashMap.newKeySet<String>()

    private fun cancelKey(reciterId: String, surahNumber: Int): String = "$reciterId:$surahNumber"

    fun markQueued(reciterId: String, surahNumber: Int) {
        cancelledSurahs.remove(cancelKey(reciterId, surahNumber))
        _activeStatuses.update { all ->
            val current = all[reciterId].orEmpty()
            all + (reciterId to (current + (surahNumber to ActiveDownloadStatus.Queued)))
        }
    }

    fun markDownloading(reciterId: String, surahNumber: Int, progressPercent: Int) {
        _activeStatuses.update { all ->
            val current = all[reciterId].orEmpty()
            all + (reciterId to (current + (surahNumber to ActiveDownloadStatus.Downloading(progressPercent.coerceIn(0, 100)))))
        }
    }

    fun markFailed(reciterId: String, surahNumber: Int, reason: String) {
        _activeStatuses.update { all ->
            val current = all[reciterId].orEmpty()
            all + (reciterId to (current + (surahNumber to ActiveDownloadStatus.Failed(reason))))
        }
    }

    fun clearStatus(reciterId: String, surahNumber: Int) {
        _activeStatuses.update { all ->
            val current = all[reciterId] ?: return@update all
            all + (reciterId to (current - surahNumber))
        }
    }

    fun requestCancelSurah(reciterId: String, surahNumber: Int) {
        cancelledSurahs.add(cancelKey(reciterId, surahNumber))
        clearStatus(reciterId, surahNumber)
    }

    fun isSurahCancelled(reciterId: String, surahNumber: Int): Boolean =
        cancelledSurahs.contains(cancelKey(reciterId, surahNumber))

    fun clearCancellation(reciterId: String, surahNumber: Int) {
        cancelledSurahs.remove(cancelKey(reciterId, surahNumber))
    }

    fun updateBatch(reciterId: String, state: BatchDownloadState) {
        _batchStates.update { it + (reciterId to state) }
    }

    fun clearBatchAndQueued(reciterId: String) {
        _batchStates.update { it + (reciterId to BatchDownloadState()) }
        _activeStatuses.update { all ->
            val current = all[reciterId] ?: return@update all
            all + (reciterId to current.filterValues { it is ActiveDownloadStatus.Failed })
        }
    }
}
