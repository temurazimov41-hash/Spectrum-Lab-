package com.example

import android.graphics.Bitmap
import com.example.audio.AnalysisConfig
import com.example.audio.AudioSourceMetadata
import com.example.audio.WindowType
import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import com.example.dsp.NoteAndHarmonicDetector
import com.example.dsp.Rt60Estimator
import com.example.dsp.RtaAnalyzer
import com.example.math.AcousticEventMarker
import com.example.math.AnomalyDetector
import com.example.math.PcaEngine
import com.example.math.VisualReportExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProAcousticFeaturesTest {

    private fun makeSineSamples(freqHz: Double, amp: Double, sampleRate: Int, length: Int, phaseOffset: Double = 0.0): FloatArray {
        return FloatArray(length) { i ->
            (amp * sin(2.0 * PI * freqHz * i / sampleRate + phaseOffset)).toFloat()
        }
    }

    private fun makeDummyFrame(
        index: Int,
        timestampMs: Long,
        rms: Float,
        centroidHz: Float = 1000f,
        mfccShift: Float = 0f
    ): AcousticFrame {
        val mfcc = FloatArray(13) { i -> (if (i == 0) -12f else 2f) + mfccShift }
        val fv = FloatArray(DspPipeline.FEATURE_DIM) { d ->
            when {
                d < 13 -> mfcc[d]
                d == 13 -> kotlin.math.ln(centroidHz.coerceAtLeast(10f))
                d == 14 -> 5.2f
                else -> 0.08f
            }
        }
        return AcousticFrame(
            index = index,
            timestampMs = timestampMs,
            rms = rms,
            rmsDb = (20.0 * kotlin.math.log10(rms.toDouble().coerceAtLeast(1e-6))).toFloat(),
            peakDb = (20.0 * kotlin.math.log10((rms * 1.414f).toDouble().coerceAtLeast(1e-6))).toFloat(),
            spectralCentroidHz = centroidHz,
            spectralSpreadHz = 350f,
            spectralFlux = 0.08f,
            dominantFreqHz = centroidHz,
            zeroCrossingRate = 0.04f,
            mfcc = mfcc,
            spectrumBands = FloatArray(96) { if (it in 30..40) 0.7f else 0.1f },
            waveformPreview = FloatArray(128) { sin(it * 0.25).toFloat() * rms },
            featureVector = fv,
            dbA = -18f,
            dbC = -17f,
            pitchHz = 440f,
            pitchConfidence = 0.92f
        )
    }

    @Test
    fun `rta analyzer peaks around 440Hz band and returns zero for silence`() {
        val sampleRate = 44100
        val fftSize = 2048
        val bins = fftSize / 2 + 1
        val power = DoubleArray(bins)
        val silence = RtaAnalyzer.computeBands(power, sampleRate, fftSize)
        assertEquals(RtaAnalyzer.BAND_COUNT, silence.size)
        assertTrue("Silence RTA bands should be near zero", silence.all { it <= 0.01f })

        val bin440 = (440.0 * fftSize / sampleRate).toInt()
        power[bin440] = 1.0
        val rta = RtaAnalyzer.computeBands(power, sampleRate, fftSize)
        val peakIdx = rta.indices.maxByOrNull { rta[it] } ?: -1
        val peakFreq = RtaAnalyzer.CENTER_FREQS_HZ[peakIdx]
        assertTrue("Expected peak near 400-500 Hz, got $peakFreq Hz", peakFreq in 380f..520f)
        assertTrue("Expected strong peak magnitude, got ${rta[peakIdx]}", rta[peakIdx] > 0.75f)
    }

    @Test
    fun `rt60 estimator recovers exponential decay and rejects flat signal`() {
        // Exponential energy decay of -30 dB/s corresponds to RT60 = 2.0 s
        val decayingFrames = (0..40).map { i ->
            val tSec = i * 0.05
            val dbDrop = -30.0 * tSec
            val amp = 0.8 * 10.0.pow(dbDrop / 20.0)
            makeDummyFrame(index = i, timestampMs = (tSec * 1000.0).toLong(), rms = amp.toFloat())
        }
        val decayResult = Rt60Estimator.estimate(decayingFrames)
        assertTrue("Expected valid RT60 for -30 dB/s decay: ${decayResult.message}", decayResult.isValid)
        assertTrue("Expected RT60 near 2.0s, got ${decayResult.rt60Seconds}", abs(decayResult.rt60Seconds - 2.0f) < 0.35f)
        assertTrue("Expected high R^2 fit, got ${decayResult.rSquared}", decayResult.rSquared > 0.95f)

        // Flat steady amplitude must honestly return isValid = false
        val flatFrames = (0..30).map { i ->
            makeDummyFrame(index = i, timestampMs = i * 50L, rms = 0.3f)
        }
        val flatResult = Rt60Estimator.estimate(flatFrames)
        assertFalse("Flat steady tone must not fabricate RT60", flatResult.isValid)
    }

    @Test
    fun `note and harmonic detector accurately identifies pitch cents and H2 THD`() {
        val a4 = NoteAndHarmonicDetector.freqToNote(440f)
        assertNotNull(a4)
        assertEquals("A4", a4!!.fullLabel)
        assertTrue("Expected ~0 cents deviation for 440Hz", abs(a4.centsDeviation) < 0.5f)

        val c4 = NoteAndHarmonicDetector.freqToNote(261.63f)
        assertNotNull(c4)
        assertEquals("C4", c4!!.fullLabel)
        assertTrue("Expected small cents deviation for C4", abs(c4.centsDeviation) < 2f)

        // Construct spectrum with fundamental at 440 Hz (1.0) and second harmonic at 880 Hz (0.316 ~ -10 dB)
        val sampleRate = 44100
        val fftSize = 2048
        val mag = FloatArray(fftSize / 2 + 1)
        val b1 = (440.0 * fftSize / sampleRate).toInt()
        val b2 = (880.0 * fftSize / sampleRate).toInt()
        mag[b1] = 1.0f
        mag[b2] = 0.316f
        val harm = NoteAndHarmonicDetector.analyzeHarmonics(440f, mag, sampleRate, fftSize)
        assertEquals(0f, harm.relativeDb[0], 0.01f)
        assertTrue("Expected H2 near -10 dB, got ${harm.relativeDb[1]}", harm.relativeDb[1] in -12f..-8f)
        assertTrue("Expected THD near 31.6%, got ${harm.thdPercent}%", harm.thdPercent in 25f..40f)
    }

    @Test
    fun `anomaly detector flags shifted centroid while keeping nominal frames clean`() {
        val baselineFrames = (0 until 16).map { i ->
            makeDummyFrame(index = i, timestampMs = i * 40L, rms = 0.25f, centroidHz = 500f + (i % 4) * 15f)
        }
        val baseline = AnomalyDetector.fitBaseline(1L, "Baseline Tone", baselineFrames)
        assertNotNull(baseline)

        val nominalAssessment = AnomalyDetector.evaluate(
            makeDummyFrame(index = 20, timestampMs = 800L, rms = 0.25f, centroidHz = 515f),
            baseline!!
        )
        assertFalse("Nominal frame should not trigger anomaly (z=${nominalAssessment.score})", nominalAssessment.isAnomaly)

        val shiftedFrame = makeDummyFrame(index = 21, timestampMs = 840L, rms = 0.25f, centroidHz = 6200f, mfccShift = 18f)
        val anomalyAssessment = AnomalyDetector.evaluate(shiftedFrame, baseline)
        assertTrue("Heavily shifted frame must trigger anomaly (z=${anomalyAssessment.score})", anomalyAssessment.isAnomaly)
        assertTrue("Top z-score should be significant", anomalyAssessment.topFeatureZ > 4f)
    }

    @Test
    fun `dsp pipeline populates rta bands and harmonics from real synthesized audio`() {
        val sampleRate = 44100
        val cfg = AnalysisConfig(sampleRate = sampleRate, fftSize = 2048, overlapRatio = 0.5f, windowType = WindowType.HANN)
        val pipeline = DspPipeline(cfg)
        val signal = makeSineSamples(440.0, 0.5, sampleRate, 2048).let { f ->
            val h2 = makeSineSamples(880.0, 0.2, sampleRate, 2048)
            FloatArray(2048) { i -> f[i] + h2[i] }
        }
        val frame = pipeline.processFrame(signal, frameIndex = 0, timestampMs = 0L)
        assertEquals(RtaAnalyzer.BAND_COUNT, frame.rtaBands.size)
        assertTrue("Expected positive energy in RTA bands", frame.rtaBands.maxOrNull() ?: 0f > 0.5f)
        assertEquals(NoteAndHarmonicDetector.HARMONIC_COUNT, frame.harmonicsDb.size)
        assertTrue("Expected detected THD for dual-harmonic wave, got ${frame.thdPercent}%", frame.thdPercent > 15f)
    }

    @Test
    fun `visual report exporter generates valid png and pdf outputs`() {
        val frames = (0..18).map { i ->
            val tSec = i * 0.05
            val amp = 0.6 * 10.0.pow((-25.0 * tSec) / 20.0)
            makeDummyFrame(index = i, timestampMs = (tSec * 1000).toLong(), rms = amp.toFloat(), centroidHz = 440f + i * 90f)
        }
        val manifold = PcaEngine.computeManifold(frames, version = 1L, clusterCount = 2)
        val gram = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        val meta = AudioSourceMetadata("MICROPHONE", "UnitTest Capture", 44100, 1, 950L)
        val cfg = AnalysisConfig(sampleRate = 44100, fftSize = 2048, overlapRatio = 0.5f, windowType = WindowType.HANN)
        val markers = listOf(AcousticEventMarker(1L, 200L, "Clap"))

        val pngOut = ByteArrayOutputStream()
        VisualReportExporter.writePng(pngOut, "Test Report", meta, cfg, frames, manifold, gram, 90f, markers)
        val pngBytes = pngOut.toByteArray()
        assertTrue("PNG report should be substantial, got ${pngBytes.size} bytes", pngBytes.size > 10_000)
        // PNG magic bytes: 0x89 0x50 0x4E 0x47
        assertEquals(0x89.toByte(), pngBytes[0])
        assertEquals('P'.code.toByte(), pngBytes[1])
        assertEquals('N'.code.toByte(), pngBytes[2])
        assertEquals('G'.code.toByte(), pngBytes[3])

        val pdfOut = ByteArrayOutputStream()
        VisualReportExporter.writePdf(pdfOut, "Test Report", meta, cfg, frames, manifold, gram, 90f, markers)
        val pdfBytes = pdfOut.toByteArray()
        assertTrue("PDF report should be non-empty, got ${pdfBytes.size} bytes", pdfBytes.size > 1_000)
        val pdfHeader = String(pdfBytes, 0, minOf(5, pdfBytes.size), Charsets.US_ASCII)
        assertEquals("%PDF-", pdfHeader)
        gram.recycle()
    }
}
