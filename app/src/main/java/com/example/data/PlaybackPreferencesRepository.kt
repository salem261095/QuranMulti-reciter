package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.common.Player
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.playbackDataStore: DataStore<Preferences> by preferencesDataStore(name = "quran_playback_prefs")

data class SavedPlaybackState(
    val lastSurahNumber: Int = 1,
    val lastPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
)

class PlaybackPreferencesRepository(private val context: Context) {

    private object Keys {
        val LAST_SURAH = intPreferencesKey("last_surah_number")
        val LAST_POSITION_MS = longPreferencesKey("last_position_ms")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
    }

    val savedStateFlow: Flow<SavedPlaybackState> = context.playbackDataStore.data.map { prefs ->
        SavedPlaybackState(
            lastSurahNumber = (prefs[Keys.LAST_SURAH] ?: 1).coerceIn(1, 114),
            lastPositionMs = (prefs[Keys.LAST_POSITION_MS] ?: 0L).coerceAtLeast(0L),
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.5f),
            repeatMode = prefs[Keys.REPEAT_MODE] ?: Player.REPEAT_MODE_OFF
        )
    }

    suspend fun getSavedState(): SavedPlaybackState = savedStateFlow.first()

    suspend fun saveLastSurahAndPosition(surahNumber: Int, positionMs: Long) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.LAST_SURAH] = surahNumber.coerceIn(1, 114)
            prefs[Keys.LAST_POSITION_MS] = positionMs.coerceAtLeast(0L)
        }
    }

    suspend fun savePlaybackSpeed(speed: Float) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.5f)
        }
    }

    suspend fun saveRepeatMode(repeatMode: Int) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.REPEAT_MODE] = repeatMode
        }
    }
}
