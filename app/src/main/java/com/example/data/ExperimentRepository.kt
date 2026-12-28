package com.example.data

import com.example.audio.AnalysisConfig
import com.example.audio.AudioSourceMetadata
import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import com.example.math.ManifoldSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ln

class ExperimentRepository(private val dao: ExperimentDao) {

    val experiments: Flow<List<ExperimentEntity>> = dao.observeAll()

    suspend fun saveSession(
        title: String,
        notes: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot
    ): Long = withContext(Dispatchers.IO) {
        require(frames.isNotEmpty()) { "Cannot save an empty experiment session." }

        val n = frames.size.toFloat()
        val meanCentroid = frames.sumOf { it.spectralCentroidHz.toDouble() }.toFloat() / n
        val meanSpread = frames.sumOf { it.spectralSpreadHz.toDouble() }.toFloat() / n
        val meanFlux = frames.sumOf { it.spectralFlux.toDouble() }.toFloat() / n
        val meanRmsDb = frames.sumOf { it.rmsDb.toDouble() }.toFloat() / n
        val peakFrame = frames.maxByOrNull { it.peakDb }
        val durationMs = (frames.last().timestampMs - frames.first().timestampMs)
            .coerceAtLeast(metadata.durationMs)

        val meanMfcc = FloatArray(13)
        for (f in frames) {
            for (c in 0 until minOf(13, f.mfcc.size)) meanMfcc[c] += f.mfcc[c]
        }
        for (c in 0 until 13) meanMfcc[c] /= n

        val entity = ExperimentEntity(
            title = title.trim().ifBlank { "Acoustic Capture" },
            notes = notes.trim(),
            sourceType = metadata.sourceType,
            sourceName = metadata.sourceName,
            sampleRate = config.sampleRate,
            fftSize = config.fftSize,
            overlapRatio = config.overlapRatio,
            windowType = config.windowType.name,
            durationMs = durationMs,
            frameCount = frames.size,
            meanCentroidHz = meanCentroid,
            meanSpreadHz = meanSpread,
            meanFlux = meanFlux,
            meanRmsDb = meanRmsDb,
            peakFreqHz = peakFrame?.dominantFreqHz ?: meanCentroid,
            pcaVar1 = manifold.explainedVar1,
            pcaVar2 = manifold.explainedVar2,
            pcaVar3 = manifold.explainedVar3,
            meanMfccCsv = meanMfcc.joinToString(",") { formatNum(it, 4) }
        )

        val expId = dao.insertExperiment(entity)

        val nodeByIdx = manifold.nodes.associateBy { it.index }
        val frameEntities = frames.mapIndexed { idx, frame ->
            val node = nodeByIdx[idx]
            val compactSpec = FloatArray(48) { b ->
                val src0 = b * 2
                val src1 = (src0 + 1).coerceAtMost(frame.spectrumBands.lastIndex)
                maxOf(frame.spectrumBands[src0], frame.spectrumBands[src1])
            }
            ExperimentFrameEntity(
                experimentId = expId,
                frameIndex = idx,
                timestampMs = frame.timestampMs,
                rmsDb = frame.rmsDb,
                peakDb = frame.peakDb,
                centroidHz = frame.spectralCentroidHz,
                spreadHz = frame.spectralSpreadHz,
                flux = frame.spectralFlux,
                dominantFreqHz = frame.dominantFreqHz,
                zeroCrossingRate = frame.zeroCrossingRate,
                pcaX = node?.x ?: 0f,
                pcaY = node?.y ?: 0f,
                pcaZ = node?.z ?: 0f,
                mfccCsv = frame.mfcc.joinToString(",") { formatNum(it, 4) },
                spectrumCsv = compactSpec.joinToString(",") { formatNum(it, 3) }
            )
        }
        dao.insertFrames(frameEntities)
        expId
    }

    suspend fun loadExperimentFrames(experimentId: Long): Pair<ExperimentEntity, List<AcousticFrame>>? =
        withContext(Dispatchers.IO) {
            val exp = dao.getById(experimentId) ?: return@withContext null
            val stored = dao.getFramesForExperiment(experimentId)
            val reconstructed = stored.map { row ->
                val mfccParts = row.mfccCsv.split(',')
                val mfcc = FloatArray(13) { i -> mfccParts.getOrNull(i)?.toFloatOrNull() ?: 0f }

                val specParts = row.spectrumCsv.split(',')
                val bands = FloatArray(DspPipeline.VISUAL_BANDS) { i ->
                    val src = i / 2
                    specParts.getOrNull(src)?.toFloatOrNull() ?: 0f
                }

                val featureVec = FloatArray(DspPipeline.FEATURE_DIM)
                for (c in 0 until 13) featureVec[c] = mfcc[c]
                featureVec[13] = ln(1.0 + row.centroidHz.coerceAtLeast(0f)).toFloat()
                featureVec[14] = ln(1.0 + row.spreadHz.coerceAtLeast(0f)).toFloat()
                featureVec[15] = row.flux

                AcousticFrame(
                    index = row.frameIndex,
                    timestampMs = row.timestampMs,
                    rms = Math.pow(10.0, row.rmsDb / 20.0).toFloat(),
                    rmsDb = row.rmsDb,
                    peakDb = row.peakDb,
                    spectralCentroidHz = row.centroidHz,
                    spectralSpreadHz = row.spreadHz,
                    spectralFlux = row.flux,
                    dominantFreqHz = row.dominantFreqHz,
                    zeroCrossingRate = row.zeroCrossingRate,
                    mfcc = mfcc,
                    spectrumBands = bands,
                    waveformPreview = FloatArray(DspPipeline.WAVEFORM_POINTS),
                    featureVector = featureVec,
                    pcaX = row.pcaX,
                    pcaY = row.pcaY,
                    pcaZ = row.pcaZ
                )
            }
            exp to reconstructed
        }

    suspend fun deleteExperiment(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteExperimentById(id)
    }

    suspend fun buildModelExport(
        experimentId: Long,
        format: com.example.math.ModelExportFormat,
        includeFrameVectors: Boolean = true
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        val loaded = loadExperimentFrames(experimentId) ?: return@withContext null
        val (exp, frames) = loaded
        if (frames.isEmpty()) return@withContext null

        val window = runCatching { com.example.audio.WindowType.valueOf(exp.windowType) }
            .getOrDefault(com.example.audio.WindowType.HANN)
        val config = AnalysisConfig(
            sampleRate = exp.sampleRate,
            fftSize = exp.fftSize,
            overlapRatio = exp.overlapRatio,
            windowType = window
        )
        val metadata = AudioSourceMetadata(
            sourceType = exp.sourceType,
            sourceName = exp.sourceName,
            sampleRate = exp.sampleRate,
            channels = 1,
            durationMs = exp.durationMs
        )
        val manifold = com.example.math.PcaEngine.computeManifold(
            frames = frames,
            version = exp.id,
            useStoredPcaIfPresent = false
        )
        val content = com.example.math.AcousticModelExporter.export(
            format = format,
            title = exp.title,
            notes = exp.notes,
            metadata = metadata,
            config = config,
            frames = frames,
            manifold = manifold,
            includeFrameVectors = includeFrameVectors
        )
        val safeName = exp.title
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "sonic_model" }
        "${safeName}_model.${format.extension}" to content
    }

    private fun formatNum(value: Float, decimals: Int): String {
        return String.format(Locale.US, "%.${decimals}f", if (value.isFinite()) value else 0f)
    }
}
