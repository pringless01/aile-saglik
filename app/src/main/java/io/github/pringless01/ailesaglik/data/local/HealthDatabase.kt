package io.github.pringless01.ailesaglik.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Local SQLite database for measurements and family circles.
 * NOTE: Never enable fallbackToDestructiveMigration() so all user data is preserved across app updates.
 */
@Database(
    entities = [MeasurementEntity::class, FamilyCircleEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(HealthConverters::class)
abstract class HealthDatabase : RoomDatabase() {

    abstract fun healthDao(): HealthDao

    companion object {
        @Volatile
        private var INSTANCE: HealthDatabase? = null

        fun getInstance(context: Context): HealthDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HealthDatabase::class.java,
                    "aile_saglik.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
