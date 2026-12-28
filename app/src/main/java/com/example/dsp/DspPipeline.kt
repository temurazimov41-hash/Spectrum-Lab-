package com.example.dsp

import com.example.audio.AnalysisConfig
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Thread-confined real-time DSP pipeline executing windowing, FFT, optional noise-floor
 * subtraction, IEC A/C-weighting, pitch detection, spectral descriptors, and MFCC extraction.
 */
class DspPipeline(initialConfig: AnalysisConfig) {

    var config: AnalysisConfig = initialConfig
        private set

    private var fft = FftProcessor(initialConfig.fftSize)
    private var mfccExtractor = MfccExtractor(initialConfig.sampleRate, initialConfig.fftSize)
    private var windowPair = WindowFunctions.generate(initialConfig.windowType, initialConfig.fftSize)

    private var windowedBuffer = DoubleArray(initialConfig.fftSize)
    private var magnitudeBuffer = FloatArray(fft.binCount)
    private var powerBuffer = DoubleArray(fft.binCount)
    private var dbBuffer = FloatArray(fft.binCount)
    private var prevNormMag = FloatArray(fft.binCount)
    private var prevMfcc = FloatArray(13)
    private var hasPrevMfcc = false

    private var aWeightSq = DoubleArray(fft.binCount)
    private var cWeightSq = DoubleArray(fft.binCount)
    private var bandStartBin = IntArray(VISUAL_BANDS)
    private var bandEndBin = IntArray(VISUAL_BANDS)

    // Optional spectral noise subtraction profile (in linear magnitude per FFT bin)
    @Volatile
    private var noiseProfileMag: FloatArray? = null

    init {
        computeFrequencyTables()
    }

    fun reconfigure(newConfig: AnalysisConfig) {
        val sizeChanged = newConfig.fftSize != config.fftSize
        val rateChanged = newConfig.sampleRate != config.sampleRate
        val windowChanged = newConfig.windowType != config.windowType

        config = newConfig

        if (sizeChanged) {
            fft = FftProcessor(newConfig.fftSize)
            windowedBuffer = DoubleArray(newConfig.fftSize)
            magnitudeBuffer = FloatArray(fft.binCount)
            powerBuffer = DoubleArray(fft.binCount)
            dbBuffer = FloatArray(fft.binCount)
            prevNormMag = FloatArray(fft.binCount)
            noiseProfileMag = null
        }
        if (sizeChanged || rateChanged) {
            mfccExtractor = MfccExtractor(newConfig.sampleRate, newConfig.fftSize)
            computeFrequencyTables()
        }
        if (sizeChanged || windowChanged) {
            windowPair = WindowFunctions.generate(newConfig.windowType, newConfig.fftSize)
        }
    }

    fun resetHistory() {
        prevNormMag.fill(0f)
        prevMfcc.fill(0f)
        hasPrevMfcc = false
    }

    fun setNoiseFloorProfile(profile: FloatArray?) {
        noiseProfileMag = profile?.takeIf { it.size == fft.binCount }?.copyOf()
    }

    fun captureCurrentMagnitudeSnapshot(): FloatArray = magnitudeBuffer.copyOf()

    private fun computeFrequencyTables() {
        val minFreq = 30.0
        val maxFreq = (config.sampleRate / 2.0).coerceAtLeast(1000.0)
        val freqRes = config.sampleRate.toDouble() / config.fftSize.toDouble()
        val maxBin = fft.binCount - 1

        aWeightSq = DoubleArray(fft.binCount) { k -> AcousticWeighting.aWeightGainSq(k * freqRes) }
        cWeightSq = DoubleArray(fft.binCount) { k -> AcousticWeighting.cWeightGainSq(k * freqRes) }

        for (i in 0 until VISUAL_BANDS) {
            val t0 = i.toDouble() / VISUAL_BANDS
            val t1 = (i + 1).toDouble() / VISUAL_BANDS
            val f0 = minFreq * (maxFreq / minFreq).pow(t0)
            val f1 = minFreq * (maxFreq / minFreq).pow(t1)
            val b0 = (f0 / freqRes).toInt().coerceIn(1, maxBin)
            val b1 = (f1 / freqRes).toInt().coerceIn(b0, maxBin)
            bandStartBin[i] = b0
            bandEndBin[i] = b1
        }
    }

