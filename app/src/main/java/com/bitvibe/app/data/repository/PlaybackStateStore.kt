package com.bitvibe.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** What the player was doing, saved so it comes back the same after the app restarts. */
data class SavedPlayback(
    val queueIds: List<Long> = emptyList(),
    val currentId: Long? = null,
    val positionMs: Long = 0L,
    val speed: Float = 1f,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
    /** Equalizer band id → level in millibels. */
    val eqLevels: Map<Int, Int> = emptyMap()
)

@Singleton
class PlaybackStateStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val QUEUE_IDS = stringPreferencesKey("playback_queue_ids")
    private val CURRENT_ID = longPreferencesKey("playback_current_id")
    private val POSITION = longPreferencesKey("playback_position")
    private val SPEED = floatPreferencesKey("playback_speed")
    private val SHUFFLE = booleanPreferencesKey("playback_shuffle")
    private val REPEAT = intPreferencesKey("playback_repeat")
    private val EQ_LEVELS = stringPreferencesKey("playback_eq_levels")

    suspend fun load(): SavedPlayback {
        val p = context.dataStore.data.first()
        return SavedPlayback(
            queueIds = p[QUEUE_IDS].orEmpty().split(',').mapNotNull { it.toLongOrNull() },
            currentId = p[CURRENT_ID],
            positionMs = p[POSITION] ?: 0L,
            speed = p[SPEED] ?: 1f,
            shuffle = p[SHUFFLE] ?: false,
            repeatMode = p[REPEAT] ?: 0,
            eqLevels = p[EQ_LEVELS].orEmpty().split(',').mapNotNull { pair ->
                val (band, level) = pair.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                val b = band.toIntOrNull() ?: return@mapNotNull null
                val l = level.toIntOrNull() ?: return@mapNotNull null
                b to l
            }.toMap()
        )
    }

    suspend fun saveQueue(ids: List<Long>, currentId: Long?, positionMs: Long) {
        context.dataStore.edit { p ->
            p[QUEUE_IDS] = ids.joinToString(",")
            if (currentId != null) p[CURRENT_ID] = currentId else p.remove(CURRENT_ID)
            p[POSITION] = positionMs
        }
    }

    suspend fun savePosition(positionMs: Long) {
        context.dataStore.edit { it[POSITION] = positionMs }
    }

    suspend fun saveSpeed(speed: Float) {
        context.dataStore.edit { it[SPEED] = speed }
    }

    suspend fun saveShuffle(enabled: Boolean) {
        context.dataStore.edit { it[SHUFFLE] = enabled }
    }

    suspend fun saveRepeatMode(mode: Int) {
        context.dataStore.edit { it[REPEAT] = mode }
    }

    suspend fun saveEqLevels(levels: Map<Int, Int>) {
        context.dataStore.edit { p ->
            p[EQ_LEVELS] = levels.entries.joinToString(",") { "${it.key}:${it.value}" }
        }
    }
}
