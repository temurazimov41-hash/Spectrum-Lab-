package com.example.math

import com.example.dsp.AcousticFrame
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Genuine Principal Component Analysis (PCA) using z-score standardization,
 * symmetric covariance matrix construction, and Jacobi eigenvalue decomposition.
 * Also computes k-NN acoustic similarity edges in the original standardized feature space.
 */
object PcaEngine {

    private const val MAX_JACOBI_SWEEPS = 18
    private const val K_NEIGHBORS = 3

    fun computeManifold(
        frames: List<AcousticFrame>,
        version: Long,
        useStoredPcaIfPresent: Boolean = false,
        clusterCount: Int = 3
    ): ManifoldSnapshot {
        val n = frames.size
        if (n == 0) return ManifoldSnapshot(version = version)

        if (n == 1) {
            val f = frames[0]
            val (r, g, b) = FrequencyColorRamp.rgbForFrequency(f.spectralCentroidHz)
            return ManifoldSnapshot(
                nodes = listOf(
                    ManifoldNode(
                        index = 0,
                        frameIndex = f.index,
                        timestampMs = f.timestampMs,
                        x = 0f,
                        y = 0f,
                        z = 0f,
                        r = r,
                        g = g,
                        b = b,
                        normalizedEnergy = f.normalizedEnergy(),
                        centroidHz = f.spectralCentroidHz,
                        spreadHz = f.spectralSpreadHz,
                        flux = f.spectralFlux,
                        rmsDb = f.rmsDb,
                        dominantFreqHz = f.dominantFreqHz,
                        mfcc = f.mfcc,
                        spectrumBands = f.spectrumBands
                    )
                ),
                edges = emptyList(),
                explainedVar1 = 1f,
                explainedVar2 = 0f,
                explainedVar3 = 0f,
                totalFrameCount = 1,
                version = version
            )
        }

        val dim = frames[0].featureVector.size
        val mean = DoubleArray(dim)
        val std = DoubleArray(dim)

        for (f in frames) {
            val v = f.featureVector
            for (d in 0 until dim) mean[d] += v[d]
        }
        for (d in 0 until dim) mean[d] /= n.toDouble()

        for (f in frames) {
            val v = f.featureVector
            for (d in 0 until dim) {
                val diff = v[d] - mean[d]
                std[d] += diff * diff
            }
        }
        for (d in 0 until dim) {
            val s = sqrt(std[d] / (n - 1).coerceAtLeast(1))
            std[d] = if (s > 1e-6) s else 1.0
        }

        val z = Array(n) { i ->
            val v = frames[i].featureVector
            DoubleArray(dim) { d -> (v[d] - mean[d]) / std[d] }
        }

        // Covariance matrix (dim x dim symmetric)
        val cov = Array(dim) { DoubleArray(dim) }
        val denom = (n - 1).coerceAtLeast(1).toDouble()
        for (i in 0 until n) {
            val zi = z[i]
            for (a in 0 until dim) {
                val za = zi[a]
                for (b in a until dim) {
                    cov[a][b] += za * zi[b]
                }
            }
        }
        for (a in 0 until dim) {
            for (b in a until dim) {
                val valScaled = cov[a][b] / denom
                cov[a][b] = valScaled
                cov[b][a] = valScaled
            }
        }

        val (eigenValues, eigenVectors) = jacobiEigenDecomposition(cov, dim)
        val sortedOrder = (0 until dim).sortedByDescending { eigenValues[it] }
        val totalVar = eigenValues.sumOf { it.coerceAtLeast(0.0) }.coerceAtLeast(1e-9)

        val e0 = sortedOrder[0]
        val e1 = sortedOrder.getOrElse(1) { e0 }
        val e2 = sortedOrder.getOrElse(2) { e1 }

        val var1 = (eigenValues[e0].coerceAtLeast(0.0) / totalVar).toFloat()
        val var2 = if (dim > 1) (eigenValues[e1].coerceAtLeast(0.0) / totalVar).toFloat() else 0f
        val var3 = if (dim > 2) (eigenValues[e2].coerceAtLeast(0.0) / totalVar).toFloat() else 0f

        val rawX = FloatArray(n)
        val rawY = FloatArray(n)
        val rawZ = FloatArray(n)
        var maxExtent = 1e-4f

        for (i in 0 until n) {
            val f = frames[i]
            val px: Double
            val py: Double
            val pz: Double
            if (useStoredPcaIfPresent) {
                px = f.pcaX.toDouble()
                py = f.pcaY.toDouble()
                pz = f.pcaZ.toDouble()
            } else {
                var sx = 0.0
                var sy = 0.0
                var sz = 0.0
                val zi = z[i]
                for (d in 0 until dim) {
                    sx += zi[d] * eigenVectors[d][e0]
                    sy += zi[d] * eigenVectors[d][e1]
                    sz += zi[d] * eigenVectors[d][e2]
                }
                px = sx
                py = sy
                pz = sz
            }
            rawX[i] = px.toFloat()
            rawY[i] = py.toFloat()
            rawZ[i] = pz.toFloat()
            maxExtent = max(maxExtent, max(abs(rawX[i]), max(abs(rawY[i]), abs(rawZ[i]))))
        }

        // Scale to comfortable 3D radius [-1.45, 1.45] while preserving true PCA proportions
        val scale = if (useStoredPcaIfPresent) 1f else (1.42f / maxExtent)

        val nodes = ArrayList<ManifoldNode>(n)
        for (i in 0 until n) {
            val f = frames[i]
            val (r, g, b) = FrequencyColorRamp.rgbForFrequency(f.spectralCentroidHz)
            nodes.add(
                ManifoldNode(
                    index = i,
                    frameIndex = f.index,
                    timestampMs = f.timestampMs,
                    x = rawX[i] * scale,
                    y = rawY[i] * scale,
                    z = rawZ[i] * scale,
                    r = r,
                    g = g,
                    b = b,
                    normalizedEnergy = f.normalizedEnergy(),
                    centroidHz = f.spectralCentroidHz,
                    spreadHz = f.spectralSpreadHz,
                    flux = f.spectralFlux,
                    rmsDb = f.rmsDb,
                    dominantFreqHz = f.dominantFreqHz,
                    mfcc = f.mfcc,
                    spectrumBands = f.spectrumBands
                )
            )
        }

        // Compute edges: temporal trajectory + k-NN acoustic similarity in standardized feature space
        val edges = ArrayList<ManifoldEdge>(n * (K_NEIGHBORS + 1))
        val seenPairs = HashSet<Long>(n * K_NEIGHBORS * 2)

        // Temporal trajectory connecting consecutive frames
        for (i in 0 until n - 1) {
            edges.add(ManifoldEdge(i, i + 1, 0.55f, isTrajectory = true))
        }

        // k-NN acoustic similarity edges
        val distList = ArrayList<Pair<Int, Double>>(n)
        for (i in 0 until n) {
            distList.clear()
            val zi = z[i]
            for (j in 0 until n) {
                if (i == j) continue
                val zj = z[j]
                var distSq = 0.0
                for (d in 0 until dim) {
                    val diff = zi[d] - zj[d]
                    distSq += diff * diff
                }
                distList.add(j to distSq)
            }
            distList.sortBy { it.second }
            val limit = minOf(K_NEIGHBORS, distList.size)
            for (k in 0 until limit) {
                val (j, distSq) = distList[k]
                val lo = minOf(i, j)
                val hi = maxOf(i, j)
                val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)
                if (seenPairs.add(key)) {
                    val rmsDist = sqrt(distSq / dim)
                    val similarity = exp(-rmsDist * 0.95).toFloat().coerceIn(0f, 1f)
                    if (similarity > 0.22f) {
                        edges.add(ManifoldEdge(lo, hi, similarity, isTrajectory = false))
                    }
                }
            }
        }

