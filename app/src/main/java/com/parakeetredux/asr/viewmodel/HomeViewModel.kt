package com.parakeetredux.asr.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.parakeetredux.asr.data.TranscriptDao
import com.parakeetredux.asr.data.TranscriptEntity
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.inference.ModelManager
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val modelManager: ModelManager,
    transcriptDao: TranscriptDao
) : ViewModel() {

    val modelState: StateFlow<ModelInstallState> = modelManager.state
    val recentTranscripts: StateFlow<List<TranscriptEntity>> = transcriptDao.observeRecent(5)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun startModelDownload() {
        modelManager.startDownload()
    }

    fun pauseModelDownload() {
        modelManager.pauseDownload()
    }

    fun refreshModelStatus() {
        modelManager.refreshStatus()
    }

    class Factory(
        private val modelManager: ModelManager,
        private val transcriptDao: TranscriptDao
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(modelManager, transcriptDao) as T
        }
    }
}
