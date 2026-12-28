package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ExperimentEntity::class, ExperimentFrameEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SonicDatabase : RoomDatabase() {
    abstract fun experimentDao(): ExperimentDao

    companion object {
        @Volatile
        private var instance: SonicDatabase? = null

        fun getInstance(context: Context): SonicDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SonicDatabase::class.java,
                    "sonic_manifold_lab.db"
                ).build().also { instance = it }
            }
        }
    }
}
