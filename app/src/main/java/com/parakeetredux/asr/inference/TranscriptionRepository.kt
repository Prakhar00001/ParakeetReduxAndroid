package com.parakeetredux.asr.inference

import android.content.Context
import com.parakeetredux.asr.data.SettingsRepository
import com.parakeetredux.asr.data.TranscriptDao
import com.parakeetredux.asr.data.TranscriptEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TranscriptionRepository(
    private val context: Context,
    private val engine: ParakeetEngine,
    private val modelManager: ModelManager,
    private val transcriptDao: TranscriptDao,
    private val settingsRepository: SettingsRepository
) {
    suspend fun ensureEngineLoaded(): Result<Double> = withContext(Dispatchers.IO) {
        if (!modelManager.isModelInstalled()) {
            return@withContext Result.failure(
                IllegalStateException("Model is not installed. Please download it in Settings or Home.")
            )
        }
        if (engine.isInitialized) {
            return@withContext Result.success(engine.getInferenceMetrics().modelLoadTimeMs)
        }
        val threads = settingsRepository.settingsFlow.first().cpuThreads
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        engine.initializeModel(modelManager.modelDir, nativeLibDir, threads)
    }

    suspend fun transcribeAndSave(
        samples: FloatArray,
        durationMs: Long,
        title: String?,
        audioFilename: String?,
        onWindowProgress: ((windowIndex: Int, totalWindows: Int, partialText: String) -> Unit)? = null
    ): Result<TranscriptEntity> = withContext(Dispatchers.IO) {
        val loadRes = ensureEngineLoaded()
        if (loadRes.isFailure) {
            return@withContext Result.failure(loadRes.exceptionOrNull()!!)
        }

        val infRes = engine.transcribeAudio(samples, onWindowProgress)
        if (infRes.isFailure) {
            return@withContext Result.failure(infRes.exceptionOrNull()!!)
        }

        val (text, metrics) = infRes.getOrThrow()
        val now = System.currentTimeMillis()
        val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: defaultTitle(now)
        val wordCount = countWords(text)
        val entity = TranscriptEntity(
            title = resolvedTitle,
            transcript = text,
            createdAtMs = now,
            durationMs = durationMs,
            wordCount = wordCount,
            charCount = text.length,
            audioFilename = audioFilename,
            modelVersion = ModelManager.MODEL_VERSION,
            processingDurationMs = metrics.totalInferenceMs.toLong()
        )
        val id = transcriptDao.insert(entity)
        Result.success(entity.copy(id = id))
    }

    fun releaseEngine() {
        engine.releaseModel()
    }

    private fun defaultTitle(timestampMs: Long): String {
        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        return "Recording ${fmt.format(Date(timestampMs))}"
    }

    companion object {
        fun countWords(text: String): Int {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return 0
            return trimmed.split(Regex("\\s+")).size
        }
    }
}
