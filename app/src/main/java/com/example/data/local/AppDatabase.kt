package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.LocalPostArchiveRecord
import com.example.data.model.LocalProjectRecord

@Dao
interface LocalLegacyProjectDao {
    @Query("SELECT * FROM projects ORDER BY createdAt DESC")
    suspend fun getAll(): List<LocalProjectRecord>
}

@Dao
interface LocalLegacyPostDao {
    @Query("SELECT * FROM post_archive ORDER BY createdAt DESC")
    suspend fun getAll(): List<LocalPostArchiveRecord>
}

/**
 * Legacy Room database kept read-compatible so previously saved on-device records
 * are never dropped or deleted during cloud migration.
 */
@Database(
    entities = [LocalProjectRecord::class, LocalPostArchiveRecord::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun legacyProjectDao(): LocalLegacyProjectDao
    abstract fun legacyPostDao(): LocalLegacyPostDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "my_publish_again.db"
                ).build().also { INSTANCE = it }
            }
    }
}
