package com.example.audio

enum class WindowType(val label: String, val shortLabel: String) {
    HANN("Hann", "HANN"),
    HAMMING("Hamming", "HAMM"),
    BLACKMAN("Blackman", "BLCK"),
    RECTANGULAR("Rectangular", "RECT")
}

enum class AnalysisState {
    IDLE,
    RECORDING,
    PAUSED,
    IMPORTING,
    LOADED_FILE
}

data class AnalysisConfig(
    val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    val fftSize: Int = 1024,
    val overlapRatio: Float = 0.50f,
    val windowType: WindowType = WindowType.HANN
) {
    val hopSize: Int
        get() = (fftSize * (1f - overlapRatio.coerceIn(0f, 0.875f)))
            .toInt()
            .coerceAtLeast(64)

    val windowDurationMs: Float
        get() = (fftSize.toFloat() / sampleRate.toFloat()) * 1000f

    val hopDurationMs: Float
        get() = (hopSize.toFloat() / sampleRate.toFloat()) * 1000f

    companion object {
        const val DEFAULT_SAMPLE_RATE = 44100
        val SUPPORTED_FFT_SIZES = listOf(512, 1024, 2048, 4096)
        val SUPPORTED_OVERLAPS = listOf(0.25f, 0.50f, 0.75f)
    }
}

data class AudioSourceMetadata(
    val sourceType: String, // "MICROPHONE", "WAV", "MP3", "AUDIO"
    val sourceName: String,
    val sampleRate: Int,
    val channels: Int,
    val durationMs: Long
)
