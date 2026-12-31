package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
        val SELECTED_RECITER_ID = stringPreferencesKey("selected_reciter_id")

        fun lastSurahFor(reciterId: String) = intPreferencesKey("last_surah_$reciterId")
        fun lastPositionFor(reciterId: String) = longPreferencesKey("last_position_ms_$reciterId")
    }

    val selectedReciterIdFlow: Flow<String> = context.playbackDataStore.data.map { prefs ->
        ReciterCatalog.getReciter(prefs[Keys.SELECTED_RECITER_ID]).id
    }

    val savedStateFlow: Flow<SavedPlaybackState> = context.playbackDataStore.data.map { prefs ->
        val reciterId = ReciterCatalog.getReciter(prefs[Keys.SELECTED_RECITER_ID]).id
        readStateForReciter(prefs, reciterId)
    }

    private fun readStateForReciter(prefs: Preferences, reciterId: String): SavedPlaybackState {
        val surahKey = Keys.lastSurahFor(reciterId)
        val posKey = Keys.lastPositionFor(reciterId)
        val rawSurah = prefs[surahKey]
            ?: if (reciterId == ReciterCatalog.AMER.id) prefs[Keys.LAST_SURAH] else null
        val rawPos = prefs[posKey]
            ?: if (reciterId == ReciterCatalog.AMER.id) prefs[Keys.LAST_POSITION_MS] else null
        return SavedPlaybackState(
            lastSurahNumber = (rawSurah ?: 1).coerceIn(1, 114),
            lastPositionMs = (rawPos ?: 0L).coerceAtLeast(0L),
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.5f),
            repeatMode = prefs[Keys.REPEAT_MODE] ?: Player.REPEAT_MODE_OFF
        )
    }

    suspend fun getSelectedReciterId(): String = selectedReciterIdFlow.first()

    suspend fun saveSelectedReciterId(reciterId: String) {
        val validId = ReciterCatalog.getReciter(reciterId).id
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.SELECTED_RECITER_ID] = validId
        }
    }

    suspend fun getSavedState(reciterId: String? = null): SavedPlaybackState {
        val prefs = context.playbackDataStore.data.first()
        val resolvedId = ReciterCatalog.getReciter(reciterId ?: prefs[Keys.SELECTED_RECITER_ID]).id
        return readStateForReciter(prefs, resolvedId)
    }

    suspend fun saveLastSurahAndPosition(
        surahNumber: Int,
        positionMs: Long,
        reciterId: String = ReciterCatalog.DEFAULT.id
    ) {
        val validId = ReciterCatalog.getReciter(reciterId).id
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.lastSurahFor(validId)] = surahNumber.coerceIn(1, 114)
            prefs[Keys.lastPositionFor(validId)] = positionMs.coerceAtLeast(0L)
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
