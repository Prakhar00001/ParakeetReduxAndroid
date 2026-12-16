package com.parakeetredux.asr.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.parakeetredux.asr.inference.ModelInstallState
import com.parakeetredux.asr.inference.ModelManager
import com.parakeetredux.asr.ui.theme.LocalParakeetColors

@Composable
fun ModelStatusCard(
    state: ModelInstallState,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalParakeetColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.border)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ModelManager.MODEL_VARIANT_NAME,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when (state) {
                            is ModelInstallState.Installed -> "Model installed · Offline ready"
                            is ModelInstallState.Downloading -> "Downloading ${state.fileIndex}/${state.totalFiles}: ${state.currentFile}"
                            is ModelInstallState.Paused -> "Download paused"
                            is ModelInstallState.Verifying -> "Verifying ${state.currentFile}..."
                            is ModelInstallState.Error -> "Download error"
                            ModelInstallState.NotInstalled -> "Model not installed · ${FormatUtils.formatBytes(ModelManager.TOTAL_REQUIRED_BYTES)} required"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when (state) {
                            is ModelInstallState.Installed -> ext.success
                            is ModelInstallState.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                when (state) {
                    is ModelInstallState.Installed -> {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Installed",
                            tint = ext.success,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    is ModelInstallState.Error -> {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = "Model status",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            when (state) {
                is ModelInstallState.Installed -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Storage used: ${FormatUtils.formatBytes(state.totalBytes)} · 25 European languages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                is ModelInstallState.Downloading -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = ext.secondarySurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${FormatUtils.formatBytes(state.bytesDownloaded)} / ${FormatUtils.formatBytes(state.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause")
                        }
                    }
                }

                is ModelInstallState.Paused -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    val progress = if (state.totalBytes > 0) state.bytesDownloaded.toFloat() / state.totalBytes else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = ext.secondarySurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${FormatUtils.formatBytes(state.bytesDownloaded)} / ${FormatUtils.formatBytes(state.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PrimaryButton(
                            text = "Resume",
                            onClick = onDownload,
                            icon = Icons.Outlined.PlayArrow
                        )
                    }
                }

                is ModelInstallState.Verifying -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = ext.secondarySurface
                    )
                }

                is ModelInstallState.Error -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    PrimaryButton(
                        text = "Retry Download",
                        onClick = onDownload,
                        icon = Icons.Outlined.CloudDownload,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ModelInstallState.NotInstalled -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    PrimaryButton(
                        text = "Download Model (${FormatUtils.formatBytes(ModelManager.TOTAL_REQUIRED_BYTES)})",
                        onClick = onDownload,
                        icon = Icons.Outlined.CloudDownload,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
