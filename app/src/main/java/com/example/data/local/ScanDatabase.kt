package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scan_history")
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val cropLabel: String,
    val isPlant: Boolean,
    val healthy: Boolean,
    val severity: String,
    val confidence: Int,
    val photoPath: String,
    val diagnosisJson: String,
    val timestampMillis: Long,
    val languageCode: String
)

@Dao
interface ScanDao {
    @Query("SELECT * FROM scan_history ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<ScanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ScanEntity): Long

    @Query("DELETE FROM scan_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM scan_history")
    suspend fun clearAll()
}

@Database(entities = [ScanEntity::class], version = 1, exportSchema = false)
abstract class CropDoctorDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao

    companion object {
        @Volatile
        private var instance: CropDoctorDatabase? = null

        fun getInstance(context: Context): CropDoctorDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CropDoctorDatabase::class.java,
                    "crop_doctor.db"
                ).build().also { instance = it }
            }
    }
}
