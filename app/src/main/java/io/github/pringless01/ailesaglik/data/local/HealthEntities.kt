package io.github.pringless01.ailesaglik.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.HealthEvaluator
import io.github.pringless01.ailesaglik.data.model.HealthSeverity
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.data.model.SyncStatus
import io.github.pringless01.ailesaglik.sync.CircleCrypto

@Entity(
    tableName = "measurements",
    indices = [
        Index(value = ["circleId", "timestampMillis"]),
        Index(value = ["syncStatus"])
    ]
)
data class MeasurementEntity(
    @PrimaryKey val id: String,
    val circleId: String,
    val authorPubKey: String,
    val authorName: String,
    val type: MeasurementType,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val pulse: Int? = null,
    val glucoseMgDl: Int? = null,
    val glucoseContext: GlucoseContext? = null,
    val timestampMillis: Long,
    val note: String? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val nostrEventId: String? = null
) {
    fun severity(): HealthSeverity = when (type) {
        MeasurementType.BLOOD_PRESSURE -> HealthEvaluator.evaluateBloodPressure(systolic, diastolic)
        MeasurementType.BLOOD_GLUCOSE -> HealthEvaluator.evaluateGlucose(glucoseMgDl, glucoseContext)
    }

    fun isCritical(): Boolean = HealthEvaluator.isCritical(type, systolic, diastolic, glucoseMgDl)
}

@Entity(tableName = "family_circles")
data class FamilyCircleEntity(
    @PrimaryKey val circleId: String,
    val circleName: String,
    val sharedKeyBase64: String,
    val relaysCsv: String,
    val createdAtMillis: Long
) {
    fun relayList(): List<String> =
        relaysCsv.split(",")
            .map { it.trim() }
            .filter { CircleCrypto.isValidPublicWssRelay(it) }
            .distinct()
            .take(CircleCrypto.MAX_RELAYS)
            .ifEmpty { DEFAULT_NOSTR_RELAYS }

    companion object {
        val DEFAULT_NOSTR_RELAYS = listOf(
            "wss://relay.damus.io",
            "wss://nos.lol",
            "wss://relay.primal.net",
            "wss://relay.snort.social"
        )
    }
}

class HealthConverters {
    @TypeConverter
    fun fromMeasurementType(value: MeasurementType): String = value.name

    @TypeConverter
    fun toMeasurementType(value: String): MeasurementType = MeasurementType.valueOf(value)

    @TypeConverter
    fun fromGlucoseContext(value: GlucoseContext?): String? = value?.name

    @TypeConverter
    fun toGlucoseContext(value: String?): GlucoseContext? = value?.let { GlucoseContext.valueOf(it) }

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus = SyncStatus.valueOf(value)
}
