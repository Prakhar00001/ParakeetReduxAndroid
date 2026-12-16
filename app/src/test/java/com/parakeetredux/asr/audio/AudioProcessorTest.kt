package com.parakeetredux.asr.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class AudioProcessorTest {

    @Test
    fun `writeWavPcm16 and parseWav roundtrip preserves 16kHz mono samples`() {
        val sampleCount = 1600
        val pcmBytes = ByteArray(sampleCount * 2)
        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val v = (sin(2.0 * PI * 440.0 * i / 16000.0) * 16000.0).toInt().toShort()
            bb.putShort(v)
        }

        val wavOut = ByteArrayOutputStream()
        AudioProcessor.writeWavPcm16(pcmBytes, wavOut, 16000)

        val parsed = AudioProcessor.parseWav(wavOut.toByteArray())
        assertTrue(parsed.isSuccess)
        val audio = parsed.getOrThrow()
        assertEquals(16000, audio.sampleRate)
        assertEquals(1, audio.originalChannels)
        assertEquals(sampleCount, audio.samples.size)
        assertFalse(AudioProcessor.isSilent(audio.samples))
    }

    @Test
    fun `downmixToMono averages stereo channels`() {
        val stereo = floatArrayOf(0.5f, -0.5f, 0.8f, 0.4f)
        val mono = AudioProcessor.downmixToMono(stereo, 2)
        assertEquals(2, mono.size)
        assertEquals(0.0f, mono[0], 1e-5f)
        assertEquals(0.6f, mono[1], 1e-5f)
    }

    @Test
    fun `resampleLinear downsamples 48kHz to 16kHz`() {
        val src = FloatArray(4800) { 0.25f }
        val dst = AudioProcessor.resampleLinear(src, 48000, 16000)
        assertEquals(1600, dst.size)
        assertEquals(0.25f, dst[800], 1e-4f)
    }

    @Test
    fun `isSilent detects zeroed audio`() {
        val silent = FloatArray(1600) { 0f }
        assertTrue(AudioProcessor.isSilent(silent))
    }

    @Test
    fun `parseWav fails gracefully on invalid bytes`() {
        val invalid = "not a wav file at all".toByteArray()
        val result = AudioProcessor.parseWav(invalid)
        assertTrue(result.isFailure)
    }
}
