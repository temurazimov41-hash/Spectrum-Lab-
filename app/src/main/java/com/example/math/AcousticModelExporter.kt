package com.example.math

import com.example.audio.AnalysisConfig
import com.example.audio.AudioSourceMetadata
import com.example.dsp.AcousticFrame
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

enum class ModelExportFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val description: String
) {
    TXT(
        extension = "txt",
        mimeType = "text/plain",
        label = "TXT REPORT",
        description = "Readable mathematical model, formulas, PCA matrix, metrics & frames"
    ),
    JSON(
        extension = "json",
        mimeType = "application/json",
        label = "JSON MODEL",
        description = "Re-importable structured schema for Python, MATLAB & ML pipelines"
    ),
    PYTHON(
        extension = "py",
        mimeType = "text/x-python",
        label = "PYTHON SCRIPT",
        description = "Ready-to-run NumPy script pre-loaded with exact PCA basis & stats"
    ),
    CSV(
        extension = "csv",
        mimeType = "text/csv",
        label = "CSV TABLE",
        description = "Spreadsheet-ready per-frame DSP, dBA/dBC, pitch, PCA & MFCC data"
    )
}

/**
 * Generates mathematically complete export documents (.txt, .json, .py, .csv) describing
 * the acoustic model derived from real audio frames (live capture or imported files).
 */
object AcousticModelExporter {

    private data class SummaryStats(
        val mean: Float,
        val std: Float,
        val min: Float,
        val max: Float
    )

    fun export(
        format: ModelExportFormat,
        title: String,
        notes: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        includeFrameVectors: Boolean = true,
        splOffsetDb: Float = 94f,
        markers: List<AcousticEventMarker> = emptyList()
    ): String {
        val effectiveManifold = if (manifold.pcaModel == null && frames.size >= 2) {
            PcaEngine.computeManifold(frames, version = manifold.version, useStoredPcaIfPresent = false)
        } else {
            manifold
        }

        return when (format) {
            ModelExportFormat.TXT -> buildTextReport(
                title = title,
                notes = notes,
                metadata = metadata,
                config = config,
                frames = frames,
                manifold = effectiveManifold,
                includeFrames = includeFrameVectors,
                splOffsetDb = splOffsetDb,
                markers = markers
            )
            ModelExportFormat.JSON -> buildJsonModel(
                title = title,
                notes = notes,
                metadata = metadata,
                config = config,
                frames = frames,
                manifold = effectiveManifold,
                includeFrames = includeFrameVectors,
                splOffsetDb = splOffsetDb,
                markers = markers
            )
            ModelExportFormat.PYTHON -> buildPythonScript(
                title = title,
                metadata = metadata,
                config = config,
                frames = frames,
                manifold = effectiveManifold
            )
            ModelExportFormat.CSV -> buildCsvTable(
                title = title,
                metadata = metadata,
                config = config,
                frames = frames,
                manifold = effectiveManifold
            )
        }
    }

    private fun buildTextReport(
        title: String,
        notes: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        includeFrames: Boolean,
        splOffsetDb: Float,
        markers: List<AcousticEventMarker>
    ): String {
        val sb = StringBuilder(frames.size * 150 + 4600)
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).format(Date())
        val freqRes = config.sampleRate.toFloat() / config.fftSize.toFloat()
        val durationMs = if (frames.size >= 2) {
            (frames.last().timestampMs - frames.first().timestampMs).coerceAtLeast(metadata.durationMs)
        } else metadata.durationMs

        sb.appendLine("========================================================================")
        sb.appendLine("  SONIC MANIFOLD AI — MATHEMATICAL MODEL OF ANALYZED SOUND")
        sb.appendLine("========================================================================")
        sb.appendLine("Exported        : $ts")
        sb.appendLine("Model Title     : $title")
        if (notes.isNotBlank()) sb.appendLine("Notes           : $notes")
        sb.appendLine()

