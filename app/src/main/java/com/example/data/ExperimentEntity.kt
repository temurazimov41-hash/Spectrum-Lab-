package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "experiments")
data class ExperimentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val notes: String,
    val sourceType: String,      // "MICROPHONE", "WAV", "MP3", "AUDIO"
    val sourceName: String,
    val sampleRate: Int,
    val fftSize: Int,
    val overlapRatio: Float,
    val windowType: String,
    val durationMs: Long,
    val frameCount: Int,
    val meanCentroidHz: Float,
    val meanSpreadHz: Float,
    val meanFlux: Float,
    val meanRmsDb: Float,
    val peakFreqHz: Float,
    val pcaVar1: Float,
    val pcaVar2: Float,
    val pcaVar3: Float,
    val meanMfccCsv: String,     // 13 comma-separated floats
    val createdAt: Long = System.currentTimeMillis()
) {
    fun parsedMeanMfcc(): FloatArray {
        val parts = meanMfccCsv.split(',')
        return FloatArray(13) { idx ->
            parts.getOrNull(idx)?.toFloatOrNull() ?: 0f
        }
    }
}

@Entity(
    tableName = "experiment_frames",
    foreignKeys = [
        ForeignKey(
            entity = ExperimentEntity::class,
            parentColumns = ["id"],
            childColumns = ["experimentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("experimentId")]
)
data class ExperimentFrameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val experimentId: Long,
    val frameIndex: Int,
    val timestampMs: Long,
    val rmsDb: Float,
    val peakDb: Float,
    val centroidHz: Float,
    val spreadHz: Float,
    val flux: Float,
    val dominantFreqHz: Float,
    val zeroCrossingRate: Float,
    val pcaX: Float,
    val pcaY: Float,
    val pcaZ: Float,
    val mfccCsv: String,
    val spectrumCsv: String      // Downsampled 48 bands (0..1) for compact reloadable spectrogram
)
