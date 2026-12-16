package com.parakeetredux.asr.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.parakeetredux.asr.audio.AudioConverter
import com.parakeetredux.asr.audio.AudioFileMetadata
import com.parakeetredux.asr.audio.AudioProcessor
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.inference.ModelManager
import com.parakeetredux.asr.inference.TranscriptionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImportPhase {
    IDLE,
    DECODING,
    TRANSCRIBING,
    COMPLETED,
    ERROR
}

data class ImportUiState(
    val phase: ImportPhase = ImportPhase.IDLE,
    val metadata: AudioFileMetadata? = null,
    val durationMs: Long = 0L,
    val formatLabel: String = "",
    val currentWindow: Int = 0,
    val totalWindows: Int = 0,
    val completedTranscriptId: Long? = null,
    val errorMessage: String? = null
)

class ImportViewModel(
    private val audioConverter: AudioConverter,
    private val modelManager: ModelManager,
    private val transcriptionRepository: TranscriptionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    val modelState: StateFlow<ModelInstallState> = modelManager.state

    fun importAndTranscribe(uri: Uri) {
        if (!modelManager.isModelInstalled()) {
            _uiState.update {
                it.copy(
                    phase = ImportPhase.ERROR,
                    errorMessage = "Please download the Parakeet Redux model before importing audio."
                )
            }
            return
        }

        val meta = audioConverter.queryMetadata(uri)
        _uiState.value = ImportUiState(
            phase = ImportPhase.DECODING,
            metadata = meta
        )

        viewModelScope.launch {
            val decodeRes = audioConverter.decodeTo16kMono(uri)
            if (decodeRes.isFailure) {
                _uiState.update {
                    it.copy(
                        phase = ImportPhase.ERROR,
                        errorMessage = decodeRes.exceptionOrNull()?.message ?: "Could not decode audio file"
                    )
                }
                return@launch
            }

            val decoded = decodeRes.getOrThrow()
            if (decoded.samples.isEmpty()) {
                _uiState.update {
                    it.copy(
                        phase = ImportPhase.ERROR,
                        errorMessage = "The selected audio file is empty."
                    )
                }
                return@launch
            }
            if (AudioProcessor.isSilent(decoded.samples)) {
                _uiState.update {
                    it.copy(
                        phase = ImportPhase.ERROR,
                        errorMessage = "The selected audio file contains only silence."
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    phase = ImportPhase.TRANSCRIBING,
                    durationMs = decoded.durationMs,
                    formatLabel = "${decoded.formatLabel} (${decoded.originalSampleRate} Hz, ${decoded.originalChannels}ch)"
                )
            }

            val title = meta.filename.substringBeforeLast('.')
            val result = transcriptionRepository.transcribeAndSave(
                samples = decoded.samples,
                durationMs = decoded.durationMs,
                title = title,
                audioFilename = meta.filename
            ) { winIdx, totalWins, _ ->
                _uiState.update {
                    it.copy(currentWindow = winIdx, totalWindows = totalWins)
                }
            }

            result.fold(
                onSuccess = { entity ->
                    _uiState.update {
                        it.copy(
                            phase = ImportPhase.COMPLETED,
                            completedTranscriptId = entity.id
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            phase = ImportPhase.ERROR,
                            errorMessage = err.message ?: "Transcription failed"
                        )
                    }
                }
            )
        }
    }

    fun reset() {
        _uiState.value = ImportUiState()
    }

    class Factory(
        private val audioConverter: AudioConverter,
        private val modelManager: ModelManager,
        private val transcriptionRepository: TranscriptionRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ImportViewModel(audioConverter, modelManager, transcriptionRepository) as T
        }
    }
}
