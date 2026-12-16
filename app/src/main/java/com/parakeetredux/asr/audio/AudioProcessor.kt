package com.parakeetredux.asr.audio

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min
import kotlin.math.sqrt

data class DecodedAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val originalSampleRate: Int,
    val originalChannels: Int,
    val formatLabel: String
) {
    val durationMs: Long
        get() = ((samples.size.toDouble() / sampleRate) * 1000.0).toLong()
}

object AudioProcessor {
    const val TARGET_SAMPLE_RATE = 16000

    fun pcm16BytesToFloatArray(bytes: ByteArray, byteLength: Int = bytes.size): FloatArray {
        val sampleCount = byteLength / 2
        val out = FloatArray(sampleCount)
        val bb = ByteBuffer.wrap(bytes, 0, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            out[i] = bb.short.toFloat() / 32768.0f
        }
        return out
    }

    fun downmixToMono(interleaved: FloatArray, channels: Int): FloatArray {
        if (channels <= 1) return interleaved
        val frames = interleaved.size / channels
        val out = FloatArray(frames)
        val inv = 1.0f / channels.toFloat()
        for (i in 0 until frames) {
            var sum = 0f
            val base = i * channels
            for (c in 0 until channels) {
                sum += interleaved[base + c]
            }
            out[i] = sum * inv
        }
        return out
    }

    fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int = TARGET_SAMPLE_RATE): FloatArray {
        if (input.isEmpty() || srcRate <= 0 || srcRate == dstRate) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = ((input.size.toDouble() / ratio)).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        val lastIdx = input.size - 1
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
            val idx1 = min(idx0 + 1, lastIdx)
            val frac = (srcPos - idx0).toFloat()
            out[i] = input[idx0] * (1f - frac) + input[idx1] * frac
        }
        return out
    }

    fun computeRms(samples: FloatArray, length: Int = samples.size): Float {
        if (length <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until length) {
            val v = samples[i].toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / length).toFloat()
    }

    fun computePcm16Rms(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until count) {
            val v = samples[i] / 32768.0
            sumSq += v * v
        }
        return sqrt(sumSq / count).toFloat()
    }

    fun isSilent(samples: FloatArray, thresholdRms: Float = 0.0005f): Boolean {
        return computeRms(samples) < thresholdRms
    }

    fun parseWav(bytes: ByteArray): Result<DecodedAudio> {
        if (bytes.size < 44) {
            return Result.failure(IllegalArgumentException("File too small to be a valid WAV"))
        }
        if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
            bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte() ||
            bytes[8] != 'W'.code.toByte() || bytes[9] != 'A'.code.toByte() ||
            bytes[10] != 'V'.code.toByte() || bytes[11] != 'E'.code.toByte()
        ) {
            return Result.failure(IllegalArgumentException("Not a RIFF/WAVE file"))
        }

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var audioFormat = -1
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataSize = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkLen = bb.getInt(pos + 4).toLong() and 0xFFFFFFFFL
            val chunkDataStart = pos + 8
            val available = (bytes.size - chunkDataStart).coerceAtLeast(0)
            val safeLen = min(chunkLen, available.toLong()).toInt()

            if (chunkId == "fmt " && safeLen >= 16) {
                audioFormat = bb.getShort(chunkDataStart).toInt() and 0xFFFF
                channels = bb.getShort(chunkDataStart + 2).toInt() and 0xFFFF
                sampleRate = bb.getInt(chunkDataStart + 4)
                bitsPerSample = bb.getShort(chunkDataStart + 14).toInt() and 0xFFFF
                if (audioFormat == 0xFFFE && safeLen >= 26) {
                    audioFormat = bb.getShort(chunkDataStart + 24).toInt() and 0xFFFF
                }
            } else if (chunkId == "data") {
                dataOffset = chunkDataStart
                dataSize = safeLen
            }
            val padded = safeLen + (safeLen and 1)
            pos = chunkDataStart + padded
        }

        if (dataOffset < 0 || dataSize <= 0 || channels < 1 || sampleRate <= 0) {
            return Result.failure(IllegalArgumentException("Invalid or empty WAV data chunk"))
        }

        val rawSamples: FloatArray = when {
            audioFormat == 1 && bitsPerSample == 16 -> {
                val count = dataSize / 2
                val arr = FloatArray(count)
                val dataBb = ByteBuffer.wrap(bytes, dataOffset, count * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until count) {
                    arr[i] = dataBb.short.toFloat() / 32768.0f
                }
                arr
            }
            audioFormat == 3 && bitsPerSample == 32 -> {
                val count = dataSize / 4
                val arr = FloatArray(count)
                val dataBb = ByteBuffer.wrap(bytes, dataOffset, count * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until count) {
                    arr[i] = dataBb.float
                }
                arr
            }
            else -> {
                return Result.failure(
                    IllegalArgumentException("Unsupported WAV encoding: format=$audioFormat, bits=$bitsPerSample")
                )
            }
        }

        val mono = downmixToMono(rawSamples, channels)
        val resampled = resampleLinear(mono, sampleRate, TARGET_SAMPLE_RATE)
        return Result.success(
            DecodedAudio(
                samples = resampled,
                sampleRate = TARGET_SAMPLE_RATE,
                originalSampleRate = sampleRate,
                originalChannels = channels,
                formatLabel = "WAV ${bitsPerSample}-bit"
            )
        )
    }

    fun parseWavStream(input: InputStream): Result<DecodedAudio> {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n == -1) break
            baos.write(buf, 0, n)
        }
        return parseWav(baos.toByteArray())
    }

    fun writeWavPcm16(pcmBytes: ByteArray, out: OutputStream, sampleRate: Int = TARGET_SAMPLE_RATE) {
        val dataSize = pcmBytes.size
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1) // PCM format
        header.putShort(1) // Mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2) // byte rate
        header.putShort(2) // block align
        header.putShort(16) // bits per sample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        out.write(header.array())
        out.write(pcmBytes)
    }
}