        val featureNames = List(dim) { d ->
            when {
                d < 13 -> "mfcc_${d + 1}"
                d == 13 -> "ln_spectral_centroid_hz"
                d == 14 -> "ln_spectral_spread_hz"
                else -> "spectral_flux_l2"
            }
        }
        val sortedEigenVals = DoubleArray(dim) { idx -> eigenValues[sortedOrder[idx]].coerceAtLeast(0.0) }
        val pc1Vec = DoubleArray(dim) { d -> eigenVectors[d][e0] }
        val pc2Vec = DoubleArray(dim) { d -> eigenVectors[d][e1] }
        val pc3Vec = DoubleArray(dim) { d -> eigenVectors[d][e2] }

        val modelParams = PcaModelParameters(
            featureNames = featureNames,
            means = mean,
            stds = std,
            eigenValues = sortedEigenVals,
            basisPc1 = pc1Vec,
            basisPc2 = pc2Vec,
            basisPc3 = pc3Vec,
            projectionScale = scale
        )

        val clustering = if (nodes.size >= 4) {
            ManifoldClusterer.cluster(nodes, clusterCount)
        } else null

        val clusteredNodes = if (clustering != null) {
            nodes.mapIndexed { idx, node -> node.copy(clusterId = clustering.labels[idx]) }
        } else nodes

