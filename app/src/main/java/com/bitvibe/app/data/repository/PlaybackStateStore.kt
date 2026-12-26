package com.bitvibe.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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

/** An equalizer setting the user saved under a name. */
data class EqPreset(val name: String, val levels: Map<Int, Int>)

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
    private val EQ_PRESETS = stringPreferencesKey("eq_custom_presets")

    suspend fun load(): SavedPlayback {
        val p = context.dataStore.data.first()
        return SavedPlayback(
            queueIds = p[QUEUE_IDS].orEmpty().split(',').mapNotNull { it.toLongOrNull() },
            currentId = p[CURRENT_ID],
            positionMs = p[POSITION] ?: 0L,
            speed = p[SPEED] ?: 1f,
            shuffle = p[SHUFFLE] ?: false,
            repeatMode = p[REPEAT] ?: 0,
            eqLevels = parseLevels(p[EQ_LEVELS].orEmpty())
        )
    }

    private fun parseLevels(text: String): Map<Int, Int> =
        text.split(',').mapNotNull { pair ->
            val (band, level) = pair.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            val b = band.toIntOrNull() ?: return@mapNotNull null
            val l = level.toIntOrNull() ?: return@mapNotNull null
            b to l
        }.toMap()

    private fun formatLevels(levels: Map<Int, Int>): String =
        levels.entries.joinToString(",") { "${it.key}:${it.value}" }

    // Presets are stored as records separated by RS (\u001E), each "name US levels" (US = \u001F).
    val eqPresets: Flow<List<EqPreset>> = context.dataStore.data.map { p ->
        p[EQ_PRESETS].orEmpty().split(RS).mapNotNull { record ->
            val parts = record.split(US)
            if (parts.size != 2 || parts[0].isBlank()) null else EqPreset(parts[0], parseLevels(parts[1]))
        }
    }

    /** Saves [levels] as [name], replacing a preset with the same name. */
    suspend fun saveEqPreset(name: String, levels: Map<Int, Int>) {
        val clean = name.replace(RS, "").replace(US, "").trim()
        if (clean.isEmpty()) return
        val presets = eqPresets.first().filterNot { it.name.equals(clean, ignoreCase = true) } +
            EqPreset(clean, levels)
        writePresets(presets)
    }

    suspend fun deleteEqPreset(name: String) {
        writePresets(eqPresets.first().filterNot { it.name == name })
    }

    private suspend fun writePresets(presets: List<EqPreset>) {
        context.dataStore.edit { p ->
            p[EQ_PRESETS] = presets.joinToString(RS) { it.name + US + formatLevels(it.levels) }
        }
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
            p[EQ_LEVELS] = formatLevels(levels)
        }
    }

    private companion object {
        const val RS = "\u001E"
        const val US = "\u001F"
    }
}
