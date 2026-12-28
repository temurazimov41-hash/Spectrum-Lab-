package com.example.math

import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import kotlin.math.abs
import kotlin.math.sqrt

data class AnomalyBaseline(
    val sourceExperimentId: Long,
    val sourceTitle: String,
    val mean: FloatArray,      // 16D mean vector
    val std: FloatArray,       // 16D std vector (floored to prevent div-by-zero)
    val threshold: Float,      // Calibrated z-RMS threshold from baseline distribution
    val sampleCount: Int
)

data class AnomalyAssessment(
    val score: Float,              // Standardized RMS distance (z-RMS)
    val threshold: Float,
    val isAnomaly: Boolean,
    val topFeatureName: String,
    val topFeatureZ: Float
)

/**
 * On-device statistical anomaly detector using diagonal-standardized Mahalanobis distance (z-RMS)
 * over the real 16D acoustic feature vector (13 MFCCs + log Centroid + log Spread + Spectral Flux).
 */
object AnomalyDetector {

    val FEATURE_NAMES = arrayOf(
        "MFCC-1", "MFCC-2", "MFCC-3", "MFCC-4", "MFCC-5", "MFCC-6", "MFCC-7",
        "MFCC-8", "MFCC-9", "MFCC-10", "MFCC-11", "MFCC-12", "MFCC-13",
        "Centroid", "Spread", "Flux"
    )

    fun fitBaseline(
        experimentId: Long,
        title: String,
        frames: List<AcousticFrame>
    ): AnomalyBaseline? {
        if (frames.size < 4) return null
        val dim = DspPipeline.FEATURE_DIM
        val n = frames.size

        val mean = FloatArray(dim)
        for (fr in frames) {
            for (d in 0 until minOf(dim, fr.featureVector.size)) {
                mean[d] += fr.featureVector[d]
            }
        }
        for (d in 0 until dim) mean[d] /= n

        val variance = FloatArray(dim)
        for (fr in frames) {
            for (d in 0 until minOf(dim, fr.featureVector.size)) {
                val diff = fr.featureVector[d] - mean[d]
                variance[d] += diff * diff
            }
        }
        // Floor std gently so constant features on pure tones don't explode z-scores
        val std = FloatArray(dim) { d ->
            val raw = sqrt((variance[d] / (n - 1).coerceAtLeast(1)).toDouble()).toFloat()
            raw.coerceAtLeast(if (d < 13) 0.35f else 0.12f)
        }

        // Compute baseline self-distances to derive empirical threshold (95th percentile * 1.45, min 2.2)
        val selfDistances = frames.map { scoreVector(it.featureVector, mean, std).first }.sorted()
        val p95Idx = ((selfDistances.size - 1) * 0.95).toInt().coerceIn(0, selfDistances.lastIndex)
        val threshold = (selfDistances[p95Idx] * 1.45f).coerceIn(2.2f, 8.0f)

        return AnomalyBaseline(
            sourceExperimentId = experimentId,
            sourceTitle = title,
            mean = mean,
            std = std,
            threshold = threshold,
            sampleCount = n
        )
    }

    fun evaluate(frame: AcousticFrame, baseline: AnomalyBaseline): AnomalyAssessment {
        val (zRms, topIdx, topZ) = scoreVector(frame.featureVector, baseline.mean, baseline.std)
        return AnomalyAssessment(
            score = zRms,
            threshold = baseline.threshold,
            isAnomaly = zRms > baseline.threshold,
            topFeatureName = FEATURE_NAMES.getOrElse(topIdx) { "MFCC-1" },
            topFeatureZ = topZ
        )
    }

    private fun scoreVector(
        vec: FloatArray,
        mean: FloatArray,
        std: FloatArray
    ): Triple<Float, Int, Float> {
        val dim = minOf(vec.size, mean.size, std.size)
        if (dim == 0) return Triple(0f, 0, 0f)
        var sumSq = 0.0
        var maxIdx = 0
        var maxAbsZ = -1f
        for (d in 0 until dim) {
            val z = (vec[d] - mean[d]) / std[d].coerceAtLeast(1e-4f)
            sumSq += (z * z).toDouble()
            if (abs(z) > maxAbsZ) {
                maxAbsZ = abs(z)
                maxIdx = d
            }
        }
        val zRms = sqrt(sumSq / dim).toFloat()
        return Triple(zRms, maxIdx, maxAbsZ)
    }
}
