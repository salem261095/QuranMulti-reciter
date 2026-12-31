package com.example.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.QuranAudioApp
import com.example.R
import com.example.data.Reciter
import com.example.data.ReciterCatalog
import com.example.data.SavedPlaybackState
import com.example.data.Surah
import com.example.data.SurahCatalog
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class OfflineUnavailableException : IOException("Surah is not downloaded and device is offline")

object PlaybackMessageBus {
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun emit(message: String) {
        _messages.tryEmit(message)
    }
}

@OptIn(UnstableApi::class)
class QuranPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var positionSaveJob: Job? = null
    private var policyJob: Job? = null
    private var transitionCheckJob: Job? = null
    private var initialRestoreJob: Job? = null
    private var activeReciter: Reciter = ReciterCatalog.DEFAULT
    private var userInteracted: Boolean = false

    private val appContainer by lazy { (application as QuranAudioApp).container }

    override fun onCreate() {
        super.onCreate()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .build()
                .apply {
                    setSmallIcon(R.drawable.ic_notification_quran)
                }
        )

        val storageManager = appContainer.storageManager
        val networkMonitor = appContainer.networkMonitor
        val prefsRepo = appContainer.preferencesRepository

        val httpFactory = OkHttpDataSourceFactory(appContainer.okHttpClient)
        val upstreamFactory = DefaultDataSource.Factory(this, httpFactory)
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val segments = dataSpec.uri.pathSegments
            val reciter = if (segments.size >= 2) {
                ReciterCatalog.getReciter(segments[0])
            } else {
                activeReciter
            }
            val surahNumber = dataSpec.uri.lastPathSegment
                ?.substringBefore(".")
                ?.toIntOrNull()
            if (surahNumber != null && surahNumber in 1..114) {
                val surah = SurahCatalog.getSurah(surahNumber)
                if (reciter.isComingSoon) {
                    throw OfflineUnavailableException()
                }
                if (!storageManager.isAvailableLocally(surah, reciter) && !networkMonitor.isOnlineNow()) {
                    throw OfflineUnavailableException()
                }
                val resolvedUri = storageManager.getPlayableUri(surah, reciter)
                dataSpec.withUri(resolvedUri)
            } else {
                dataSpec
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .setUsage(C.USAGE_MEDIA)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.setMediaItems(buildPlaylistItems(activeReciter), 0, 0L)

        initialRestoreJob = serviceScope.launch {
            val (loadedReciter, savedState) = withContext(Dispatchers.IO) {
                storageManager.ensureMigrated()
                val reciterId = runCatching { prefsRepo.getSelectedReciterId() }
                    .getOrDefault(ReciterCatalog.DEFAULT.id)
                val saved = runCatching { prefsRepo.getSavedState(reciterId) }
                    .getOrDefault(SavedPlaybackState())
                ReciterCatalog.getReciter(reciterId) to saved
            }
            if (!userInteracted && !player.playWhenReady) {
                activeReciter = loadedReciter
                val mediaItems = buildPlaylistItems(activeReciter)
                val startIndex = (savedState.lastSurahNumber - 1).coerceIn(0, mediaItems.lastIndex)
                player.setMediaItems(mediaItems, startIndex, savedState.lastPositionMs)
                player.repeatMode = savedState.repeatMode
                player.playbackParameters = PlaybackParameters(savedState.playbackSpeed)
                updatePauseAtEndPolicy()
            }
        }

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    userInteracted = true
                    initialRestoreJob?.cancel()
                    startPositionSaver()
                } else {
                    stopPositionSaver()
                    persistCurrentPosition()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    userInteracted = true
                    initialRestoreJob?.cancel()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updatePauseAtEndPolicy()
                val surahNumber = mediaItem?.mediaId?.toIntOrNull()
                if (surahNumber != null && !activeReciter.isComingSoon) {
                    val reciterSnapshot = activeReciter
                    transitionCheckJob?.cancel()
                    transitionCheckJob = serviceScope.launch {
                        val available = withContext(Dispatchers.IO) {
                            val surah = SurahCatalog.getSurah(surahNumber)
                            storageManager.isAvailableLocally(surah, reciterSnapshot) ||
                                networkMonitor.isOnlineNow()
                        }
                        if (!available &&
                            activeReciter.id == reciterSnapshot.id &&
                            player.currentMediaItem?.mediaId?.toIntOrNull() == surahNumber
                        ) {
                            if (player.playWhenReady) {
                                player.pause()
                            }
                            PlaybackMessageBus.emit(getString(R.string.error_no_internet_playback))
                        }
                    }
                }
                persistCurrentPosition()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    userInteracted = true
                    initialRestoreJob?.cancel()
                }
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    val nextIndex = findNextPlaylistIndex()
                    if (nextIndex != C.INDEX_UNSET) {
                        val reciterSnapshot = activeReciter
                        serviceScope.launch {
                            val available = withContext(Dispatchers.IO) {
                                val nextSurah = SurahCatalog.getSurah(nextIndex + 1)
                                storageManager.isAvailableLocally(nextSurah, reciterSnapshot) ||
                                    networkMonitor.isOnlineNow()
                            }
                            if (!available) {
                                PlaybackMessageBus.emit(getString(R.string.error_no_internet_playback))
                            }
                        }
                    }
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                updatePauseAtEndPolicy()
                serviceScope.launch(Dispatchers.IO) {
                    prefsRepo.saveRepeatMode(repeatMode)
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                serviceScope.launch(Dispatchers.IO) {
                    prefsRepo.savePlaybackSpeed(playbackParameters.speed)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val surahNumber = (player.currentMediaItem?.mediaId?.toIntOrNull())
                    ?: (player.currentMediaItemIndex + 1)
                val reciterSnapshot = activeReciter
                val idx = player.currentMediaItemIndex.coerceIn(0, 113)
                val pos = player.currentPosition.coerceAtLeast(0L)
                player.playWhenReady = false
                player.stop()
                player.seekTo(idx, pos)

                serviceScope.launch {
                    val isOfflineError = withContext(Dispatchers.IO) {
                        val surah = SurahCatalog.getSurah(surahNumber)
                        error.cause is OfflineUnavailableException ||
                            (!storageManager.isAvailableLocally(surah, reciterSnapshot) &&
                                !networkMonitor.isOnlineNow())
                    }
                    val message = when {
                        reciterSnapshot.isComingSoon -> getString(R.string.reciter_coming_soon_message)
                        isOfflineError -> getString(R.string.error_no_internet_playback)
                        else -> getString(R.string.error_playback_generic)
                    }
                    PlaybackMessageBus.emit(message)
                }
            }
        })

        serviceScope.launch {
            combine(
                networkMonitor.isOnline,
                appContainer.downloadCoordinator.storageVersion
            ) { online, version -> online to version }
                .collect {
                    updatePauseAtEndPolicy()
                }
        }

        val sessionIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionIntent)
            .setCallback(SessionCallback())
            .build()
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val baseResult = super.onConnect(session, controller)
            val sessionCommands = baseResult.availableSessionCommands.buildUpon()
                .add(SessionCommand(COMMAND_SWITCH_RECITER, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(baseResult.availablePlayerCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == COMMAND_SWITCH_RECITER) {
                val reciterId = args.getString(KEY_RECITER_ID)
                switchReciterInternal(ReciterCatalog.getReciter(reciterId))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                runCatching {
                    val (reciter, saved) = withContext(Dispatchers.IO) {
                        appContainer.storageManager.ensureMigrated()
                        val reciterId = runCatching { appContainer.preferencesRepository.getSelectedReciterId() }
                            .getOrDefault(ReciterCatalog.DEFAULT.id)
                        val state = runCatching { appContainer.preferencesRepository.getSavedState(reciterId) }
                            .getOrDefault(SavedPlaybackState())
                        ReciterCatalog.getReciter(reciterId) to state
                    }
                    activeReciter = reciter
                    val items = buildPlaylistItems(reciter)
                    val startIndex = (saved.lastSurahNumber - 1).coerceIn(0, items.lastIndex)
                    MediaSession.MediaItemsWithStartPosition(items, startIndex, saved.lastPositionMs)
                }.onSuccess { result ->
                    future.set(result)
                }.onFailure { error ->
                    future.setException(error)
                }
            }
            return future
        }
    }

    private fun switchReciterInternal(newReciter: Reciter) {
        userInteracted = true
        initialRestoreJob?.cancel()
        if (newReciter.id == activeReciter.id) {
            player.playWhenReady = false
            player.pause()
            return
        }
        val prevReciterId = activeReciter.id
        val prevSurah = (player.currentMediaItemIndex + 1).coerceIn(1, 114)
        val prevPos = player.currentPosition.coerceAtLeast(0L)

        stopPositionSaver()
        transitionCheckJob?.cancel()
        player.playWhenReady = false
        player.stop()

        activeReciter = newReciter
        val mediaItems = buildPlaylistItems(newReciter)
        player.setMediaItems(mediaItems, 0, 0L)
        updatePauseAtEndPolicy()

        serviceScope.launch {
            val saved = withContext(Dispatchers.IO) {
                appContainer.preferencesRepository.saveLastSurahAndPosition(prevSurah, prevPos, prevReciterId)
                runCatching { appContainer.preferencesRepository.getSavedState(newReciter.id) }
                    .getOrDefault(SavedPlaybackState())
            }
            if (activeReciter.id == newReciter.id && !player.playWhenReady) {
                val startIndex = (saved.lastSurahNumber - 1).coerceIn(0, mediaItems.lastIndex)
                player.seekTo(startIndex, saved.lastPositionMs)
                updatePauseAtEndPolicy()
            }
        }
    }

    private fun buildPlaylistItems(reciter: Reciter): List<MediaItem> {
        val artworkUri = Uri.parse(
            "android.resource://$packageName/${R.drawable.img_player_artwork_1798664000866}"
        )
        val appName = getString(R.string.app_name)
        return SurahCatalog.surahs.map { surah ->
            buildMediaItem(reciter, surah, artworkUri, appName)
        }
    }

    private fun buildMediaItem(
        reciter: Reciter,
        surah: Surah,
        artworkUri: Uri,
        appName: String
    ): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle("سورة ${surah.name}")
            .setArtist(reciter.name)
            .setAlbumTitle(appName)
            .setTrackNumber(surah.number)
            .setTotalTrackCount(114)
            .setArtworkUri(artworkUri)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()

        return MediaItem.Builder()
            .setMediaId(surah.number.toString())
            .setUri(Uri.parse("quran://surah/${reciter.id}/${surah.fileName}"))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun findNextPlaylistIndex(): Int {
        val current = player.currentMediaItemIndex
        if (current == C.INDEX_UNSET) return C.INDEX_UNSET
        return when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> current
            Player.REPEAT_MODE_ALL -> (current + 1) % 114
            else -> if (current + 1 < 114) current + 1 else C.INDEX_UNSET
        }
    }

    private fun updatePauseAtEndPolicy() {
        val nextIndex = findNextPlaylistIndex()
        if (nextIndex == C.INDEX_UNSET) {
            policyJob?.cancel()
            player.pauseAtEndOfMediaItems = false
            return
        }
        val reciterSnapshot = activeReciter
        if (reciterSnapshot.isComingSoon) {
            policyJob?.cancel()
            player.pauseAtEndOfMediaItems = true
            return
        }
        policyJob?.cancel()
        policyJob = serviceScope.launch {
            val canPlayNext = withContext(Dispatchers.IO) {
                val nextSurah = SurahCatalog.getSurah(nextIndex + 1)
                appContainer.storageManager.isAvailableLocally(nextSurah, reciterSnapshot) ||
                    appContainer.networkMonitor.isOnlineNow()
            }
            if (activeReciter.id == reciterSnapshot.id && findNextPlaylistIndex() == nextIndex) {
                player.pauseAtEndOfMediaItems = !canPlayNext
            }
        }
    }

    private fun startPositionSaver() {
        if (positionSaveJob?.isActive == true) return
        positionSaveJob = serviceScope.launch {
            while (isActive) {
                delay(3000L)
                persistCurrentPosition()
            }
        }
    }

    private fun stopPositionSaver() {
        positionSaveJob?.cancel()
        positionSaveJob = null
    }

    private fun persistCurrentPosition() {
        val surahNumber = (player.currentMediaItemIndex + 1).coerceIn(1, 114)
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val reciterId = activeReciter.id
        serviceScope.launch(Dispatchers.IO) {
            appContainer.preferencesRepository.saveLastSurahAndPosition(surahNumber, posMs, reciterId)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentPosition()
        val p = mediaSession?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        persistCurrentPosition()
        stopPositionSaver()
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val COMMAND_SWITCH_RECITER = "com.example.action.SWITCH_RECITER"
        const val KEY_RECITER_ID = "reciter_id"
    }
}
