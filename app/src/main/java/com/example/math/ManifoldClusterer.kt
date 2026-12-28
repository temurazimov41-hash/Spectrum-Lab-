package com.example.math

import kotlin.math.sqrt

data class ClusterSummary(
    val id: Int,
    val count: Int,
    val meanCentroidHz: Float,
    val r: Float,
    val g: Float,
    val b: Float
)

data class ClusteringResult(
    val labels: IntArray,
    val summaries: List<ClusterSummary>,
    val silhouetteScore: Float
)

enum class ManifoldColorMode(val label: String) {
    FREQUENCY("FREQ"),
    CLUSTER("CLUSTER")
}

/**
 * Deterministic k-Means++ clustering running directly on 3D PCA manifold nodes
 * with true Silhouette Score evaluation (-1..+1).
 */
object ManifoldClusterer {

    // Cohesive laboratory palette for up to 5 acoustic clusters
    val CLUSTER_PALETTE = listOf(
        Triple(0.96f, 0.65f, 0.14f), // Luminous Amber
        Triple(0.30f, 0.85f, 0.55f), // Organic Green
        Triple(0.36f, 0.75f, 0.75f), // Muted Cyan
        Triple(0.91f, 0.48f, 0.24f), // Warm Orange
        Triple(0.95f, 0.94f, 0.91f)  // Warm White
    )

    fun cluster(nodes: List<ManifoldNode>, requestedK: Int): ClusteringResult {
        val n = nodes.size
        val k = requestedK.coerceIn(2, minOf(5, n))
        if (n < 2) {
            return ClusteringResult(IntArray(n) { 0 }, emptyList(), 0f)
        }

        // Deterministic farthest-first k-Means++ initialization
        val centroidsX = FloatArray(k)
        val centroidsY = FloatArray(k)
        val centroidsZ = FloatArray(k)

        centroidsX[0] = nodes[0].x
        centroidsY[0] = nodes[0].y
        centroidsZ[0] = nodes[0].z

        for (c in 1 until k) {
            var bestIdx = 0
            var bestDist = -1f
            for (i in 0 until n) {
                var minD = Float.MAX_VALUE
                for (prev in 0 until c) {
                    val d = distSq(nodes[i].x, nodes[i].y, nodes[i].z, centroidsX[prev], centroidsY[prev], centroidsZ[prev])
                    if (d < minD) minD = d
                }
                if (minD > bestDist) {
                    bestDist = minD
                    bestIdx = i
                }
            }
            centroidsX[c] = nodes[bestIdx].x
            centroidsY[c] = nodes[bestIdx].y
            centroidsZ[c] = nodes[bestIdx].z
        }

        val labels = IntArray(n)
        for (iter in 0 until 24) {
            var changed = false
            for (i in 0 until n) {
                var bestC = 0
                var bestD = Float.MAX_VALUE
                val node = nodes[i]
                for (c in 0 until k) {
                    val d = distSq(node.x, node.y, node.z, centroidsX[c], centroidsY[c], centroidsZ[c])
                    if (d < bestD) {
                        bestD = d
                        bestC = c
                    }
                }
                if (labels[i] != bestC) {
                    labels[i] = bestC
                    changed = true
                }
            }

            val sumX = FloatArray(k)
            val sumY = FloatArray(k)
            val sumZ = FloatArray(k)
            val counts = IntArray(k)
            for (i in 0 until n) {
                val c = labels[i]
                sumX[c] += nodes[i].x
                sumY[c] += nodes[i].y
                sumZ[c] += nodes[i].z
                counts[c]++
            }
            for (c in 0 until k) {
                if (counts[c] > 0) {
                    centroidsX[c] = sumX[c] / counts[c]
                    centroidsY[c] = sumY[c] / counts[c]
                    centroidsZ[c] = sumZ[c] / counts[c]
                }
            }
            if (!changed && iter > 0) break
        }

        // Summaries
        val summaries = ArrayList<ClusterSummary>(k)
        for (c in 0 until k) {
            var count = 0
            var centSum = 0.0
            for (i in 0 until n) {
                if (labels[i] == c) {
                    count++
                    centSum += nodes[i].centroidHz
                }
            }
            if (count > 0) {
                val (r, g, b) = CLUSTER_PALETTE[c % CLUSTER_PALETTE.size]
                summaries.add(
                    ClusterSummary(
                        id = c,
                        count = count,
                        meanCentroidHz = (centSum / count).toFloat(),
                        r = r,
                        g = g,
                        b = b
                    )
                )
            }
        }

        val silhouette = computeSilhouette(nodes, labels, k)
        return ClusteringResult(labels, summaries, silhouette)
    }

    private fun computeSilhouette(nodes: List<ManifoldNode>, labels: IntArray, k: Int): Float {
        val n = nodes.size
        if (n <= k || n < 3) return 0f
        var silSum = 0.0
        for (i in 0 until n) {
            val ci = labels[i]
            val ni = nodes[i]
            var intraSum = 0.0
            var intraCount = 0
            val interSums = DoubleArray(k)
            val interCounts = IntArray(k)

            for (j in 0 until n) {
                if (i == j) continue
                val nj = nodes[j]
                val d = sqrt(distSq(ni.x, ni.y, ni.z, nj.x, nj.y, nj.z).toDouble())
                val cj = labels[j]
                if (cj == ci) {
                    intraSum += d
                    intraCount++
                } else {
                    interSums[cj] += d
                    interCounts[cj]++
                }
            }

            val a = if (intraCount > 0) intraSum / intraCount else 0.0
            var b = Double.MAX_VALUE
            for (c in 0 until k) {
                if (c != ci && interCounts[c] > 0) {
                    val avg = interSums[c] / interCounts[c]
                    if (avg < b) b = avg
                }
            }
            val s = if (b == Double.MAX_VALUE || maxOf(a, b) < 1e-7) 0.0 else (b - a) / maxOf(a, b)
            silSum += s
        }
        return (silSum / n).toFloat().coerceIn(-1f, 1f)
    }

    private fun distSq(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        val dz = z1 - z2
        return dx * dx + dy * dy + dz * dz
    }
}
