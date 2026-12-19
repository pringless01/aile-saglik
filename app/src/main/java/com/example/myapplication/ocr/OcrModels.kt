package com.example.myapplication.ocr

import com.example.myapplication.data.model.MeasurementType

data class OcrTextBlock(
    val text: String,
    val centerY: Float,
    val centerX: Float,
    val height: Float,
    val width: Float
)

enum class OcrConfidence {
    HIGH,
    MEDIUM,
    LOW
}

data class ParsedMeasurementResult(
    val type: MeasurementType,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val pulse: Int? = null,
    val glucoseMgDl: Int? = null,
    val convertedFromMmol: Boolean = false,
    val confidence: OcrConfidence = OcrConfidence.LOW,
    val rawText: String = ""
) {
    fun score(): Int {
        val base = when (confidence) {
            OcrConfidence.HIGH -> 100
            OcrConfidence.MEDIUM -> 50
            OcrConfidence.LOW -> 0
        }
        val fields = listOfNotNull(systolic, diastolic, pulse, glucoseMgDl).size * 10
        return base + fields
    }
}
