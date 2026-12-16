package com.parakeetredux.asr.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parakeetredux.asr.BuildConfig
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.ui.components.ModelStatusCard
import com.parakeetredux.asr.ui.theme.LocalParakeetColors
import com.parakeetredux.asr.ui.theme.ThemeMode
import com.parakeetredux.asr.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val modelState by viewModel.modelState.collectAsStateWithLifecycle()
    val ext = LocalParakeetColors.current

    var showDeleteModelDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // GENERAL
        item {
            SettingsSection(title = "General") {
                Text("Theme", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        ThemeMode.LIGHT -> "Light Cream"
                                        ThemeMode.DARK -> "Dark"
                                        ThemeMode.SYSTEM -> "System"
                                    }
                                )
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Default Transcript Font Size: ${settings.transcriptFontSizeSp}sp",
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(
                    value = settings.transcriptFontSizeSp.toFloat(),
                    onValueChange = { viewModel.setFontSize(it.roundToInt()) },
                    valueRange = 16f..28f,
                    steps = 5
                )
            }
        }

        // MODEL
        item {
            ModelStatusCard(
                state = modelState,
                onDownload = viewModel::downloadModel,
                onPause = viewModel::pauseDownload
            )
            if (modelState is ModelInstallState.Installed) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showDeleteModelDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ext.border)
                ) {
                    Text("Delete Downloaded Model", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // PERFORMANCE
        item {
            SettingsSection(title = "Performance") {
                Text(
                    text = "CPU Inference Threads: ${settings.cpuThreads}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "LiteRT 2.3.0 XNNPACK CPU backend (arm64-v8a)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.cpuThreads.toFloat(),
                    onValueChange = { viewModel.setCpuThreads(it.roundToInt()) },
                    valueRange = 1f..8f,
                    steps = 6
                )
            }
        }

        // DATA
        item {
            SettingsSection(title = "Data & Privacy") {
                Text(
                    text = "All recordings and transcripts remain on your device. No audio is uploaded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { showClearHistoryDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ext.border)
                ) {
                    Text("Clear All Transcript History", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // ABOUT
        item {
            SettingsSection(title = "About & Attribution") {
                Text(
                    text = "Parakeet Redux Android v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Model: moondream/parakeet-redux (derived from NVIDIA parakeet-tdt-0.6b-v3), LiteRT conversion by litert-community/parakeet-redux (CC-BY-4.0).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Language support: 25 European languages (en, de, fr, es, it, pt, ru, uk, hr, sl, lv, lt, et, fi, sv, da, nl, pl, cs, sk, hu, ro, bg, el, mt). Not an English–Japanese code-switching model.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showDeleteModelDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteModelDialog = false },
            title = { Text("Delete Model?") },
            text = { Text("Removes the downloaded Parakeet Redux model files (~350 MB). You can re-download anytime.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteModelDialog = false
                    viewModel.deleteModel()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteModelDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear All History?") },
            text = { Text("This permanently deletes every saved transcript from your device.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearHistoryDialog = false
                    viewModel.clearHistory()
                }) { Text("Clear All", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    val ext = LocalParakeetColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
