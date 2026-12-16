package com.parakeetredux.asr.inference

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ModelFileSpec(
    val filename: String,
    val url: String,
    val expectedBytes: Long,
    val sha256: String
)

sealed interface ModelInstallState {
    data object NotInstalled : ModelInstallState
    data class Downloading(
        val currentFile: String,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val fileIndex: Int,
        val totalFiles: Int
    ) : ModelInstallState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    }

    data class Paused(
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : ModelInstallState

    data class Verifying(val currentFile: String) : ModelInstallState

    data class Installed(
        val totalBytes: Long,
        val version: String,
        val message: String = "Model downloaded. Speech recognition is now available offline."
    ) : ModelInstallState

    data class Error(val message: String) : ModelInstallState
}

class ModelManager(private val context: Context) {
    companion object {
        const val MODEL_VARIANT_NAME = "Parakeet Redux CPU (10s INT4 + INT8 TDT)"
        const val MODEL_VERSION = "litert-community/parakeet-redux (LiteRT 2.3.0)"
        private const val BASE_URL = "https://huggingface.co/litert-community/parakeet-redux/resolve/main"
        private const val VERIFIED_MARKER = ".verified_v1"

        val REQUIRED_FILES = listOf(
            ModelFileSpec(
                filename = "parakeet_redux_mel_10s.tflite",
                url = "$BASE_URL/parakeet_redux_mel_10s.tflite",
                expectedBytes = 1_608_068L,
                sha256 = "89cdd51d80f1fb829584b6d8d24e188a8f0c880b1aefae070245b71dc8977ccd"
            ),
            ModelFileSpec(
                filename = "parakeet_redux_encoder_10s_i4.tflite",
                url = "$BASE_URL/parakeet_redux_encoder_10s_i4.tflite",
                expectedBytes = 345_895_584L,
                sha256 = "39717b883a0b3bb55b2316dac828306521b3a4337bf6ddcf264b334ca46fe3a8"
            ),
            ModelFileSpec(
                filename = "parakeet_redux_decoder_i8.tflite",
                url = "$BASE_URL/parakeet_redux_decoder_i8.tflite",
                expectedBytes = 17_866_768L,
                sha256 = "4af0dbd6d29420b59263f14f224ba249cb53b6fb81c0a56d6cd339e819c8b212"
            ),
            ModelFileSpec(
                filename = "tokenizer.json",
                url = "$BASE_URL/tokenizer.json",
                expectedBytes = 1_159_960L,
                sha256 = "bd321b096832a3f270bd3b2a88823957920f1a5c5ada71114a26ea729d0cbe91"
            )
        )

        val TOTAL_REQUIRED_BYTES: Long = REQUIRED_FILES.sumOf { it.expectedBytes }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val modelDir: File
        get() = File(context.filesDir, "models/parakeet-redux-cpu-10s")

    private val _state = MutableStateFlow<ModelInstallState>(ModelInstallState.NotInstalled)
    val state: StateFlow<ModelInstallState> = _state.asStateFlow()

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        val dir = modelDir
        val marker = File(dir, VERIFIED_MARKER)
        val allPresent = marker.exists() && REQUIRED_FILES.all { spec ->
            val f = File(dir, spec.filename)
            f.exists() && f.length() == spec.expectedBytes
        }
        if (allPresent) {
            _state.value = ModelInstallState.Installed(
                totalBytes = installedBytes(),
                version = MODEL_VERSION
            )
        } else {
            val partial = partialDownloadedBytes()
            _state.value = if (partial > 0L) {
                ModelInstallState.Paused(partial, TOTAL_REQUIRED_BYTES)
            } else {
                ModelInstallState.NotInstalled
            }
        }
    }

    fun isModelInstalled(): Boolean {
        val dir = modelDir
        return File(dir, VERIFIED_MARKER).exists() && REQUIRED_FILES.all { spec ->
            val f = File(dir, spec.filename)
            f.exists() && f.length() == spec.expectedBytes
        }
    }

    fun installedBytes(): Long {
        val dir = modelDir
        if (!dir.exists()) return 0L
        return REQUIRED_FILES.sumOf { spec ->
            val f = File(dir, spec.filename)
            if (f.exists()) f.length() else 0L
        }
    }

