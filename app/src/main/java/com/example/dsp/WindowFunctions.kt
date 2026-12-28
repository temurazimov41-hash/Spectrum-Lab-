package com.example.dsp

import com.example.audio.WindowType
import kotlin.math.PI
import kotlin.math.cos

object WindowFunctions {

    /**
     * Generates window coefficients and returns both weights and coherent gain
     * (mean weight) so FFT magnitude readings stay properly scaled across window types.
     */
    fun generate(type: WindowType, size: Int): Pair<DoubleArray, Double> {
        val w = DoubleArray(size)
        if (size <= 1) {
            if (size == 1) w[0] = 1.0
            return w to 1.0
        }
        val nMinus1 = (size - 1).toDouble()
        var sum = 0.0
        for (n in 0 until size) {
            val value = when (type) {
                WindowType.HANN -> 0.5 * (1.0 - cos(2.0 * PI * n / nMinus1))
                WindowType.HAMMING -> 0.54 - 0.46 * cos(2.0 * PI * n / nMinus1)
                WindowType.BLACKMAN ->
                    0.42 - 0.5 * cos(2.0 * PI * n / nMinus1) + 0.08 * cos(4.0 * PI * n / nMinus1)
                WindowType.RECTANGULAR -> 1.0
            }
            w[n] = value
            sum += value
        }
        val coherentGain = (sum / size).coerceAtLeast(1e-9)
        return w to coherentGain
    }
}
