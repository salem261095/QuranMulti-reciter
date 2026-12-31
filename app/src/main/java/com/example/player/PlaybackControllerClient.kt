package com.example.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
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
import com.google.common.util.concurrent.MoreExecutors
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
    private var activeReciter: Reciter = ReciterCatalog.DEFAULT
    private var pendingSurahToPlay: Int? = null
    private var pendingTogglePlay: Boolean = false
    private var pendingReciterSwitch: Reciter? = null

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            val reciterId = runCatching { preferencesRepository.getSelectedReciterId() }
                .getOrDefault(ReciterCatalog.DEFAULT.id)
            val reciter = ReciterCatalog.getReciter(reciterId)
            activeReciter = reciter
            val saved = runCatching { preferencesRepository.getSavedState(reciter.id) }
                .getOrDefault(SavedPlaybackState())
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
                    val surahToPlay = pendingSurahToPlay
                    val togglePlay = pendingTogglePlay
                    pendingSurahToPlay = null
                    pendingTogglePlay = false
                    if (surahToPlay != null) {
                        playSurah(surahToPlay)
                    } else if (togglePlay) {
                        togglePlayPause()
                    }
                }.onFailure {
                    controllerFuture = null
                    pendingSurahToPlay = null
                    pendingTogglePlay = false
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    fun disconnect() {
        stopProgressPolling()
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
        activeReciter = reciter
        pendingSurahToPlay = null
        pendingTogglePlay = false
        stopProgressPolling()

        scope.launch {
            preferencesRepository.saveSelectedReciterId(reciter.id)
            val saved = runCatching { preferencesRepository.getSavedState(reciter.id) }
                .getOrDefault(SavedPlaybackState())
            val mc = controller
            if (mc != null) {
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
            _uiState.update {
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

    private fun syncFromPlayer() {
        val mc = controller ?: return
        val surahNum = (mc.currentMediaItemIndex + 1).coerceIn(1, 114)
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

    fun playSurah(surahNumber: Int) {
        if (activeReciter.isComingSoon) {
            PlaybackMessageBus.emit(context.getString(R.string.reciter_coming_soon_message))
            return
        }
        val surah = SurahCatalog.getSurah(surahNumber)
        if (!storageManager.isAvailableLocally(surah, activeReciter) && !networkMonitor.isOnlineNow()) {
            PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
            return
        }
        val mc = controller ?: run {
            pendingSurahToPlay = surahNumber
            pendingTogglePlay = false
            connect()
            return
        }
        if (mc.mediaItemCount == 0) {
            pendingSurahToPlay = surahNumber
            return
        }
        val targetIndex = (surahNumber - 1).coerceIn(0, (mc.mediaItemCount - 1).coerceAtLeast(0))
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
    }

    fun togglePlayPause() {
        if (activeReciter.isComingSoon) {
            PlaybackMessageBus.emit(context.getString(R.string.reciter_coming_soon_message))
            return
        }
        val mc = controller ?: run {
            pendingTogglePlay = true
            connect()
            return
        }
        if (mc.isPlaying) {
            mc.pause()
            return
        }
        val surahNum = (mc.currentMediaItemIndex + 1).coerceIn(1, 114)
        val surah = SurahCatalog.getSurah(surahNum)
        if (!storageManager.isAvailableLocally(surah, activeReciter) && !networkMonitor.isOnlineNow()) {
            PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
            return
        }
        if (mc.playbackState == Player.STATE_IDLE) {
            mc.prepare()
        }
        if (mc.playbackState == Player.STATE_ENDED) {
            mc.seekTo(mc.currentMediaItemIndex, 0L)
        }
        mc.play()
    }

    fun seekToNext() {
        if (activeReciter.isComingSoon) return
        val mc = controller ?: return
        if (!mc.hasNextMediaItem()) return
        val nextIndex = mc.nextMediaItemIndex
        if (nextIndex in 0..113) {
            val nextSurah = SurahCatalog.getSurah(nextIndex + 1)
            if (!storageManager.isAvailableLocally(nextSurah, activeReciter) && !networkMonitor.isOnlineNow()) {
                PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                return
            }
        }
        mc.seekToNextMediaItem()
        if (mc.playbackState == Player.STATE_IDLE) {
            mc.prepare()
        }
        mc.play()
    }

    fun seekToPrevious() {
        if (activeReciter.isComingSoon) return
        val mc = controller ?: return
        if (mc.currentPosition > 5000L) {
            mc.seekTo(0L)
            return
        }
        if (!mc.hasPreviousMediaItem()) {
            mc.seekTo(0L)
            return
        }
        val prevIndex = mc.previousMediaItemIndex
        if (prevIndex in 0..113) {
            val prevSurah = SurahCatalog.getSurah(prevIndex + 1)
            if (!storageManager.isAvailableLocally(prevSurah, activeReciter) && !networkMonitor.isOnlineNow()) {
                PlaybackMessageBus.emit(context.getString(R.string.error_no_internet_playback))
                return
            }
        }
        mc.seekToPreviousMediaItem()
        if (mc.playbackState == Player.STATE_IDLE) {
            mc.prepare()
        }
        mc.play()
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
