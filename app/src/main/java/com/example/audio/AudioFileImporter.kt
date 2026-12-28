package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

data class ImportedAudioAnalysis(
    val metadata: AudioSourceMetadata,
    val frames: List<AcousticFrame>
)

/**
 * Decodes local WAV and MP3/M4A/AAC/FLAC files via zero-permission SAF URIs
 * and executes the exact same local DSP pipeline as live microphone input.
 */
object AudioFileImporter {

    private const val MAX_DECODED_SECONDS = 60
    private const val MAX_RETURNED_FRAMES = 220

    suspend fun analyzeUri(
        context: Context,
        uri: Uri,
        config: AnalysisConfig,
        onProgress: (Float) -> Unit
    ): Result<ImportedAudioAnalysis> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(context, uri) ?: "imported_audio"
            val ext = displayName.substringAfterLast('.', "").uppercase()
            val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()

            onProgress(0.05f)

            val decoded = if (ext == "WAV" || mime.contains("wav")) {
                decodeWav(context, uri) ?: decodeWithMediaCodec(context, uri)
            } else {
                decodeWithMediaCodec(context, uri)
            }

            onProgress(0.45f)

            val pcm = decoded.monoSamples
            require(pcm.size >= config.fftSize) {
                "Audio file is too short for FFT window size ${config.fftSize}."
            }

            val analysisConfig = config.copy(sampleRate = decoded.sampleRate)
            val pipeline = DspPipeline(analysisConfig)
            val hopSize = analysisConfig.hopSize
            val fftSize = analysisConfig.fftSize
            val totalPossibleFrames = ((pcm.size - fftSize) / hopSize) + 1
            val stride = maxOf(1, totalPossibleFrames / MAX_RETURNED_FRAMES)

            val frameBuf = FloatArray(fftSize)
            val frames = ArrayList<AcousticFrame>(min(totalPossibleFrames, MAX_RETURNED_FRAMES + 4))

            var pos = 0
            var rawIdx = 0
            var outIdx = 0
            while (pos + fftSize <= pcm.size) {
                if (rawIdx % stride == 0 && outIdx < MAX_RETURNED_FRAMES) {
                    System.arraycopy(pcm, pos, frameBuf, 0, fftSize)
                    val tsMs = (pos.toLong() * 1000L) / decoded.sampleRate.coerceAtLeast(1)
                    frames.add(pipeline.processFrame(frameBuf, outIdx, tsMs))
                    outIdx++
                }
                pos += hopSize
                rawIdx++
                if (rawIdx % 16 == 0) {
                    val p = 0.45f + 0.50f * (pos.toFloat() / pcm.size.toFloat()).coerceIn(0f, 1f)
                    onProgress(p)
                }
            }

            val sourceType = when {
                ext == "WAV" || mime.contains("wav") -> "WAV"
                ext == "MP3" || mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
                else -> ext.ifBlank { "AUDIO" }
            }

            val durationMs = (pcm.size.toLong() * 1000L) / decoded.sampleRate.coerceAtLeast(1)
            onProgress(1f)

            ImportedAudioAnalysis(
                metadata = AudioSourceMetadata(
                    sourceType = sourceType,
                    sourceName = displayName,
                    sampleRate = decoded.sampleRate,
                    channels = decoded.originalChannels,
                    durationMs = durationMs
                ),
                frames = frames
            )
        }
    }

    private data class DecodedPcm(
        val monoSamples: FloatArray,
        val sampleRate: Int,
        val originalChannels: Int
    )

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    private fun decodeWav(context: Context, uri: Uri): DecodedPcm? {
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val maxBytes = 24 * 1024 * 1024 // 24 MB guard
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16384)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
                if (total >= maxBytes) break
            }
            out.toByteArray()
        } ?: return null

        if (bytes.size < 44) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        var audioFormat = 1
        var channels = 1
        var sampleRate = 44100
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        var offset = 12
        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4)
            val contentStart = offset + 8
            if (chunkId == "fmt " && contentStart + 16 <= bytes.size) {
                audioFormat = bb.getShort(contentStart).toInt() and 0xFFFF
                channels = (bb.getShort(contentStart + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                sampleRate = bb.getInt(contentStart + 4).coerceAtLeast(8000)
                bitsPerSample = (bb.getShort(contentStart + 14).toInt() and 0xFFFF).coerceAtLeast(8)
            } else if (chunkId == "data") {
                dataOffset = contentStart
                dataSize = min(chunkSize.coerceAtLeast(0), bytes.size - contentStart)
                break
            }
            if (chunkSize <= 0) break
            offset = contentStart + chunkSize + (chunkSize and 1)
        }

        if (dataOffset < 0 || dataSize <= 0) return null
        if (audioFormat != 1 && audioFormat != 3) return null // PCM or IEEE float only

        val bytesPerSample = bitsPerSample / 8
        val frameStride = bytesPerSample * channels
        if (frameStride <= 0) return null

        val maxFrames = min(dataSize / frameStride, sampleRate * MAX_DECODED_SECONDS)
        val mono = FloatArray(maxFrames)

        for (i in 0 until maxFrames) {
            var sum = 0f
            val framePos = dataOffset + i * frameStride
            for (ch in 0 until channels) {
                val p = framePos + ch * bytesPerSample
                val sample = when {
                    audioFormat == 3 && bitsPerSample == 32 -> bb.getFloat(p)
                    bitsPerSample == 8 -> ((bytes[p].toInt() and 0xFF) - 128) / 128f
                    bitsPerSample == 16 -> bb.getShort(p) / 32768f
                    bitsPerSample == 24 -> {
                        val b0 = bytes[p].toInt() and 0xFF
                        val b1 = bytes[p + 1].toInt() and 0xFF
                        val b2 = bytes[p + 2].toInt()
                        val v = (b2 shl 16) or (b1 shl 8) or b0
                        v / 8388608f
                    }
                    bitsPerSample == 32 -> bb.getInt(p) / 2147483648f
                    else -> 0f
                }
                sum += sample
            }
            mono[i] = (sum / channels).coerceIn(-1f, 1f)
        }

        return DecodedPcm(mono, sampleRate, channels)
    }

    private fun decodeWithMediaCodec(context: Context, uri: Uri): DecodedPcm {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)

        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        require(trackIndex >= 0 && format != null) { "No supported audio track found in file." }

        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        val maxMonoSamples = sampleRate * MAX_DECODED_SECONDS

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmChunks = ArrayList<FloatArray>()
        var totalMono = 0
        val bufferInfo = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false

        try {
            while (!sawOutputEos && totalMono < maxMonoSamples) {
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val totalShorts = shortBuf.remaining()
                        val frames = totalShorts / channels
                        val takeFrames = min(frames, maxMonoSamples - totalMono)
                        if (takeFrames > 0) {
                            val chunk = FloatArray(takeFrames)
                            for (f in 0 until takeFrames) {
                                var sum = 0f
                                for (c in 0 until channels) {
                                    sum += shortBuf.get() / 32768f
                                }
                                chunk[f] = (sum / channels).coerceIn(-1f, 1f)
                            }
                            pcmChunks.add(chunk)
                            totalMono += takeFrames
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEos = true
                    }
                }
            }
        } finally {
            codec.stop()
            codec.release()
            extractor.release()
        }

        require(totalMono > 0) { "Failed to decode audio samples from file." }
        val result = FloatArray(totalMono)
        var offset = 0
        for (chunk in pcmChunks) {
            System.arraycopy(chunk, 0, result, offset, chunk.size)
            offset += chunk.size
        }
        return DecodedPcm(result, sampleRate, channels)
    }
}
