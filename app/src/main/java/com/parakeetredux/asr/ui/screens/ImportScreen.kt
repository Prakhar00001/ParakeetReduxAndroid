package com.parakeetredux.asr.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.ui.components.FormatUtils
import com.parakeetredux.asr.ui.components.PrimaryButton
import com.parakeetredux.asr.ui.theme.LocalParakeetColors
import com.parakeetredux.asr.viewmodel.ImportPhase
import com.parakeetredux.asr.viewmodel.ImportViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    viewModel: ImportViewModel,
    onBack: () -> Unit,
    onTranscriptReady: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val modelState by viewModel.modelState.collectAsStateWithLifecycle()
    val ext = LocalParakeetColors.current

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAndTranscribe(uri)
        }
    }

    LaunchedEffect(uiState.phase, uiState.completedTranscriptId) {
        if (uiState.phase == ImportPhase.COMPLETED && uiState.completedTranscriptId != null) {
            val id = uiState.completedTranscriptId!!
            viewModel.reset()
            onTranscriptReady(id)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Import Audio") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Select an audio file (WAV, MP3, M4A, or FLAC). Audio is decoded, resampled to 16 kHz mono PCM16, and transcribed offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.border)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val modelReady = modelState is ModelInstallState.Installed

                    when (uiState.phase) {
                        ImportPhase.IDLE -> {
                            PrimaryButton(
                                text = "Choose Audio File",
                                onClick = { pickerLauncher.launch(arrayOf("audio/*")) },
                                icon = Icons.Outlined.AudioFile,
                                enabled = modelReady,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (!modelReady) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Please download the Parakeet Redux model on Home first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        ImportPhase.DECODING -> {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Decoding ${uiState.metadata?.filename ?: "audio"}...",
                                style = MaterialTheme.typography.titleMedium
                            )
                            uiState.metadata?.let { meta ->
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${FormatUtils.formatBytes(meta.sizeBytes)} · ${meta.mimeType}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        ImportPhase.TRANSCRIBING -> {
                            Text(
                                text = uiState.metadata?.filename ?: "Audio File",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${FormatUtils.formatDuration(uiState.durationMs)} · ${uiState.formatLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            val winMsg = if (uiState.totalWindows > 0) {
                                "Transcribing 10s window ${uiState.currentWindow} of ${uiState.totalWindows}"
                            } else {
                                "Starting Parakeet Redux engine..."
                            }
                            Text(
                                text = winMsg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            if (uiState.totalWindows > 0) {
                                LinearProgressIndicator(
                                    progress = {
                                        uiState.currentWindow.toFloat() / uiState.totalWindows.coerceAtLeast(1)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = ext.secondarySurface
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = ext.secondarySurface
                                )
                            }
                        }

                        ImportPhase.COMPLETED -> {
                            Text(
                                text = "Done! Opening transcript...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.success
                            )
                        }

                        ImportPhase.ERROR -> {
                            Text(
                                text = uiState.errorMessage ?: "Import failed",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            PrimaryButton(
                                text = "Choose Another File",
                                onClick = {
                                    viewModel.reset()
                                    pickerLauncher.launch(arrayOf("audio/*"))
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
