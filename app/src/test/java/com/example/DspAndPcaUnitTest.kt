package com.example

import com.example.audio.AnalysisConfig
import com.example.audio.WindowType
import com.example.dsp.DspPipeline
import com.example.math.PcaEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class DspAndPcaUnitTest {

    @Test
    fun fftDetects440HzAnd2000HzPureTones() {
        val sampleRate = 44100
        val fftSize = 2048
        val config = AnalysisConfig(sampleRate = sampleRate, fftSize = fftSize, windowType = WindowType.HANN)
        val pipeline = DspPipeline(config)

        val tone440 = FloatArray(fftSize) { i ->
            (0.5 * sin(2.0 * PI * 440.0 * i / sampleRate)).toFloat()
        }
        val frame440 = pipeline.processFrame(tone440, 0, 0L)
        assertEquals(440f, frame440.dominantFreqHz, 12f)
        assertTrue("Centroid should sit near 440 Hz, got ${frame440.spectralCentroidHz}",
            frame440.spectralCentroidHz in 400f..500f)

        val tone2k = FloatArray(fftSize) { i ->
            (0.5 * sin(2.0 * PI * 2000.0 * i / sampleRate)).toFloat()
        }
        val frame2k = pipeline.processFrame(tone2k, 1, 50L)
        assertEquals(2000f, frame2k.dominantFreqHz, 15f)
        assertTrue("Spectral flux must spike on tone transition", frame2k.spectralFlux > 0.1f)
    }

    @Test
    fun pcaSeparatesDistinctFrequencyClusters() {
        val sampleRate = 44100
        val fftSize = 1024
        val pipeline = DspPipeline(AnalysisConfig(sampleRate, fftSize, 0.5f, WindowType.HANN))

        val frames = ArrayList<com.example.dsp.AcousticFrame>()
        val freqs = listOf(220.0, 240.0, 230.0, 250.0, 3200.0, 3400.0, 3300.0, 3500.0)
        freqs.forEachIndexed { idx, hz ->
            val buf = FloatArray(fftSize) { i ->
                (0.6 * sin(2.0 * PI * hz * i / sampleRate)).toFloat()
            }
            frames.add(pipeline.processFrame(buf, idx, idx * 25L))
        }

        val manifold = PcaEngine.computeManifold(frames, version = 1L)
        assertEquals(8, manifold.nodes.size)
        assertTrue("Top 3 PCs should capture >85% variance for 2 pure-tone clusters",
            manifold.cumulativeExplainedPercent > 85f)

        val lowClusterPc1 = manifold.nodes.take(4).map { it.x }.average()
        val highClusterPc1 = manifold.nodes.drop(4).map { it.x }.average()
        assertTrue("Low and high frequency clusters must separate along PC1",
            kotlin.math.abs(lowClusterPc1 - highClusterPc1) > 0.8)
    }

    @Test
    fun exportsCompleteMathematicalModelAsTxtAndCsv() {
        val sampleRate = 44100
        val fftSize = 1024
        val config = AnalysisConfig(sampleRate, fftSize, 0.5f, WindowType.HANN)
        val pipeline = DspPipeline(config)
        val frames = listOf(440.0, 880.0, 1320.0, 660.0).mapIndexed { idx, hz ->
            pipeline.processFrame(
                FloatArray(fftSize) { i -> (0.5 * sin(2.0 * PI * hz * i / sampleRate)).toFloat() },
                idx,
                idx * 30L
            )
        }
        val manifold = PcaEngine.computeManifold(frames, version = 1L)
        assertTrue("PcaModelParameters must be fitted", manifold.pcaModel != null)
        assertEquals(16, manifold.pcaModel!!.basisPc1.size)

        val meta = com.example.audio.AudioSourceMetadata("MICROPHONE", "UnitTest", sampleRate, 1, 120L)
        val txt = com.example.math.AcousticModelExporter.export(
            format = com.example.math.ModelExportFormat.TXT,
            title = "Harmonic Test",
            notes = "Verify model export",
            metadata = meta,
            config = config,
            frames = frames,
            manifold = manifold,
            includeFrameVectors = true
        )
        assertTrue(txt.contains("MATHEMATICAL TRANSFORMATION MODEL"))
        assertTrue(txt.contains("Eigenvalues"))
        assertTrue(txt.contains("mfcc_1"))
        assertTrue(txt.contains("Dominant Spectral Bands"))

        val csv = com.example.math.AcousticModelExporter.export(
            format = com.example.math.ModelExportFormat.CSV,
            title = "Harmonic Test",
            notes = "",
            metadata = meta,
            config = config,
            frames = frames,
            manifold = manifold,
            includeFrameVectors = true
        )
        assertTrue(csv.contains("frame_index,timestamp_ms,rms_db,db_a,db_c,peak_db,crest_db,centroid_hz"))
        assertTrue(csv.lines().count { it.isNotBlank() && !it.startsWith("#") } == 5)

        val py = com.example.math.AcousticModelExporter.export(
            format = com.example.math.ModelExportFormat.PYTHON,
            title = "Harmonic Test",
            notes = "NumPy test",
            metadata = meta,
            config = config,
            frames = frames,
            manifold = manifold,
            includeFrameVectors = true,
            splOffsetDb = 94f,
            markers = listOf(com.example.math.AcousticEventMarker(1L, 30L, "Onset"))
        )
        assertTrue(py.contains("BASIS_W"))
        assertTrue(py.contains("project_acoustic_vector"))
        assertTrue(py.contains("MANIFOLD_XYZ"))
    }

    @Test
    fun proDescriptorsWeightingAndPitchDetectorWorkAccurately() {
        val sampleRate = 44100
        val fftSize = 2048
        val config = AnalysisConfig(sampleRate, fftSize, 0.5f, WindowType.HANN)
        val pipeline = DspPipeline(config)

        val sine440 = FloatArray(fftSize) { i ->
            (0.6 * sin(2.0 * PI * 440.0 * i / sampleRate)).toFloat()
        }
        val sineFrame = pipeline.processFrame(sine440, 0, 0L)
        assertTrue("Pure sine spectral flatness should be near 0, got ${sineFrame.spectralFlatness}",
            sineFrame.spectralFlatness < 0.05f)
        assertTrue("Sine crest factor should be ~3 dB, got ${sineFrame.crestFactorDb}",
            sineFrame.crestFactorDb in 1.5f..5.0f)
        assertTrue("Rolloff85 should sit near 440 Hz, got ${sineFrame.spectralRolloff85Hz}",
            sineFrame.spectralRolloff85Hz in 380f..540f)
        assertEquals("YIN pitch detector should lock onto 440 Hz", 440f, sineFrame.pitchHz, 8f)
        assertTrue("Pitch confidence should be high for pure sine", sineFrame.pitchConfidence > 0.7f)

        val rng = kotlin.random.Random(42)
        val noise = FloatArray(fftSize) { rng.nextFloat() * 0.6f - 0.3f }
        val noiseFrame = pipeline.processFrame(noise, 1, 50L)
        assertTrue("White noise flatness should exceed 0.35, got ${noiseFrame.spectralFlatness}",
            noiseFrame.spectralFlatness > 0.35f)

        val a100 = com.example.dsp.AcousticWeighting.aWeightGainSq(100.0)
        val a1000 = com.example.dsp.AcousticWeighting.aWeightGainSq(1000.0)
        assertTrue("IEC A-weighting must strongly attenuate 100 Hz vs 1 kHz", a100 < a1000 * 0.05)
    }

    @Test
    fun kMeansClusteringAndSimilarityMetricsProduceValidScores() {
        val sampleRate = 44100
        val fftSize = 1024
        val pipeline = DspPipeline(AnalysisConfig(sampleRate, fftSize, 0.5f, WindowType.HANN))
        val freqs = listOf(220.0, 230.0, 240.0, 250.0, 3500.0, 3600.0, 3700.0, 3800.0)
        val frames = freqs.mapIndexed { idx, hz ->
            pipeline.processFrame(
                FloatArray(fftSize) { i -> (0.55 * sin(2.0 * PI * hz * i / sampleRate)).toFloat() },
                idx,
                idx * 25L
            )
        }
        val manifold = PcaEngine.computeManifold(frames, version = 2L, clusterCount = 2)
        val clustering = manifold.clustering
        assertTrue("Clustering result should be computed", clustering != null)
        assertEquals(2, clustering!!.summaries.size)
        assertTrue("Two distinct pure-tone clusters should have high silhouette > 0.6, got ${clustering.silhouetteScore}",
            clustering.silhouetteScore > 0.6f)

        val vA = floatArrayOf(-10f, 5f, -2f, 1f)
        val vB = floatArrayOf(-10f, 5f, -2f, 1f)
        val vC = floatArrayOf(8f, -6f, 4f, -3f)
        val same = com.example.math.SimilarityMetrics.compare(vA, 440f, vB, 440f)
        assertEquals(100f, same.cosineSimilarityPercent, 0.01f)
        assertEquals(0f, same.euclideanMfccDistance, 0.001f)
        assertEquals(1f, same.spectralRatio, 0.001f)

        val diff = com.example.math.SimilarityMetrics.compare(vA, 440f, vC, 880f)
        assertTrue("Opposing vectors must score well below 50% similarity", diff.cosineSimilarityPercent < 30f)
        assertTrue("Euclidean distance must be positive", diff.euclideanMfccDistance > 5f)
        assertEquals(2f, diff.spectralRatio, 0.001f)
    }
}
