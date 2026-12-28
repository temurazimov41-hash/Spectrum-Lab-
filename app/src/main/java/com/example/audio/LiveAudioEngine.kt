package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Real-time AudioRecord capture engine with sliding ring-buffer overlap processing.
 * All audio reading and FFT/MFCC computation runs off the main thread on Dispatchers.Default.
 */
class LiveAudioEngine(
    private val scope: CoroutineScope,
    private val onFrame: (AcousticFrame) -> Unit,
    private val onError: (String) -> Unit
) {
    private val configRef = AtomicReference(AnalysisConfig())
    private val paused = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private val captureNoiseRequested = AtomicBoolean(false)
    private val clearNoiseRequested = AtomicBoolean(false)
    private val gateThresholdDbRef = AtomicReference(-96f)
    private val frameCounter = AtomicInteger(0)
    private var sessionStartMs: Long = 0L
    private var captureJob: Job? = null
    private var onNoiseFloorCaptured: ((Boolean) -> Unit)? = null

    fun setNoiseFloorCallback(cb: (Boolean) -> Unit) {
        onNoiseFloorCaptured = cb
    }

    fun requestCaptureNoiseFloor() {
        captureNoiseRequested.set(true)
    }

    fun clearNoiseFloor() {
        clearNoiseRequested.set(true)
    }

    fun setGateThresholdDb(thresholdDb: Float) {
        gateThresholdDbRef.set(thresholdDb.coerceIn(-96f, -12f))
    }

    fun updateConfig(config: AnalysisConfig) {
        configRef.set(config)
    }

    fun start(config: AnalysisConfig) {
        if (running.getAndSet(true)) {
            configRef.set(config)
            paused.set(false)
            return
        }
        configRef.set(config)
        paused.set(false)
        frameCounter.set(0)
        sessionStartMs = System.currentTimeMillis()

        captureJob = scope.launch(Dispatchers.Default) {
            runCaptureLoop()
        }
    }

    fun pause() {
        paused.set(true)
    }

    fun resume() {
        paused.set(false)
    }

    fun stop() {
        running.set(false)
        paused.set(false)
        captureJob?.cancel()
        captureJob = null
    }

    @SuppressLint("MissingPermission")
    private fun runCaptureLoop() {
        var currentConfig = configRef.get()
        val sampleRate = currentConfig.sampleRate
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            running.set(false)
            onError("Hardware audio buffer unavailable for ${sampleRate}Hz.")
            return
        }

        val bufferBytes = maxOf(minBuf * 2, 8192)
        val recorder = try {
            createRecorder(sampleRate, bufferBytes)
        } catch (se: SecurityException) {
            running.set(false)
            onError("Microphone permission denied.")
            return
        } catch (t: Throwable) {
            running.set(false)
            onError("Failed to initialize AudioRecord: ${t.message ?: "unknown error"}")
            return
        }

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            running.set(false)
            onError("Microphone hardware failed to initialize.")
            return
        }

        val pipeline = DspPipeline(currentConfig)
        val shortReadBuf = ShortArray(minOf(bufferBytes / 2, 1024))
        val ringCapacity = 8192
        val ringBuffer = FloatArray(ringCapacity)
        var ringWrite = 0
        var samplesSinceLastHop = 0
        var totalSamplesFilled = 0
        var frameBuf = FloatArray(currentConfig.fftSize)

        try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                onError("Could not enter recording state. Check microphone availability.")
                return
            }

            while (running.get() && scope.isActive) {
                val latestConfig = configRef.get()
                if (latestConfig != currentConfig) {
                    currentConfig = latestConfig
                    pipeline.reconfigure(currentConfig)
                    frameBuf = FloatArray(currentConfig.fftSize)
                    samplesSinceLastHop = 0
                }

                val readCount = recorder.read(shortReadBuf, 0, shortReadBuf.size)
                if (readCount < 0) {
                    onError("AudioRecord read error code $readCount.")
                    break
                }
                if (readCount == 0) continue

                if (paused.get()) {
                    // Drain buffer while paused without emitting frames
                    continue
                }

                val fftSize = currentConfig.fftSize
                val hopSize = currentConfig.hopSize

                for (i in 0 until readCount) {
                    ringBuffer[ringWrite] = shortReadBuf[i] / 32768f
                    ringWrite = (ringWrite + 1) and (ringCapacity - 1)
                    if (totalSamplesFilled < ringCapacity) totalSamplesFilled++
                    samplesSinceLastHop++

                    if (totalSamplesFilled >= fftSize && samplesSinceLastHop >= hopSize) {
                        samplesSinceLastHop = 0
                        val start = (ringWrite - fftSize + ringCapacity) and (ringCapacity - 1)
                        for (j in 0 until fftSize) {
                            frameBuf[j] = ringBuffer[(start + j) and (ringCapacity - 1)]
                        }
                        val idx = frameCounter.getAndIncrement()
                        val ts = System.currentTimeMillis() - sessionStartMs
                        if (clearNoiseRequested.getAndSet(false)) {
                            pipeline.setNoiseFloorProfile(null)
                            onNoiseFloorCaptured?.invoke(false)
                        }
                        val frame = pipeline.processFrame(frameBuf, idx, ts)
                        if (captureNoiseRequested.getAndSet(false)) {
                            pipeline.setNoiseFloorProfile(pipeline.captureCurrentMagnitudeSnapshot())
                            onNoiseFloorCaptured?.invoke(true)
                        }
                        val gateDb = gateThresholdDbRef.get()
                        if (gateDb <= -90f || frame.rmsDb >= gateDb) {
                            onFrame(frame)
                        }
                    }
                }
            }
        } catch (_: CancellationException) {
            // Normal stop
        } catch (t: Throwable) {
            onError("Audio capture interrupted: ${t.message ?: "unknown error"}")
        } finally {
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (_: Throwable) {
            }
            recorder.release()
            running.set(false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        )
        for (source in sources) {
            val rec = try {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            } catch (_: Throwable) {
                null
            }
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            rec?.release()
        }
        return null
    }
}
