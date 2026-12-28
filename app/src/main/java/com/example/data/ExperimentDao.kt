package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExperimentDao {
    @Query("SELECT * FROM experiments ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ExperimentEntity>>

    @Query("SELECT * FROM experiments WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ExperimentEntity?

    @Query("SELECT * FROM experiment_frames WHERE experimentId = :experimentId ORDER BY frameIndex ASC")
    suspend fun getFramesForExperiment(experimentId: Long): List<ExperimentFrameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExperiment(experiment: ExperimentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFrames(frames: List<ExperimentFrameEntity>)

    @Query("DELETE FROM experiments WHERE id = :id")
    suspend fun deleteExperimentById(id: Long)
}
