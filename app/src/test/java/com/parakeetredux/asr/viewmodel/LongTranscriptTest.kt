package com.parakeetredux.asr.viewmodel

import com.parakeetredux.asr.inference.TranscriptionRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class LongTranscriptTest {

    private fun generateWords(count: Int): String {
        return (1..count).joinToString(" ") { idx ->
            if (idx % 25 == 0) "parakeet$idx" else "word$idx"
        }
    }

    @Test
    fun `word count and search handle 100, 1000, 5000, and 10000 words without truncation`() {
        val sizes = listOf(100, 1000, 5000, 10000)
        for (size in sizes) {
            val text = generateWords(size)
            assertEquals(size, TranscriptionRepository.countWords(text))

            val matches = TranscriptViewModel.findMatches(text, "parakeet")
            assertEquals(size / 25, matches.size)
            for (m in matches) {
                assertEquals("parakeet", text.substring(m.start, m.end))
            }
        }
    }
}
