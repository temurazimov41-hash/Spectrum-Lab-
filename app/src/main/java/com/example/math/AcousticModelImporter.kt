package com.example.math

import com.example.audio.AnalysisConfig
import com.example.audio.AudioSourceMetadata
import com.example.audio.WindowType
import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.pow

data class ImportedModelData(
    val title: String,
    val notes: String,
    val metadata: AudioSourceMetadata,
    val config: AnalysisConfig,
    val frames: List<AcousticFrame>,
    val markers: List<AcousticEventMarker>
)

/**
 * Re-imports previously exported `sonic_manifold_acoustic_model` JSON files
 * so researchers can share, reopen, and inspect 3D manifolds across devices.
 */
object AcousticModelImporter {

    fun parseJson(rawJson: String): Result<ImportedModelData> = runCatching {
        val root = JSONObject(rawJson)
        val schema = root.optString("schema", "")
        require(schema == "sonic_manifold_acoustic_model") {
            "Unrecognized model schema (expected sonic_manifold_acoustic_model)."
        }

        val title = root.optString("title", "Imported Model")
        val notes = root.optString("notes", "")
        val acq = root.getJSONObject("acquisition")

        val sampleRate = acq.optInt("sample_rate_hz", 44100).coerceAtLeast(8000)
        val fftSize = acq.optInt("fft_size", 1024)
        val overlap = acq.optDouble("overlap_ratio", 0.5).toFloat().coerceIn(0f, 0.875f)
        val winName = acq.optString("window_function", "HANN")
        val winType = runCatching { WindowType.valueOf(winName) }.getOrDefault(WindowType.HANN)
        val durationMs = acq.optLong("duration_ms", 0L)

        val framesArr = root.optJSONArray("frames")
        require(framesArr != null && framesArr.length() > 0) {
            "JSON model contains no frame vectors. Re-export with frame vectors enabled."
        }

        val frames = ArrayList<AcousticFrame>(framesArr.length())
        for (i in 0 until framesArr.length()) {
            val f = framesArr.getJSONObject(i)
            val idx = f.optInt("i", i)
            val tMs = f.optLong("t_ms", i * 25L)
            val rmsDb = f.optDouble("rms_db", -60.0).toFloat()
            val dbA = f.optDouble("db_a", rmsDb.toDouble()).toFloat()
            val dbC = f.optDouble("db_c", rmsDb.toDouble()).toFloat()
            val centroid = f.optDouble("centroid_hz", 0.0).toFloat()
            val spread = f.optDouble("spread_hz", 0.0).toFloat()
            val flux = f.optDouble("flux", 0.0).toFloat()
            val peakHz = f.optDouble("peak_hz", centroid.toDouble()).toFloat()
            val zcr = f.optDouble("zcr", 0.0).toFloat()
            val flatness = f.optDouble("flatness", 0.0).toFloat()
            val rolloff = f.optDouble("rolloff85_hz", 0.0).toFloat()
            val crest = f.optDouble("crest_db", 0.0).toFloat()
            val pitchHz = f.optDouble("pitch_hz", 0.0).toFloat()
            val pitchConf = f.optDouble("pitch_conf", 0.0).toFloat()

            val pcaArr = f.optJSONArray("pca_xyz")
            val px = pcaArr?.optDouble(0, 0.0)?.toFloat() ?: 0f
            val py = pcaArr?.optDouble(1, 0.0)?.toFloat() ?: 0f
            val pz = pcaArr?.optDouble(2, 0.0)?.toFloat() ?: 0f

            val mfccArr = f.optJSONArray("mfcc")
            val mfcc = FloatArray(13) { c -> mfccArr?.optDouble(c, 0.0)?.toFloat() ?: 0f }

            val featureVec = FloatArray(DspPipeline.FEATURE_DIM)
            for (c in 0 until 13) featureVec[c] = mfcc[c]
            featureVec[13] = ln(1.0 + centroid.coerceAtLeast(0f)).toFloat()
            featureVec[14] = ln(1.0 + spread.coerceAtLeast(0f)).toFloat()
            featureVec[15] = flux

            frames.add(
                AcousticFrame(
                    index = idx,
                    timestampMs = tMs,
                    rms = 10.0.pow(rmsDb / 20.0).toFloat(),
                    rmsDb = rmsDb,
                    peakDb = rmsDb + crest,
                    spectralCentroidHz = centroid,
                    spectralSpreadHz = spread,
                    spectralFlux = flux,
                    dominantFreqHz = peakHz,
                    zeroCrossingRate = zcr,
                    mfcc = mfcc,
                    spectrumBands = FloatArray(DspPipeline.VISUAL_BANDS),
                    waveformPreview = FloatArray(DspPipeline.WAVEFORM_POINTS),
                    featureVector = featureVec,
                    pcaX = px,
                    pcaY = py,
                    pcaZ = pz,
                    dbA = dbA,
                    dbC = dbC,
                    spectralFlatness = flatness,
                    spectralRolloff85Hz = rolloff,
                    crestFactorDb = crest,
                    pitchHz = pitchHz,
                    pitchConfidence = pitchConf
                )
            )
        }

        val markers = ArrayList<AcousticEventMarker>()
        val markersArr = root.optJSONArray("event_markers")
        if (markersArr != null) {
            for (i in 0 until markersArr.length()) {
                val m = markersArr.getJSONObject(i)
                markers.add(
                    AcousticEventMarker(
                        id = i + 1L,
                        timestampMs = m.optLong("t_ms", 0L),
                        label = m.optString("label", "Marker ${i + 1}")
                    )
                )
            }
        }

        ImportedModelData(
            title = title,
            notes = notes,
            metadata = AudioSourceMetadata(
                sourceType = "JSON",
                sourceName = title,
                sampleRate = sampleRate,
                channels = 1,
                durationMs = durationMs
            ),
            config = AnalysisConfig(
                sampleRate = sampleRate,
                fftSize = fftSize,
                overlapRatio = overlap,
                windowType = winType
            ),
            frames = frames,
            markers = markers
        )
    }
}
