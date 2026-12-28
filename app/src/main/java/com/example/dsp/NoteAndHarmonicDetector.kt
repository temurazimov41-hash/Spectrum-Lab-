package com.example.dsp

import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class MusicalNote(
    val noteName: String,     // e.g., "A"
    val octave: Int,          // e.g., 4
    val centsDeviation: Float,// -50f .. +50f
    val exactMidi: Float,
    val targetFreqHz: Float
) {
    val fullLabel: String get() = "$noteName$octave"
}

data class HarmonicAnalysis(
    val relativeDb: FloatArray, // H1..H6 in dB relative to H1 (H1 = 0 dB)
    val thdPercent: Float       // Total Harmonic Distortion estimate (%)
)

/**
 * Equal-temperament musical note converter (A4 = 440 Hz) and real FFT harmonic overtone extractor.
 */
object NoteAndHarmonicDetector {

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    const val HARMONIC_COUNT = 6

    fun freqToNote(freqHz: Float, a4Hz: Float = 440f): MusicalNote? {
        if (!freqHz.isFinite() || freqHz < 27.5f || freqHz > 12000f) return null
        val midi = 69.0 + 12.0 * log2(freqHz.toDouble() / a4Hz.toDouble())
        val nearestMidi = midi.roundToInt()
        val cents = ((midi - nearestMidi) * 100.0).toFloat().coerceIn(-50f, 50f)
        val noteIdx = ((nearestMidi % 12) + 12) % 12
        val octave = (nearestMidi / 12) - 1
        val targetFreq = (a4Hz.toDouble() * Math.pow(2.0, (nearestMidi - 69) / 12.0)).toFloat()
        return MusicalNote(
            noteName = NOTE_NAMES[noteIdx],
            octave = octave,
            centsDeviation = cents,
            exactMidi = midi.toFloat(),
            targetFreqHz = targetFreq
        )
    }

    /**
     * Measures real harmonic peak amplitudes at k * f0 (k = 1..6) from FFT magnitude spectrum,
     * returning levels in dB relative to fundamental H1 and Total Harmonic Distortion (THD %).
     */
    fun analyzeHarmonics(
        fundamentalHz: Float,
        magnitude: FloatArray,
        sampleRate: Int,
        fftSize: Int
    ): HarmonicAnalysis {
        val relDb = FloatArray(HARMONIC_COUNT) { -60f }
        if (fundamentalHz < 45f || magnitude.size < 4 || sampleRate <= 0 || fftSize <= 0) {
            return HarmonicAnalysis(relDb, 0f)
        }

        val freqRes = sampleRate.toDouble() / fftSize.toDouble()
        val nyquist = sampleRate * 0.5
        val peaks = DoubleArray(HARMONIC_COUNT)

        for (h in 1..HARMONIC_COUNT) {
            val targetHz = fundamentalHz * h
            if (targetHz >= nyquist - freqRes) break
            val centerBin = (targetHz / freqRes).roundToInt()
            val searchRadius = maxOf(2, (targetHz * 0.03 / freqRes).toInt()).coerceAtMost(6)
            val b0 = (centerBin - searchRadius).coerceIn(1, magnitude.lastIndex)
            val b1 = (centerBin + searchRadius).coerceIn(b0, magnitude.lastIndex)

            var maxMag = 0.0
            for (k in b0..b1) {
                val m = magnitude[k].toDouble()
                if (m > maxMag) maxMag = m
            }
            peaks[h - 1] = maxMag
        }

        val h1 = peaks[0].coerceAtLeast(1e-9)
        var upperSumSq = 0.0
        for (h in 0 until HARMONIC_COUNT) {
            if (peaks[h] > 1e-9) {
                val ratio = peaks[h] / h1
                relDb[h] = (20.0 * log10(ratio)).toFloat().coerceIn(-60f, 18f)
                if (h >= 1) {
                    upperSumSq += peaks[h] * peaks[h]
                }
            }
        }
        relDb[0] = 0f
        val thd = (sqrt(upperSumSq) / h1 * 100.0).toFloat().coerceIn(0f, 200f)
        return HarmonicAnalysis(relDb, thd)
    }
}
