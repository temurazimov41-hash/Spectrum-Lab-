package com.example.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

data class AcousticFrame(
    val index: Int,
    val timestampMs: Long,
    val rms: Float,
    val rmsDb: Float,
    val peakDb: Float,
    val spectralCentroidHz: Float,
    val spectralSpreadHz: Float,
    val spectralFlux: Float,
    val dominantFreqHz: Float,
    val zeroCrossingRate: Float,
    val mfcc: FloatArray,              // 13 coefficients
    val spectrumBands: FloatArray,     // 96 log-spaced visual magnitude bands (0..1) for UI/spectrogram
    val waveformPreview: FloatArray,   // 128 downsampled waveform points (-1..1)
    val featureVector: FloatArray,     // 16D vector fed into PCA (13 MFCC + centroid + spread + flux)
    val pcaX: Float = 0f,
    val pcaY: Float = 0f,
    val pcaZ: Float = 0f,
    // Advanced pro-grade acoustic descriptors
    val dbA: Float = rmsDb,
    val dbC: Float = rmsDb,
    val spectralFlatness: Float = 0f,  // 0 (pure tone) .. 1 (white noise)
    val spectralRolloff85Hz: Float = 0f,
    val crestFactorDb: Float = 0f,     // Peak - RMS (dB)
    val pitchHz: Float = 0f,           // Fundamental F0 via autocorrelation / difference function
    val pitchConfidence: Float = 0f,   // 0..1
    val deltaMfccNorm: Float = 0f,     // L2 norm of frame-to-frame ΔMFCC
    val rtaBands: FloatArray = FloatArray(RtaAnalyzer.BAND_COUNT), // IEC 61260 1/3-octave bands (0..1)
    val harmonicsDb: FloatArray = FloatArray(NoteAndHarmonicDetector.HARMONIC_COUNT) { -60f },
    val thdPercent: Float = 0f
)

/**
 * Standard IEC 61672 A-weighting and C-weighting magnitude curves (power ratio).
 */
object AcousticWeighting {

    fun aWeightGainSq(freqHz: Double): Double {
        if (freqHz <= 1.0) return 0.0
        val f2 = freqHz * freqHz
        val f4 = f2 * f2
        val num = 12194.0 * 12194.0 * f4
        val den = (f2 + 20.6 * 20.6) *
            sqrt((f2 + 107.7 * 107.7) * (f2 + 737.9 * 737.9)) *
            (f2 + 12194.0 * 12194.0)
        if (den <= 1e-18) return 0.0
        val ra = num / den
        // Normalize so 1000 Hz has 0 dB gain (ra(1000) ≈ 0.7943 -> +2.0 dB offset)
        val gainDb = 20.0 * log10(ra.coerceAtLeast(1e-12)) + 2.0
        return 10.0.pow(gainDb / 10.0)
    }

    fun cWeightGainSq(freqHz: Double): Double {
        if (freqHz <= 1.0) return 0.0
        val f2 = freqHz * freqHz
        val num = 12194.0 * 12194.0 * f2
        val den = (f2 + 20.6 * 20.6) * (f2 + 12194.0 * 12194.0)
        if (den <= 1e-18) return 0.0
        val rc = num / den
        val gainDb = 20.0 * log10(rc.coerceAtLeast(1e-12)) + 0.06
        return 10.0.pow(gainDb / 10.0)
    }
}

/**
 * Lightweight YIN-inspired pitch estimator computing cumulative mean normalized difference
 * over a bounded lag window (55 Hz .. 1800 Hz).
 */
object PitchDetector {
    data class Result(val freqHz: Float, val confidence: Float)

