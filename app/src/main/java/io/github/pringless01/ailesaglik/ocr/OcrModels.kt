package io.github.pringless01.ailesaglik.ocr

import io.github.pringless01.ailesaglik.data.model.MeasurementType

enum class OcrSource {
    ML_KIT,
    SEVEN_SEGMENT
}

data class OcrTextBlock(
    val text: String,
    val centerY: Float,
    val centerX: Float,
    val height: Float,
    val width: Float,
    val source: OcrSource = OcrSource.ML_KIT
)

enum class OcrConfidence {
    HIGH,
    MEDIUM,
    LOW
}

sealed interface OcrFailureReason {
    data class DeviceErrorCode(val code: String) : OcrFailureReason
    data class MeterExtremeFlag(val flag: String) : OcrFailureReason
    data class OutOfMedicalRange(
        val detectedNumbers: List<Int>,
        val hintUnit: String? = null
    ) : OcrFailureReason
    data object ImageBlurry : OcrFailureReason
    data object ImageGlare : OcrFailureReason
    data object ImageTooDark : OcrFailureReason
    data object NoDigitsFound : OcrFailureReason
}

enum class WarningLevel {
    INFO,
    WARNING,
    CRITICAL_ABSURD
}

data class AlternativeReading(
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val pulse: Int? = null,
    val glucoseMgDl: Int? = null,
    val label: String
)

data class PlausibilityWarning(
    val level: WarningLevel,
    val code: String,
    val messageTr: String,
    val messageEn: String,
    val suggestedAlternative: AlternativeReading? = null
)

data class ParsedMeasurementResult(
    val type: MeasurementType,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val pulse: Int? = null,
    val glucoseMgDl: Int? = null,
    val convertedFromMmol: Boolean = false,
    val convertedFromKpa: Boolean = false,
    val confidence: OcrConfidence = OcrConfidence.LOW,
    val rawText: String = "",
    val warnings: List<PlausibilityWarning> = emptyList(),
    val alternatives: List<AlternativeReading> = emptyList(),
    val failureReason: OcrFailureReason? = null,
    val consensusCount: Int = 1,
    val hasCrossEngineConsensus: Boolean = false,
    val detectedLayoutSchema: String? = null,
    val source: OcrSource = OcrSource.ML_KIT
) {
    fun score(): Int {
        val base = when (confidence) {
            OcrConfidence.HIGH -> 100
            OcrConfidence.MEDIUM -> 50
            OcrConfidence.LOW -> 0
        }
        val fields = listOfNotNull(systolic, diastolic, pulse, glucoseMgDl).size * 10
        val warningPenalty = warnings.count { it.level == WarningLevel.CRITICAL_ABSURD } * 15
        return base + fields + (consensusCount - 1) * 8 - warningPenalty
    }

    fun readingKey(): String? = when (type) {
        MeasurementType.BLOOD_PRESSURE -> {
            if (systolic != null && diastolic != null) "BP:$systolic/$diastolic" else null
        }
        MeasurementType.BLOOD_GLUCOSE -> {
            if (glucoseMgDl != null) "BG:$glucoseMgDl" else null
        }
    }
}

data class LiveFrameOcrOutcome(
    val quality: LcdQualityReport,
    val parsed: ParsedMeasurementResult?,
    val observedIntegers: List<Int> = emptyList()
)
