// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik

import com.google.common.truth.Truth.assertThat
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.ocr.AutoCapturePhase
import io.github.pringless01.ailesaglik.ocr.AutoCaptureTracker
import io.github.pringless01.ailesaglik.ocr.GrayImage
import io.github.pringless01.ailesaglik.ocr.LcdPixelPipeline
import io.github.pringless01.ailesaglik.ocr.LcdPolarity
import io.github.pringless01.ailesaglik.ocr.LcdQualityReport
import io.github.pringless01.ailesaglik.ocr.OcrConfidence
import io.github.pringless01.ailesaglik.ocr.ParsedMeasurementResult
import io.github.pringless01.ailesaglik.ocr.PlausibilityWarning
import io.github.pringless01.ailesaglik.ocr.WarningLevel
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class AutoCaptureTrackerTest {

    private fun sharpQuality(
        isBlurry: Boolean = false,
        hasHeavyGlare: Boolean = false,
        isTooDark: Boolean = false
    ) = LcdQualityReport(
        sharpnessScore = if (isBlurry) 5.0 else 90.0,
        glareRatio = if (hasHeavyGlare) 0.4 else 0.01,
        meanLuminance = if (isTooDark) 15.0 else 140.0,
        detectedPolarity = LcdPolarity.DARK_ON_LIGHT,
        isBlurry = isBlurry,
        hasHeavyGlare = hasHeavyGlare,
        isTooDark = isTooDark
    )

    private fun bpReading(
        sys: Int = 128,
        dia: Int = 82,
        pulse: Int? = 72,
        confidence: OcrConfidence = OcrConfidence.HIGH,
        crossEngine: Boolean = false,
        warnings: List<PlausibilityWarning> = emptyList()
    ) = ParsedMeasurementResult(
        type = MeasurementType.BLOOD_PRESSURE,
        systolic = sys,
        diastolic = dia,
        pulse = pulse,
        confidence = confidence,
        hasCrossEngineConsensus = crossEngine,
        warnings = warnings
    )

    private fun bgReading(
        mgDl: Int = 114,
        confidence: OcrConfidence = OcrConfidence.HIGH,
        crossEngine: Boolean = true,
        convertedFromMmol: Boolean = false
    ) = ParsedMeasurementResult(
        type = MeasurementType.BLOOD_GLUCOSE,
        glucoseMgDl = mgDl,
        confidence = confidence,
        hasCrossEngineConsensus = crossEngine,
        convertedFromMmol = convertedFromMmol
    )

    @Test
    fun bpTwoCleanFramesWithPulse_triggersImmediatelyWithLockedResult() {
        val tracker = AutoCaptureTracker()

        val first = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(crossEngine = true),
            observedIntegers = listOf(128, 82, 72),
            nowMs = 1000L
        )
        assertThat(first.phase).isEqualTo(AutoCapturePhase.LOCKING)
        assertThat(first.candidateLabel).isEqualTo("128 / 82 (72)")
        assertThat(first.triggerNonce).isEqualTo(0L)

        val second = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(crossEngine = true),
            observedIntegers = listOf(128, 82, 72),
            nowMs = 1150L
        )
        assertThat(second.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(second.progress).isEqualTo(1f)
        assertThat(second.triggerNonce).isEqualTo(1L)
        assertThat(second.lockedResult?.systolic).isEqualTo(128)
        assertThat(second.lockedResult?.diastolic).isEqualTo(82)
        assertThat(second.lockedResult?.pulse).isEqualTo(72)

        // Latched state must not increment triggerNonce again
        val third = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(crossEngine = true),
            observedIntegers = listOf(128, 82, 72),
            nowMs = 1300L
        )
        assertThat(third.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(third.triggerNonce).isEqualTo(1L)
    }

    @Test
    fun bpHandTremorBlurAndSequentialPartialRowReads_accumulatesWithoutResetting() {
        val tracker = AutoCaptureTracker()

        // Frame 1: Full pair 128/82 (no pulse yet)
        val f1 = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(sys = 128, dia = 82, pulse = null, crossEngine = false),
            observedIntegers = listOf(128, 82),
            nowMs = 1000L
        )
        assertThat(f1.phase).isEqualTo(AutoCapturePhase.LOCKING)

        // Frame 2: Blurry tremor frame — MUST NOT reset lock!
        val f2 = tracker.onFrame(
            quality = sharpQuality(isBlurry = true),
            parsed = null,
            observedIntegers = emptyList(),
            nowMs = 1150L
        )
        assertThat(f2.phase).isEqualTo(AutoCapturePhase.LOCKING)
        assertThat(f2.progress).isEqualTo(f1.progress)

        // Frame 3: Partial top-row read only (SYS = 128) — progress increases!
        val f3 = tracker.onFrame(
            quality = sharpQuality(),
            parsed = null,
            observedIntegers = listOf(128),
            nowMs = 1300L
        )
        assertThat(f3.phase).isEqualTo(AutoCapturePhase.LOCKING)
        assertThat(f3.progress).isGreaterThan(f1.progress)

        // Frame 4: Partial bottom-row read (DIA = 82, PUL = 72) — triggers immediately with full BP!
        val f4 = tracker.onFrame(
            quality = sharpQuality(),
            parsed = null,
            observedIntegers = listOf(82, 72),
            nowMs = 1450L
        )
        assertThat(f4.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(f4.candidateLabel).isEqualTo("128 / 82 (72)")
        assertThat(f4.lockedResult?.systolic).isEqualTo(128)
        assertThat(f4.lockedResult?.diastolic).isEqualTo(82)
        assertThat(f4.lockedResult?.pulse).isEqualTo(72)
    }

    @Test
    fun bpSingleNoisyMisreadFrameDuringTremor_doesNotResetAndVotesTrueMajority() {
        val tracker = AutoCaptureTracker()

        val f1 = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(sys = 128, dia = 82, pulse = 72),
            observedIntegers = listOf(128, 82, 72),
            nowMs = 1000L
        )
        assertThat(f1.phase).isEqualTo(AutoCapturePhase.LOCKING)

        // Noisy misread 128/80 during tremor must not wipe 128/82
        val f2 = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(sys = 128, dia = 80, pulse = null),
            observedIntegers = listOf(128, 80),
            nowMs = 1150L
        )
        assertThat(f2.phase).isEqualTo(AutoCapturePhase.LOCKING)

        // Third frame confirms 128/82 (72), exposing 128/80 as alternative
        val f3 = tracker.onFrame(
            quality = sharpQuality(),
            parsed = bpReading(sys = 128, dia = 82, pulse = 72),
            observedIntegers = listOf(128, 82, 72),
            nowMs = 1300L
        )
        assertThat(f3.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(f3.lockedResult?.systolic).isEqualTo(128)
        assertThat(f3.lockedResult?.diastolic).isEqualTo(82)
        assertThat(f3.lockedResult?.pulse).isEqualTo(72)
        assertThat(f3.lockedResult?.alternatives?.any { it.systolic == 128 && it.diastolic == 80 }).isTrue()
    }

    @Test
    fun changingReadingsWhileInflating_doNotTriggerUntilStabilized() {
        val tracker = AutoCaptureTracker()

        val s1 = tracker.onFrame(sharpQuality(), bpReading(sys = 148, dia = 92, pulse = null), listOf(148, 92), nowMs = 1000L)
        val s2 = tracker.onFrame(sharpQuality(), bpReading(sys = 138, dia = 88, pulse = null), listOf(138, 88), nowMs = 1200L)
        val s3 = tracker.onFrame(sharpQuality(), bpReading(sys = 128, dia = 82, pulse = 72), listOf(128, 82, 72), nowMs = 1400L)

        assertThat(s1.phase).isEqualTo(AutoCapturePhase.LOCKING)
        assertThat(s2.phase).isEqualTo(AutoCapturePhase.LOCKING)
        assertThat(s3.phase).isEqualTo(AutoCapturePhase.LOCKING)
        assertThat(s3.triggerNonce).isEqualTo(0L)

        val stable = tracker.onFrame(sharpQuality(), bpReading(sys = 128, dia = 82, pulse = 72), listOf(128, 82, 72), nowMs = 1600L)
        assertThat(stable.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(stable.lockedResult?.systolic).isEqualTo(128)
        assertThat(stable.lockedResult?.diastolic).isEqualTo(82)
    }

    @Test
    fun windowExpiration_returnsToSearchingAfterIdleGap() {
        val tracker = AutoCaptureTracker()

        val f1 = tracker.onFrame(sharpQuality(), bpReading(crossEngine = true), listOf(128, 82, 72), nowMs = 1000L)
        assertThat(f1.phase).isEqualTo(AutoCapturePhase.LOCKING)

        // Blank frame after > 2500ms expires old window entries cleanly
        val expired = tracker.onFrame(sharpQuality(), null, emptyList(), nowMs = 3600L)
        assertThat(expired.phase).isEqualTo(AutoCapturePhase.SEARCHING)
        assertThat(expired.progress).isEqualTo(0f)
    }

    @Test
    fun criticalAbsurdDarkDisableAndReset_behaveSafely() {
        val tracker = AutoCaptureTracker()
        val absurd = PlausibilityWarning(
            level = WarningLevel.CRITICAL_ABSURD,
            code = "BP_EXTREME",
            messageTr = "Olağandışı",
            messageEn = "Unusual"
        )

        repeat(4) { i ->
            assertThat(
                tracker.onFrame(sharpQuality(), bpReading(warnings = listOf(absurd)), emptyList(), nowMs = 1000L + i * 150L).phase
            ).isEqualTo(AutoCapturePhase.SEARCHING)
            assertThat(
                tracker.onFrame(sharpQuality(isTooDark = true), bpReading(crossEngine = true), listOf(128, 82), nowMs = 5000L + i * 150L).phase
            ).isEqualTo(AutoCapturePhase.SEARCHING)
        }

        val disabled = tracker.setEnabled(false)
        assertThat(disabled.phase).isEqualTo(AutoCapturePhase.DISABLED)
        assertThat(
            tracker.onFrame(sharpQuality(), bpReading(crossEngine = true), listOf(128, 82, 72), nowMs = 8000L).phase
        ).isEqualTo(AutoCapturePhase.DISABLED)

        val reEnabled = tracker.setEnabled(true)
        assertThat(reEnabled.phase).isEqualTo(AutoCapturePhase.SEARCHING)

        tracker.onFrame(sharpQuality(), bpReading(crossEngine = true), listOf(128, 82, 72), nowMs = 9000L)
        val triggered = tracker.onFrame(sharpQuality(), bpReading(crossEngine = true), listOf(128, 82, 72), nowMs = 9150L)
        assertThat(triggered.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(triggered.triggerNonce).isEqualTo(1L)

        val afterReset = tracker.reset()
        assertThat(afterReset.phase).isEqualTo(AutoCapturePhase.SEARCHING)
        assertThat(afterReset.triggerNonce).isEqualTo(1L)
        assertThat(afterReset.lockedResult).isNull()
    }

    @Test
    fun glucoseSlidingWindow_remainsFastAndTremorTolerant() {
        val tracker = AutoCaptureTracker()

        val f1 = tracker.onFrame(sharpQuality(), bgReading(mgDl = 114, crossEngine = true), listOf(114), nowMs = 1000L)
        assertThat(f1.phase).isEqualTo(AutoCapturePhase.LOCKING)

        // Blurry tremor frame between glucose reads does not reset
        val tremor = tracker.onFrame(sharpQuality(isBlurry = true), null, emptyList(), nowMs = 1200L)
        assertThat(tremor.phase).isEqualTo(AutoCapturePhase.LOCKING)

        val f2 = tracker.onFrame(sharpQuality(), bgReading(mgDl = 114, crossEngine = true), listOf(114), nowMs = 1350L)
        assertThat(f2.phase).isEqualTo(AutoCapturePhase.TRIGGERED)
        assertThat(f2.candidateLabel).isEqualTo("114 mg/dL")
        assertThat(f2.lockedResult?.glucoseMgDl).isEqualTo(114)
    }

    @Test
    fun stretchContrast_expandsLowContrastLcdRangeToFullDynamicRange() {
        // Simulated reflective LCD with gray values clustered tightly in 105..155
        val w = 20
        val h = 20
        val pixels = IntArray(w * h) { idx ->
            if (idx % 2 == 0) 105 else 155
        }
        val stretched = LcdPixelPipeline.stretchContrast(GrayImage(w, h, pixels))

        assertThat(stretched.pixels.minOrNull()).isEqualTo(0)
        assertThat(stretched.pixels.maxOrNull()).isEqualTo(255)
    }
}