    private fun partialDownloadedBytes(): Long {
        val dir = modelDir
        if (!dir.exists()) return 0L
        return REQUIRED_FILES.sumOf { spec ->
            val f = File(dir, spec.filename)
            val part = File(dir, "${spec.filename}.part")
            when {
                f.exists() && f.length() == spec.expectedBytes -> f.length()
                part.exists() -> part.length()
                else -> 0L
            }
        }
    }

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            runDownload()
        }
    }

    fun pauseDownload() {
        downloadJob?.cancel()
        downloadJob = null
        val partial = partialDownloadedBytes()
        _state.value = if (partial > 0L) {
            ModelInstallState.Paused(partial, TOTAL_REQUIRED_BYTES)
        } else {
            ModelInstallState.NotInstalled
        }
    }

    suspend fun deleteModel() = withContext(Dispatchers.IO) {
        downloadJob?.cancel()
        downloadJob = null
        modelDir.deleteRecursively()
        _state.value = ModelInstallState.NotInstalled
    }

    private suspend fun runDownload() = withContext(Dispatchers.IO) {
        val dir = modelDir
        if (!dir.exists() && !dir.mkdirs()) {
            _state.value = ModelInstallState.Error("Could not create model directory.")
            return@withContext
        }

        val stat = StatFs(dir.absolutePath)
        val neededBytes = (TOTAL_REQUIRED_BYTES - partialDownloadedBytes()).coerceAtLeast(0L) + 64L * 1024L * 1024L
        if (stat.availableBytes < neededBytes) {
            _state.value = ModelInstallState.Error(
                "Insufficient storage. Need at least ${neededBytes / (1024 * 1024)} MB free."
            )
            return@withContext
        }

        try {
            var completedBefore = 0L
            for ((index, spec) in REQUIRED_FILES.withIndex()) {
                val target = File(dir, spec.filename)
                if (target.exists() && target.length() == spec.expectedBytes) {
                    _state.value = ModelInstallState.Verifying(spec.filename)
                    if (sha256(target).equals(spec.sha256, ignoreCase = true)) {
                        completedBefore += spec.expectedBytes
                        continue
                    } else {
                        target.delete()
                    }
                }

                val partFile = File(dir, "${spec.filename}.part")
                var existing = if (partFile.exists()) partFile.length() else 0L
                if (existing > spec.expectedBytes) {
                    partFile.delete()
                    existing = 0L
                }

                val requestBuilder = Request.Builder().url(spec.url)
                if (existing > 0L) {
                    requestBuilder.header("Range", "bytes=$existing-")
                }

                httpClient.newCall(requestBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        throw IllegalStateException("HTTP ${response.code} downloading ${spec.filename}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response for ${spec.filename}")
                    val append = response.code == 206 && existing > 0L
                    if (!append) existing = 0L

                    val buffer = ByteArray(64 * 1024)
                    var fileBytes = existing
                    var lastEmitTime = 0L
                    FileOutputStream(partFile, append).use { out ->
                        body.byteStream().use { input ->
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                fileBytes += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= 150L) {
                                    lastEmitTime = now
                                    _state.value = ModelInstallState.Downloading(
                                        currentFile = spec.filename,
                                        bytesDownloaded = completedBefore + fileBytes,
                                        totalBytes = TOTAL_REQUIRED_BYTES,
                                        fileIndex = index + 1,
                                        totalFiles = REQUIRED_FILES.size
                                    )
                                }
                            }
                        }
                    }
                }

                if (!coroutineContext.isActive) {
                    throw CancellationException("Download paused")
                }

                _state.value = ModelInstallState.Verifying(spec.filename)
                val actualHash = sha256(partFile)
                if (!actualHash.equals(spec.sha256, ignoreCase = true)) {
                    partFile.delete()
                    throw IllegalStateException(
                        "Checksum mismatch for ${spec.filename}. Please retry download."
                    )
                }

                if (target.exists()) target.delete()
                if (!partFile.renameTo(target)) {
                    throw IllegalStateException("Failed to finalize ${spec.filename}")
                }
                completedBefore += spec.expectedBytes
            }

            File(dir, VERIFIED_MARKER).writeText("verified\n")
            _state.value = ModelInstallState.Installed(
                totalBytes = installedBytes(),
                version = MODEL_VERSION
            )
        } catch (ce: CancellationException) {
            val partial = partialDownloadedBytes()
            _state.value = if (partial > 0L) {
                ModelInstallState.Paused(partial, TOTAL_REQUIRED_BYTES)
            } else {
                ModelInstallState.NotInstalled
            }
            throw ce
        } catch (t: Throwable) {
            _state.value = ModelInstallState.Error(t.message ?: "Model download failed")
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
