package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.ocr.MeasurementDecisionEngine
import io.github.pringless01.ailesaglik.ocr.MeasurementOcrParser
import io.github.pringless01.ailesaglik.ocr.OcrConfidence
import io.github.pringless01.ailesaglik.ocr.OcrFailureReason
import io.github.pringless01.ailesaglik.ocr.OcrSource
import io.github.pringless01.ailesaglik.ocr.OcrTextBlock
import io.github.pringless01.ailesaglik.ocr.ParsedMeasurementResult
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
    fun parseBloodPressure_omronWithBezelReference135And85_ignoresBezelMarks() {
        val blocks = listOf(
            // Tiny printed WHO hypertension guide marks on the bezel
            OcrTextBlock(text = "135", centerY = 90f, centerX = 40f, height = 26f, width = 40f),
            OcrTextBlock(text = "85", centerY = 140f, centerX = 40f, height = 26f, width = 34f),
            // Real large LCD digits
            OcrTextBlock(text = "121", centerY = 165f, centerX = 240f, height = 115f, width = 190f),
            OcrTextBlock(text = "77", centerY = 305f, centerX = 240f, height = 105f, width = 140f),
            OcrTextBlock(text = "68", centerY = 420f, centerX = 250f, height = 60f, width = 95f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(121)
        assertThat(result.diastolic).isEqualTo(77)
        assertThat(result.pulse).isEqualTo(68)
    }

    @Test
    fun parseBloodPressure_horizontalSideBySideWristLayout_extractsCorrectly() {
        val blocks = listOf(
            OcrTextBlock(text = "132", centerY = 140f, centerX = 120f, height = 95f, width = 130f),
            OcrTextBlock(text = "84", centerY = 145f, centerX = 300f, height = 95f, width = 100f),
            OcrTextBlock(text = "69", centerY = 280f, centerX = 220f, height = 60f, width = 85f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.detectedLayoutSchema).isEqualTo("BP_HORIZONTAL_SIDE_BY_SIDE")
        assertThat(result.systolic).isEqualTo(132)
        assertThat(result.diastolic).isEqualTo(84)
        assertThat(result.pulse).isEqualTo(69)
    }

    @Test
    fun parseBloodPressure_kpaUnitScreen_convertsToMmHg() {
        val blocks = listOf(
            OcrTextBlock(text = "16.0", centerY = 140f, centerX = 200f, height = 100f, width = 180f),
            OcrTextBlock(text = "10.7", centerY = 270f, centerX = 200f, height = 95f, width = 180f),
            OcrTextBlock(text = "kPa", centerY = 340f, centerX = 310f, height = 28f, width = 70f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.convertedFromKpa).isTrue()
        assertThat(result.systolic).isEqualTo(120)
        assertThat(result.diastolic).isEqualTo(80)
    }

    @Test
    fun parseBloodPressure_deviceErrorCode_diagnosesErrorReason() {
        val blocks = listOf(
            OcrTextBlock(text = "Err 2", centerY = 160f, centerX = 200f, height = 100f, width = 180f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.LOW)
        assertThat(result.failureReason).isEqualTo(OcrFailureReason.DeviceErrorCode("ERR 2"))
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
    fun parseBloodGlucose_mmolDroppedDecimal_recoversAndAddsWarning() {
        val blocks = listOf(
            OcrTextBlock(text = "62", centerY = 190f, centerX = 200f, height = 135f, width = 180f),
            OcrTextBlock(text = "mmol/L", centerY = 290f, centerX = 310f, height = 30f, width = 110f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_GLUCOSE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.MEDIUM)
        assertThat(result.convertedFromMmol).isTrue()
        assertThat(result.glucoseMgDl).isEqualTo(112)
        assertThat(result.warnings.any { it.code == "BG_MMOL_DROPPED_DOT" }).isTrue()
    }

    @Test
    fun decisionEngine_votesConsensusAndExposesRunnerUpAlternative() {
        val passes = listOf(
            ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = 128,
                diastolic = 82,
                pulse = null,
                confidence = OcrConfidence.HIGH,
                source = OcrSource.ML_KIT
            ),
            ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = 128,
                diastolic = 82,
                pulse = 72,
                confidence = OcrConfidence.HIGH,
                source = OcrSource.SEVEN_SEGMENT
            ),
            ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = 126,
                diastolic = 82,
                pulse = 72,
                confidence = OcrConfidence.HIGH,
                source = OcrSource.ML_KIT
            )
        )

        val decided = MeasurementDecisionEngine.decideConsensus(
            passResults = passes,
            globalRawText = "128\n82\n72",
            quality = null,
            type = MeasurementType.BLOOD_PRESSURE
        )

        assertThat(decided.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(decided.systolic).isEqualTo(128)
        assertThat(decided.diastolic).isEqualTo(82)
        assertThat(decided.pulse).isEqualTo(72)
        assertThat(decided.consensusCount).isEqualTo(2)
        assertThat(decided.alternatives).hasSize(1)
        assertThat(decided.alternatives.first().systolic).isEqualTo(126)
    }

    @Test
    fun parseBloodGlucose_acRemoteCelsiusScreen_rejectsAsOutOfMedicalRange() {
        val blocks = listOf(
            OcrTextBlock(text = "24", centerY = 180f, centerX = 200f, height = 120f, width = 140f),
            OcrTextBlock(text = "°C", centerY = 160f, centerX = 290f, height = 38f, width = 55f),
            OcrTextBlock(text = "COOL", centerY = 80f, centerX = 120f, height = 28f, width = 90f)
        )

        val result = MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_GLUCOSE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.LOW)
        assertThat(result.glucoseMgDl).isNull()
        assertThat(result.failureReason).isInstanceOf(OcrFailureReason.OutOfMedicalRange::class.java)
    }

    @Test
    fun parseEmptyBlocks_returnsLowConfidence() {
        val result = MeasurementOcrParser.parse(emptyList(), MeasurementType.BLOOD_PRESSURE)

        assertThat(result.confidence).isEqualTo(OcrConfidence.LOW)
        assertThat(result.systolic).isNull()
        assertThat(result.diastolic).isNull()
        assertThat(result.failureReason).isEqualTo(OcrFailureReason.NoDigitsFound)
    }
}
