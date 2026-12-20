// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.ocr

import io.github.pringless01.ailesaglik.data.model.MeasurementType

enum class AutoCapturePhase {
    DISABLED,
    SEARCHING,
    LOCKING,
    TRIGGERED
}

data class AutoCaptureUiState(
    val enabled: Boolean = true,
    val phase: AutoCapturePhase = AutoCapturePhase.SEARCHING,
    val progress: Float = 0f,
    val candidateLabel: String? = null,
    val triggerNonce: Long = 0L,
    val lockedResult: ParsedMeasurementResult? = null
)

/**
 * Pure-Kotlin 2.5-second sliding-window accumulator for hands-free capture.
 *
 * Unlike strict consecutive-frame streak matching, tremor/blur frames and partial
 * row reads do NOT reset progress — SYS, DIA, and PUL accumulate independent votes
 * across frames until the dominant reading is reliably confirmed.
 */
class AutoCaptureTracker {

    private data class FrameEntry(
        val timeMs: Long,
        val type: MeasurementType?,
        val parsed: ParsedMeasurementResult?,
        val integers: Set<Int>,
        val crossEngine: Boolean,
        val heavyGlare: Boolean
    )

    private var enabled: Boolean = true
    private val entries = ArrayDeque<FrameEntry>()
    private var hasTriggeredInSession: Boolean = false
    private var lockedLabel: String? = null
    private var lockedResult: ParsedMeasurementResult? = null
    private var triggerNonce: Long = 0L

    @Synchronized
    fun setEnabled(newEnabled: Boolean): AutoCaptureUiState {
        enabled = newEnabled
        clearSession()
        return if (!enabled) {
            AutoCaptureUiState(
                enabled = false,
                phase = AutoCapturePhase.DISABLED,
                triggerNonce = triggerNonce
            )
        } else {
            AutoCaptureUiState(
                enabled = true,
                phase = AutoCapturePhase.SEARCHING,
                triggerNonce = triggerNonce
            )
        }
    }

    @Synchronized
    fun reset(): AutoCaptureUiState {
        clearSession()
        return if (!enabled) {
            AutoCaptureUiState(
                enabled = false,
                phase = AutoCapturePhase.DISABLED,
                triggerNonce = triggerNonce
            )
        } else {
            AutoCaptureUiState(
                enabled = true,
                phase = AutoCapturePhase.SEARCHING,
                triggerNonce = triggerNonce
            )
        }
    }

    @Synchronized
    fun onFrame(
        quality: LcdQualityReport,
        parsed: ParsedMeasurementResult?,
        observedIntegers: List<Int> = emptyList(),
        nowMs: Long
    ): AutoCaptureUiState {
        pruneOldEntries(nowMs)

        if (!enabled) {
            return AutoCaptureUiState(
                enabled = false,
                phase = AutoCapturePhase.DISABLED,
                triggerNonce = triggerNonce
            )
        }

        if (hasTriggeredInSession) {
            return AutoCaptureUiState(
                enabled = true,
                phase = AutoCapturePhase.TRIGGERED,
                progress = 1f,
                candidateLabel = lockedLabel,
                triggerNonce = triggerNonce,
                lockedResult = lockedResult
            )
        }

        if (!quality.isTooDark) {
            val validHigh = parsed?.takeIf {
                it.confidence == OcrConfidence.HIGH &&
                    it.failureReason == null &&
                    it.readingKey() != null &&
                    it.warnings.none { w -> w.level == WarningLevel.CRITICAL_ABSURD }
            }
            val integerSet = observedIntegers.toSet()
            if (validHigh != null || integerSet.isNotEmpty()) {
                entries.addLast(
                    FrameEntry(
                        timeMs = nowMs,
                        type = validHigh?.type ?: parsed?.type,
                        parsed = validHigh,
                        integers = integerSet,
                        crossEngine = validHigh?.hasCrossEngineConsensus == true,
                        heavyGlare = quality.hasHeavyGlare
                    )
                )
            }
        }

        val activeType = entries.lastOrNull { it.type != null }?.type
            ?: parsed?.type
            ?: return searchingState()

        return when (activeType) {
            MeasurementType.BLOOD_PRESSURE -> evaluateBloodPressure(nowMs)
            MeasurementType.BLOOD_GLUCOSE -> evaluateBloodGlucose()
        }
    }

