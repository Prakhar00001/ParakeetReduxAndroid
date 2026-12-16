package com.parakeetredux.asr.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.ui.components.FormatUtils
import com.parakeetredux.asr.ui.components.PrimaryButton
import com.parakeetredux.asr.ui.components.SecondaryOutlineButton
import com.parakeetredux.asr.ui.components.WaveformView
import com.parakeetredux.asr.ui.theme.LocalParakeetColors
import com.parakeetredux.asr.viewmodel.RecordingPhase
import com.parakeetredux.asr.viewmodel.RecordingViewModel

@Composable
fun RecordingScreen(
    viewModel: RecordingViewModel,
    onTranscriptReady: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val modelState by viewModel.modelState.collectAsStateWithLifecycle()
    val ext = LocalParakeetColors.current
    val context = LocalContext.current

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.startRecording()
        }
    }

    LaunchedEffect(uiState.phase, uiState.completedTranscriptId) {
        if (uiState.phase == RecordingPhase.COMPLETED && uiState.completedTranscriptId != null) {
            val id = uiState.completedTranscriptId!!
            viewModel.resetToIdle()
            onTranscriptReady(id)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "Record Audio",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Captures 16 kHz mono PCM16 audio and transcribes in 10-second windows locally on your device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Status Pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ext.secondarySurface
                ) {
                    Text(
                        text = when (uiState.phase) {
                            RecordingPhase.IDLE -> "IDLE · READY"
                            RecordingPhase.RECORDING -> "RECORDING"
                            RecordingPhase.PAUSED -> "PAUSED"
                            RecordingPhase.PROCESSING -> "PROCESSING"
                            RecordingPhase.COMPLETED -> "COMPLETED"
                            RecordingPhase.ERROR -> "ERROR"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (uiState.phase) {
                            RecordingPhase.RECORDING -> MaterialTheme.colorScheme.primary
                            RecordingPhase.ERROR -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = FormatUtils.formatDuration(uiState.elapsedMs),
                    fontSize = 48.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(20.dp))

                WaveformView(
                    amplitudes = uiState.waveformHistory,
                    isActive = uiState.phase == RecordingPhase.RECORDING
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (hasMicPermission) {
                        "Microphone permission granted · Input level ${(uiState.currentAmplitude * 100).toInt()}%"
                    } else {
                        "Microphone permission required to record"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(24.dp))

                when (uiState.phase) {
                    RecordingPhase.IDLE -> {
                        val modelReady = modelState is ModelInstallState.Installed
                        Button(
                            onClick = {
                                if (hasMicPermission) {
                                    viewModel.startRecording()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = modelReady,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.size(84.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Mic,
                                contentDescription = "Start Recording",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        if (!modelReady) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Download the model on the Home screen before recording.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    RecordingPhase.RECORDING, RecordingPhase.PAUSED -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SecondaryOutlineButton(
                                text = if (uiState.phase == RecordingPhase.RECORDING) "Pause" else "Resume",
                                onClick = {
                                    if (uiState.phase == RecordingPhase.RECORDING) {
                                        viewModel.pauseRecording()
                                    } else {
                                        viewModel.resumeRecording()
                                    }
                                },
                                icon = if (uiState.phase == RecordingPhase.RECORDING) {
                                    Icons.Outlined.Pause
                                } else {
                                    Icons.Outlined.PlayArrow
                                }
                            )
                            PrimaryButton(
                                text = "Stop & Transcribe",
                                onClick = viewModel::stopAndTranscribe,
                                icon = Icons.Outlined.Stop
                            )
                        }
                    }

                    RecordingPhase.PROCESSING -> {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(14.dp))
                                val winMsg = if (uiState.processingTotalWindows > 0) {
                                    "Transcribing window ${uiState.processingWindow} of ${uiState.processingTotalWindows} (10s chunks)..."
                                } else {
                                    "Preparing Parakeet Redux model..."
                                }
                                Text(
                                    text = winMsg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (uiState.processingTotalWindows > 0) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LinearProgressIndicator(
                                        progress = {
                                            uiState.processingWindow.toFloat() / uiState.processingTotalWindows.coerceAtLeast(1)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = ext.secondarySurface
                                    )
                                }
                            }
                        }
                    }

                    RecordingPhase.COMPLETED -> {
                        Text(
                            text = "Transcription complete. Opening reader...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.success
                        )
                    }

                    RecordingPhase.ERROR -> {
                        Text(
                            text = uiState.errorMessage ?: "An error occurred.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        PrimaryButton(
                            text = "Try Again",
                            onClick = viewModel::resetToIdle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
