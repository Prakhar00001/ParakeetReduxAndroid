package com.parakeetredux.asr.inference

import java.io.File

data class InferenceMetrics(
    val modelLoadTimeMs: Double = 0.0,
    val melTimeMs: Double = 0.0,
    val encoderTimeMs: Double = 0.0,
    val decoderTimeMs: Double = 0.0,
    val totalInferenceMs: Double = 0.0,
    val audioDurationSec: Double = 0.0
) {
    val rtf: Double
        get() = if (audioDurationSec > 0.0) (totalInferenceMs / 1000.0) / audioDurationSec else 0.0

    val speedFactor: Double
        get() = if (totalInferenceMs > 0.0) audioDurationSec / (totalInferenceMs / 1000.0) else 0.0
}

class ParakeetEngine {
    companion object {
        const val SAMPLE_RATE = 16000
        const val MIN_WINDOW_SAMPLES = 320

        init {
            System.loadLibrary("parakeet_jni")
        }
    }

    private var nativeHandle: Long = 0L
    private var tokenizer: TokenizerDecoder? = null
    private var lastMetrics: InferenceMetrics = InferenceMetrics()

    val isInitialized: Boolean
        get() = nativeHandle != 0L && tokenizer != null

    val maxWindowSamples: Int
        get() = if (nativeHandle != 0L) nativeGetMaxWindowSamples(nativeHandle) else 160000

    @Synchronized
    fun initializeModel(modelDir: File, nativeLibDir: String, threads: Int): Result<Double> {
        releaseModel()
        val tokFile = File(modelDir, "tokenizer.json")
        if (!tokFile.exists()) {
            return Result.failure(IllegalStateException("Missing tokenizer.json in ${modelDir.absolutePath}"))
        }
        return try {
            tokenizer = TokenizerDecoder.fromFile(tokFile)
            val handle = nativeInitialize(modelDir.absolutePath, nativeLibDir, threads)
            if (handle == 0L) {
                val err = nativeGetLastError().ifBlank { "Failed to initialize LiteRT Parakeet Redux engine" }
                tokenizer = null
                Result.failure(IllegalStateException(err))
            } else {
                nativeHandle = handle
                val loadMs = nativeGetModelLoadTimeMs(handle)
                lastMetrics = lastMetrics.copy(modelLoadTimeMs = loadMs)
                Result.success(loadMs)
            }
        } catch (t: Throwable) {
            releaseModel()
            Result.failure(t)
        }
    }

    @Synchronized
    fun transcribeAudio(
        samples: FloatArray,
        onWindowProgress: ((windowIndex: Int, totalWindows: Int, partialText: String) -> Unit)? = null
    ): Result<Pair<String, InferenceMetrics>> {
        val handle = nativeHandle
        val tok = tokenizer
        if (handle == 0L || tok == null) {
            return Result.failure(IllegalStateException("Model is not initialized"))
        }
        if (samples.size < MIN_WINDOW_SAMPLES) {
            return Result.success("" to lastMetrics.copy(audioDurationSec = samples.size.toDouble() / SAMPLE_RATE))
        }

        val winSize = nativeGetMaxWindowSamples(handle).coerceAtLeast(160000)
        val totalWindows = ((samples.size + winSize - 1) / winSize).coerceAtLeast(1)
        val windowTexts = ArrayList<String>(totalWindows)

        var totalMelMs = 0.0
        var totalEncMs = 0.0
        var totalDecMs = 0.0

        var start = 0
        var winIdx = 0
        while (start < samples.size) {
            val end = minOf(start + winSize, samples.size)
            val count = end - start
            if (count >= MIN_WINDOW_SAMPLES) {
                val chunk = if (start == 0 && count == samples.size) {
                    samples
                } else {
                    samples.copyOfRange(start, end)
                }
                val tokenIds = nativeTranscribeWindow(handle, chunk, count)
                    ?: return Result.failure(
                        IllegalStateException(nativeGetLastError().ifBlank { "Native inference failed" })
                    )
                val m = nativeGetLastMetrics()
                if (m.size >= 3) {
                    totalMelMs += m[0]
                    totalEncMs += m[1]
                    totalDecMs += m[2]
                }
                val decoded = tok.decode(tokenIds, skipSpecialTokens = true)
                if (decoded.isNotEmpty()) {
                    windowTexts.add(decoded)
                }
                onWindowProgress?.invoke(winIdx + 1, totalWindows, windowTexts.joinToString(" "))
            }
            start = end
            winIdx++
        }

        val fullText = windowTexts.joinToString(" ")
        val totalInfMs = totalMelMs + totalEncMs + totalDecMs
        val metrics = InferenceMetrics(
            modelLoadTimeMs = nativeGetModelLoadTimeMs(handle),
            melTimeMs = totalMelMs,
            encoderTimeMs = totalEncMs,
            decoderTimeMs = totalDecMs,
            totalInferenceMs = totalInfMs,
            audioDurationSec = samples.size.toDouble() / SAMPLE_RATE
        )
        lastMetrics = metrics
        return Result.success(fullText to metrics)
    }

    fun getInferenceMetrics(): InferenceMetrics = lastMetrics

    @Synchronized
    fun releaseModel() {
        if (nativeHandle != 0L) {
            nativeRelease(nativeHandle)
            nativeHandle = 0L
        }
        tokenizer = null
    }

    private external fun nativeInitialize(modelDir: String, nativeLibDir: String, threads: Int): Long
    private external fun nativeGetLastError(): String
    private external fun nativeGetMaxWindowSamples(handle: Long): Int
    private external fun nativeGetModelLoadTimeMs(handle: Long): Double
    private external fun nativeTranscribeWindow(handle: Long, samples: FloatArray, numSamples: Int): IntArray?
    private external fun nativeGetLastMetrics(): DoubleArray
    private external fun nativeRelease(handle: Long)
}