    private fun evaluateBloodPressure(nowMs: Long): AutoCaptureUiState {
        val fullBpEntries = entries.filter {
            it.parsed?.type == MeasurementType.BLOOD_PRESSURE &&
                it.parsed.systolic != null &&
                it.parsed.diastolic != null
        }
        if (fullBpEntries.isEmpty()) {
            return searchingState()
        }

        data class PairStats(
            val sys: Int,
            val dia: Int,
            val pairFrames: Int,
            val firstSeenMs: Long,
            val lastSeenMs: Long,
            val sysSupportFrames: Int,
            val diaSupportFrames: Int,
            val crossEngineFrames: Int,
            val votedPulse: Int?,
            val warnings: List<PlausibilityWarning>,
            val rawTexts: String
        ) {
            val rankScore: Int
                get() = pairFrames * 3 + sysSupportFrames + diaSupportFrames + crossEngineFrames * 2
        }

        val distinctPairs = fullBpEntries
            .map { it.parsed!!.systolic!! to it.parsed.diastolic!! }
            .distinct()

        val validStats = mutableListOf<PairStats>()
        for ((sys, dia) in distinctPairs) {
            val matchingFull = fullBpEntries.filter {
                it.parsed!!.systolic == sys && it.parsed.diastolic == dia
            }
            val pairFrames = matchingFull.size
            val firstSeenMs = matchingFull.minOf { it.timeMs }
            val lastSeenMs = matchingFull.maxOf { it.timeMs }
            val crossEngineFrames = matchingFull.count { it.crossEngine && !it.heavyGlare }

            val sysSupportFrames = entries.count { entry ->
                entry.parsed?.systolic == sys || sys in entry.integers
            }
            val diaSupportFrames = entries.count { entry ->
                entry.parsed?.diastolic == dia || dia in entry.integers
            }

            // Tally pulse votes from structured parses first, then plausible co-occurring integers
            val pulseCounts = mutableMapOf<Int, Int>()
            for (entry in entries) {
                val structuredPulse = entry.parsed?.pulse
                if (structuredPulse != null && structuredPulse in 42..165 && structuredPulse != sys && structuredPulse != dia) {
                    pulseCounts[structuredPulse] = (pulseCounts[structuredPulse] ?: 0) + 2
                }
                val hasSysOrDia = entry.parsed?.systolic == sys ||
                    entry.parsed?.diastolic == dia ||
                    sys in entry.integers ||
                    dia in entry.integers
                if (hasSysOrDia) {
                    for (n in entry.integers) {
                        if (n != sys && n != dia && n in 42..165) {
                            pulseCounts[n] = (pulseCounts[n] ?: 0) + 1
                        }
                    }
                }
            }
            val votedPulse = pulseCounts.maxByOrNull { it.value }?.key

            val warnings = MeasurementPlausibilityChecker.evaluate(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = sys,
                diastolic = dia,
                pulse = votedPulse,
                glucoseMgDl = null
            )
            if (warnings.any { it.level == WarningLevel.CRITICAL_ABSURD }) {
                continue
            }

            validStats.add(
                PairStats(
                    sys = sys,
                    dia = dia,
                    pairFrames = pairFrames,
                    firstSeenMs = firstSeenMs,
                    lastSeenMs = lastSeenMs,
                    sysSupportFrames = sysSupportFrames,
                    diaSupportFrames = diaSupportFrames,
                    crossEngineFrames = crossEngineFrames,
                    votedPulse = votedPulse,
                    warnings = warnings,
                    rawTexts = matchingFull.joinToString("\n") { it.parsed!!.rawText }.trim()
                )
            )
        }

        if (validStats.isEmpty()) {
            return searchingState()
        }

        val sorted = validStats.sortedWith(
            compareByDescending<PairStats> { it.rankScore }
                .thenByDescending { it.lastSeenMs }
        )
        val best = sorted.first()

        // Guard against actively inflating/deflating readings by checking dominance in the recent sub-window
        val recentEntries = entries.filter { nowMs - it.timeMs <= RECENT_DOMINANCE_MS }
        val recentFullBp = recentEntries.filter {
            it.parsed?.type == MeasurementType.BLOOD_PRESSURE &&
                it.parsed.systolic != null &&
                it.parsed.diastolic != null
        }
        val recentBestPairFrames = recentFullBp.count {
            it.parsed!!.systolic == best.sys && it.parsed.diastolic == best.dia
        }
        val otherRecentPairMax = recentFullBp
            .filter { !(it.parsed!!.systolic == best.sys && it.parsed.diastolic == best.dia) }
            .groupingBy { it.parsed!!.systolic!! to it.parsed.diastolic!! }
            .eachCount()
            .values
            .maxOrNull() ?: 0
        val recentSysSupport = recentEntries.count {
            it.parsed?.systolic == best.sys || best.sys in it.integers
        }
        val isDominant = recentBestPairFrames >= otherRecentPairMax &&
            recentSysSupport >= maxOf(2, (recentFullBp.size * 0.55f).toInt())

        val coreReady = best.pairFrames >= 1 &&
            best.sysSupportFrames >= 2 &&
            best.diaSupportFrames >= 2 &&
            isDominant

        val pulseReady = best.votedPulse != null ||
            best.pairFrames >= 3 ||
            (nowMs - best.firstSeenMs) >= PULSE_GRACE_MS

        val label = formatBpLabel(best.sys, best.dia, best.votedPulse)

        if (coreReady && pulseReady) {
            val alternatives = sorted
                .drop(1)
                .take(2)
                .map { alt ->
                    AlternativeReading(
                        systolic = alt.sys,
                        diastolic = alt.dia,
                        pulse = alt.votedPulse,
                        label = formatBpLabel(alt.sys, alt.dia, alt.votedPulse)
                    )
                }

            val result = ParsedMeasurementResult(
                type = MeasurementType.BLOOD_PRESSURE,
                systolic = best.sys,
                diastolic = best.dia,
                pulse = best.votedPulse,
                confidence = OcrConfidence.HIGH,
                rawText = best.rawTexts,
                warnings = best.warnings,
                alternatives = alternatives,
                consensusCount = maxOf(best.pairFrames, minOf(best.sysSupportFrames, best.diaSupportFrames)),
                hasCrossEngineConsensus = best.crossEngineFrames > 0
            )
            return latchTrigger(label, result)
        }

        val supportProgress = (minOf(best.sysSupportFrames, 2) + minOf(best.diaSupportFrames, 2)).toFloat() / 4f
        val progress = (supportProgress * 0.88f).coerceIn(0.35f, 0.90f)
        return AutoCaptureUiState(
            enabled = true,
            phase = AutoCapturePhase.LOCKING,
            progress = progress,
            candidateLabel = label,
            triggerNonce = triggerNonce
        )
    }

