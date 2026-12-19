package com.example.myapplication

import com.example.myapplication.data.model.MeasurementType
import com.example.myapplication.ocr.MeasurementOcrParser
import com.example.myapplication.ocr.OcrConfidence
import com.example.myapplication.ocr.OcrTextBlock
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class MeasurementOcrParserTest {

    @Test
    fun parseBloodPressure_verticalLcdWithClockAndMemoryNoise_extractsCorrectValues() {
        val blocks = listOf(
            OcrTextBlock(text = "14:32", centerY = 40f, centerX = 120f, height = 22f, width = 70f),
            OcrTextBlock(text = "MEM 18", centerY = 42f, centerX = 320f, height = 22f, width = 80f),
            OcrTextBlock(text = "128", centerY = 160f, centerX = 240f, height = 110f, width = 200f),
            OcrTextBlock(text = "82", centerY = 300f, centerX = 240f, height = 105f, width = 150f),
            OcrTextBlock(text = "71", centerY = 420f, centerX = 260f, height = 68f, width = 100f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(128)
        assertThat(result.diastolic).isEqualTo(82)
        assertThat(result.pulse).isEqualTo(71)
    }

    @Test
    fun parseBloodPressure_labeledRows_extractsCorrectValues() {
        val blocks = listOf(
            OcrTextBlock(text = "SYS 142 mmHg", centerY = 100f, centerX = 200f, height = 70f, width = 220f),
            OcrTextBlock(text = "DIA 91 mmHg", centerY = 200f, centerX = 200f, height = 70f, width = 220f),
            OcrTextBlock(text = "PUL 78 /min", centerY = 300f, centerX = 200f, height = 50f, width = 180f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(142)
        assertThat(result.diastolic).isEqualTo(91)
        assertThat(result.pulse).isEqualTo(78)
    }

    @Test
    fun parseBloodPressure_slashFormat_extractsCorrectValues() {
        val blocks = listOf(
            OcrTextBlock(text = "118/76", centerY = 160f, centerX = 200f, height = 90f, width = 220f),
            OcrTextBlock(text = "PUL 68", centerY = 280f, centerX = 200f, height = 50f, width = 120f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(118)
        assertThat(result.diastolic).isEqualTo(76)
        assertThat(result.pulse).isEqualTo(68)
    }

    @Test
    fun parseBloodPressure_sevenSegmentOcrConfusions_normalizesDigits() {
        val blocks = listOf(
            OcrTextBlock(text = "12O", centerY = 120f, centerX = 200f, height = 100f, width = 180f),
            OcrTextBlock(text = "B5", centerY = 250f, centerX = 200f, height = 95f, width = 140f),
            OcrTextBlock(text = "7I", centerY = 360f, centerX = 200f, height = 60f, width = 90f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(120)
        assertThat(result.diastolic).isEqualTo(85)
        assertThat(result.pulse).isEqualTo(71)
    }

    @Test
    fun parseBloodGlucose_mgDlDisplayWithDateNoise_picksDominantReading() {
        val blocks = listOf(
            OcrTextBlock(text = "19/12 08:30", centerY = 40f, centerX = 180f, height = 24f, width = 160f),
            OcrTextBlock(text = "114", centerY = 200f, centerX = 220f, height = 140f, width = 210f),
            OcrTextBlock(text = "mg/dL", centerY = 300f, centerX = 320f, height = 28f, width = 90f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_GLUCOSE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.glucoseMgDl).isEqualTo(114)
        assertThat(result.convertedFromMmol).isFalse()
    }

    @Test
    fun parseBloodGlucose_mmolDisplay_convertsToMgDl() {
        val blocks = listOf(
            OcrTextBlock(text = "6.2", centerY = 190f, centerX = 200f, height = 135f, width = 190f),
            OcrTextBlock(text = "mmol/L", centerY = 290f, centerX = 310f, height = 30f, width = 110f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_GLUCOSE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.glucoseMgDl).isEqualTo(112)
        assertThat(result.convertedFromMmol).isTrue()
    }

    @Test
    fun parseEmptyBlocks_returnsLowConfidence() {
        val result = MeasurementOcrParser.parse(emptyList(), MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.LOW)
        assertThat(result.systolic).isNull()
        assertThat(result.diastolic).isNull()
    }
}