        sb.appendLine("[1] SIGNAL & ACQUISITION PARAMETERS")
        sb.appendLine("------------------------------------------------------------------------")
        sb.appendLine("Source Type     : ${metadata.sourceType}")
        sb.appendLine("Source Name     : ${metadata.sourceName}")
        sb.appendLine("Sample Rate     : ${config.sampleRate} Hz (Nyquist: ${config.sampleRate / 2} Hz)")
        sb.appendLine("FFT Size (N)    : ${config.fftSize} samples (Δf = ${f(freqRes, 2)} Hz/bin)")
        sb.appendLine("Window Function : ${config.windowType.label}")
        sb.appendLine("Overlap Ratio   : ${f(config.overlapRatio * 100f, 1)}% (hop = ${config.hopSize} samples, ${f(config.hopDurationMs, 2)} ms)")
        sb.appendLine("SPL Cal Offset  : +${f(splOffsetDb, 1)} dB (est. dB SPL = dBFS + offset)")
        sb.appendLine("Analyzed Frames : ${frames.size}")
        sb.appendLine("Duration        : ${f(durationMs / 1000f, 3)} s ($durationMs ms)")
        sb.appendLine()

        sb.appendLine("[2] GLOBAL ACOUSTIC DESCRIPTORS (μ ± σ  [min .. max])")
        sb.appendLine("------------------------------------------------------------------------")
        sb.appendLine("RMS Level       : ${fmtStats(stats(frames) { it.rmsDb }, 2, "dBFS")}")
        sb.appendLine("A-Weighted      : ${fmtStats(stats(frames) { it.dbA }, 2, "dBA-FS")}")
        sb.appendLine("C-Weighted      : ${fmtStats(stats(frames) { it.dbC }, 2, "dBC-FS")}")
        sb.appendLine("Est. SPL (A)    : ${fmtStats(stats(frames) { it.dbA + splOffsetDb }, 1, "dBA SPL")}")
        sb.appendLine("Peak Level      : ${fmtStats(stats(frames) { it.peakDb }, 2, "dBFS")}")
        sb.appendLine("Crest Factor    : ${fmtStats(stats(frames) { it.crestFactorDb }, 2, "dB")}")
        sb.appendLine("Centroid (fc)   : ${fmtStats(stats(frames) { it.spectralCentroidHz }, 2, "Hz")}")
        sb.appendLine("Spread (BW)     : ${fmtStats(stats(frames) { it.spectralSpreadHz }, 2, "Hz")}")
        sb.appendLine("Rolloff (85%)   : ${fmtStats(stats(frames) { it.spectralRolloff85Hz }, 2, "Hz")}")
        sb.appendLine("Flatness (Wiener): ${fmtStats(stats(frames) { it.spectralFlatness }, 4, "0..1")}")
        sb.appendLine("Spectral Flux   : ${fmtStats(stats(frames) { it.spectralFlux }, 5, "L2")}")
        sb.appendLine("ΔMFCC Velocity  : ${fmtStats(stats(frames) { it.deltaMfccNorm }, 4, "L2")}")
        sb.appendLine("Dominant Freq   : ${fmtStats(stats(frames) { it.dominantFreqHz }, 2, "Hz")}")
        val voicedFrames = frames.filter { it.pitchHz > 0f && it.pitchConfidence >= 0.45f }
        if (voicedFrames.isNotEmpty()) {
            sb.appendLine("Pitch F0 (YIN)  : ${fmtStats(stats(voicedFrames) { it.pitchHz }, 2, "Hz")} (${voicedFrames.size}/${frames.size} voiced)")
        }
        sb.appendLine("Zero-Cross Rate : ${fmtStats(stats(frames) { it.zeroCrossingRate }, 5, "ratio")}")
        sb.appendLine()

        sb.appendLine("[3] CEPSTRAL FEATURE MODEL — MFCC (13 coefficients, 26 Mel filters)")
        sb.appendLine("------------------------------------------------------------------------")
        sb.appendLine("Coeff   Mean (μ)     Std (σ)      Min          Max")
        for (c in 0 until 13) {
            val s = stats(frames) { it.mfcc.getOrElse(c) { 0f } }
            sb.appendLine(
                String.format(
                    Locale.US,
                    "C%-2d     %+10.4f   %10.4f   %+10.4f   %+10.4f",
                    c + 1, s.mean, s.std, s.min, s.max
                )
            )
        }
        sb.appendLine()