        return ManifoldSnapshot(
            nodes = clusteredNodes,
            edges = edges,
            explainedVar1 = var1,
            explainedVar2 = var2,
            explainedVar3 = var3,
            totalFrameCount = n,
            version = version,
            pcaModel = modelParams,
            clustering = clustering
        )
    }

    /**
     * Classical Jacobi rotation algorithm for real symmetric matrices.
     * Returns (eigenvalues[dim], eigenvectors[row][col]) where column k is eigenvector k.
     */
    private fun jacobiEigenDecomposition(
        matrix: Array<DoubleArray>,
        dim: Int
    ): Pair<DoubleArray, Array<DoubleArray>> {
        val a = Array(dim) { r -> matrix[r].clone() }
        val v = Array(dim) { r -> DoubleArray(dim) { c -> if (r == c) 1.0 else 0.0 } }

        for (sweep in 0 until MAX_JACOBI_SWEEPS) {
            var maxOffDiag = 0.0
            for (p in 0 until dim - 1) {
                for (q in p + 1 until dim) {
                    val apq = a[p][q]
                    val absApq = abs(apq)
                    if (absApq > maxOffDiag) maxOffDiag = absApq
                    if (absApq < 1e-10) continue

                    val app = a[p][p]
                    val aqq = a[q][q]
                    val theta = 0.5 * atan2(2.0 * apq, aqq - app)
                    val c = cos(theta)
                    val s = sin(theta)

                    for (k in 0 until dim) {
                        if (k == p || k == q) continue
                        val akp = a[k][p]
                        val akq = a[k][q]
                        val newKp = c * akp - s * akq
                        val newKq = s * akp + c * akq
                        a[k][p] = newKp
                        a[p][k] = newKp
                        a[k][q] = newKq
                        a[q][k] = newKq
                    }

                    val newApp = c * c * app - 2.0 * s * c * apq + s * s * aqq
                    val newAqq = s * s * app + 2.0 * s * c * apq + c * c * aqq
                    a[p][p] = newApp
                    a[q][q] = newAqq
                    a[p][q] = 0.0
                    a[q][p] = 0.0

                    for (k in 0 until dim) {
                        val vkp = v[k][p]
                        val vkq = v[k][q]
                        v[k][p] = c * vkp - s * vkq
                        v[k][q] = s * vkp + c * vkq
                    }
                }
            }
            if (maxOffDiag < 1e-7) break
        }

        val eigenValues = DoubleArray(dim) { i -> a[i][i] }
        return eigenValues to v
    }
}
