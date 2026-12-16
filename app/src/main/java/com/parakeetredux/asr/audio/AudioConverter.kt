package com.parakeetredux.asr.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder

data class AudioFileMetadata(
    val filename: String,
    val sizeBytes: Long,
    val mimeType: String
)

class AudioConverter(private val context: Context) {

    fun queryMetadata(uri: Uri): AudioFileMetadata {
        var name = "audio_file"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "audio/*"
        return AudioFileMetadata(filename = name, sizeBytes = size, mimeType = mime)
    }

    suspend fun decodeTo16kMono(uri: Uri): Result<DecodedAudio> = withContext(Dispatchers.IO) {
        val meta = queryMetadata(uri)
        if (meta.filename.endsWith(".wav", ignoreCase = true) ||
            meta.mimeType.contains("wav", ignoreCase = true)
        ) {
            val wavRes = context.contentResolver.openInputStream(uri)?.use { stream ->
                AudioProcessor.parseWavStream(stream)
            } ?: Result.failure(IllegalStateException("Cannot open audio file"))
            if (wavRes.isSuccess) return@withContext wavRes
        }

        decodeWithMediaCodec(uri, meta)
    }

    private fun decodeWithMediaCodec(uri: Uri, meta: AudioFileMetadata): Result<DecodedAudio> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return Result.failure(IllegalStateException("Unable to open file descriptor"))
            pfd.use {
                extractor.setDataSource(it.fileDescriptor)
            }

            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || trackFormat == null) {
                return Result.failure(IllegalArgumentException("No audio track found in ${meta.filename}"))
            }

            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = newFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.isEmpty()) {
                return Result.failure(IllegalArgumentException("Audio file contains no decodable samples"))
            }

            val floatSamples = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                val count = rawBytes.size / 4
                val bb = java.nio.ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
                FloatArray(count) { bb.float }
            } else {
                AudioProcessor.pcm16BytesToFloatArray(rawBytes)
            }

            val mono = AudioProcessor.downmixToMono(floatSamples, channels)
            val resampled = AudioProcessor.resampleLinear(mono, sampleRate, AudioProcessor.TARGET_SAMPLE_RATE)
            Result.success(
                DecodedAudio(
                    samples = resampled,
                    sampleRate = AudioProcessor.TARGET_SAMPLE_RATE,
                    originalSampleRate = sampleRate,
                    originalChannels = channels,
                    formatLabel = mime.substringAfter("audio/").uppercase()
                )
            )
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("Failed to decode ${meta.filename}: ${t.message}", t))
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
