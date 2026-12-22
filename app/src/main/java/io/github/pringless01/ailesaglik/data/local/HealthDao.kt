package io.github.pringless01.ailesaglik.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.pringless01.ailesaglik.data.model.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface HealthDao {

    @Query("SELECT * FROM measurements ORDER BY timestampMillis DESC")
    fun observeAllMeasurements(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE circleId = :circleId OR circleId = '' ORDER BY timestampMillis DESC")
    fun observeMeasurementsForCircle(circleId: String): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE syncStatus != :syncedStatus ORDER BY timestampMillis ASC")
    suspend fun getUnsyncedMeasurements(syncedStatus: SyncStatus = SyncStatus.SYNCED): List<MeasurementEntity>

    @Query("SELECT * FROM measurements WHERE timestampMillis >= :sinceMillis")
    suspend fun getMeasurementsSince(sinceMillis: Long): List<MeasurementEntity>

    @Query("SELECT MAX(timestampMillis) FROM measurements WHERE authorPubKey = :authorPubKey")
    suspend fun getLatestMeasurementMillisBy(authorPubKey: String): Long?

    @Query("SELECT EXISTS(SELECT 1 FROM measurements WHERE id = :id)")
    suspend fun measurementExists(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMeasurementIfAbsent(measurement: MeasurementEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeasurement(measurement: MeasurementEntity)

    @Query("UPDATE measurements SET syncStatus = :status, nostrEventId = :eventId WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus, eventId: String?)

    @Query("UPDATE measurements SET circleId = :circleId, syncStatus = :pendingStatus WHERE circleId = ''")
    suspend fun assignLocalMeasurementsToCircle(
        circleId: String,
        pendingStatus: SyncStatus = SyncStatus.PENDING
    )

    @Query("DELETE FROM measurements WHERE id = :id")
    suspend fun deleteMeasurement(id: String)

    @Query("DELETE FROM measurements")
    suspend fun clearAllMeasurements()

    // Family Circles (multi-group support)
    @Query("SELECT * FROM family_circles ORDER BY createdAtMillis ASC")
    fun observeAllCircles(): Flow<List<FamilyCircleEntity>>

    @Query("SELECT * FROM family_circles ORDER BY createdAtMillis ASC")
    suspend fun getAllCircles(): List<FamilyCircleEntity>

    @Query("SELECT * FROM family_circles WHERE circleId = :circleId LIMIT 1")
    suspend fun getCircleById(circleId: String): FamilyCircleEntity?

    @Query("SELECT * FROM family_circles ORDER BY createdAtMillis DESC LIMIT 1")
    fun observeActiveCircle(): Flow<FamilyCircleEntity?>

    @Query("SELECT * FROM family_circles ORDER BY createdAtMillis DESC LIMIT 1")
    suspend fun getActiveCircle(): FamilyCircleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCircle(circle: FamilyCircleEntity)

    @Query("DELETE FROM family_circles WHERE circleId = :circleId")
    suspend fun deleteCircleById(circleId: String)

    @Query("DELETE FROM measurements WHERE circleId = :circleId AND authorPubKey != :myPubKey")
    suspend fun deleteForeignMeasurementsForCircle(circleId: String, myPubKey: String)

    @Query("UPDATE measurements SET circleId = '' WHERE circleId = :circleId AND authorPubKey = :myPubKey")
    suspend fun detachOwnMeasurementsFromCircle(circleId: String, myPubKey: String)

    @Query("DELETE FROM family_circles")
    suspend fun clearCircles()
}