    fun detect(samples: FloatArray, sampleRate: Int): Result {
        val n = samples.size
        if (n < 256 || sampleRate < 8000) return Result(0f, 0f)

        // Skip silence / very low energy frames
        var energy = 0.0
        for (s in samples) energy += s * s
        val rms = sqrt(energy / n)
        if (rms < 0.008) return Result(0f, 0f)

        val window = minOf(n / 2, 512)
        val minLag = (sampleRate / 1800).coerceAtLeast(4)
        val maxLag = (sampleRate / 55).coerceAtMost(n - window - 1)
        if (maxLag <= minLag + 2) return Result(0f, 0f)

        val diff = DoubleArray(maxLag + 1)
        for (tau in 1..maxLag) {
            var sum = 0.0
            for (j in 0 until window) {
                val d = samples[j] - samples[j + tau]
                sum += d * d
            }
            diff[tau] = sum
        }

        // Cumulative mean normalized difference function (CMND)
        val cmnd = DoubleArray(maxLag + 1)
        cmnd[0] = 1.0
        var runningSum = 0.0
        for (tau in 1..maxLag) {
            runningSum += diff[tau]
            cmnd[tau] = if (runningSum > 1e-12) diff[tau] * tau / runningSum else 1.0
        }

        val threshold = 0.16
        var chosenTau = -1
        for (tau in minLag until maxLag) {
            if (cmnd[tau] < threshold) {
                var t = tau
                while (t + 1 <= maxLag && cmnd[t + 1] < cmnd[t]) {
                    t++
                }
                chosenTau = t
                break
            }
        }

        if (chosenTau < 0) {
            // Fall back to global minimum if clear periodicity exists
            var bestVal = 1.0
            var bestTau = -1
            for (tau in minLag..maxLag) {
                if (cmnd[tau] < bestVal) {
                    bestVal = cmnd[tau]
                    bestTau = tau
                }
            }
            if (bestTau > 0 && bestVal < 0.35) {
                chosenTau = bestTau
            } else {
                return Result(0f, 0f)
            }
        }

        // Parabolic interpolation around chosenTau
        val refinedTau = if (chosenTau in (minLag + 1) until maxLag) {
            val s0 = cmnd[chosenTau - 1]
            val s1 = cmnd[chosenTau]
            val s2 = cmnd[chosenTau + 1]
            val denom = s0 - 2.0 * s1 + s2
            if (kotlin.math.abs(denom) > 1e-9) {
                (chosenTau + 0.5 * (s0 - s2) / denom).coerceIn(minLag.toDouble(), maxLag.toDouble())
            } else {
                chosenTau.toDouble()
            }
        } else {
            chosenTau.toDouble()
        }

        val freq = (sampleRate / refinedTau).toFloat()
        val conf = (1.0 - cmnd[chosenTau]).coerceIn(0.0, 1.0).toFloat()
        return Result(freq, conf)
    }
}

object SpectralDescriptors {

    data class Result(
        val centroidHz: Float,
        val spreadHz: Float,
        val flux: Float,
        val dominantFreqHz: Float,
        val flatness: Float,
        val rolloff85Hz: Float
    )

    fun compute(
        magnitude: FloatArray,
        power: DoubleArray,
        previousNormalizedMag: FloatArray,
        sampleRate: Int,
        fftSize: Int
    ): Result {
        val bins = magnitude.size
        val freqRes = sampleRate.toDouble() / fftSize.toDouble()

        var magSum = 0.0
        var powerSum = 0.0
        var logPowerSum = 0.0
        var weightedFreqSum = 0.0
        var peakMag = 0f
        var peakBin = 0

        for (k in 1 until bins) {
            val m = magnitude[k]
            val p = power[k].coerceAtLeast(1e-18)
            magSum += m
            powerSum += p
            logPowerSum += ln(p)
            weightedFreqSum += (k * freqRes) * m
            if (m > peakMag) {
                peakMag = m
                peakBin = k
            }
        }

        val validBins = (bins - 1).coerceAtLeast(1)
        val centroid = if (magSum > 1e-9) (weightedFreqSum / magSum) else 0.0

        var spreadAccum = 0.0
        var rolloffAccum = 0.0
        val rolloffTarget = powerSum * 0.85
        var rolloffHz = 0.0
        var foundRolloff = false

        for (k in 1 until bins) {
            val f = k * freqRes
            val m = magnitude[k]
            if (magSum > 1e-9) {
                val diff = f - centroid
                spreadAccum += diff * diff * m
            }
            if (!foundRolloff) {
                rolloffAccum += power[k]
                if (rolloffAccum >= rolloffTarget) {
                    rolloffHz = f
                    foundRolloff = true
                }
            }
        }
        val spread = if (magSum > 1e-9) sqrt(spreadAccum / magSum) else 0.0

        // Spectral Flatness (Wiener entropy): geometric mean / arithmetic mean of power spectrum
        val arithMean = powerSum / validBins
        val geoMean = exp(logPowerSum / validBins)
        val flatness = if (arithMean > 1e-14) (geoMean / arithMean).coerceIn(0.0, 1.0) else 0.0

        // Half-wave rectified L2 spectral flux on normalized magnitude frame
        val normDenom = magSum.coerceAtLeast(1e-7).toFloat()
        var fluxSq = 0.0
        val count = minOf(bins, previousNormalizedMag.size)
        for (k in 0 until count) {
            val cur = magnitude[k] / normDenom
            val diff = cur - previousNormalizedMag[k]
            if (diff > 0f) {
                fluxSq += (diff * diff).toDouble()
            }
            previousNormalizedMag[k] = cur
        }
        val flux = sqrt(fluxSq).toFloat()

        // Parabolic interpolation around peak bin for sub-bin dominant frequency precision
        val refinedBin = if (peakBin in 1 until bins - 1) {
            val alpha = magnitude[peakBin - 1].toDouble()
            val beta = magnitude[peakBin].toDouble()
            val gamma = magnitude[peakBin + 1].toDouble()
            val denom = alpha - 2.0 * beta + gamma
            if (kotlin.math.abs(denom) > 1e-9) {
                (peakBin + 0.5 * (alpha - gamma) / denom).coerceIn(0.0, (bins - 1).toDouble())
            } else {
                peakBin.toDouble()
            }
        } else {
            peakBin.toDouble()
        }

        return Result(
            centroidHz = centroid.toFloat(),
            spreadHz = spread.toFloat(),
            flux = flux,
            dominantFreqHz = (refinedBin * freqRes).toFloat(),
            flatness = flatness.toFloat(),
            rolloff85Hz = rolloffHz.toFloat()
        )
    }

