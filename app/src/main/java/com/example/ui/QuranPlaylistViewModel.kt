package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.QuranAudioApp
import com.example.R
import com.example.data.Reciter
import com.example.data.ReciterCatalog
import com.example.data.Surah
import com.example.data.SurahCatalog
import com.example.download.ActiveDownloadStatus
import com.example.download.BatchDownloadState
import com.example.download.SurahDownloadState
import com.example.player.PlaybackMessageBus
import com.example.player.PlayerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SurahListItemUi(
    val surah: Surah,
    val downloadState: SurahDownloadState
)

class QuranPlaylistViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as QuranAudioApp).container
    private val coordinator = container.downloadCoordinator
    private val registry = container.downloadRegistry
    private val playbackClient = container.playbackClient

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _onlyLocalFilter = MutableStateFlow(false)
    val onlyLocalFilter: StateFlow<Boolean> = _onlyLocalFilter.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    val selectedReciter: StateFlow<Reciter> = container.preferencesRepository.selectedReciterIdFlow
        .map { ReciterCatalog.getReciter(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            ReciterCatalog.DEFAULT
        )

    val playerState: StateFlow<PlayerUiState> = playbackClient.uiState

    val batchDownloadState: StateFlow<BatchDownloadState> = combine(
        selectedReciter,
        registry.batchStates
    ) { reciter, allBatches ->
        allBatches[reciter.id] ?: BatchDownloadState()
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        BatchDownloadState()
    )

    val isOnline: StateFlow<Boolean> = container.networkMonitor.isOnline

    private val localSnapshot: StateFlow<Map<Int, SurahDownloadState>> = combine(
        selectedReciter,
        coordinator.storageVersion
    ) { reciter, _ ->
        coordinator.scanLocalStates(reciter)
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            emptyMap()
        )

    val localAvailableCount: StateFlow<Int> = localSnapshot
        .map { snapshot ->
            snapshot.values.count {
                it is SurahDownloadState.Bundled || it is SurahDownloadState.Downloaded
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            0
        )

    val remainingToDownloadCount: StateFlow<Int> = localSnapshot
        .map { snapshot ->
            if (snapshot.isEmpty()) {
                SurahCatalog.surahs.size
            } else {
                SurahCatalog.surahs.count { surah ->
                    val state = snapshot[surah.number]
                    state !is SurahDownloadState.Bundled && state !is SurahDownloadState.Downloaded
                }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            SurahCatalog.surahs.size
        )

    val surahItems: StateFlow<List<SurahListItemUi>> = combine(
        selectedReciter,
        _searchQuery,
        _onlyLocalFilter,
        registry.activeStatuses,
        localSnapshot
    ) { reciter, query, onlyLocal, allActiveStatuses, snapshot ->
        val activeStatuses = allActiveStatuses[reciter.id].orEmpty()
        SurahCatalog.surahs
            .asSequence()
            .filter { SurahCatalog.matchesQuery(it, query) }
            .map { surah ->
                val baseState = snapshot[surah.number] ?: SurahDownloadState.NotDownloaded
                val resolvedState = when (val active = activeStatuses[surah.number]) {
                    is ActiveDownloadStatus.Downloading ->
                        SurahDownloadState.Downloading(active.progressPercent)
                    is ActiveDownloadStatus.Queued -> SurahDownloadState.Queued
                    is ActiveDownloadStatus.Failed -> SurahDownloadState.Failed(active.reason)
                    null -> baseState
                }
                SurahListItemUi(
                    surah = surah,
                    downloadState = resolvedState
                )
            }
            .filter { item ->
                if (!onlyLocal) true
                else item.downloadState is SurahDownloadState.Bundled ||
                    item.downloadState is SurahDownloadState.Downloaded
            }
            .toList()
    }.flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000L),
            SurahCatalog.surahs.map {
                SurahListItemUi(it, SurahDownloadState.NotDownloaded)
            }
        )

    init {
        viewModelScope.launch {
            PlaybackMessageBus.messages.collect { message ->
                _uiMessages.emit(message)
            }
        }
    }

    fun onStart() {
        playbackClient.connect()
        coordinator.notifyStorageChanged()
    }

    fun onStop() {
        playbackClient.disconnect()
    }

    fun selectReciter(reciter: Reciter) {
        if (reciter.id == selectedReciter.value.id) return
        playbackClient.switchReciter(reciter)
        coordinator.notifyStorageChanged()
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun setOnlyLocalFilter(onlyLocal: Boolean) {
        _onlyLocalFilter.value = onlyLocal
    }

    fun onSurahClick(surahNumber: Int) {
        playbackClient.playSurah(surahNumber)
    }

    fun togglePlayPause() {
        playbackClient.togglePlayPause()
    }

    fun seekToNext() {
        playbackClient.seekToNext()
    }

    fun seekToPrevious() {
        playbackClient.seekToPrevious()
    }

    fun seekToPosition(positionMs: Long) {
        playbackClient.seekToPosition(positionMs)
    }

    fun seekBack10s() {
        playbackClient.seekBack10s()
    }

    fun seekForward10s() {
        playbackClient.seekForward10s()
    }

    fun setPlaybackSpeed(speed: Float) {
        playbackClient.setPlaybackSpeed(speed)
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = playerState.value.playbackSpeed
        val currentIdx = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        val nextSpeed = speeds[(currentIdx + 1) % speeds.size]
        playbackClient.setPlaybackSpeed(nextSpeed)
    }

    fun cycleRepeatMode() {
        playbackClient.cycleRepeatMode()
    }

    fun downloadSurah(surahNumber: Int) {
        val reciter = selectedReciter.value
        if (reciter.isComingSoon) return
        viewModelScope.launch(Dispatchers.IO) {
            if (!container.networkMonitor.isOnlineNow()) {
                _uiMessages.tryEmit(
                    getApplication<Application>().getString(R.string.error_no_internet_playback)
                )
            }
            coordinator.enqueueSurahDownload(reciter, surahNumber)
        }
    }

    fun cancelSurahDownload(surahNumber: Int) {
        val reciter = selectedReciter.value
        viewModelScope.launch(Dispatchers.IO) {
            coordinator.cancelSurahDownload(reciter, surahNumber)
        }
    }

    fun retrySurahDownload(surahNumber: Int) {
        val reciter = selectedReciter.value
        if (reciter.isComingSoon) return
        viewModelScope.launch(Dispatchers.IO) {
            coordinator.retrySurahDownload(reciter, surahNumber)
        }
    }

    fun deleteDownloadedSurah(surahNumber: Int) {
        val reciter = selectedReciter.value
        viewModelScope.launch(Dispatchers.IO) {
            coordinator.deleteDownloadedSurah(reciter, surahNumber)
        }
    }

    fun startDownloadAll() {
        val reciter = selectedReciter.value
        if (reciter.isComingSoon) return
        viewModelScope.launch {
            val remaining = withContext(Dispatchers.IO) {
                coordinator.countRemainingToDownload(reciter)
            }
            if (remaining == 0) {
                _uiMessages.tryEmit(
                    getApplication<Application>().getString(R.string.all_already_available)
                )
                return@launch
            }
            withContext(Dispatchers.IO) {
                coordinator.enqueueDownloadAll(reciter)
            }
        }
    }

    fun cancelAllDownloads() {
        val reciter = selectedReciter.value
        viewModelScope.launch(Dispatchers.IO) {
            coordinator.cancelAllDownloads(reciter)
        }
    }
}
