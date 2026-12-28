package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random

enum class GeneratorMode(val label: String) {
    SINE("SINE"),
    SWEEP("SWEEP"),
    PINK("PINK"),
    WHITE("WHITE")
}

/**
 * Real-time acoustic calibration signal generator outputting Sine, Log Sweep (20Hz-16kHz),
 * Pink Noise (Voss-McCartney 7-pole approximation), or White Noise via AudioTrack.
 */
class SignalGenerator(
    private val scope: CoroutineScope,
    private val onStateChanged: (Boolean) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val modeRef = AtomicReference(GeneratorMode.SINE)
    private val freqRef = AtomicReference(440f)
    private val gainRef = AtomicReference(0.28f)
    private var job: Job? = null

    fun setMode(mode: GeneratorMode) = modeRef.set(mode)
    fun setFrequency(hz: Float) = freqRef.set(hz.coerceIn(40f, 14000f))
    fun setGain(gain: Float) = gainRef.set(gain.coerceIn(0.02f, 0.7f))

    fun start(mode: GeneratorMode, frequencyHz: Float, gain: Float = 0.28f) {
        modeRef.set(mode)
        freqRef.set(frequencyHz.coerceIn(40f, 14000f))
        gainRef.set(gain.coerceIn(0.02f, 0.7f))
        if (running.getAndSet(true)) return
        onStateChanged(true)
        job = scope.launch(Dispatchers.Default) {
            runLoop()
        }
    }

    fun stop() {
        running.set(false)
        job?.cancel()
        job = null
        onStateChanged(false)
    }

    private fun runLoop() {
        val sampleRate = 44100
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Throwable) {
            running.set(false)
            onStateChanged(false)
            return
        }

        val chunkSize = 1024
        val pcm = ShortArray(chunkSize)
        var phase = 0.0
        var sweepPos = 0L
        val sweepDurationSamples = (sampleRate * 4.0).toLong() // 4-second repeating log sweep
        val fStart = 30.0
        val fEnd = 14000.0
        val logSpan = ln(fEnd / fStart)

        // Paul Kellet pink noise filter state
        var b0 = 0.0; var b1 = 0.0; var b2 = 0.0; var b3 = 0.0; var b4 = 0.0; var b5 = 0.0; var b6 = 0.0

        try {
            track.play()
            while (running.get() && scope.isActive) {
                val mode = modeRef.get()
                val targetFreq = freqRef.get().toDouble()
                val gain = gainRef.get().toDouble()

                for (i in 0 until chunkSize) {
                    val sample = when (mode) {
                        GeneratorMode.SINE -> {
                            val s = sin(phase)
                            phase += 2.0 * PI * targetFreq / sampleRate
                            if (phase > 2.0 * PI) phase -= 2.0 * PI
                            s
                        }
                        GeneratorMode.SWEEP -> {
                            val t = (sweepPos % sweepDurationSamples).toDouble() / sweepDurationSamples
                            val instFreq = fStart * exp(logSpan * t)
                            val s = sin(phase)
                            phase += 2.0 * PI * instFreq / sampleRate
                            if (phase > 2.0 * PI) phase -= 2.0 * PI
                            sweepPos++
                            s
                        }
                        GeneratorMode.WHITE -> Random.nextDouble(-1.0, 1.0)
                        GeneratorMode.PINK -> {
                            val white = Random.nextDouble(-1.0, 1.0)
                            b0 = 0.99886 * b0 + white * 0.0555179
                            b1 = 0.99332 * b1 + white * 0.0750759
                            b2 = 0.96900 * b2 + white * 0.1538520
                            b3 = 0.86650 * b3 + white * 0.3104856
                            b4 = 0.55000 * b4 + white * 0.5329522
                            b5 = -0.7616 * b5 - white * 0.0168980
                            val pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362) * 0.11
                            b6 = white * 0.115926
                            pink.coerceIn(-1.0, 1.0)
                        }
                    }
                    pcm[i] = (sample * gain * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                }
                track.write(pcm, 0, chunkSize)
            }
        } catch (_: CancellationException) {
            // Normal stop
        } finally {
            try {
                track.pause()
                track.flush()
                track.stop()
            } catch (_: Throwable) {
            }
            track.release()
            running.set(false)
            onStateChanged(false)
        }
    }
}
