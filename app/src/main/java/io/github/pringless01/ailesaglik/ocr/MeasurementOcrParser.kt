package io.github.pringless01.ailesaglik.ocr

import io.github.pringless01.ailesaglik.data.model.MeasurementType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin parser extracting blood pressure (SYS/DIA/PUL) or blood glucose (mg/dL, mmol/L, kPa)
 * readings using researched screen layout schemas from Omron, Beurer, Microlife, Braun,
 * Accu-Chek, Contour Plus, FreeStyle, and On Call Plus LCD displays.
 */
object MeasurementOcrParser {

    private val TIME_OR_DATE_REGEX = Regex("""\b\d{1,2}[:/\-]\d{2}\b|\b\d{4}\b""")
    private val SLASH_BP_REGEX = Regex("""\b(\d{2,3})\s*/\s*(\d{2,3})\b""")
    private val DECIMAL_REGEX = Regex("""\b(\d{1,2}[.,]\d)\b""")
    private val INTEGER_REGEX = Regex("""\b(\d{2,3})\b""")
    private val ANY_NUMBER_REGEX = Regex("""\b(\d{1,3})\b""")
    private val ERROR_CODE_REGEX = Regex("""\b(ERR\s*\d?|E[1-5]|ER\d|BAT|LO\s*BAT)\b""", RegexOption.IGNORE_CASE)
    private val NON_MEDICAL_UNIT_REGEX = Regex("""(°C|℃|°F|\bFAN\b|\bCOOL\b|\bHEAT\b|\bAUTO\b|\bDRY\b|\bSWING\b)""", RegexOption.IGNORE_CASE)
    private val HVAC_THERMOSTAT_REGEX = Regex("""(°C|℃|°F|\bFAN\b|\bCOOL\b|\bHEAT\b|\bSWING\b)""", RegexOption.IGNORE_CASE)
    private val MEDICAL_UNIT_HINT_REGEX = Regex("""(\bmmHg\b|\bkPa\b|\bmg/dL\b|\bmmol\b|\bSYS\b|\bDIA\b)""", RegexOption.IGNORE_CASE)

    private val SYS_KEYWORDS = listOf("SYS", "SYSTOLIC", "BUYUK", "BÜYÜK", "MAX")
    private val DIA_KEYWORDS = listOf("DIA", "DIASTOLIC", "KUCUK", "KÜÇÜK", "MIN")
    private val PUL_KEYWORDS = listOf("PUL", "PULSE", "BPM", "NABIZ", "HR", "/MIN")
    private val IGNORE_LINE_KEYWORDS = listOf(
        "MEM", "DATE", "TIME", "AM", "PM", "AVG", "ERR", "CODE", "BAT",
        "DAY", "7D", "14D", "30D", "90D", "USER", "M1", "M2",
        "IHB", "AFIB", "MAM", "PAD", "OK", "INTELLISENSE"
    )

    private data class NumericCandidate(
        val value: Int,
        val centerY: Float,
        val centerX: Float,
        val height: Float,
        val rawToken: String
    )

    private data class DecimalCandidate(
        val value: Double,
        val centerY: Float,
        val centerX: Float,
        val height: Float
    )

    /**
     * Extracts height-dominant medical-range integers from a single live viewfinder frame
     * so partial row reads during hand tremor still accumulate consensus votes.
     */
    fun extractPlausibleLiveNumbers(blocks: List<OcrTextBlock>): List<Int> {
        val candidates = extractNumericCandidates(blocks)
        if (candidates.isEmpty()) return emptyList()
        val maxHeight = candidates.maxOf { it.height }.coerceAtLeast(1f)
        return candidates
            .filter { it.height >= maxHeight * 0.28f && it.value in 35..260 }
            .map { it.value }
            .distinct()
    }

