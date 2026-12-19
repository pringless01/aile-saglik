package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.ocr.MeasurementPlausibilityChecker
import io.github.pringless01.ailesaglik.ocr.WarningLevel
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class MeasurementPlausibilityCheckerTest {

    @Test
    fun normalReadings_produceNoWarnings() {
        val bpWarnings = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = 122,
            diastolic = 78,
            pulse = 72,
            glucoseMgDl = null
        )
        assertThat(bpWarnings).isEmpty()

        val bgWarnings = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_GLUCOSE,
            systolic = null,
            diastolic = null,
            pulse = null,
            glucoseMgDl = 104,
            glucoseContext = GlucoseContext.FASTING
        )
        assertThat(bgWarnings).isEmpty()
    }

    @Test
    fun invertedBp_flagsCriticalAbsurd() {
        val warnings = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = 82,
            diastolic = 125,
            pulse = 70,
            glucoseMgDl = null
        )
        assertThat(warnings.any { it.code == "BP_INVERTED" && it.level == WarningLevel.CRITICAL_ABSURD }).isTrue()
    }

    @Test
    fun narrowPulsePressure_flagsCriticalAbsurd() {
        val warnings = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = 115,
            diastolic = 106,
            pulse = 72,
            glucoseMgDl = null
        )
        assertThat(warnings.any { it.code == "BP_NARROW_PP" && it.level == WarningLevel.CRITICAL_ABSURD }).isTrue()
    }

    @Test
    fun widePulsePressureWithEightConfusion_suggestsAlternative125() {
        val warnings = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = 185,
            diastolic = 78,
            pulse = 72,
            glucoseMgDl = null
        )
        val wide = warnings.firstOrNull { it.code == "BP_WIDE_PP" }
        assertThat(wide).isNotNull()
        assertThat(wide!!.suggestedAlternative).isNotNull()
        assertThat(wide.suggestedAlternative?.systolic).isEqualTo(125)
        assertThat(wide.suggestedAlternative?.diastolic).isEqualTo(78)
    }

    @Test
    fun extremeSystolic_flagsCriticalAbsurd() {
        val warnings = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_PRESSURE,
            systolic = 260,
            diastolic = 90,
            pulse = 88,
            glucoseMgDl = null
        )
        assertThat(warnings.any { it.code == "BP_EXTREME_SYS" && it.level == WarningLevel.CRITICAL_ABSURD }).isTrue()
    }

    @Test
    fun glucoseExtremeValues_flagAbsurdWarnings() {
        val low = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_GLUCOSE,
            systolic = null,
            diastolic = null,
            pulse = null,
            glucoseMgDl = 24
        )
        assertThat(low.any { it.code == "BG_EXTREME_LOW" && it.level == WarningLevel.CRITICAL_ABSURD }).isTrue()

        val high = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_GLUCOSE,
            systolic = null,
            diastolic = null,
            pulse = null,
            glucoseMgDl = 480
        )
        val highWarn = high.firstOrNull { it.code == "BG_EXTREME_HIGH" }
        assertThat(highWarn).isNotNull()
        assertThat(highWarn!!.level).isEqualTo(WarningLevel.CRITICAL_ABSURD)
        assertThat(highWarn.suggestedAlternative?.glucoseMgDl).isEqualTo(180)

        val outOfBounds = MeasurementPlausibilityChecker.evaluate(
            type = MeasurementType.BLOOD_GLUCOSE,
            systolic = null,
            diastolic = null,
            pulse = null,
            glucoseMgDl = 640
        )
        assertThat(outOfBounds.any { it.code == "BG_METER_OUT_OF_BOUNDS" }).isTrue()
    }
}
