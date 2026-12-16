package com.parakeetredux.asr.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.parakeetredux.asr.ui.theme.LocalParakeetColors

@Composable
fun WaveformView(
    amplitudes: List<Float>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = LocalParakeetColors.current.border

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        val barCount = 48
        val totalWidth = size.width
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.52f).coerceAtLeast(3f)
        val centerY = size.height / 2f
        val minHeight = 6f
        val maxHeight = size.height * 0.88f

        val padded = if (amplitudes.size >= barCount) {
            amplitudes.takeLast(barCount)
        } else {
            List(barCount - amplitudes.size) { 0f } + amplitudes
        }

        padded.forEachIndexed { index, amp ->
            val clamped = amp.coerceIn(0f, 1f)
            val barH = minHeight + (maxHeight - minHeight) * clamped
            val left = index * slotWidth + (slotWidth - barWidth) / 2f
            val top = centerY - barH / 2f
            drawRoundRect(
                color = if (isActive && clamped > 0.02f) activeColor else inactiveColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
