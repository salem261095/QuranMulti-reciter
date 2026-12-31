package com.example.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.R
import com.example.data.AudioStorageManager
import com.example.data.NetworkMonitor
import com.example.data.PlaybackPreferencesRepository
import com.example.data.Reciter
import com.example.data.ReciterCatalog
import com.example.data.SavedPlaybackState
import com.example.data.SurahCatalog
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerUiState(
    val currentReciter: Reciter = ReciterCatalog.DEFAULT,
    val currentSurahNumber: Int = 1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isConnected: Boolean = false
)

class PlaybackControllerClient(
    private val context: Context,
    private val storageManager: AudioStorageManager,
    private val networkMonitor: NetworkMonitor,
    private val preferencesRepository: PlaybackPreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressPollingJob: Job? = null
    private var playCommandJob: Job? = null
    private var reciterSwitchJob: Job? = null
    private var activeReciter: Reciter = ReciterCatalog.DEFAULT
    private var userSelectedReciter: Boolean = false
    private var pendingSurahToPlay: Int? = null
    private var pendingTogglePlay: Boolean = false
    private var pendingReciterSwitch: Reciter? = null

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            val (reciter, saved) = withContext(Dispatchers.IO) {
                val reciterId = runCatching { preferencesRepository.getSelectedReciterId() }
                    .getOrDefault(ReciterCatalog.DEFAULT.id)
                val resolvedReciter = ReciterCatalog.getReciter(reciterId)
                val savedState = runCatching { preferencesRepository.getSavedState(resolvedReciter.id) }
                    .getOrDefault(SavedPlaybackState())
                resolvedReciter to savedState
            }
            if (userSelectedReciter) return@launch
            activeReciter = reciter
            _uiState.update {
                if (it.isConnected) {
                    it.copy(currentReciter = reciter)
                } else {
                    it.copy(
                        currentReciter = reciter,
                        currentSurahNumber = saved.lastSurahNumber,
                        positionMs = saved.lastPositionMs,
                        playbackSpeed = saved.playbackSpeed,
                        repeatMode = saved.repeatMode
                    )
                }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromPlayer()
            if (isPlaying) startProgressPolling() else stopProgressPolling()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromPlayer()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            syncFromPlayer()
            consumePendingPlaybackIfReady()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromPlayer()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            syncFromPlayer()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            syncFromPlayer()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            syncFromPlayer()
        }
    }

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val sessionToken = SessionToken(
            context,
            ComponentName(context, QuranPlaybackService::class.java)
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (controllerFuture !== future) return@addListener
                val result = runCatching { future.get() }
                result.onSuccess { mc ->
                    controller = mc
                    mc.addListener(playerListener)
                    val reciterToSync = pendingReciterSwitch
                    pendingReciterSwitch = null
                    if (reciterToSync != null) {
                        val args = Bundle().apply {
                            putString(QuranPlaybackService.KEY_RECITER_ID, reciterToSync.id)
                        }
                        mc.sendCustomCommand(
                            SessionCommand(QuranPlaybackService.COMMAND_SWITCH_RECITER, Bundle.EMPTY),
                            args
                        )
                    }
                    syncFromPlayer()
                    if (mc.isPlaying) {
                        startProgressPolling()
                    }
                    consumePendingPlaybackIfReady()
                }.onFailure {
                    controllerFuture = null
                    val hadPending = pendingSurahToPlay != null || pendingTogglePlay
                    pendingSurahToPlay = null
                    pendingTogglePlay = false
                    if (hadPending) {
                        PlaybackMessageBus.emit(context.getString(R.string.error_playback_generic))
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun consumePendingPlaybackIfReady() {
        val mc = controller ?: return
        if (mc.mediaItemCount <= 0) return
        val surahToPlay = pendingSurahToPlay
        val togglePlay = pendingTogglePlay
        if (surahToPlay != null) {
            pendingSurahToPlay = null
            pendingTogglePlay = false
            playSurah(surahToPlay)
        } else if (togglePlay) {
            pendingTogglePlay = false
            togglePlayPause()
        }
    }

    fun disconnect() {
        stopProgressPolling()
        playCommandJob?.cancel()
        playCommandJob = null
        pendingSurahToPlay = null
        pendingTogglePlay = false
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        _uiState.update { it.copy(isConnected = false) }
    }

    fun switchReciter(reciter: Reciter) {
        if (reciter.id == activeReciter.id) return
        userSelectedReciter = true
        activeReciter = reciter
        playCommandJob?.cancel()
        playCommandJob = null
        pendingSurahToPlay = null
        pendingTogglePlay = false
        stopProgressPolling()

        val mc = controller
        if (mc != null) {
            pendingReciterSwitch = null
            val args = Bundle().apply {
                putString(QuranPlaybackService.KEY_RECITER_ID, reciter.id)
            }
            mc.sendCustomCommand(
                SessionCommand(QuranPlaybackService.COMMAND_SWITCH_RECITER, Bundle.EMPTY),
                args
            )
        } else {
            pendingReciterSwitch = reciter
        }

        reciterSwitchJob?.cancel()
        reciterSwitchJob = scope.launch {
            val saved = withContext(Dispatchers.IO) {
                preferencesRepository.saveSelectedReciterId(reciter.id)
                runCatching { preferencesRepository.getSavedState(reciter.id) }
                    .getOrDefault(SavedPlaybackState())
            }
            if (activeReciter.id != reciter.id) return@launch
            _uiState.update {
                if (it.isPlaying) {
                    it.copy(currentReciter = reciter)
                } else {
                    it.copy(
                        currentReciter = reciter,
                        currentSurahNumber = saved.lastSurahNumber,
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = saved.lastPositionMs,
                        durationMs = 0L
                    )
                }
            }
        }
    }

    private fun syncFromPlayer() {
        val mc = controller ?: return
        val itemCount = mc.mediaItemCount
        val surahNum = if (itemCount > 0) {
            (mc.currentMediaItemIndex + 1).coerceIn(1, 114)
        } else {
            _uiState.value.currentSurahNumber
        }
        val duration = mc.duration.let { if (it > 0L) it else 0L }
        val position = mc.currentPosition.coerceAtLeast(0L)
        _uiState.value = PlayerUiState(
            currentReciter = activeReciter,
            currentSurahNumber = surahNum,
            isPlaying = mc.isPlaying,
            isBuffering = mc.playbackState == Player.STATE_BUFFERING && mc.playWhenReady,
            positionMs = position,
            durationMs = duration,
            playbackSpeed = mc.playbackParameters.speed,
            repeatMode = mc.repeatMode,
            isConnected = true
        )
    }

    private fun startProgressPolling() {
        if (progressPollingJob?.isActive == true) return
        progressPollingJob = scope.launch {
            while (isActive) {
                val mc = controller ?: break
                val duration = mc.duration.let { if (it > 0L) it else 0L }
                val position = mc.currentPosition.coerceAtLeast(0L)
                _uiState.update {
                    it.copy(
                        positionMs = position,
                        durationMs = duration,
                        isPlaying = mc.isPlaying,
                        isBuffering = mc.playbackState == Player.STATE_BUFFERING && mc.playWhenReady
                    )
                }
                delay(250L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressPollingJob?.cancel()
        progressPollingJob = null
    }

    private suspend fun canPlaySurah(surahNumber: Int, reciter: Reciter): Boolean =
        withContext(Dispatchers.IO) {
            val surah = SurahCatalog.getSurah(surahNumber)
            storageManager.isAvailableLocally(surah, reciter) || networkMonitor.isOnlineNow()
        }

    fun playSurah(surahNumber: Int) {
        val reciterSnapshot = activeReciter
        if (reciterSnapshot.isComingSoon) {
            PlaybackMessageBus.emit(context.getString(R.string.reciter_coming_soon_message))
            return
        }

        val currentMc = controller
        if (currentMc != null && currentMc.mediaItemCount > 0) {
            val targetIndex = (surahNumber - 1).coerceIn(0, currentMc.mediaItemCount - 1)
            if (currentMc.currentMediaItemIndex == targetIndex &&
                (currentMc.isPlaying || (currentMc.playWhenReady && currentMc.playbackState == Player.STATE_BUFFERING))
            ) {
                playCommandJob?.cancel()
                currentMc.pause()
                syncFromPlayer()
                return
            }
        }

        playCommandJob?.cancel()
        playCommandJob = scope.launch {
            if (!canPlaySurah(surahNumber, reciterSnapshot)) {
                PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                return@launch
            }
            if (activeReciter.id != reciterSnapshot.id) return@launch

            val mc = controller
            if (mc == null) {
                pendingSurahToPlay = surahNumber
                pendingTogglePlay = false
                _uiState.update {
                    it.copy(
                        currentSurahNumber = surahNumber,
                        isBuffering = true,
                        positionMs = 0L,
                        durationMs = 0L
                    )
                }
                connect()
                return@launch
            }
            if (mc.mediaItemCount == 0) {
                pendingSurahToPlay = surahNumber
                pendingTogglePlay = false
                _uiState.update {
                    it.copy(
                        currentSurahNumber = surahNumber,
                        isBuffering = true,
                        positionMs = 0L,
                        durationMs = 0L
                    )
                }
                return@launch
            }

            val targetIndex = (surahNumber - 1).coerceIn(0, mc.mediaItemCount - 1)
            if (mc.currentMediaItemIndex == targetIndex) {
                if (mc.isPlaying) {
                    mc.pause()
                } else {
                    if (mc.playbackState == Player.STATE_ENDED) {
                        mc.seekTo(targetIndex, 0L)
                    }
                    if (mc.playbackState == Player.STATE_IDLE) {
                        mc.prepare()
                    }
                    mc.play()
                }
            } else {
                mc.seekTo(targetIndex, 0L)
                if (mc.playbackState == Player.STATE_IDLE) {
                    mc.prepare()
                }
                mc.play()
            }
            syncFromPlayer()
        }
    }

    fun togglePlayPause() {
        val reciterSnapshot = activeReciter
        if (reciterSnapshot.isComingSoon) {
            PlaybackMessageBus.emit(context.getString(R.string.reciter_coming_soon_message))
            return
        }

        val currentMc = controller
        if (currentMc != null &&
            (currentMc.isPlaying || (currentMc.playWhenReady && currentMc.playbackState == Player.STATE_BUFFERING))
        ) {
            playCommandJob?.cancel()
            currentMc.pause()
            syncFromPlayer()
            return
        }

        playCommandJob?.cancel()
        playCommandJob = scope.launch {
            val mc = controller
            if (mc == null) {
                val surahNum = _uiState.value.currentSurahNumber.coerceIn(1, 114)
                if (!canPlaySurah(surahNum, reciterSnapshot)) {
                    PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                    return@launch
                }
                if (activeReciter.id != reciterSnapshot.id) return@launch
                pendingTogglePlay = true
                connect()
                return@launch
            }
            if (mc.mediaItemCount == 0) {
                pendingTogglePlay = true
                return@launch
            }
            val surahNum = (mc.currentMediaItemIndex + 1).coerceIn(1, 114)
            if (!canPlaySurah(surahNum, reciterSnapshot)) {
                PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                return@launch
            }
            if (activeReciter.id != reciterSnapshot.id) return@launch

            if (mc.playbackState == Player.STATE_IDLE) {
                mc.prepare()
            }
            if (mc.playbackState == Player.STATE_ENDED) {
                mc.seekTo(mc.currentMediaItemIndex, 0L)
            }
            mc.play()
            syncFromPlayer()
        }
    }

    fun seekToNext() {
        val reciterSnapshot = activeReciter
        if (reciterSnapshot.isComingSoon) return
        val mc = controller ?: return
        if (!mc.hasNextMediaItem()) return
        val nextIndex = mc.nextMediaItemIndex

        playCommandJob?.cancel()
        playCommandJob = scope.launch {
            if (nextIndex in 0..113) {
                if (!canPlaySurah(nextIndex + 1, reciterSnapshot)) {
                    PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                    return@launch
                }
            }
            if (activeReciter.id != reciterSnapshot.id) return@launch
            val currentController = controller ?: return@launch
            if (!currentController.hasNextMediaItem()) return@launch
            currentController.seekToNextMediaItem()
            if (currentController.playbackState == Player.STATE_IDLE) {
                currentController.prepare()
            }
            currentController.play()
            syncFromPlayer()
        }
    }

    fun seekToPrevious() {
        val reciterSnapshot = activeReciter
        if (reciterSnapshot.isComingSoon) return
        val mc = controller ?: return
        if (mc.currentPosition > 5000L || !mc.hasPreviousMediaItem()) {
            mc.seekTo(0L)
            syncFromPlayer()
            return
        }
        val prevIndex = mc.previousMediaItemIndex

        playCommandJob?.cancel()
        playCommandJob = scope.launch {
            if (prevIndex in 0..113) {
                if (!canPlaySurah(prevIndex + 1, reciterSnapshot)) {
                    PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                    return@launch
                }
            }
            if (activeReciter.id != reciterSnapshot.id) return@launch
            val currentController = controller ?: return@launch
            if (!currentController.hasPreviousMediaItem()) {
                currentController.seekTo(0L)
                syncFromPlayer()
                return@launch
            }
            currentController.seekToPreviousMediaItem()
            if (currentController.playbackState == Player.STATE_IDLE) {
                currentController.prepare()
            }
            currentController.play()
            syncFromPlayer()
        }
    }

    fun seekToPosition(positionMs: Long) {
        val mc = controller ?: return
        mc.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun seekBack10s() {
        val mc = controller ?: return
        val target = (mc.currentPosition - 10_000L).coerceAtLeast(0L)
        mc.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
    }

    fun seekForward10s() {
        val mc = controller ?: return
        val duration = mc.duration
        val target = if (duration > 0L) {
            (mc.currentPosition + 10_000L).coerceAtMost(duration)
        } else {
            mc.currentPosition + 10_000L
        }
        mc.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val mc = controller ?: return
        mc.setPlaybackSpeed(speed)
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        val nextMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mc.repeatMode = nextMode
        _uiState.update { it.copy(repeatMode = nextMode) }
    }
}