    private fun evaluateBloodGlucose(): AutoCaptureUiState {
        val bgEntries = entries.filter {
            it.parsed?.type == MeasurementType.BLOOD_GLUCOSE &&
                it.parsed.glucoseMgDl != null
        }
        if (bgEntries.isEmpty()) {
            return searchingState()
        }

        val grouped = bgEntries.groupBy { it.parsed!!.glucoseMgDl!! }
        val ranked = grouped.map { (mgDl, list) ->
            val crossFrames = list.count { it.crossEngine && !it.heavyGlare }
            val weight = list.sumOf { if (it.crossEngine && !it.heavyGlare) 2 else 1 }
            Triple(mgDl, list, Pair(weight, crossFrames))
        }.sortedWith(
            compareByDescending<Triple<Int, List<FrameEntry>, Pair<Int, Int>>> { it.third.first }
                .thenByDescending { it.second.size }
                .thenByDescending { it.second.maxOf { e -> e.timeMs } }
        )

        val (bestMgDl, bestList, metrics) = ranked.first()
        val (_, crossFrames) = metrics
        val frames = bestList.size
        val dominance = frames.toFloat() / bgEntries.size.toFloat()
        val isReady = dominance >= 0.60f && ((frames >= 2 && crossFrames >= 1) || frames >= 3)

        val label = "$bestMgDl mg/dL"
        if (isReady) {
            val representative = bestList.maxBy { it.parsed!!.score() }.parsed!!
            val alternatives = ranked.drop(1).take(2).map { (altVal, _, _) ->
                AlternativeReading(glucoseMgDl = altVal, label = "$altVal mg/dL")
            }
            val result = representative.copy(
                confidence = OcrConfidence.HIGH,
                alternatives = alternatives,
                consensusCount = frames,
                hasCrossEngineConsensus = crossFrames > 0
            )
            return latchTrigger(label, result)
        }

        val target = if (crossFrames >= 1) 2f else 3f
        val progress = (frames.toFloat() / target * 0.88f).coerceIn(0.35f, 0.90f)
        return AutoCaptureUiState(
            enabled = true,
            phase = AutoCapturePhase.LOCKING,
            progress = progress,
            candidateLabel = label,
            triggerNonce = triggerNonce
        )
    }

    private fun latchTrigger(label: String, result: ParsedMeasurementResult): AutoCaptureUiState {
        hasTriggeredInSession = true
        lockedLabel = label
        lockedResult = result
        triggerNonce++
        return AutoCaptureUiState(
            enabled = true,
            phase = AutoCapturePhase.TRIGGERED,
            progress = 1f,
            candidateLabel = label,
            triggerNonce = triggerNonce,
            lockedResult = result
        )
    }

    private fun pruneOldEntries(nowMs: Long) {
        while (entries.isNotEmpty() && nowMs - entries.first().timeMs > WINDOW_MS) {
            entries.removeFirst()
        }
    }

    private fun clearSession() {
        entries.clear()
        hasTriggeredInSession = false
        lockedLabel = null
        lockedResult = null
    }

    private fun searchingState() = AutoCaptureUiState(
        enabled = true,
        phase = AutoCapturePhase.SEARCHING,
        progress = 0f,
        candidateLabel = null,
        triggerNonce = triggerNonce
    )

    private fun formatBpLabel(sys: Int, dia: Int, pulse: Int?): String =
        if (pulse != null) "$sys / $dia ($pulse)" else "$sys / $dia"

    companion object {
        const val WINDOW_MS = 2500L
        const val RECENT_DOMINANCE_MS = 1400L
        const val PULSE_GRACE_MS = 260L
    }
}
