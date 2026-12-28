package com.example.math

import kotlin.math.sqrt

data class AcousticSimilarityResult(
    val cosineSimilarityPercent: Float,
    val euclideanMfccDistance: Float,
    val spectralRatio: Float
)

/**
 * Quantitative acoustic similarity metrics comparing two MFCC mean vectors & centroids.
 */
object SimilarityMetrics {

    fun compare(
        mfccA: FloatArray,
        centroidA: Float,
        mfccB: FloatArray,
        centroidB: Float
    ): AcousticSimilarityResult {
        val len = minOf(mfccA.size, mfccB.size)
        var dot = 0.0
        var magA = 0.0
        var magB = 0.0
        var diffSq = 0.0

        for (i in 0 until len) {
            val a = mfccA[i].toDouble()
            val b = mfccB[i].toDouble()
            dot += a * b
            magA += a * a
            magB += b * b
            val d = a - b
            diffSq += d * d
        }

        val cosSim = if (magA > 1e-12 && magB > 1e-12) {
            (dot / (sqrt(magA) * sqrt(magB))).coerceIn(-1.0, 1.0)
        } else 0.0

        // Map cosine similarity [-1..1] to intuitive 0..100% score
        val cosPct = (((cosSim + 1.0) * 0.5) * 100.0).toFloat()
        val euclid = sqrt(diffSq).toFloat()
        val ratio = if (centroidA > 1f) centroidB / centroidA else 1f

        return AcousticSimilarityResult(
            cosineSimilarityPercent = cosPct,
            euclideanMfccDistance = euclid,
            spectralRatio = ratio
        )
    }
}