    fun parse(
        blocks: List<OcrTextBlock>,
        type: MeasurementType,
        globalKeywordsText: String = ""
    ): ParsedMeasurementResult {
        val rawText = blocks.joinToString("\n") { it.text }.trim()
        val combinedText = if (globalKeywordsText.isNotBlank()) "$rawText\n$globalKeywordsText" else rawText
        val dominantSource = blocks.firstOrNull()?.source ?: OcrSource.ML_KIT

        if (blocks.isEmpty()) {
            return ParsedMeasurementResult(
                type = type,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = OcrFailureReason.NoDigitsFound,
                source = dominantSource
            )
        }

        val result = when (type) {
            MeasurementType.BLOOD_PRESSURE -> parseBloodPressure(blocks, rawText, combinedText, dominantSource)
            MeasurementType.BLOOD_GLUCOSE -> parseBloodGlucose(blocks, rawText, combinedText, dominantSource)
        }

        // Attach failure diagnostics when no valid medical reading matched
        return if (result.confidence == OcrConfidence.LOW && result.failureReason == null) {
            result.copy(failureReason = diagnoseFailure(blocks, combinedText, type))
        } else {
            result
        }
    }

    private fun parseBloodPressure(
        blocks: List<OcrTextBlock>,
        rawText: String,
        combinedText: String,
        dominantSource: OcrSource
    ): ParsedMeasurementResult {
        if (HVAC_THERMOSTAT_REGEX.containsMatchIn(combinedText) &&
            !MEDICAL_UNIT_HINT_REGEX.containsMatchIn(combinedText)
        ) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = diagnoseFailure(blocks, combinedText, MeasurementType.BLOOD_PRESSURE),
                source = dominantSource
            )
        }

        // Pre-check explicit error screen when there are no strong BP pairs
        val errorMatch = ERROR_CODE_REGEX.find(combinedText)

        // Schema BP-4: Explicit slash format like "125/82"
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
                    rawText = rawText,
                    detectedLayoutSchema = "BP_SLASH",
                    source = dominantSource
                )
            }
        }

        // Schema BP-4a: Explicit SYS / DIA / PUL labels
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
                rawText = rawText,
                detectedLayoutSchema = "BP_LABELED",
                source = dominantSource
            )
        }

        // Schema BP-4b: kPa decimal blood pressure monitors (e.g. 16.0 / 10.7 kPa -> 120 / 80 mmHg)
        val mentionsKpa = combinedText.contains("kpa", ignoreCase = true)
        val kpaDecimals = extractDecimalCandidates(blocks)
            .filter { it.value in 4.5..34.0 }
        val allIntCandidates = extractNumericCandidates(blocks)

        if (kpaDecimals.size >= 2 && (mentionsKpa || allIntCandidates.count { isValidSystolic(it.value) } == 0)) {
            val sortedKpa = kpaDecimals.sortedBy { it.centerY }
            for (i in sortedKpa.indices) {
                val sysKpa = sortedKpa[i]
                if (sysKpa.value !in 7.5..34.0) continue
                for (j in (i + 1) until sortedKpa.size) {
                    val diaKpa = sortedKpa[j]
                    if (diaKpa.value in 4.5..21.0 && sysKpa.value > diaKpa.value + 1.5) {
                        val sysMmHg = (sysKpa.value * 7.50062).roundToInt()
                        val diaMmHg = (diaKpa.value * 7.50062).roundToInt()
                        val pulse = labeledPul ?: allIntCandidates
                            .filter { isValidPulse(it.value) && it.centerY >= diaKpa.centerY }
                            .maxByOrNull { it.height }?.value
                        return ParsedMeasurementResult(
                            type = MeasurementType.BLOOD_PRESSURE,
                            systolic = sysMmHg,
                            diastolic = diaMmHg,
                            pulse = pulse,
                            convertedFromKpa = true,
                            confidence = OcrConfidence.HIGH,
                            rawText = rawText,
                            detectedLayoutSchema = "BP_KPA_DECIMAL",
                            source = dominantSource
                        )
                    }
                }
            }
        }

        if (allIntCandidates.isEmpty()) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = errorMatch?.let { OcrFailureReason.DeviceErrorCode(it.value.uppercase().trim()) },
                source = dominantSource
            )
        }

        val maxHeight = allIntCandidates.maxOf { it.height }.coerceAtLeast(1f)
        // Strict height threshold for SYS/DIA filters out Omron bezel "135" / "85" reference markings
        val primaryCandidates = allIntCandidates.filter { it.height >= maxHeight * 0.38f }
        // Compact wrist monitors (BP-2) often render pulse smaller than SYS/DIA
        val pulsePool = allIntCandidates.filter { it.height >= maxHeight * 0.28f }
        val working = if (primaryCandidates.size >= 2) primaryCandidates else allIntCandidates

        val maxSpreadX = working.maxOfOrNull { it.centerX }?.minus(working.minOf { it.centerX })
            ?.coerceAtLeast(100f) ?: 100f

        var bestScore = -1f
        var bestSys: NumericCandidate? = null
        var bestDia: NumericCandidate? = null
        var bestSchema = "BP_VERTICAL_STACK"

        // Schema BP-3: Horizontal side-by-side wrist/wide display (same Y-band, left = SYS, right = DIA)
        for (i in working.indices) {
            val left = working[i]
            if (!isValidSystolic(left.value)) continue
            for (j in working.indices) {
                if (i == j) continue
                val right = working[j]
                if (!isValidDiastolic(right.value)) continue
                if (right.centerX <= left.centerX) continue
                val avgH = (left.height + right.height) / 2f
                val dy = abs(left.centerY - right.centerY)
                val heightRatio = min(left.height, right.height) / max(left.height, right.height).coerceAtLeast(1f)
                if (dy <= avgH * 0.38f && heightRatio in 0.72f..1.38f && left.value > right.value + 12) {
                    val heightScore = (avgH / maxHeight) * 0.55f
                    val pp = left.value - right.value
                    val ppPrior = when (pp) {
                        in 25..75 -> 0.40f
                        in 15..100 -> 0.25f
                        else -> 0.05f
                    }
                    val total = heightScore + ppPrior
                    if (total > bestScore) {
                        bestScore = total
                        bestSys = left
                        bestDia = right
                        bestSchema = "BP_HORIZONTAL_SIDE_BY_SIDE"
                    }
                }
            }
        }

        // Schema BP-1 & BP-2: Vertical stack (top = SYS, middle = DIA, bottom = PUL)
        val sortedByY = working.sortedBy { it.centerY }
        for (i in sortedByY.indices) {
            val sysCandidate = sortedByY[i]
            if (!isValidSystolic(sysCandidate.value)) continue
            for (j in (i + 1) until sortedByY.size) {
                val diaCandidate = sortedByY[j]
                if (!isValidDiastolic(diaCandidate.value)) continue
                if (diaCandidate.centerY <= sysCandidate.centerY) continue
                if (sysCandidate.value <= diaCandidate.value + 10) continue

                val avgH = (sysCandidate.height + diaCandidate.height) / 2f
                val heightDominance = (avgH / maxHeight).coerceIn(0f, 1f) * 0.45f
                val xAlign = (1f - (abs(sysCandidate.centerX - diaCandidate.centerX) / maxSpreadX))
                    .coerceIn(0f, 1f) * 0.25f
                val pp = sysCandidate.value - diaCandidate.value
                val ppPrior = when {
                    pp in 25..75 -> 0.30f
                    pp in 15..110 -> 0.18f
                    else -> 0.02f
                }
                val total = heightDominance + xAlign + ppPrior
                if (total > bestScore) {
                    bestScore = total
                    bestSys = sysCandidate
                    bestDia = diaCandidate
                    bestSchema = "BP_VERTICAL_STACK"
                }
            }
        }

        if (bestSys != null && bestDia != null) {
            val chosenSys = bestSys
            val chosenDia = bestDia
            val pulseCandidate = labeledPul
                ?: pulsePool
                    .filter { it !== chosenSys && it !== chosenDia && isValidPulse(it.value) }
                    .firstOrNull { it.centerY >= max(chosenSys.centerY, chosenDia.centerY) }
                    ?.value
                ?: pulsePool
                    .filter { it !== chosenSys && it !== chosenDia && isValidPulse(it.value) }
                    .maxByOrNull { it.height }
                    ?.value

            val finalSchema = if (
                bestSchema == "BP_VERTICAL_STACK" &&
                pulseCandidate != null &&
                pulsePool.firstOrNull { it.value == pulseCandidate && it !== chosenSys && it !== chosenDia }
                    ?.let { it.height < chosenSys.height * 0.65f } == true
            ) {
                "BP_WRIST_COMPACT_PULSE"
            } else {
                bestSchema
            }

            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = chosenSys.value,
                diastolic = chosenDia.value,
                pulse = pulseCandidate,
                confidence = OcrConfidence.HIGH,
                rawText = rawText,
                detectedLayoutSchema = finalSchema,
                source = dominantSource
            )
        }

        if (errorMatch != null) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = OcrFailureReason.DeviceErrorCode(errorMatch.value.uppercase().trim()),
                source = dominantSource
            )
        }

        // If only a single number exists and it looks like a valid BP value (partial read)
        val singleSys = labeledSys ?: working.firstOrNull { isValidSystolic(it.value) && it.height >= maxHeight * 0.55f }?.value
        val singleDia = labeledDia ?: working.firstOrNull { isValidDiastolic(it.value) && it.value != singleSys && it.height >= maxHeight * 0.55f }?.value
        // Reject lone small numbers (e.g. AC remote "24" is already excluded by isValidSystolic/isValidDiastolic)
        return ParsedMeasurementResult(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = singleSys,
            diastolic = singleDia,
            pulse = labeledPul,
            confidence = if (singleSys != null || singleDia != null) OcrConfidence.MEDIUM else OcrConfidence.LOW,
            rawText = rawText,
            detectedLayoutSchema = if (singleSys != null || singleDia != null) "BP_PARTIAL" else null,
            source = dominantSource
        )
    }

    private fun parseBloodGlucose(
        blocks: List<OcrTextBlock>,
        rawText: String,
        combinedText: String,
        dominantSource: OcrSource
    ): ParsedMeasurementResult {
        if (HVAC_THERMOSTAT_REGEX.containsMatchIn(combinedText) &&
            !MEDICAL_UNIT_HINT_REGEX.containsMatchIn(combinedText)
        ) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = diagnoseFailure(blocks, combinedText, MeasurementType.BLOOD_GLUCOSE),
                source = dominantSource
            )
        }

        val specialWarnings = mutableListOf<PlausibilityWarning>()
        val upperCombined = combinedText.uppercase()

        if (Regex("""\b(CTL|CTRL)\b""").containsMatchIn(upperCombined)) {
            specialWarnings.add(
                PlausibilityWarning(
                    level = WarningLevel.WARNING,
                    code = "BG_CONTROL_SOLUTION",
                    messageTr = "Ekranda kontrol solüsyonu (CTL) işareti algılandı. Bu gerçek kan şekeri ölçümü olmayabilir.",
                    messageEn = "Control solution (CTL) marker detected. This may not be an actual blood glucose reading."
                )
            )
        }
        if (Regex("""\bKET\b|KETONE""").containsMatchIn(upperCombined)) {
            specialWarnings.add(
                PlausibilityWarning(
                    level = WarningLevel.WARNING,
                    code = "BG_KETONE_MODE",
                    messageTr = "Ekranda keton modu (KET) işareti algılandı. Lütfen cihazın kan şekeri modunda olduğundan emin olun.",
                    messageEn = "Ketone mode (KET) detected. Please verify the meter is displaying blood glucose."
                )
            )
        }

        val mentionsMmol = combinedText.contains("mmol", ignoreCase = true)
        val decimalCandidates = extractDecimalCandidates(blocks)
            .filter { it.value in 1.1..33.3 }

        if (mentionsMmol && decimalCandidates.isNotEmpty()) {
            val best = decimalCandidates.maxBy { it.height }
            val mgDl = (best.value * 18.0).roundToInt()
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                glucoseMgDl = mgDl,
                convertedFromMmol = true,
                confidence = OcrConfidence.HIGH,
                rawText = rawText,
                warnings = specialWarnings,
                detectedLayoutSchema = "BG_MMOL_DECIMAL",
                source = dominantSource
            )
        }

        val candidates = extractNumericCandidates(blocks)
            .filter { it.value in 20..600 }

        if (candidates.isNotEmpty()) {
            val dominant = candidates.maxBy { it.height }

            // Missed-decimal mmol/L recovery: "62" + "mmol/L" -> "6.2 mmol/L" -> 112 mg/dL
            if (mentionsMmol && decimalCandidates.isEmpty() && dominant.value in 20..333) {
                val recoveredMmol = dominant.value / 10.0
                val mgDl = (recoveredMmol * 18.0).roundToInt()
                val formatted = "%.1f".format(recoveredMmol)
                specialWarnings.add(
                    PlausibilityWarning(
                        level = WarningLevel.WARNING,
                        code = "BG_MMOL_DROPPED_DOT",
                        messageTr = "mmol/L biriminde ondalık nokta görünmediği için '$formatted mmol/L → $mgDl mg/dL' olarak hesaplandı. Lütfen onaylayın.",
                        messageEn = "Decimal point was missing with mmol/L unit; converted '$formatted mmol/L → $mgDl mg/dL'. Please verify."
                    )
                )
                return ParsedMeasurementResult(
                    type = MeasurementType.BLOOD_GLUCOSE,
                    glucoseMgDl = mgDl,
                    convertedFromMmol = true,
                    confidence = OcrConfidence.MEDIUM,
                    rawText = rawText,
                    warnings = specialWarnings,
                    detectedLayoutSchema = "BG_MMOL_RECOVERED_DOT",
                    source = dominantSource
                )
            }

            // If there's a taller decimal candidate even without explicit mmol label, prefer mmol conversion
            val dominantDecimal = decimalCandidates.maxByOrNull { it.height }
            if (dominantDecimal != null && dominantDecimal.height > dominant.height * 1.1f) {
                return ParsedMeasurementResult(
                    type = MeasurementType.BLOOD_GLUCOSE,
                    glucoseMgDl = (dominantDecimal.value * 18.0).roundToInt(),
                    convertedFromMmol = true,
                    confidence = OcrConfidence.HIGH,
                    rawText = rawText,
                    warnings = specialWarnings,
                    detectedLayoutSchema = "BG_MMOL_DECIMAL",
                    source = dominantSource
                )
            }

            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                glucoseMgDl = dominant.value,
                convertedFromMmol = false,
                confidence = OcrConfidence.HIGH,
                rawText = rawText,
                warnings = specialWarnings,
                detectedLayoutSchema = "BG_MGDL_DOMINANT",
                source = dominantSource
            )
        }

        val fallbackDecimal = decimalCandidates.maxByOrNull { it.height }
        if (fallbackDecimal != null) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                glucoseMgDl = (fallbackDecimal.value * 18.0).roundToInt(),
                convertedFromMmol = true,
                confidence = OcrConfidence.MEDIUM,
                rawText = rawText,
                warnings = specialWarnings,
                detectedLayoutSchema = "BG_MMOL_DECIMAL",
                source = dominantSource
            )
        }

        // Check standalone HI / LO extreme flags on glucometers
        val hiLoMatch = Regex("""\b(HI|LO)\b""").find(upperCombined)
        if (hiLoMatch != null) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = OcrFailureReason.MeterExtremeFlag(hiLoMatch.value),
                source = dominantSource
            )
        }

        val errorMatch = ERROR_CODE_REGEX.find(combinedText)
        if (errorMatch != null) {
            return ParsedMeasurementResult(
                type = MeasurementType.BLOOD_GLUCOSE,
                confidence = OcrConfidence.LOW,
                rawText = rawText,
                failureReason = OcrFailureReason.DeviceErrorCode(errorMatch.value.uppercase().trim()),
                source = dominantSource
            )
        }

        return ParsedMeasurementResult(
            type = MeasurementType.BLOOD_GLUCOSE,
            confidence = OcrConfidence.LOW,
            rawText = rawText,
            source = dominantSource
        )
    }

    private fun diagnoseFailure(
        blocks: List<OcrTextBlock>,
        combinedText: String,
        type: MeasurementType
    ): OcrFailureReason {
        val errorMatch = ERROR_CODE_REGEX.find(combinedText)
        if (errorMatch != null) {
            return OcrFailureReason.DeviceErrorCode(errorMatch.value.uppercase().trim())
        }
        if (type == MeasurementType.BLOOD_GLUCOSE) {
            val hiLo = Regex("""\b(HI|LO)\b""").find(combinedText.uppercase())
            if (hiLo != null) {
                return OcrFailureReason.MeterExtremeFlag(hiLo.value)
            }
        }

        val rawNumbers = mutableListOf<Int>()
        for (block in blocks) {
            val cleaned = normalizeDigitsInNumericTokens(stripTimeAndDates(block.text))
            for (match in ANY_NUMBER_REGEX.findAll(cleaned)) {
                val n = match.groupValues[1].toIntOrNull() ?: continue
                if (n in 1..999) rawNumbers.add(n)
            }
        }
        val uniqueNumbers = rawNumbers.distinct().take(5)
        if (uniqueNumbers.isNotEmpty()) {
            val hintUnit = NON_MEDICAL_UNIT_REGEX.find(combinedText)?.value
            return OcrFailureReason.OutOfMedicalRange(
                detectedNumbers = uniqueNumbers,
                hintUnit = hintUnit
            )
        }
        return OcrFailureReason.NoDigitsFound
    }

    private fun findLabeledValue(
        blocks: List<OcrTextBlock>,
        keywords: List<String>,
        validator: (Int?) -> Boolean
    ): Int? {
        for (block in blocks) {
            val upper = block.text.uppercase()
            if (keywords.any { upper.contains(it) }) {
                val cleaned = normalizeDigitsInNumericTokens(stripTimeAndDates(block.text))
                INTEGER_REGEX.findAll(cleaned)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .firstOrNull { validator(it) }
                    ?.let { return it }

                val nearby = extractNumericCandidates(blocks)
                    .filter {
                        validator(it.value) &&
                            abs(it.centerY - block.centerY) <= (block.height.coerceAtLeast(24f) * 1.6f)
                    }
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

    private fun extractDecimalCandidates(blocks: List<OcrTextBlock>): List<DecimalCandidate> {
        val result = mutableListOf<DecimalCandidate>()
        for (block in blocks) {
            if (shouldIgnoreBlock(block.text)) continue
            val withoutDates = stripTimeAndDates(block.text)
            val normalized = normalizeDigitsInNumericTokens(withoutDates)
            for (match in DECIMAL_REGEX.findAll(normalized)) {
                val number = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
                result.add(
                    DecimalCandidate(
                        value = number,
                        centerY = block.centerY,
                        centerX = block.centerX,
                        height = block.height
                    )
                )
            }
        }
        return result
    }

    private fun shouldIgnoreBlock(text: String): Boolean {
        val upper = text.uppercase().trim()
        if (upper.isEmpty()) return true
        if (TIME_OR_DATE_REGEX.matches(upper)) return true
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
        val digitLikeChars = setOf(
            '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
            'O', 'o', 'D', 'I', 'l', '|', 'S', 's', 'B', 'Z', 'z', 'G', 'q', 'g',
            '.', ',', '/'
        )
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
                        'G' -> '6'
                        'B' -> '8'
                        'q', 'g' -> '9'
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
