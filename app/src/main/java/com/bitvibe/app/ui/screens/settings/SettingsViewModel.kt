package com.bitvibe.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitvibe.app.data.repository.SettingsRepository
import com.bitvibe.app.data.update.UpdateManager
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val musicController: MusicController,
    private val settingsRepository: SettingsRepository,
    private val mediaRepository: MediaRepository,
    val updateManager: UpdateManager
) : ViewModel() {

    val songCount = mediaRepository.getAllAudio().map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val folders = mediaRepository.getFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scanning = mediaRepository.isScanning()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val minTrackSeconds = settingsRepository.minTrackSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 10)

    val ignoreVideo = settingsRepository.ignoreVideo
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    init {
        // Folder and song counts need a scan; usually the Library has done it already.
        viewModelScope.launch { mediaRepository.scanMediaIfNeeded() }
    }

    fun rescan(full: Boolean) {
        if (scanning.value) return
        viewModelScope.launch {
            if (full) mediaRepository.fullRescan() else mediaRepository.scanMedia()
        }
    }

    /** Keeps only the folders in [included]; folders found later are included by default. */
    fun setIncludedFolders(included: Set<String>) {
        val excluded = folders.value.map { it.path }.filterNot { it in included }.toSet()
        viewModelScope.launch { settingsRepository.setExcludedFolders(excluded) }
    }

    fun setMinTrackSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setMinTrackSeconds(seconds) }
    }

    fun setIgnoreVideo(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setIgnoreVideo(enabled) }
    }
    
    val themeMode = settingsRepository.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsRepository.THEME_SYSTEM)

    fun setThemeMode(mode: Int) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
        }
    }

    val uiScale = settingsRepository.uiScale
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1f)

    fun setUiScale(scale: Float) {
        viewModelScope.launch { settingsRepository.setUiScale(scale) }
    }

    val batterySaver = settingsRepository.batterySaver
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setBatterySaver(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBatterySaver(enabled) }
    }

    val keepScreenOn = settingsRepository.keepScreenOn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepScreenOn(enabled) }
    }

    val autoUpdate = settingsRepository.autoUpdate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val updateState = updateManager.state

    fun setAutoUpdate(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoUpdate(enabled)
        }
    }
}
