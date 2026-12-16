package com.parakeetredux.asr.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.parakeetredux.asr.audio.AudioProcessor
import com.parakeetredux.asr.audio.AudioRecorder
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.inference.ModelManager
import com.parakeetredux.asr.inference.TranscriptionRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED,
    PROCESSING,
    COMPLETED,
    ERROR
}

data class RecordingUiState(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val elapsedMs: Long = 0L,
    val currentAmplitude: Float = 0f,
    val waveformHistory: List<Float> = emptyList(),
    val processingWindow: Int = 0,
    val processingTotalWindows: Int = 0,
    val partialTranscript: String = "",
    val completedTranscriptId: Long? = null,
    val errorMessage: String? = null
)

class RecordingViewModel(
    private val audioRecorder: AudioRecorder,
    private val modelManager: ModelManager,
    private val transcriptionRepository: TranscriptionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecordingUiState())
    val uiState: StateFlow<RecordingUiState> = _uiState.asStateFlow()

    val modelState: StateFlow<ModelInstallState> = modelManager.state
    private var collectJob: Job? = null

    fun startRecording() {
        if (!modelManager.isModelInstalled()) {
            _uiState.update {
                it.copy(
                    phase = RecordingPhase.ERROR,
                    errorMessage = "Speech recognition model is not installed. Download it first on Home or Settings."
                )
            }
            return
        }

        val startRes = audioRecorder.start()
        if (startRes.isFailure) {
            _uiState.update {
                it.copy(
                    phase = RecordingPhase.ERROR,
                    errorMessage = startRes.exceptionOrNull()?.message ?: "Could not start microphone"
                )
            }
            return
        }

        _uiState.value = RecordingUiState(phase = RecordingPhase.RECORDING)
        collectJob?.cancel()
        collectJob = viewModelScope.launch {
            launch {
                audioRecorder.elapsedMs.collect { ms ->
                    _uiState.update { it.copy(elapsedMs = ms) }
                }
            }
            launch {
                audioRecorder.amplitude.collect { amp ->
                    _uiState.update { state ->
                        if (state.phase == RecordingPhase.RECORDING) {
                            val updated = (state.waveformHistory + amp).takeLast(48)
                            state.copy(currentAmplitude = amp, waveformHistory = updated)
                        } else {
                            state.copy(currentAmplitude = 0f)
                        }
                    }
                }
            }
        }
    }

    fun pauseRecording() {
        audioRecorder.pause()
        _uiState.update { it.copy(phase = RecordingPhase.PAUSED, currentAmplitude = 0f) }
    }

    fun resumeRecording() {
        audioRecorder.resume()
        _uiState.update { it.copy(phase = RecordingPhase.RECORDING) }
    }

    fun stopAndTranscribe() {
        collectJob?.cancel()
        val (samples, durationMs) = audioRecorder.stop()
        if (samples.isEmpty() || durationMs < 250L) {
            _uiState.update {
                it.copy(
                    phase = RecordingPhase.ERROR,
                    errorMessage = "Recording was too short to transcribe."
                )
            }
            return
        }
        if (AudioProcessor.isSilent(samples)) {
            _uiState.update {
                it.copy(
                    phase = RecordingPhase.ERROR,
                    errorMessage = "Only silence was detected. Please check your microphone and try again."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                phase = RecordingPhase.PROCESSING,
                currentAmplitude = 0f,
                processingWindow = 0,
                processingTotalWindows = 0,
                partialTranscript = ""
            )
        }

        viewModelScope.launch {
            val result = transcriptionRepository.transcribeAndSave(
                samples = samples,
                durationMs = durationMs,
                title = null,
                audioFilename = null
            ) { winIdx, totalWins, partial ->
                _uiState.update {
                    it.copy(
                        processingWindow = winIdx,
                        processingTotalWindows = totalWins,
                        partialTranscript = partial
                    )
                }
            }
            result.fold(
                onSuccess = { entity ->
                    _uiState.update {
                        it.copy(
                            phase = RecordingPhase.COMPLETED,
                            completedTranscriptId = entity.id
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            phase = RecordingPhase.ERROR,
                            errorMessage = err.message ?: "Transcription failed"
                        )
                    }
                }
            )
        }
    }

    fun resetToIdle() {
        collectJob?.cancel()
        audioRecorder.cancel()
        _uiState.value = RecordingUiState(phase = RecordingPhase.IDLE)
    }

    override fun onCleared() {
        super.onCleared()
        collectJob?.cancel()
        audioRecorder.cancel()
    }

    class Factory(
        private val audioRecorder: AudioRecorder,
        private val modelManager: ModelManager,
        private val transcriptionRepository: TranscriptionRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RecordingViewModel(audioRecorder, modelManager, transcriptionRepository) as T
        }
    }
}