    fun processFrame(
        samples: FloatArray,
        frameIndex: Int,
        timestampMs: Long
    ): AcousticFrame {
        val n = config.fftSize
        val (windowWeights, coherentGain) = windowPair

        var sumSq = 0.0
        var peakAbs = 0f
        var zeroCrossings = 0
        var prevSample = if (samples.isNotEmpty()) samples[0] else 0f

        for (i in 0 until n) {
            val s = samples[i]
            sumSq += (s * s).toDouble()
            val absS = kotlin.math.abs(s)
            if (absS > peakAbs) peakAbs = absS
            if (i > 0 && ((s >= 0f && prevSample < 0f) || (s < 0f && prevSample >= 0f))) {
                zeroCrossings++
            }
            prevSample = s
            windowedBuffer[i] = s * windowWeights[i]
        }

        val rms = sqrt(sumSq / n).toFloat()
        val rmsDb = SpectralDescriptors.amplitudeToDb(rms)
        val peakDb = SpectralDescriptors.amplitudeToDb(peakAbs)
        val crestFactorDb = (peakDb - rmsDb).coerceIn(0f, 48f)
        val zcr = zeroCrossings.toFloat() / (n - 1).coerceAtLeast(1)

        fft.computeSpectrum(
            windowedInput = windowedBuffer,
            coherentGain = coherentGain,
            outMagnitude = magnitudeBuffer,
            outPower = powerBuffer,
            outDb = dbBuffer
        )

        // Optional spectral subtraction for background noise suppression
        val noise = noiseProfileMag
        if (noise != null) {
            for (k in 0 until fft.binCount) {
                val cleaned = (magnitudeBuffer[k] - noise[k] * 0.92f).coerceAtLeast(1e-6f)
                magnitudeBuffer[k] = cleaned
                powerBuffer[k] = (cleaned * cleaned).toDouble()
                dbBuffer[k] = (20.0 * log10(cleaned.toDouble().coerceAtLeast(1e-9)))
                    .coerceIn(FftProcessor.MIN_DB.toDouble(), 0.0)
                    .toFloat()
            }
        }

        // Compute A-weighted and C-weighted RMS dBFS from power spectrum (Parseval-consistent scaling)
        var rawWeightedEnergy = 0.0
        var aWeightedEnergy = 0.0
        var cWeightedEnergy = 0.0
        for (k in 1 until fft.binCount) {
            val p = powerBuffer[k]
            rawWeightedEnergy += p
            aWeightedEnergy += p * aWeightSq[k]
            cWeightedEnergy += p * cWeightSq[k]
        }
        val energyRatioA = if (rawWeightedEnergy > 1e-18) (aWeightedEnergy / rawWeightedEnergy) else 1.0
        val energyRatioC = if (rawWeightedEnergy > 1e-18) (cWeightedEnergy / rawWeightedEnergy) else 1.0
        val dbA = (rmsDb + 10.0 * log10(energyRatioA.coerceAtLeast(1e-9)))
            .coerceIn(FftProcessor.MIN_DB.toDouble(), 0.0)
            .toFloat()
        val dbC = (rmsDb + 10.0 * log10(energyRatioC.coerceAtLeast(1e-9)))
            .coerceIn(FftProcessor.MIN_DB.toDouble(), 0.0)
            .toFloat()

        val descriptors = SpectralDescriptors.compute(
            magnitude = magnitudeBuffer,
            power = powerBuffer,
            previousNormalizedMag = prevNormMag,
            sampleRate = config.sampleRate,
            fftSize = n
        )

        val pitch = PitchDetector.detect(samples, config.sampleRate)
        val rtaBands = RtaAnalyzer.computeBands(powerBuffer, config.sampleRate, n)
        val harmonicFund = if (pitch.confidence >= 0.45f && pitch.freqHz >= 45f) pitch.freqHz else descriptors.dominantFreqHz
        val harmonics = NoteAndHarmonicDetector.analyzeHarmonics(harmonicFund, magnitudeBuffer, config.sampleRate, n)
        val mfcc = mfccExtractor.extract(powerBuffer)

        var deltaNorm = 0f
        if (hasPrevMfcc) {
            var dSq = 0.0
            for (c in 0 until 13) {
                val d = (mfcc[c] - prevMfcc[c]).toDouble()
                dSq += d * d
            }
            deltaNorm = sqrt(dSq).toFloat()
        }
        System.arraycopy(mfcc, 0, prevMfcc, 0, 13)
        hasPrevMfcc = true

        // Normalized visual bands (0..1) mapped logarithmically from -88 dB to 0 dB
        val visualBands = FloatArray(VISUAL_BANDS)
        for (i in 0 until VISUAL_BANDS) {
            val start = bandStartBin[i]
            val end = bandEndBin[i]
            var maxDb = FftProcessor.MIN_DB
            for (k in start..end) {
                val v = dbBuffer[k]
                if (v > maxDb) maxDb = v
            }
            visualBands[i] = ((maxDb - DISPLAY_FLOOR_DB) / -DISPLAY_FLOOR_DB).coerceIn(0f, 1f)
        }

        // Downsampled waveform preview for oscilloscope
        val wavePreview = FloatArray(WAVEFORM_POINTS)
        val step = n.toFloat() / WAVEFORM_POINTS
        for (i in 0 until WAVEFORM_POINTS) {
            val idx = (i * step).toInt().coerceIn(0, n - 1)
            wavePreview[i] = samples[idx]
        }

        // 16D feature vector fed into real PCA engine
        val featureVec = FloatArray(FEATURE_DIM)
        for (c in 0 until 13) {
            featureVec[c] = mfcc[c]
        }
        featureVec[13] = ln(1.0 + descriptors.centroidHz.coerceAtLeast(0f)).toFloat()
        featureVec[14] = ln(1.0 + descriptors.spreadHz.coerceAtLeast(0f)).toFloat()
        featureVec[15] = descriptors.flux

        return AcousticFrame(
            index = frameIndex,
            timestampMs = timestampMs,
            rms = rms,
            rmsDb = rmsDb,
            peakDb = peakDb,
            spectralCentroidHz = descriptors.centroidHz,
            spectralSpreadHz = descriptors.spreadHz,
            spectralFlux = descriptors.flux,
            dominantFreqHz = descriptors.dominantFreqHz,
            zeroCrossingRate = zcr,
            mfcc = mfcc,
            spectrumBands = visualBands,
            waveformPreview = wavePreview,
            featureVector = featureVec,
            dbA = dbA,
            dbC = dbC,
            spectralFlatness = descriptors.flatness,
            spectralRolloff85Hz = descriptors.rolloff85Hz,
            crestFactorDb = crestFactorDb,
            pitchHz = pitch.freqHz,
            pitchConfidence = pitch.confidence,
            deltaMfccNorm = deltaNorm,
            rtaBands = rtaBands,
            harmonicsDb = harmonics.relativeDb,
            thdPercent = harmonics.thdPercent
        )
    }

    companion object {
        const val VISUAL_BANDS = 96
        const val WAVEFORM_POINTS = 128
        const val FEATURE_DIM = 16
        const val DISPLAY_FLOOR_DB = -88f
    }
}
