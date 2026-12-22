package io.github.pringless01.ailesaglik.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class MeasurementType {
    BLOOD_PRESSURE,
    BLOOD_GLUCOSE
}

@Serializable
enum class GlucoseContext {
    FASTING,
    POST_MEAL,
    RANDOM
}

enum class SyncStatus {
    PENDING,
    SYNCED,
    FAILED
}

enum class HealthSeverity {
    NORMAL,
    ELEVATED,
    HIGH,
    LOW
}

@Serializable
data class SyncPayloadDto(
    val v: Int = 1,
    val id: String,
    val authorName: String,
    val type: MeasurementType,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val pulse: Int? = null,
    val glucoseMgDl: Int? = null,
    val glucoseContext: GlucoseContext? = null,
    val timestampMillis: Long,
    val note: String? = null
)

data class UserProfile(
    val memberName: String = "",
    val nostrPrivateKeyHex: String = "",
    val nostrPublicKeyHex: String = "",
    val elderModeEnabled: Boolean = true,
    val liveSyncEnabled: Boolean = true,
    val autoCaptureEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val lastSyncEpochSec: Long = 0L,
    val activeCircleId: String = "",
    val preferredShareCircleIdsCsv: String = "",
    val lastUpdateCheckEpochMs: Long = 0L,
    val dismissedUpdateTag: String = "",
    val reminderMorningEnabled: Boolean = false,
    val reminderMorningMinute: Int = 9 * 60,
    val reminderEveningEnabled: Boolean = false,
    val reminderEveningMinute: Int = 20 * 60,
    val missedAlertEnabled: Boolean = true
)

object HealthEvaluator {

    fun evaluateBloodPressure(systolic: Int?, diastolic: Int?): HealthSeverity {
        if (systolic == null || diastolic == null) return HealthSeverity.NORMAL
        return when {
            systolic < 90 || diastolic < 60 -> HealthSeverity.LOW
            systolic >= 140 || diastolic >= 90 -> HealthSeverity.HIGH
            systolic >= 130 || diastolic >= 85 -> HealthSeverity.ELEVATED
            else -> HealthSeverity.NORMAL
        }
    }

    fun evaluateGlucose(glucoseMgDl: Int?, context: GlucoseContext?): HealthSeverity {
        if (glucoseMgDl == null) return HealthSeverity.NORMAL
        val highThreshold = when (context) {
            GlucoseContext.POST_MEAL -> 180
            GlucoseContext.FASTING -> 126
            GlucoseContext.RANDOM, null -> 160
        }
        val elevatedThreshold = when (context) {
            GlucoseContext.POST_MEAL -> 140
            GlucoseContext.FASTING -> 100
            GlucoseContext.RANDOM, null -> 140
        }
        return when {
            glucoseMgDl < 70 -> HealthSeverity.LOW
            glucoseMgDl >= highThreshold -> HealthSeverity.HIGH
            glucoseMgDl >= elevatedThreshold -> HealthSeverity.ELEVATED
            else -> HealthSeverity.NORMAL
        }
    }

    fun isCritical(
        type: MeasurementType,
        systolic: Int?,
        diastolic: Int?,
        glucoseMgDl: Int?
    ): Boolean = when (type) {
        MeasurementType.BLOOD_PRESSURE -> {
            (systolic != null && (systolic >= 150 || systolic < 85)) ||
                (diastolic != null && (diastolic >= 95 || diastolic < 55))
        }
        MeasurementType.BLOOD_GLUCOSE -> {
            glucoseMgDl != null && (glucoseMgDl >= 220 || glucoseMgDl < 65)
        }
    }
}
