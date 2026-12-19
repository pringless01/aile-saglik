package io.github.pringless01.ailesaglik

import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.HealthEvaluator
import io.github.pringless01.ailesaglik.data.model.HealthSeverity
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class HealthEvaluatorTest {

    @Test
    fun evaluateBloodPressure_classifiesThresholdsCorrectly() {
        assertThat(HealthEvaluator.evaluateBloodPressure(118, 76)).isEqualTo(HealthSeverity.NORMAL)
        assertThat(HealthEvaluator.evaluateBloodPressure(134, 82)).isEqualTo(HealthSeverity.ELEVATED)
        assertThat(HealthEvaluator.evaluateBloodPressure(145, 92)).isEqualTo(HealthSeverity.HIGH)
        assertThat(HealthEvaluator.evaluateBloodPressure(85, 58)).isEqualTo(HealthSeverity.LOW)
    }

    @Test
    fun evaluateGlucose_respectsFastingAndPostMealThresholds() {
        assertThat(HealthEvaluator.evaluateGlucose(92, GlucoseContext.FASTING)).isEqualTo(HealthSeverity.NORMAL)
        assertThat(HealthEvaluator.evaluateGlucose(112, GlucoseContext.FASTING)).isEqualTo(HealthSeverity.ELEVATED)
        assertThat(HealthEvaluator.evaluateGlucose(135, GlucoseContext.FASTING)).isEqualTo(HealthSeverity.HIGH)

        assertThat(HealthEvaluator.evaluateGlucose(135, GlucoseContext.POST_MEAL)).isEqualTo(HealthSeverity.NORMAL)
        assertThat(HealthEvaluator.evaluateGlucose(190, GlucoseContext.POST_MEAL)).isEqualTo(HealthSeverity.HIGH)
        assertThat(HealthEvaluator.evaluateGlucose(62, GlucoseContext.FASTING)).isEqualTo(HealthSeverity.LOW)
    }

    @Test
    fun isCritical_triggersOnlyForExtremeReadings() {
        assertThat(HealthEvaluator.isCritical(MeasurementType.BLOOD_PRESSURE, 125, 80, null)).isFalse()
        assertThat(HealthEvaluator.isCritical(MeasurementType.BLOOD_PRESSURE, 162, 98, null)).isTrue()
        assertThat(HealthEvaluator.isCritical(MeasurementType.BLOOD_GLUCOSE, null, null, 240)).isTrue()
        assertThat(HealthEvaluator.isCritical(MeasurementType.BLOOD_GLUCOSE, null, null, 58)).isTrue()
    }
}
