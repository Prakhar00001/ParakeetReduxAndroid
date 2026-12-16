package com.parakeetredux.asr.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parakeetredux.asr.ui.theme.LocalParakeetColors
import com.parakeetredux.asr.viewmodel.SearchMatchRange

/**
 * Full-document transcript reader:
 * - Zero fixed height, zero maxLines, zero ellipsis, zero horizontal scrolling.
 * - Full native text selection across the entire document.
 * - Comfortable line height and reading surface.
 */
@Composable
fun TranscriptReader(
    transcript: String,
    fontSizeSp: Int,
    matches: List<SearchMatchRange>,
    activeMatchIndex: Int,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState()
) {
    val ext = LocalParakeetColors.current
    val primaryColor = MaterialTheme.colorScheme.primary

    val annotated = remember(transcript, matches, activeMatchIndex, primaryColor) {
        buildHighlightedTranscript(
            text = transcript,
            matches = matches,
            activeMatchIndex = activeMatchIndex,
            highlightColor = primaryColor
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ext.border)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 22.dp)
        ) {
            if (transcript.isBlank()) {
                Text(
                    text = "No speech was detected in this recording.",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.55f).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                SelectionContainer {
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.6f).sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                        softWrap = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun buildHighlightedTranscript(
    text: String,
    matches: List<SearchMatchRange>,
    activeMatchIndex: Int,
    highlightColor: Color
): AnnotatedString {
    if (matches.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        matches.forEachIndexed { idx, range ->
            val isActive = idx == activeMatchIndex
            addStyle(
                style = SpanStyle(
                    background = highlightColor.copy(alpha = if (isActive) 0.36f else 0.16f),
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                ),
                start = range.start.coerceIn(0, text.length),
                end = range.end.coerceIn(0, text.length)
            )
        }
    }
}
