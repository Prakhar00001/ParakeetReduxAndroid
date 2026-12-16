package com.parakeetredux.asr.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioRecorder(private val recordingsDir: File) {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var rawPcmFile: File? = null

    @Volatile
    private var isPaused = false

    @Volatile
    private var isRecording = false

    private var totalSamplesRecorded: Long = 0L

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(): Result<Unit> {
        stopInternal(deleteFile = true)
        if (!recordingsDir.exists()) recordingsDir.mkdirs()

        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            return Result.failure(IllegalStateException("Device does not support 16 kHz mono recording"))
        }
        val bufferSize = (minBuf * 2).coerceAtLeast(SAMPLE_RATE / 5 * 2)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferSize
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return Result.failure(IllegalStateException("AudioRecord failed to initialize"))
        }

        val pcmFile = File(recordingsDir, "rec_${System.currentTimeMillis()}.pcm")
        rawPcmFile = pcmFile
        audioRecord = recorder
        totalSamplesRecorded = 0L
        isPaused = false
        isRecording = true
        _elapsedMs.value = 0L
        _amplitude.value = 0f

        recorder.startRecording()
        recordJob = scope.launch {
            val readBuf = ShortArray(1600) // 100 ms chunks at 16 kHz
            val byteBuf = ByteArray(readBuf.size * 2)
            FileOutputStream(pcmFile).use { fos ->
                while (isActive && isRecording) {
                    val read = recorder.read(readBuf, 0, readBuf.size)
                    if (read > 0 && !isPaused) {
                        val bb = ByteBuffer.wrap(byteBuf, 0, read * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until read) {
                            bb.putShort(readBuf[i])
                        }
                        fos.write(byteBuf, 0, read * 2)
                        totalSamplesRecorded += read
                        _elapsedMs.value = (totalSamplesRecorded * 1000L) / SAMPLE_RATE
                        _amplitude.value = (AudioProcessor.computePcm16Rms(readBuf, read) * 3.5f).coerceIn(0f, 1f)
                    } else if (isPaused) {
                        _amplitude.value = 0f
                    }
                }
            }
        }
        return Result.success(Unit)
    }

    fun pause() {
        isPaused = true
        _amplitude.value = 0f
    }

    fun resume() {
        isPaused = false
    }

    fun stop(): Pair<FloatArray, Long> {
        isRecording = false
        recordJob?.cancel()
        recordJob = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        _amplitude.value = 0f

        val pcmFile = rawPcmFile
        rawPcmFile = null
        val durationMs = (totalSamplesRecorded * 1000L) / SAMPLE_RATE
        if (pcmFile == null || !pcmFile.exists()) {
            return FloatArray(0) to 0L
        }
        val bytes = pcmFile.readBytes()
        pcmFile.delete()
        val samples = AudioProcessor.pcm16BytesToFloatArray(bytes)
        return samples to durationMs
    }

    fun cancel() {
        stopInternal(deleteFile = true)
    }

    private fun stopInternal(deleteFile: Boolean) {
        isRecording = false
        recordJob?.cancel()
        recordJob = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        if (deleteFile) {
            rawPcmFile?.delete()
            rawPcmFile = null
        }
        _amplitude.value = 0f
        _elapsedMs.value = 0L
    }
}
