package com.example.dsp

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Standard IEC 61260 1/3-octave Real-Time Analyzer (RTA) aggregating real FFT power bins
 * into 28 nominal center frequencies from 31.5 Hz to 16 kHz.
 */
object RtaAnalyzer {

    val CENTER_FREQS_HZ: FloatArray = floatArrayOf(
        31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f, 250f,
        315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f, 2000f, 2500f,
        3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f
    )

    val LABELS: Array<String> = arrayOf(
        "31", "40", "50", "63", "80", "100", "125", "160", "200", "250",
        "315", "400", "500", "630", "800", "1k", "1.25k", "1.6k", "2k", "2.5k",
        "3.15k", "4k", "5k", "6.3k", "8k", "10k", "12.5k", "16k"
    )

    const val BAND_COUNT = 28

    // 2^(1/6) half-bandwidth factor for 1/3-octave bands
    private val HALF_BAND_RATIO = 2.0.pow(1.0 / 6.0)

    /**
     * Aggregates linear FFT power spectrum bins into normalized (0..1) 1/3-octave band levels
     * mapped across [-88 dBFS .. 0 dBFS].
     */
    fun computeBands(
        power: DoubleArray,
        sampleRate: Int,
        fftSize: Int,
        floorDb: Float = DspPipeline.DISPLAY_FLOOR_DB
    ): FloatArray {
        val result = FloatArray(BAND_COUNT)
        val bins = power.size
        if (bins < 4 || sampleRate <= 0 || fftSize <= 0) return result

        val freqRes = sampleRate.toDouble() / fftSize.toDouble()
        val nyquist = sampleRate * 0.5

        for (b in 0 until BAND_COUNT) {
            val fc = CENTER_FREQS_HZ[b].toDouble()
            if (fc >= nyquist) {
                result[b] = 0f
                continue
            }
            val fLow = fc / HALF_BAND_RATIO
            val fHigh = (fc * HALF_BAND_RATIO).coerceAtMost(nyquist)

            var kLow = (fLow / freqRes).toInt().coerceIn(1, bins - 1)
            var kHigh = (fHigh / freqRes).toInt().coerceIn(kLow, bins - 1)
            if (kLow > kHigh) kHigh = kLow

            var bandPower = 0.0
            for (k in kLow..kHigh) {
                bandPower += power[k]
            }
            val db = 10.0 * log10(bandPower.coerceAtLeast(1e-18))
            result[b] = ((db.toFloat() - floorDb) / -floorDb).coerceIn(0f, 1f)
        }
        return result
    }
}

data class Rt60Result(
    val isValid: Boolean,
    val rt60Seconds: Float,
    val method: String,        // "T30", "T20", "EDT", or "N/A"
    val rSquared: Float,       // Linear fit goodness 0..1
    val decayRangeDb: Float,   // Observed decay span from peak to tail
    val message: String
)

/**
 * Estimates room reverberation time (RT60) directly from captured frame RMS energy
 * using Schroeder backward integration and ordinary least-squares decay regression.
 * Never fabricates a value if insufficient decay (< 18 dB) is present.
 */
object Rt60Estimator {

    fun estimate(frames: List<AcousticFrame>): Rt60Result {
        if (frames.size < 8) {
            return Rt60Result(
                isValid = false,
                rt60Seconds = 0f,
                method = "N/A",
                rSquared = 0f,
                decayRangeDb = 0f,
                message = "Need at least 8 frames (record an impulse/clap or decaying sweep)."
            )
        }

        // Locate peak frame energy to start decay integration
        var peakIdx = 0
        var peakEnergy = -1.0
        for (i in frames.indices) {
            val e = (frames[i].rms * frames[i].rms).toDouble()
            if (e > peakEnergy) {
                peakEnergy = e
                peakIdx = i
            }
        }

        val tailCount = frames.size - peakIdx
        if (tailCount < 6 || peakEnergy < 1e-10) {
            return Rt60Result(
                isValid = false,
                rt60Seconds = 0f,
                method = "N/A",
                rSquared = 0f,
                decayRangeDb = 0f,
                message = "Peak occurred too close to the end of the recording to measure decay."
            )
        }

        val timesSec = DoubleArray(tailCount)
        val energies = DoubleArray(tailCount)
        val t0 = frames[peakIdx].timestampMs
        for (i in 0 until tailCount) {
            val fr = frames[peakIdx + i]
            timesSec[i] = (fr.timestampMs - t0) / 1000.0
            energies[i] = (fr.rms * fr.rms).toDouble().coerceAtLeast(1e-12)
        }

        // Schroeder backward cumulative integration
        val edc = DoubleArray(tailCount)
        var cum = 0.0
        for (i in tailCount - 1 downTo 0) {
            cum += energies[i]
            edc[i] = cum
        }
        val edcMax = edc[0].coerceAtLeast(1e-18)
        val edcDb = DoubleArray(tailCount) { i ->
            (10.0 * log10((edc[i] / edcMax).coerceAtLeast(1e-12)))
        }

        val minDb = edcDb.last()
        val observedDecay = (-minDb).toFloat().coerceAtLeast(0f)

        // Choose ISO 3382 fitting window: prefer T30 (-5..-35), then T20 (-5..-25), then EDT (0..-10)
        val (method, loDb, hiDb) = when {
            minDb <= -35.0 -> Triple("T30", -5.0, -35.0)
            minDb <= -25.0 -> Triple("T20", -5.0, -25.0)
            minDb <= -18.0 -> Triple("EDT", 0.0, -10.0)
            else -> {
                return Rt60Result(
                    isValid = false,
                    rt60Seconds = 0f,
                    method = "N/A",
                    rSquared = 0f,
                    decayRangeDb = observedDecay,
                    message = "Insufficient decay (${String.format(java.util.Locale.US, "%.1f", observedDecay)} dB). Record a clap/impulse followed by quiet tail."
                )
            }
        }

        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        for (i in 0 until tailCount) {
            if (edcDb[i] <= loDb && edcDb[i] >= hiDb) {
                xs.add(timesSec[i])
                ys.add(edcDb[i])
            }
        }

        if (xs.size < 3) {
            return Rt60Result(
                isValid = false,
                rt60Seconds = 0f,
                method = "N/A",
                rSquared = 0f,
                decayRangeDb = observedDecay,
                message = "Decay transition too fast for frame rate. Increase overlap to 75%."
            )
        }

        val meanX = xs.average()
        val meanY = ys.average()
        var covXY = 0.0
        var varX = 0.0
        var varY = 0.0
        for (i in xs.indices) {
            val dx = xs[i] - meanX
            val dy = ys[i] - meanY
            covXY += dx * dy
            varX += dx * dx
            varY += dy * dy
        }

        if (varX < 1e-9 || covXY >= -1e-9) {
            return Rt60Result(
                isValid = false,
                rt60Seconds = 0f,
                method = "N/A",
                rSquared = 0f,
                decayRangeDb = observedDecay,
                message = "No monotonic decay slope detected."
            )
        }

        val slopeDbPerSec = covXY / varX // negative
        val rSq = ((covXY * covXY) / (varX * varY).coerceAtLeast(1e-18)).toFloat().coerceIn(0f, 1f)
        val rt60 = (-60.0 / slopeDbPerSec).toFloat().coerceIn(0.02f, 20f)

        return Rt60Result(
            isValid = true,
            rt60Seconds = rt60,
            method = method,
            rSquared = rSq,
            decayRangeDb = observedDecay,
            message = "Fitted via $method (R² = ${String.format(java.util.Locale.US, "%.2f", rSq)}, ${xs.size} pts)"
        )
    }
}
