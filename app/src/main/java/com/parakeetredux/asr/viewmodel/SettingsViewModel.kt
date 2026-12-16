package com.parakeetredux.asr.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.parakeetredux.asr.data.SettingsRepository
import com.parakeetredux.asr.data.TranscriptDao
import com.parakeetredux.asr.data.UserSettings
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.inference.ModelManager
import com.parakeetredux.asr.inference.ParakeetEngine
import com.parakeetredux.asr.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val modelManager: ModelManager,
    private val transcriptDao: TranscriptDao,
    private val parakeetEngine: ParakeetEngine
) : ViewModel() {

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val modelState: StateFlow<ModelInstallState> = modelManager.state

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setFontSize(sizeSp: Int) {
        viewModelScope.launch { settingsRepository.setTranscriptFontSize(sizeSp) }
    }

    fun setCpuThreads(threads: Int) {
        viewModelScope.launch {
            settingsRepository.setCpuThreads(threads)
            parakeetEngine.releaseModel()
        }
    }

    fun downloadModel() {
        modelManager.startDownload()
    }

    fun pauseDownload() {
        modelManager.pauseDownload()
    }

    fun deleteModel() {
        viewModelScope.launch {
            parakeetEngine.releaseModel()
            modelManager.deleteModel()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            transcriptDao.deleteAll()
        }
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val modelManager: ModelManager,
        private val transcriptDao: TranscriptDao,
        private val parakeetEngine: ParakeetEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(settingsRepository, modelManager, transcriptDao, parakeetEngine) as T
        }
    }
}
