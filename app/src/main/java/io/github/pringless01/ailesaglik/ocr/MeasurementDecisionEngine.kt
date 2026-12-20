package io.github.pringless01.ailesaglik.ocr

import io.github.pringless01.ailesaglik.data.model.MeasurementType

/**
 * Ensemble voting & plausibility decision engine combining outputs from ML Kit passes,
 * pure-Kotlin 7-segment LCD recognition, and live viewfinder consensus snapshots.
 */
object MeasurementDecisionEngine {

    fun decideConsensus(
        passResults: List<ParsedMeasurementResult>,
        globalRawText: String,
        quality: LcdQualityReport?,
        type: MeasurementType
    ): ParsedMeasurementResult {
        val candidates = passResults.filter {
            it.confidence != OcrConfidence.LOW && it.readingKey() != null
        }

        if (candidates.isEmpty()) {
            val failure = chooseBestFailureReason(passResults, globalRawText, quality)
            return ParsedMeasurementResult(
                type = type,
                confidence = OcrConfidence.LOW,
                rawText = globalRawText.ifBlank { passResults.joinToString("\n") { it.rawText }.trim() },
                failureReason = failure,
                consensusCount = 0
            )
        }

        // Group by reading key (BP:sys/dia or BG:mgDl) and score with weighted voting
        val grouped = candidates.groupBy { it.readingKey()!! }
        val scoredGroups = grouped.map { (_, items) ->
            var weight = items.sumOf { item ->
                when (item.confidence) {
                    OcrConfidence.HIGH -> 3
                    OcrConfidence.MEDIUM -> 1
                    OcrConfidence.LOW -> 0
                }
            }
            val sources = items.map { it.source }.distinct()
            if (sources.size > 1) {
                // Cross-engine consensus bonus (ML Kit + 7-Segment agree!)
                weight += 1
            }
            val representative = items.maxBy { it.score() }
            Triple(weight, items.size, representative)
        }.sortedWith(
            compareByDescending<Triple<Int, Int, ParsedMeasurementResult>> { it.first }
                .thenByDescending { it.second }
                .thenByDescending { it.third.score() }
        )

        val winnerEntry = scoredGroups.first()
        var winner = winnerEntry.third
        val consensusCount = winnerEntry.second
        val winningKey = winner.readingKey()
        val winningSources = candidates
            .filter { it.readingKey() == winningKey }
            .map { it.source }
            .distinct()
        val hasCrossEngineConsensus = winningSources.size > 1

        // If winning BP reading lacks pulse, fill from any agreeing/supporting pass that extracted pulse
        if (type == MeasurementType.BLOOD_PRESSURE && winner.pulse == null) {
            val votedPulse = candidates
                .filter { it.readingKey() == winner.readingKey() && it.pulse != null }
                .groupingBy { it.pulse!! }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?: candidates
                    .mapNotNull { it.pulse }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
            if (votedPulse != null) {
                winner = winner.copy(pulse = votedPulse)
            }
        }

        // Collect up to 2 distinct runner-up alternatives
        val alternatives = scoredGroups
            .drop(1)
            .take(2)
            .map { (_, _, rep) ->
                val label = when (type) {
                    MeasurementType.BLOOD_PRESSURE -> {
                        if (rep.pulse != null) "${rep.systolic} / ${rep.diastolic} (${rep.pulse})"
                        else "${rep.systolic} / ${rep.diastolic}"
                    }
                    MeasurementType.BLOOD_GLUCOSE -> "${rep.glucoseMgDl} mg/dL"
                }
                AlternativeReading(
                    systolic = rep.systolic,
                    diastolic = rep.diastolic,
                    pulse = rep.pulse,
                    glucoseMgDl = rep.glucoseMgDl,
                    label = label
                )
            }

        // Run physiological & OCR absurdity validator on the winning consensus result
        val plausibilityWarnings = MeasurementPlausibilityChecker.evaluate(
            type = type,
            systolic = winner.systolic,
            diastolic = winner.diastolic,
            pulse = winner.pulse,
            glucoseMgDl = winner.glucoseMgDl
        )
        val allWarnings = (winner.warnings + plausibilityWarnings).distinctBy { it.code }
        val hasCriticalAbsurd = allWarnings.any { it.level == WarningLevel.CRITICAL_ABSURD }

        val finalConfidence = if (hasCriticalAbsurd && consensusCount < 2 && winner.confidence == OcrConfidence.HIGH) {
            OcrConfidence.MEDIUM
        } else {
            winner.confidence
        }

        return winner.copy(
            confidence = finalConfidence,
            rawText = globalRawText.ifBlank { winner.rawText },
            warnings = allWarnings,
            alternatives = alternatives,
            consensusCount = consensusCount,
            hasCrossEngineConsensus = hasCrossEngineConsensus,
            failureReason = null
        )
    }

    private fun chooseBestFailureReason(
        passResults: List<ParsedMeasurementResult>,
        globalRawText: String,
        quality: LcdQualityReport?
    ): OcrFailureReason {
        val reasons = passResults.mapNotNull { it.failureReason }

        // Highest priority: explicit medical device error codes & HI/LO flags
        reasons.filterIsInstance<OcrFailureReason.DeviceErrorCode>().firstOrNull()?.let { return it }
        reasons.filterIsInstance<OcrFailureReason.MeterExtremeFlag>().firstOrNull()?.let { return it }

        // Next: out-of-range numbers seen (e.g. AC remote displaying 24°C)
        val outOfRange = reasons.filterIsInstance<OcrFailureReason.OutOfMedicalRange>()
        if (outOfRange.isNotEmpty()) {
            val allNums = outOfRange.flatMap { it.detectedNumbers }.distinct().take(5)
            val hintUnit = outOfRange.firstNotNullOfOrNull { it.hintUnit }
            return OcrFailureReason.OutOfMedicalRange(detectedNumbers = allNums, hintUnit = hintUnit)
        }

        // Next: image quality issues
        if (quality != null) {
            if (quality.isTooDark) return OcrFailureReason.ImageTooDark
            if (quality.hasHeavyGlare) return OcrFailureReason.ImageGlare
            if (quality.isBlurry) return OcrFailureReason.ImageBlurry
        }

        // Fallback hint check on global text
        if (globalRawText.contains("°C") || globalRawText.contains("℃")) {
            return OcrFailureReason.OutOfMedicalRange(emptyList(), hintUnit = "°C")
        }

        return OcrFailureReason.NoDigitsFound
    }
}
