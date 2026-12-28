package com.example.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Iterative in-place Radix-2 Cooley-Tukey FFT processor optimized for real-time audio.
 * Reuses internal working buffers so zero large arrays are allocated per audio frame.
 */
class FftProcessor(val size: Int) {

    init {
        require(size > 0 && (size and (size - 1)) == 0) {
            "FFT size must be a power of 2, got $size"
        }
    }

    val binCount: Int = size / 2 + 1

    private val real = DoubleArray(size)
    private val imag = DoubleArray(size)
    private val bitRev = IntArray(size)

    init {
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) {
            var x = i
            var r = 0
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x ushr 1
            }
            bitRev[i] = r
        }
    }

    /**
     * Computes single-sided linear magnitude spectrum and dBFS spectrum
     * from a pre-windowed real-valued input signal of length [size].
     */
    fun computeSpectrum(
        windowedInput: DoubleArray,
        coherentGain: Double,
        outMagnitude: FloatArray,
        outPower: DoubleArray,
        outDb: FloatArray
    ) {
        for (i in 0 until size) {
            val idx = bitRev[i]
            real[idx] = windowedInput[i]
            imag[idx] = 0.0
        }

        var len = 2
        while (len <= size) {
            val halfLen = len ushr 1
            val angleStep = -2.0 * PI / len
            val wStepReal = cos(angleStep)
            val wStepImag = sin(angleStep)

            var i = 0
            while (i < size) {
                var wReal = 1.0
                var wImag = 0.0
                for (j in 0 until halfLen) {
                    val evenIdx = i + j
                    val oddIdx = evenIdx + halfLen
                    val tReal = wReal * real[oddIdx] - wImag * imag[oddIdx]
                    val tImag = wReal * imag[oddIdx] + wImag * real[oddIdx]

                    real[oddIdx] = real[evenIdx] - tReal
                    imag[oddIdx] = imag[evenIdx] - tImag
                    real[evenIdx] += tReal
                    imag[evenIdx] += tImag

                    val nextWReal = wReal * wStepReal - wImag * wStepImag
                    wImag = wReal * wStepImag + wImag * wStepReal
                    wReal = nextWReal
                }
                i += len
            }
            len = len shl 1
        }

        val scale = 2.0 / (size.toDouble() * coherentGain.coerceAtLeast(1e-9))
        for (k in 0 until binCount) {
            val r = real[k]
            val im = imag[k]
            val rawMag2 = r * r + im * im
            val binScale = if (k == 0 || k == size / 2) scale * 0.5 else scale
            val mag = sqrt(rawMag2) * binScale
            outMagnitude[k] = mag.toFloat()
            outPower[k] = (mag * mag)
            val db = (20.0 * log10(mag + 1e-9)).coerceIn(MIN_DB.toDouble(), 0.0)
            outDb[k] = db.toFloat()
        }
    }

    companion object {
        const val MIN_DB = -96f
    }
}
