package com.example.myapplication.ocr

import com.example.myapplication.data.model.MeasurementType
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin parser that extracts blood pressure (SYS/DIA/PUL) or blood glucose (mg/dL or mmol/L)
 * readings from ML Kit OCR blocks, tailored for 7-segment LCD medical device displays.
 */
object MeasurementOcrParser {

    private val TIME_OR_DATE_REGEX = Regex("""\b\d{1,2}[:/\-]\d{2}\b|\b\d{4}\b""")
    private val SLASH_BP_REGEX = Regex("""\b(\d{2,3})\s*/\s*(\d{2,3})\b""")
    private val DECIMAL_REGEX = Regex("""\b(\d{1,2}[.,]\d)\b""")
    private val INTEGER_REGEX = Regex("""\b(\d{2,3})\b""")

    private val SYS_KEYWORDS = listOf("SYS", "SYSTOLIC", "BUYUK", "BÜYÜK", "MAX")
    private val DIA_KEYWORDS = listOf("DIA", "DIASTOLIC", "KUCUK", "KÜÇÜK", "MIN")
    private val PUL_KEYWORDS = listOf("PUL", "PULSE", "BPM", "NABIZ", "HR", "/MIN")
    private val IGNORE_LINE_KEYWORDS = listOf("MEM", "DATE", "TIME", "AM", "PM", "AVG", "ERR", "CODE", "BAT")

    private data class NumericCandidate(
        val value: Int,
        val centerY: Float,
        val centerX: Float,
        val height: Float,
        val rawToken: String
    )

    fun parse(
        blocks: List<OcrTextBlock>,
        type: MeasurementType
    ): ParsedMeasurementResult {
        val rawText = blocks.joinToString("\n") { it.text }.trim()
        if (blocks.isEmpty()) {
            return ParsedMeasurementResult(type = type, confidence = OcrConfidence.LOW, rawText = rawText)
        }

        return when (type) {
            MeasurementType.BLOOD_PRESSURE -> parseBloodPressure(blocks, rawText)
            MeasurementType.BLOOD_GLUCOSE -> parseBloodGlucose(blocks, rawText)
        }
    }

