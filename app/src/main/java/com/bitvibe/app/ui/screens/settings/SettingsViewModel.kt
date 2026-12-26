package com.bitvibe.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bitvibe.app.data.repository.SettingsRepository
import com.bitvibe.app.data.update.UpdateManager
import com.bitvibe.app.domain.player.MusicController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val musicController: MusicController,
    private val settingsRepository: SettingsRepository,
    val updateManager: UpdateManager
) : ViewModel() {
    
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