    fun amplitudeToDb(amplitude: Float): Float {
        return (20.0 * log10(amplitude.toDouble().coerceAtLeast(1e-9)))
            .coerceIn(FftProcessor.MIN_DB.toDouble(), 0.0)
            .toFloat()
    }
}

/**
 * Computes real MFCC coefficients via triangular Mel filterbanks + log energy + orthonormal DCT-II.
 */
class MfccExtractor(
    private val sampleRate: Int,
    private val fftSize: Int,
    private val numFilters: Int = 26,
    val numCoeffs: Int = 13,
    minFreqHz: Double = 20.0,
    maxFreqHz: Double = sampleRate / 2.0
) {
    private val binCount = fftSize / 2 + 1
    private val filterBank: Array<DoubleArray>
    private val dctMatrix: Array<DoubleArray>
    private val filterEnergies = DoubleArray(numFilters)

    init {
        val lowMel = hzToMel(minFreqHz)
        val highMel = hzToMel(maxFreqHz.coerceAtMost(sampleRate / 2.0))
        val melPoints = DoubleArray(numFilters + 2) { i ->
            lowMel + (highMel - lowMel) * i / (numFilters + 1)
        }
        val binPoints = IntArray(numFilters + 2) { i ->
            val hz = melToHz(melPoints[i])
            ((fftSize + 1) * hz / sampleRate).toInt().coerceIn(0, binCount - 1)
        }

        filterBank = Array(numFilters) { m ->
            val weights = DoubleArray(binCount)
            val left = binPoints[m]
            val center = binPoints[m + 1]
            val right = binPoints[m + 2]

            if (center > left) {
                for (k in left until center) {
                    weights[k] = (k - left).toDouble() / (center - left).toDouble()
                }
            }
            if (right > center) {
                for (k in center..right) {
                    weights[k] = (right - k).toDouble() / (right - center).toDouble()
                }
            }
            weights
        }

        dctMatrix = Array(numCoeffs) { c ->
            val row = DoubleArray(numFilters)
            val scale = if (c == 0) sqrt(1.0 / numFilters) else sqrt(2.0 / numFilters)
            for (m in 0 until numFilters) {
                row[m] = scale * cos(PI * c * (m + 0.5) / numFilters)
            }
            row
        }
    }

    fun extract(powerSpectrum: DoubleArray): FloatArray {
        for (m in 0 until numFilters) {
            val weights = filterBank[m]
            var energy = 0.0
            for (k in 0 until binCount) {
                val w = weights[k]
                if (w > 0.0) {
                    energy += powerSpectrum[k] * w
                }
            }
            filterEnergies[m] = ln(energy.coerceAtLeast(1e-12))
        }

        val mfcc = FloatArray(numCoeffs)
        for (c in 0 until numCoeffs) {
            val row = dctMatrix[c]
            var sum = 0.0
            for (m in 0 until numFilters) {
                sum += row[m] * filterEnergies[m]
            }
            mfcc[c] = sum.toFloat()
        }
        return mfcc
    }

    private fun hzToMel(hz: Double): Double = 2595.0 * log10(1.0 + hz / 700.0)
    private fun melToHz(mel: Double): Double = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)
}
