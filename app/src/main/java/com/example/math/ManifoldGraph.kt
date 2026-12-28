package com.example.math

import com.example.dsp.AcousticFrame
import kotlin.math.ln

data class AcousticEventMarker(
    val id: Long,
    val timestampMs: Long,
    val label: String
)

data class ManifoldNode(
    val index: Int,
    val frameIndex: Int,
    val timestampMs: Long,
    val x: Float,
    val y: Float,
    val z: Float,
    val r: Float,
    val g: Float,
    val b: Float,
    val normalizedEnergy: Float,
    val centroidHz: Float,
    val spreadHz: Float,
    val flux: Float,
    val rmsDb: Float,
    val dominantFreqHz: Float,
    val mfcc: FloatArray,
    val spectrumBands: FloatArray,
    val clusterId: Int = 0
)

data class ManifoldEdge(
    val fromIndex: Int,
    val toIndex: Int,
    val weight: Float, // 0..1 similarity or trajectory strength
    val isTrajectory: Boolean
)

/**
 * Complete fitted mathematical PCA projection parameters in the 16D standardized
 * acoustic feature space (MFCC[1..13], ln(1+Centroid), ln(1+Spread), Flux).
 */
data class PcaModelParameters(
    val featureNames: List<String>,
    val means: DoubleArray,
    val stds: DoubleArray,
    val eigenValues: DoubleArray,
    val basisPc1: DoubleArray,
    val basisPc2: DoubleArray,
    val basisPc3: DoubleArray,
    val projectionScale: Float
)

data class ManifoldSnapshot(
    val nodes: List<ManifoldNode> = emptyList(),
    val edges: List<ManifoldEdge> = emptyList(),
    val explainedVar1: Float = 0f,
    val explainedVar2: Float = 0f,
    val explainedVar3: Float = 0f,
    val totalFrameCount: Int = 0,
    val version: Long = 0L,
    val pcaModel: PcaModelParameters? = null,
    val clustering: ClusteringResult? = null
) {
    val cumulativeExplainedPercent: Float
        get() = (explainedVar1 + explainedVar2 + explainedVar3) * 100f
}

object FrequencyColorRamp {
    /**
     * Maps acoustic spectral centroid (Hz) on a perceptual log scale onto the
     * SONIC MANIFOLD palette: orange -> luminous amber -> organic green -> muted cyan -> warm white.
     */
    fun rgbForFrequency(freqHz: Float): Triple<Float, Float, Float> {
        val f = freqHz.coerceIn(60f, 10000f)
        val t = ((ln(f.toDouble()) - ln(60.0)) / (ln(10000.0) - ln(60.0)))
            .toFloat()
            .coerceIn(0f, 1f)

        return when {
            t < 0.28f -> lerpColor(0.91f, 0.48f, 0.24f, 0.96f, 0.65f, 0.14f, t / 0.28f) // Orange -> Amber
            t < 0.56f -> lerpColor(0.96f, 0.65f, 0.14f, 0.30f, 0.85f, 0.55f, (t - 0.28f) / 0.28f) // Amber -> Organic Green
            t < 0.82f -> lerpColor(0.30f, 0.85f, 0.55f, 0.36f, 0.75f, 0.75f, (t - 0.56f) / 0.26f) // Green -> Muted Cyan
            else -> lerpColor(0.36f, 0.75f, 0.75f, 0.95f, 0.94f, 0.91f, (t - 0.82f) / 0.18f) // Cyan -> Warm White
        }
    }

    private fun lerpColor(
        r1: Float, g1: Float, b1: Float,
        r2: Float, g2: Float, b2: Float,
        t: Float
    ): Triple<Float, Float, Float> {
        val u = t.coerceIn(0f, 1f)
        return Triple(
            r1 + (r2 - r1) * u,
            g1 + (g2 - g1) * u,
            b1 + (b2 - b1) * u
        )
    }
}

fun AcousticFrame.normalizedEnergy(): Float {
    return ((rmsDb + 75f) / 70f).coerceIn(0.18f, 1f)
}
