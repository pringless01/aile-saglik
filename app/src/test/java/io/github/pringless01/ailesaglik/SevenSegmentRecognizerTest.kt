package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.ocr.GrayImage
import io.github.pringless01.ailesaglik.ocr.LcdPixelPipeline
import io.github.pringless01.ailesaglik.ocr.LcdPolarity
import io.github.pringless01.ailesaglik.ocr.MeasurementDecisionEngine
import io.github.pringless01.ailesaglik.ocr.MeasurementOcrParser
import io.github.pringless01.ailesaglik.ocr.OcrConfidence
import io.github.pringless01.ailesaglik.ocr.OcrFailureReason
import io.github.pringless01.ailesaglik.ocr.SevenSegmentRecognizer
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import kotlin.math.roundToInt

@RunWith(JUnit4::class)
class SevenSegmentRecognizerTest {

    @Test
    fun reflectiveBpMonitor_withGapsAndUnevenLighting_extractsAllValues() {
        val gray = renderSyntheticLcd(
            width = 480,
            height = 420,
            rows = listOf(
                LcdRow("128", centerY = 95, digitW = 54, digitH = 92, spacing = 18),
                LcdRow("82", centerY = 220, digitW = 54, digitH = 92, spacing = 18),
                LcdRow("71", centerY = 335, digitW = 38, digitH = 66, spacing = 14)
            ),
            invertPolarity = false,
            slantRatio = 0.0f,
            gradientStrength = 45,
            segmentGap = 3
        )

        val quality = LcdPixelPipeline.analyzeQuality(gray)
        assertThat(quality.detectedPolarity).isEqualTo(LcdPolarity.DARK_ON_LIGHT)
        assertThat(quality.isBlurry).isFalse()

        val binary = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(gray, invert = false)
        )
        val blocks = SevenSegmentRecognizer.recognize(binary)
        val result = MeasurementDecisionEngine.decideConsensus(
            passResults = listOf(MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)),
            globalRawText = blocks.joinToString("\n") { it.text },
            quality = quality,
            type = MeasurementType.BLOOD_PRESSURE
        )

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(128)
        assertThat(result.diastolic).isEqualTo(82)
        assertThat(result.pulse).isEqualTo(71)
    }

    @Test
    fun backlitDarkLcdBpMonitor_invertedPolarity_extractsAllValues() {
        val gray = renderSyntheticLcd(
            width = 480,
            height = 420,
            rows = listOf(
                LcdRow("136", centerY = 95, digitW = 54, digitH = 92, spacing = 18),
                LcdRow("88", centerY = 220, digitW = 54, digitH = 92, spacing = 18),
                LcdRow("74", centerY = 335, digitW = 38, digitH = 66, spacing = 14)
            ),
            invertPolarity = true,
            slantRatio = 0.0f,
            gradientStrength = 18,
            segmentGap = 2
        )

        val quality = LcdPixelPipeline.analyzeQuality(gray)
        assertThat(quality.detectedPolarity).isEqualTo(LcdPolarity.LIGHT_ON_DARK)

        val binary = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(gray, invert = true)
        )
        val blocks = SevenSegmentRecognizer.recognize(binary)
        val result = MeasurementDecisionEngine.decideConsensus(
            passResults = listOf(MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)),
            globalRawText = blocks.joinToString("\n") { it.text },
            quality = quality,
            type = MeasurementType.BLOOD_PRESSURE
        )

        assertThat(result.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(result.systolic).isEqualTo(136)
        assertThat(result.diastolic).isEqualTo(88)
        assertThat(result.pulse).isEqualTo(74)
    }

    @Test
    fun slantedGlucometer_integerMgDlAndDecimalMmol_extractsCorrectly() {
        val mgDlGray = renderSyntheticLcd(
            width = 440,
            height = 240,
            rows = listOf(LcdRow("114", centerY = 120, digitW = 62, digitH = 112, spacing = 22)),
            invertPolarity = false,
            slantRatio = 0.11f,
            gradientStrength = 30,
            segmentGap = 2
        )
        val mgDlBin = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(mgDlGray, invert = false)
        )
        val mgDlBlocks = SevenSegmentRecognizer.recognize(mgDlBin)
        val mgDlParsed = MeasurementOcrParser.parse(mgDlBlocks, MeasurementType.BLOOD_GLUCOSE)

        assertThat(mgDlParsed.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(mgDlParsed.glucoseMgDl).isEqualTo(114)
        assertThat(mgDlParsed.convertedFromMmol).isFalse()

        val mmolGray = renderSyntheticLcd(
            width = 440,
            height = 240,
            rows = listOf(LcdRow("6.5", centerY = 120, digitW = 62, digitH = 112, spacing = 24)),
            invertPolarity = false,
            slantRatio = 0.10f,
            gradientStrength = 25,
            segmentGap = 2
        )
        val mmolBin = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(mmolGray, invert = false)
        )
        val mmolBlocks = SevenSegmentRecognizer.recognize(mmolBin)
        val mmolParsed = MeasurementOcrParser.parse(
            blocks = mmolBlocks,
            type = MeasurementType.BLOOD_GLUCOSE,
            globalKeywordsText = "mmol/L"
        )

        assertThat(mmolParsed.confidence).isEqualTo(OcrConfidence.HIGH)
        assertThat(mmolParsed.convertedFromMmol).isTrue()
        assertThat(mmolParsed.glucoseMgDl).isEqualTo(117)
    }

    @Test
    fun acRemote24Degrees_inBloodPressureMode_reportsOutOfMedicalRange() {
        val gray = renderSyntheticLcd(
            width = 380,
            height = 240,
            rows = listOf(LcdRow("24", centerY = 120, digitW = 64, digitH = 116, spacing = 22)),
            invertPolarity = false,
            slantRatio = 0.0f,
            gradientStrength = 20,
            segmentGap = 2
        )
        val quality = LcdPixelPipeline.analyzeQuality(gray)
        val binary = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(gray, invert = false)
        )
        val blocks = SevenSegmentRecognizer.recognize(binary)
        val result = MeasurementDecisionEngine.decideConsensus(
            passResults = listOf(MeasurementOcrParser.parse(blocks, MeasurementType.BLOOD_PRESSURE)),
            globalRawText = blocks.joinToString("\n") { it.text },
            quality = quality,
            type = MeasurementType.BLOOD_PRESSURE
        )

        assertThat(result.confidence).isEqualTo(OcrConfidence.LOW)
        assertThat(result.failureReason).isInstanceOf(OcrFailureReason.OutOfMedicalRange::class.java)
        val reason = result.failureReason as OcrFailureReason.OutOfMedicalRange
        assertThat(reason.detectedNumbers).contains(24)
    }

    private data class LcdRow(
        val text: String,
        val centerY: Int,
        val digitW: Int,
        val digitH: Int,
        val spacing: Int
    )

    // Segment bitmask order: a, b, c, d, e, f, g
    private val digitSegments = mapOf(
        '0' to booleanArrayOf(true, true, true, true, true, true, false),
        '1' to booleanArrayOf(false, true, true, false, false, false, false),
        '2' to booleanArrayOf(true, true, false, true, true, false, true),
        '3' to booleanArrayOf(true, true, true, true, false, false, true),
        '4' to booleanArrayOf(false, true, true, false, false, true, true),
        '5' to booleanArrayOf(true, false, true, true, false, true, true),
        '6' to booleanArrayOf(true, false, true, true, true, true, true),
        '7' to booleanArrayOf(true, true, true, false, false, false, false),
        '8' to booleanArrayOf(true, true, true, true, true, true, true),
        '9' to booleanArrayOf(true, true, true, true, false, true, true)
    )

    private fun renderSyntheticLcd(
        width: Int,
        height: Int,
        rows: List<LcdRow>,
        invertPolarity: Boolean,
        slantRatio: Float,
        gradientStrength: Int,
        segmentGap: Int
    ): GrayImage {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val grad = ((x.toFloat() / width) * gradientStrength).roundToInt()
                pixels[y * width + x] = if (invertPolarity) {
                    (28 + grad / 3).coerceIn(0, 255)
                } else {
                    (218 - grad).coerceIn(0, 255)
                }
            }
        }

        val fgValue = if (invertPolarity) 232 else 26

        fun fillRect(x0: Int, y0: Int, x1: Int, y1: Int, cy: Int) {
            for (y in y0..y1) {
                if (y !in 0 until height) continue
                val shift = (slantRatio * (cy - y)).roundToInt()
                for (x in x0..x1) {
                    val sx = x + shift
                    if (sx in 0 until width) {
                        pixels[y * width + sx] = fgValue
                    }
                }
            }
        }

        for (row in rows) {
            val totalW = row.text.map { ch -> if (ch == '.') 14 else row.digitW }.sum() +
                row.spacing * (row.text.length - 1).coerceAtLeast(0)
            var cursorX = (width - totalW) / 2
            val topY = row.centerY - row.digitH / 2
            val thick = (row.digitW * 0.17f).roundToInt().coerceAtLeast(5)
            val gap = segmentGap

            for (ch in row.text) {
                if (ch == '.') {
                    val dotSize = (thick * 1.4f).roundToInt()
                    val dy = topY + row.digitH - dotSize
                    fillRect(cursorX, dy, cursorX + dotSize, dy + dotSize, row.centerY)
                    cursorX += 14 + row.spacing
                    continue
                }

                val segs = digitSegments[ch] ?: continue
                val w = row.digitW
                val h = row.digitH
                val midY = topY + h / 2
                val x0 = cursorX
                val x1 = cursorX + w - 1
                val y0 = topY
                val y1 = topY + h - 1

                if (segs[0]) fillRect(x0 + thick / 2 + gap, y0, x1 - thick / 2 - gap, y0 + thick, row.centerY) // a
                if (segs[1]) fillRect(x1 - thick, y0 + thick / 2 + gap, x1, midY - gap, row.centerY) // b
                if (segs[2]) fillRect(x1 - thick, midY + gap, x1, y1 - thick / 2 - gap, row.centerY) // c
                if (segs[3]) fillRect(x0 + thick / 2 + gap, y1 - thick, x1 - thick / 2 - gap, y1, row.centerY) // d
                if (segs[4]) fillRect(x0, midY + gap, x0 + thick, y1 - thick / 2 - gap, row.centerY) // e
                if (segs[5]) fillRect(x0, y0 + thick / 2 + gap, x0 + thick, midY - gap, row.centerY) // f
                if (segs[6]) fillRect(x0 + thick / 2 + gap, midY - thick / 2, x1 - thick / 2 - gap, midY + thick / 2, row.centerY) // g

                cursorX += w + row.spacing
            }
        }
        return GrayImage(width, height, pixels)
    }
}
