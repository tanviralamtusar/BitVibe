package com.bitvibe.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val THEME_MODE_KEY = intPreferencesKey("theme_mode")

    val themeMode: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[THEME_MODE_KEY] ?: 0 // Default to 0 (System)
        }

    suspend fun setThemeMode(mode: Int) {
        context.dataStore.edit { settings ->
            settings[THEME_MODE_KEY] = mode
        }
    }

    private val AUTO_UPDATE_KEY = booleanPreferencesKey("auto_update")
    private val SKIPPED_UPDATE_BUILD_KEY = intPreferencesKey("skipped_update_build")

    /** Download and install new releases automatically (on by default). */
    val autoUpdate: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[AUTO_UPDATE_KEY] ?: true }

    suspend fun setAutoUpdate(enabled: Boolean) {
        context.dataStore.edit { settings -> settings[AUTO_UPDATE_KEY] = enabled }
    }

    /** A build the user chose "Later" for; it isn't offered again automatically. */
    val skippedUpdateBuild: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[SKIPPED_UPDATE_BUILD_KEY] ?: 0 }

    suspend fun setSkippedUpdateBuild(build: Int) {
        context.dataStore.edit { settings -> settings[SKIPPED_UPDATE_BUILD_KEY] = build }
    }
    
    private val UI_SCALE_KEY = floatPreferencesKey("ui_scale")
    private val KEEP_SCREEN_ON_KEY = booleanPreferencesKey("keep_screen_on")

    /** Multiplies the size of everything on screen (text, icons, spacing). 1 = the phone's own size. */
    val uiScale: Flow<Float> = context.dataStore.data
        .map { preferences -> preferences[UI_SCALE_KEY] ?: 1f }

    suspend fun setUiScale(scale: Float) {
        context.dataStore.edit { settings -> settings[UI_SCALE_KEY] = scale }
    }

    /** Keep the screen from turning off while the full player is open. */
    val keepScreenOn: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[KEEP_SCREEN_ON_KEY] ?: false }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { settings -> settings[KEEP_SCREEN_ON_KEY] = enabled }
    }

    private val EXCLUDED_FOLDERS_KEY = stringSetPreferencesKey("excluded_folders")
    private val MIN_TRACK_SECONDS_KEY = intPreferencesKey("min_track_seconds")
    private val IGNORE_VIDEO_KEY = booleanPreferencesKey("ignore_video")

    /** Folders the user unticked in Music folders; their songs are left out of the library. */
    val excludedFolders: Flow<Set<String>> = context.dataStore.data
        .map { preferences -> preferences[EXCLUDED_FOLDERS_KEY] ?: emptySet() }

    suspend fun setExcludedFolders(folders: Set<String>) {
        context.dataStore.edit { settings -> settings[EXCLUDED_FOLDERS_KEY] = folders }
    }

    /** Tracks shorter than this (ringtones, notification sounds) are left out. 0 = keep everything. */
    val minTrackSeconds: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[MIN_TRACK_SECONDS_KEY] ?: 10 }

    suspend fun setMinTrackSeconds(seconds: Int) {
        context.dataStore.edit { settings -> settings[MIN_TRACK_SECONDS_KEY] = seconds }
    }

    /** Leave out files that are really videos (MediaStore lists some of them as audio). */
    val ignoreVideo: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[IGNORE_VIDEO_KEY] ?: true }

    suspend fun setIgnoreVideo(enabled: Boolean) {
        context.dataStore.edit { settings -> settings[IGNORE_VIDEO_KEY] = enabled }
    }

    private val BATTERY_SAVER_KEY = booleanPreferencesKey("battery_saver")

    /** Turns off live blur and moving backgrounds (also happens by itself in the phone's battery saver). */
    val batterySaver: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[BATTERY_SAVER_KEY] ?: false }

    suspend fun setBatterySaver(enabled: Boolean) {
        context.dataStore.edit { settings -> settings[BATTERY_SAVER_KEY] = enabled }
    }

    companion object {
        /** Short-track cut-offs offered in Settings, in seconds. */
        val MIN_TRACK_CHOICES = listOf(0 to "Off", 5 to "5 seconds", 10 to "10 seconds", 15 to "15 seconds", 30 to "30 seconds", 60 to "1 minute")
        /** Display size choices offered in Settings. */
        val UI_SCALES = listOf(0.85f to "Small", 1f to "Default", 1.15f to "Large", 1.3f to "Extra large")
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
        const val THEME_BLACK = 3
    }
}