        sb.appendLine("[4] MATHEMATICAL TRANSFORMATION MODEL (16D -> 3D PCA MANIFOLD)")
        sb.appendLine("------------------------------------------------------------------------")
        sb.appendLine("Feature Vector x ∈ R^16 = [MFCC_1..13, ln(1 + fc), ln(1 + BW), Flux]")
        sb.appendLine("Standardization        : z_d = (x_d - μ_d) / σ_d")
        sb.appendLine("3D Projection          : p = scale · W^T · z,   W = [v1, v2, v3] ∈ R^(16×3)")
        sb.appendLine("Explained Variance     : PC1 = ${f(manifold.explainedVar1 * 100f, 2)}%  |  " +
            "PC2 = ${f(manifold.explainedVar2 * 100f, 2)}%  |  " +
            "PC3 = ${f(manifold.explainedVar3 * 100f, 2)}%  |  " +
            "Cumulative = ${f(manifold.cumulativeExplainedPercent, 2)}%")

        manifold.pcaModel?.let { pca ->
            sb.appendLine("Projection Scale       : ${f(pca.projectionScale, 6)}")
            sb.appendLine()
            sb.appendLine("Dimension  Feature                    Mean(μ)      Std(σ)       PC1(v1)      PC2(v2)      PC3(v3)")
            for (d in pca.featureNames.indices) {
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "%-2d         %-24s   %+10.4f   %10.4f   %+10.5f   %+10.5f   %+10.5f",
                        d,
                        pca.featureNames[d],
                        pca.means[d],
                        pca.stds[d],
                        pca.basisPc1[d],
                        pca.basisPc2[d],
                        pca.basisPc3[d]
                    )
                )
            }
            sb.appendLine()
            sb.appendLine("Eigenvalues (λ_1..λ_16):")
            sb.appendLine(pca.eigenValues.joinToString(", ") { String.format(Locale.US, "%.5f", it) })
        }
        sb.appendLine()

        sb.appendLine("[5] MANIFOLD TOPOLOGY, CLUSTERS & HARMONIC SUMMARY")
        sb.appendLine("------------------------------------------------------------------------")
        val trajCount = manifold.edges.count { it.isTrajectory }
        val simEdges = manifold.edges.filter { !it.isTrajectory }
        val meanSim = if (simEdges.isNotEmpty()) simEdges.map { it.weight }.average().toFloat() else 0f
        sb.appendLine("Nodes                  : ${manifold.nodes.size}")
        sb.appendLine("Trajectory Edges       : $trajCount")
        sb.appendLine("Acoustic k-NN Edges    : ${simEdges.size} (mean similarity = ${f(meanSim, 4)})")
        manifold.clustering?.let { cl ->
            sb.appendLine("k-Means++ Clusters     : ${cl.summaries.size} (Silhouette Score = ${f(cl.silhouetteScore, 4)})")
            cl.summaries.forEach { s ->
                sb.appendLine("  Cluster ${s.id + 1}: ${s.count} frames, mean centroid ${f(s.meanCentroidHz, 1)} Hz")
            }
        }
        val topBands = computeTopSpectralBands(frames, config.sampleRate)
        if (topBands.isNotEmpty()) {
            sb.appendLine("Dominant Spectral Bands: " + topBands.joinToString(" | ") { (hz, energy) ->
                "${f(hz, 0)} Hz (${f(energy * 100f, 1)}%)"
            })
        }
        if (markers.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Event Markers (${markers.size}):")
            markers.forEach { m ->
                sb.appendLine("  [${f(m.timestampMs / 1000f, 2)} s] ${m.label}")
            }
        }
        sb.appendLine()

        if (includeFrames && frames.isNotEmpty()) {
            sb.appendLine("[6] FRAME-LEVEL ACOUSTIC & MANIFOLD VECTORS (${frames.size} frames)")
            sb.appendLine("------------------------------------------------------------------------")
            sb.appendLine("idx,t_ms,rms_db,dba,dbc,crest_db,centroid_hz,spread_hz,rolloff85_hz,flatness,flux,pitch_hz,pc1_x,pc2_y,pc3_z,mfcc_1..13")
            val nodeByIdx = manifold.nodes.associateBy { it.index }
            frames.forEachIndexed { idx, frame ->
                val node = nodeByIdx[idx]
                val mfccStr = frame.mfcc.joinToString(";") { f(it, 3) }
                sb.append(frame.index).append(',')
                    .append(frame.timestampMs).append(',')
                    .append(f(frame.rmsDb, 2)).append(',')
                    .append(f(frame.dbA, 2)).append(',')
                    .append(f(frame.dbC, 2)).append(',')
                    .append(f(frame.crestFactorDb, 2)).append(',')
                    .append(f(frame.spectralCentroidHz, 1)).append(',')
                    .append(f(frame.spectralSpreadHz, 1)).append(',')
                    .append(f(frame.spectralRolloff85Hz, 1)).append(',')
                    .append(f(frame.spectralFlatness, 4)).append(',')
                    .append(f(frame.spectralFlux, 4)).append(',')
                    .append(f(frame.pitchHz, 1)).append(',')
                    .append(f(node?.x ?: frame.pcaX, 4)).append(',')
                    .append(f(node?.y ?: frame.pcaY, 4)).append(',')
                    .append(f(node?.z ?: frame.pcaZ, 4)).append(',')
                    .appendLine(mfccStr)
            }
        }
        sb.appendLine("========================================================================")
        sb.appendLine("END OF MATHEMATICAL SOUND MODEL")
        sb.appendLine("========================================================================")
        return sb.toString()
    }

    private fun buildJsonModel(
        title: String,
        notes: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        includeFrames: Boolean,
        splOffsetDb: Float,
        markers: List<AcousticEventMarker>
    ): String {
        val root = JSONObject()
        root.put("schema", "sonic_manifold_acoustic_model")
        root.put("schema_version", "1.1")
        root.put("title", title)
        root.put("notes", notes)
        root.put("exported_at_ms", System.currentTimeMillis())

        root.put("acquisition", JSONObject().apply {
            put("source_type", metadata.sourceType)
            put("source_name", metadata.sourceName)
            put("sample_rate_hz", config.sampleRate)
            put("nyquist_hz", config.sampleRate / 2.0)
            put("fft_size", config.fftSize)
            put("freq_resolution_hz", roundD(config.sampleRate.toDouble() / config.fftSize.toDouble(), 4))
            put("window_function", config.windowType.name)
            put("overlap_ratio", roundD(config.overlapRatio.toDouble(), 4))
            put("hop_size", config.hopSize)
            put("spl_offset_db", roundD(splOffsetDb.toDouble(), 2))
            put("frame_count", frames.size)
            put("duration_ms", if (frames.size >= 2) (frames.last().timestampMs - frames.first().timestampMs).coerceAtLeast(metadata.durationMs) else metadata.durationMs)
        })

        root.put("global_statistics", JSONObject().apply {
            put("rms_db", statsJson(stats(frames) { it.rmsDb }))
            put("db_a", statsJson(stats(frames) { it.dbA }))
            put("db_c", statsJson(stats(frames) { it.dbC }))
            put("peak_db", statsJson(stats(frames) { it.peakDb }))
            put("crest_factor_db", statsJson(stats(frames) { it.crestFactorDb }))
            put("spectral_centroid_hz", statsJson(stats(frames) { it.spectralCentroidHz }))
            put("spectral_spread_hz", statsJson(stats(frames) { it.spectralSpreadHz }))
            put("spectral_rolloff85_hz", statsJson(stats(frames) { it.spectralRolloff85Hz }))
            put("spectral_flatness", statsJson(stats(frames) { it.spectralFlatness }))
            put("spectral_flux", statsJson(stats(frames) { it.spectralFlux }))
            put("delta_mfcc_norm", statsJson(stats(frames) { it.deltaMfccNorm }))
            put("dominant_freq_hz", statsJson(stats(frames) { it.dominantFreqHz }))
            put("zero_crossing_rate", statsJson(stats(frames) { it.zeroCrossingRate }))
        })

        val mfccStatsArr = JSONArray()
        for (c in 0 until 13) {
            val s = stats(frames) { it.mfcc.getOrElse(c) { 0f } }
            mfccStatsArr.put(statsJson(s).apply { put("coefficient", c + 1) })
        }
        root.put("mfcc_statistics", mfccStatsArr)

        root.put("pca_model", JSONObject().apply {
            put("explained_variance_ratio", JSONArray().apply {
                put(roundD(manifold.explainedVar1.toDouble(), 6))
                put(roundD(manifold.explainedVar2.toDouble(), 6))
                put(roundD(manifold.explainedVar3.toDouble(), 6))
            })
            put("cumulative_explained_percent", roundD(manifold.cumulativeExplainedPercent.toDouble(), 3))
            manifold.pcaModel?.let { model ->
                put("feature_names", JSONArray(model.featureNames))
                put("projection_scale", roundD(model.projectionScale.toDouble(), 6))
                put("standardization_mean", doubleArrayJson(model.means))
                put("standardization_std", doubleArrayJson(model.stds))
                put("eigenvalues", doubleArrayJson(model.eigenValues))
                put("basis_matrix_16x3", JSONArray().apply {
                    for (d in model.featureNames.indices) {
                        put(JSONArray().apply {
                            put(roundD(model.basisPc1[d], 6))
                            put(roundD(model.basisPc2[d], 6))
                            put(roundD(model.basisPc3[d], 6))
                        })
                    }
                })
            }
        })

        root.put("manifold_topology", JSONObject().apply {
            put("node_count", manifold.nodes.size)
            put("edge_count", manifold.edges.size)
            manifold.clustering?.let { cl ->
                put("silhouette_score", roundD(cl.silhouetteScore.toDouble(), 4))
                put("cluster_count", cl.summaries.size)
            }
            val topBandsArr = JSONArray()
            computeTopSpectralBands(frames, config.sampleRate).forEach { (hz, e) ->
                topBandsArr.put(JSONObject().apply {
                    put("center_freq_hz", roundD(hz.toDouble(), 2))
                    put("mean_normalized_energy", roundD(e.toDouble(), 4))
                })
            }
            put("dominant_spectral_bands", topBandsArr)
        })

        if (markers.isNotEmpty()) {
            root.put("event_markers", JSONArray().apply {
                markers.forEach { m ->
                    put(JSONObject().apply {
                        put("t_ms", m.timestampMs)
                        put("label", m.label)
                    })
                }
            })
        }

        if (includeFrames) {
            val nodeByIdx = manifold.nodes.associateBy { it.index }
            val framesArr = JSONArray()
            frames.forEachIndexed { idx, frame ->
                val node = nodeByIdx[idx]
                framesArr.put(JSONObject().apply {
                    put("i", frame.index)
                    put("t_ms", frame.timestampMs)
                    put("rms_db", roundD(frame.rmsDb.toDouble(), 3))
                    put("db_a", roundD(frame.dbA.toDouble(), 3))
                    put("db_c", roundD(frame.dbC.toDouble(), 3))
                    put("crest_db", roundD(frame.crestFactorDb.toDouble(), 3))
                    put("centroid_hz", roundD(frame.spectralCentroidHz.toDouble(), 2))
                    put("spread_hz", roundD(frame.spectralSpreadHz.toDouble(), 2))
                    put("rolloff85_hz", roundD(frame.spectralRolloff85Hz.toDouble(), 2))
                    put("flatness", roundD(frame.spectralFlatness.toDouble(), 5))
                    put("flux", roundD(frame.spectralFlux.toDouble(), 5))
                    put("peak_hz", roundD(frame.dominantFreqHz.toDouble(), 2))
                    put("pitch_hz", roundD(frame.pitchHz.toDouble(), 2))
                    put("pitch_conf", roundD(frame.pitchConfidence.toDouble(), 4))
                    put("zcr", roundD(frame.zeroCrossingRate.toDouble(), 5))
                    put("pca_xyz", JSONArray().apply {
                        put(roundD((node?.x ?: frame.pcaX).toDouble(), 5))
                        put(roundD((node?.y ?: frame.pcaY).toDouble(), 5))
                        put(roundD((node?.z ?: frame.pcaZ).toDouble(), 5))
                    })
                    put("mfcc", JSONArray().apply {
                        frame.mfcc.forEach { put(roundD(it.toDouble(), 4)) }
                    })
                })
            }
            root.put("frames", framesArr)
        }

        return root.toString(2)
    }

    private fun buildPythonScript(
        title: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot
    ): String {
        val model = manifold.pcaModel
        val means = model?.means?.joinToString(", ") { String.format(Locale.US, "%.6f", it) } ?: ""
        val stds = model?.stds?.joinToString(", ") { String.format(Locale.US, "%.6f", it) } ?: ""
        val eig = model?.eigenValues?.joinToString(", ") { String.format(Locale.US, "%.6f", it) } ?: ""
        val basisRows = model?.featureNames?.indices?.joinToString(",\n    ") { d ->
            String.format(
                Locale.US,
                "[%+.6f, %+.6f, %+.6f]",
                model.basisPc1[d], model.basisPc2[d], model.basisPc3[d]
            )
        } ?: ""

        val sampleCoords = manifold.nodes.take(120).joinToString(",\n    ") { n ->
            String.format(Locale.US, "[%+.5f, %+.5f, %+.5f]", n.x, n.y, n.z)
        }

        return """
            |\"\"\"
            |Sonic Manifold AI — Reproducible Mathematical Sound Model
            |Title: $title
            |Source: ${metadata.sourceType} (${metadata.sourceName})
            |Sample Rate: ${config.sampleRate} Hz | FFT: ${config.fftSize} | Window: ${config.windowType.name} | Frames: ${frames.size}
            |Explained Variance (PC1, PC2, PC3): ${f(manifold.explainedVar1 * 100f, 2)}%, ${f(manifold.explainedVar2 * 100f, 2)}%, ${f(manifold.explainedVar3 * 100f, 2)}%
            |\"\"\"
            |
            |import numpy as np
            |
            |FEATURE_NAMES = [
            |    "mfcc_1", "mfcc_2", "mfcc_3", "mfcc_4", "mfcc_5", "mfcc_6", "mfcc_7",
            |    "mfcc_8", "mfcc_9", "mfcc_10", "mfcc_11", "mfcc_12", "mfcc_13",
            |    "ln_spectral_centroid_hz", "ln_spectral_spread_hz", "spectral_flux_l2",
            |]
            |
            |MEAN = np.array([$means], dtype=np.float64)
            |STD = np.array([$stds], dtype=np.float64)
            |EIGENVALUES = np.array([$eig], dtype=np.float64)
            |PROJECTION_SCALE = ${f(model?.projectionScale ?: 1f, 6)}
            |
            |# Orthonormal PCA projection basis W in R^(16 x 3)
            |BASIS_W = np.array([
            |    $basisRows
            |], dtype=np.float64)
            |
            |def project_acoustic_vector(x_16d: np.ndarray) -> np.ndarray:
            |    \"\"\"Projects one or more 16D acoustic feature vectors into this sound's 3D PCA manifold.\"\"\"
            |    z = (np.asarray(x_16d, dtype=np.float64) - MEAN) / np.maximum(STD, 1e-6)
            |    return PROJECTION_SCALE * (z @ BASIS_W)
            |
            |MANIFOLD_XYZ = np.array([
            |    $sampleCoords
            |], dtype=np.float64)
            |
            |if __name__ == "__main__":
            |    print("Loaded Sonic Manifold model:", "$title")
            |    print("PCA basis shape:", BASIS_W.shape, "Cumulative var:", round(float(EIGENVALUES[:3].sum() / max(EIGENVALUES.sum(), 1e-9) * 100), 2), "%")
            |    print("Projected nodes:", MANIFOLD_XYZ.shape)
            |    # Test zero-centered origin projection
            |    print("Origin check:", project_acoustic_vector(MEAN))
        """.trimMargin()
    }

    private fun buildCsvTable(
        title: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot
    ): String {
        val sb = StringBuilder(frames.size * 220 + 512)
        sb.appendLine("# SONIC MANIFOLD AI - Acoustic Mathematical Model (CSV)")
        sb.appendLine("# Title,${escapeCsv(title)}")
        sb.appendLine("# SourceType,${escapeCsv(metadata.sourceType)}")
        sb.appendLine("# SourceName,${escapeCsv(metadata.sourceName)}")
        sb.appendLine("# SampleRateHz,${config.sampleRate}")
        sb.appendLine("# FftSize,${config.fftSize}")
        sb.appendLine("# OverlapRatio,${f(config.overlapRatio, 2)}")
        sb.appendLine("# WindowType,${config.windowType.name}")
        sb.appendLine("# PCA_ExplainedVariance,${f(manifold.explainedVar1 * 100f, 2)}%,${f(manifold.explainedVar2 * 100f, 2)}%,${f(manifold.explainedVar3 * 100f, 2)}%")

        val mfccHeaders = (1..13).joinToString(",") { "mfcc_$it" }
        sb.appendLine("frame_index,timestamp_ms,rms_db,db_a,db_c,peak_db,crest_db,centroid_hz,spread_hz,rolloff85_hz,flatness,flux,dominant_freq_hz,pitch_hz,zcr,pca_x,pca_y,pca_z,$mfccHeaders")

        val nodeByIdx = manifold.nodes.associateBy { it.index }
        frames.forEachIndexed { idx, frame ->
            val node = nodeByIdx[idx]
            sb.append(frame.index).append(',')
                .append(frame.timestampMs).append(',')
                .append(f(frame.rmsDb, 3)).append(',')
                .append(f(frame.dbA, 3)).append(',')
                .append(f(frame.dbC, 3)).append(',')
                .append(f(frame.peakDb, 3)).append(',')
                .append(f(frame.crestFactorDb, 3)).append(',')
                .append(f(frame.spectralCentroidHz, 2)).append(',')
                .append(f(frame.spectralSpreadHz, 2)).append(',')
                .append(f(frame.spectralRolloff85Hz, 2)).append(',')
                .append(f(frame.spectralFlatness, 5)).append(',')
                .append(f(frame.spectralFlux, 5)).append(',')
                .append(f(frame.dominantFreqHz, 2)).append(',')
                .append(f(frame.pitchHz, 2)).append(',')
                .append(f(frame.zeroCrossingRate, 5)).append(',')
                .append(f(node?.x ?: frame.pcaX, 5)).append(',')
                .append(f(node?.y ?: frame.pcaY, 5)).append(',')
                .append(f(node?.z ?: frame.pcaZ, 5)).append(',')
                .appendLine(frame.mfcc.joinToString(",") { f(it, 4) })
        }
        return sb.toString()
    }

    private fun computeTopSpectralBands(frames: List<AcousticFrame>, sampleRate: Int): List<Pair<Float, Float>> {
        if (frames.isEmpty()) return emptyList()
        val bandCount = frames[0].spectrumBands.size
        if (bandCount == 0) return emptyList()
        val meanBands = FloatArray(bandCount)
        for (fr in frames) {
            for (i in 0 until minOf(bandCount, fr.spectrumBands.size)) {
                meanBands[i] += fr.spectrumBands[i]
            }
        }
        val minF = 30.0
        val maxF = (sampleRate / 2.0).coerceAtLeast(1000.0)
        return (0 until bandCount)
            .map { i ->
                val t = (i + 0.5) / bandCount.toDouble()
                val hz = (minF * Math.pow(maxF / minF, t)).toFloat()
                hz to (meanBands[i] / frames.size)
            }
            .sortedByDescending { it.second }
            .take(5)
    }

    private fun stats(frames: List<AcousticFrame>, selector: (AcousticFrame) -> Float): SummaryStats {
        if (frames.isEmpty()) return SummaryStats(0f, 0f, 0f, 0f)
        var sum = 0.0
        var minV = Float.POSITIVE_INFINITY
        var maxV = Float.NEGATIVE_INFINITY
        for (fr in frames) {
            val v = selector(fr).let { if (it.isFinite()) it else 0f }
            sum += v
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val mean = (sum / frames.size).toFloat()
        var sq = 0.0
        for (fr in frames) {
            val v = selector(fr).let { if (it.isFinite()) it else 0f }
            val d = v - mean
            sq += d * d
        }
        val std = sqrt(sq / frames.size.coerceAtLeast(1)).toFloat()
        return SummaryStats(mean, std, minV, maxV)
    }

    private fun statsJson(s: SummaryStats): JSONObject = JSONObject().apply {
        put("mean", roundD(s.mean.toDouble(), 5))
        put("std", roundD(s.std.toDouble(), 5))
        put("min", roundD(s.min.toDouble(), 5))
        put("max", roundD(s.max.toDouble(), 5))
    }

    private fun doubleArrayJson(arr: DoubleArray): JSONArray = JSONArray().apply {
        arr.forEach { put(roundD(it, 6)) }
    }

    private fun fmtStats(s: SummaryStats, dec: Int, unit: String): String {
        return "${f(s.mean, dec)} ± ${f(s.std, dec)} $unit  [${f(s.min, dec)} .. ${f(s.max, dec)}]"
    }

    private fun f(value: Float, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", if (value.isFinite()) value else 0f)

    private fun roundD(value: Double, decimals: Int): Double {
        if (!value.isFinite()) return 0.0
        val factor = Math.pow(10.0, decimals.toDouble())
        return kotlin.math.round(value * factor) / factor
    }

    private fun escapeCsv(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n')
        return if (needsQuotes) "\"${raw.replace("\"", "\"\"")}\"" else raw
    }
}