    private fun parseBloodPressure(
        blocks: List<OcrTextBlock>,
        rawText: String
    ): ParsedMeasurementResult {
        // 1. Check explicit slash format like "125/82" first
        val normalizedFull = normalizeDigitsInNumericTokens(rawText)
        val slashMatch = SLASH_BP_REGEX.find(normalizedFull)
        if (slashMatch != null) {
            val sys = slashMatch.groupValues[1].toIntOrNull()
            val dia = slashMatch.groupValues[2].toIntOrNull()
            if (isValidSystolic(sys) && isValidDiastolic(dia) && sys!! > dia!!) {
                val pulse = findLabeledValue(blocks, PUL_KEYWORDS, ::isValidPulse)
                    ?: extractNumericCandidates(blocks)
                        .filter { it.value != sys && it.value != dia && isValidPulse(it.value) }
                        .maxByOrNull { it.height }?.value
                return ParsedMeasurementResult(
                    type = MeasurementType.BLOOD_PRESSURE,
                    systolic = sys,
                    diastolic = dia,
                    pulse = pulse,
                    confidence = OcrConfidence.HIGH,
                    rawText = rawText
                )
            }
        }

        // 2. Check explicit labeled lines (SYS / DIA / PUL)
        val labeledSys = findLabeledValue(blocks, SYS_KEYWORDS, ::isValidSystolic)
        val labeledDia = findLabeledValue(blocks, DIA_KEYWORDS, ::isValidDiastolic)
        val labeledPul = findLabeledValue(blocks, PUL_KEYWORDS, ::isValidPulse)

        if (labeledSys != null && labeledDia != null && labeledSys > labeledDia) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = labeledSys,
                diastolic = labeledDia,
                pulse = labeledPul,
                confidence = OcrConfidence.HIGH,
                rawText = rawText
            )
        }

        // 3. Standard vertical 7-segment LCD layout (top = SYS, middle = DIA, bottom = PUL)
        val allCandidates = extractNumericCandidates(blocks)
        if (allCandidates.isEmpty()) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                confidence = OcrConfidence.LOW,
                rawText = rawText
            )
        }

        val maxHeight = allCandidates.maxOf { it.height }.coerceAtLeast(1f)
        // Filter out tiny clock/date/memory numbers (< 30% of dominant LCD digits) when enough large numbers exist
        val prominent = allCandidates.filter { it.height >= maxHeight * 0.30f }
        val working = if (prominent.size >= 2) prominent else allCandidates

        // Sort top-to-bottom by Y coordinate
        val sortedByY = working.sortedBy { it.centerY }

        // Find best ordered pair (SYS above DIA) where SYS > DIA
        var bestSys: NumericCandidate? = null
        var bestDia: NumericCandidate? = null

        for (i in sortedByY.indices) {
            val sysCandidate = sortedByY[i]
            if (!isValidSystolic(sysCandidate.value)) continue
            for (j in (i + 1) until sortedByY.size) {
                val diaCandidate = sortedByY[j]
                if (isValidDiastolic(diaCandidate.value) && sysCandidate.value > diaCandidate.value + 10) {
                    bestSys = sysCandidate
                    bestDia = diaCandidate
                    break
                }
            }
            if (bestSys != null && bestDia != null) break
        }

        if (bestSys != null && bestDia != null) {
            val pulseCandidate = labeledPul ?: sortedByY
                .filter { it !== bestSys && it !== bestDia && isValidPulse(it.value) }
                .firstOrNull { it.centerY >= bestDia.centerY }
                ?.value
                ?: sortedByY
                    .filter { it !== bestSys && it !== bestDia && isValidPulse(it.value) }
                    .maxByOrNull { it.height }
                    ?.value

            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = bestSys.value,
                diastolic = bestDia.value,
                pulse = pulseCandidate,
                confidence = OcrConfidence.HIGH,
                rawText = rawText
            )
        }

        // Fallback: partial reading
        val singleSys = labeledSys ?: sortedByY.firstOrNull { isValidSystolic(it.value) }?.value
        val singleDia = labeledDia ?: sortedByY.firstOrNull { isValidDiastolic(it.value) && it.value != singleSys }?.value
        return ParsedMeasurementResult(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = singleSys,
            diastolic = singleDia,
            pulse = labeledPul,
            confidence = if (singleSys != null || singleDia != null) OcrConfidence.MEDIUM else OcrConfidence.LOW,
            rawText = rawText
        )
    }

    private fun parseBloodGlucose(
        blocks: List<OcrTextBlock>,
        rawText: String
    ): ParsedMeasurementResult {
        val mentionsMmol = rawText.contains("mmol", ignoreCase = true)

        // Check for mmol/L decimal reading first if mmol is mentioned or dominant block has decimal
        val decimalCandidates = blocks.mapNotNull { block ->
            if (shouldIgnoreBlock(block.text)) return@mapNotNull null
            val cleaned = normalizeDigitsInNumericTokens(stripTimeAndDates(block.text))
            val match = DECIMAL_REGEX.find(cleaned) ?: return@mapNotNull null
            val decimalValue = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            if (decimalValue in 1.1..33.3) {
                Triple(decimalValue, block.height, block.text)
            } else {
                null
            }
        }

        if (mentionsMmol && decimalCandidates.isNotEmpty()) {
            val best = decimalCandidates.maxBy { it.second }
            val mgDl = (best.first * 18.0).roundToInt()
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                glucoseMgDl = mgDl,
                convertedFromMmol = true,
                confidence = OcrConfidence.HIGH,
                rawText = rawText
            )
        }

        // Standard mg/dL integer detection: prefer the tallest numeric block on screen
        val candidates = extractNumericCandidates(blocks)
            .filter { it.value in 20..600 }

        if (candidates.isNotEmpty()) {
            val dominant = candidates.maxBy { it.height }
            // If there's a much taller decimal candidate (without explicit mmol label), prefer mmol conversion
            val dominantDecimal = decimalCandidates.maxByOrNull { it.second }
            if (dominantDecimal != null && dominantDecimal.second > dominant.height * 1.1f) {
                return ParsedMeasurementResult(
                    type = MeasurementType.BLOOD_GLUCOSE,
                    glucoseMgDl = (dominantDecimal.first * 18.0).roundToInt(),
                    convertedFromMmol = true,
                    confidence = OcrConfidence.HIGH,
                    rawText = rawText
                )
            }
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                glucoseMgDl = dominant.value,
                convertedFromMmol = false,
                confidence = OcrConfidence.HIGH,
                rawText = rawText
            )
        }

        // Fallback to decimal even without "mmol" text
        val fallbackDecimal = decimalCandidates.maxByOrNull { it.second }
        if (fallbackDecimal != null) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                glucoseMgDl = (fallbackDecimal.first * 18.0).roundToInt(),
                convertedFromMmol = true,
                confidence = OcrConfidence.MEDIUM,
                rawText = rawText
            )
        }

        return ParsedMeasurementResult(
            type = MeasurementType.BLOOD_GLUCOSE,
            confidence = OcrConfidence.LOW,
            rawText = rawText
        )
    }

    private fun findLabeledValue(
        blocks: List<OcrTextBlock>,
        keywords: List<String>,
        validator: (Int?) -> Boolean
    ): Int? {
        for (block in blocks) {
            val upper = block.text.uppercase()
            if (keywords.any { upper.contains(it) }) {
                // 1. Number inside the same block
                val cleaned = normalizeDigitsInNumericTokens(stripTimeAndDates(block.text))
                INTEGER_REGEX.findAll(cleaned)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .firstOrNull { validator(it) }
                    ?.let { return it }

                // 2. Number on the same horizontal band (similar centerY)
                val nearby = extractNumericCandidates(blocks)
                    .filter { validator(it.value) && abs(it.centerY - block.centerY) <= (block.height.coerceAtLeast(24f) * 1.6f) }
                    .minByOrNull { abs(it.centerY - block.centerY) }
                if (nearby != null) return nearby.value
            }
        }
        return null
    }

    private fun extractNumericCandidates(blocks: List<OcrTextBlock>): List<NumericCandidate> {
        val result = mutableListOf<NumericCandidate>()
        for (block in blocks) {
            if (shouldIgnoreBlock(block.text)) continue
            val withoutDates = stripTimeAndDates(block.text)
            val normalized = normalizeDigitsInNumericTokens(withoutDates)
            for (match in INTEGER_REGEX.findAll(normalized)) {
                val number = match.groupValues[1].toIntOrNull() ?: continue
                result.add(
                    NumericCandidate(
                        value = number,
                        centerY = block.centerY,
                        centerX = block.centerX,
                        height = block.height,
                        rawToken = match.value
                    )
                )
            }
        }
        return result
    }

    private fun shouldIgnoreBlock(text: String): Boolean {
        val upper = text.uppercase().trim()
        if (upper.isEmpty()) return true
        // Ignore pure timestamp/date blocks like "14:25" or "12/19"
        if (TIME_OR_DATE_REGEX.matches(upper)) return true
        // Ignore memory / metadata blocks unless they also hold SYS/DIA/PUL
        val hasMedicalLabel = (SYS_KEYWORDS + DIA_KEYWORDS + PUL_KEYWORDS).any { upper.contains(it) }
        if (!hasMedicalLabel && IGNORE_LINE_KEYWORDS.any { upper.contains(it) }) {
            return true
        }
        return false
    }

    private fun stripTimeAndDates(text: String): String =
        TIME_OR_DATE_REGEX.replace(text, " ")

    /**
     * Converts common 7-segment LCD OCR confusions only within tokens that already look numeric
     * (so labels like "SYS", "DIA", "mmHg" stay intact).
     */
    internal fun normalizeDigitsInNumericTokens(text: String): String {
        val digitLikeChars = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'O', 'o', 'D', 'I', 'l', '|', 'S', 's', 'B', 'Z', 'z', '.', ',', '/')
        return text.split(Regex("""\s+""")).joinToString(" ") { token ->
            val trimmed = token.trim()
            if (trimmed.isEmpty()) return@joinToString token
            val upper = trimmed.uppercase()
            if ((SYS_KEYWORDS + DIA_KEYWORDS + PUL_KEYWORDS + IGNORE_LINE_KEYWORDS).any { upper == it }) {
                return@joinToString token
            }
            val hasRealDigit = trimmed.any { it.isDigit() }
            val allDigitLike = trimmed.all { it in digitLikeChars }
            if (hasRealDigit && allDigitLike) {
                trimmed.map { ch ->
                    when (ch) {
                        'O', 'o', 'D' -> '0'
                        'I', 'l', '|' -> '1'
                        'Z', 'z' -> '2'
                        'S', 's' -> '5'
                        'B' -> '8'
                        else -> ch
                    }
                }.joinToString("")
            } else {
                token
            }
        }
    }

    private fun isValidSystolic(value: Int?): Boolean = value != null && value in 60..260
    private fun isValidDiastolic(value: Int?): Boolean = value != null && value in 35..160
    private fun isValidPulse(value: Int?): Boolean = value != null && value in 35..200
}
