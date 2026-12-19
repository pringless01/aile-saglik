package io.github.pringless01.ailesaglik.ocr

import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.MeasurementType

/**
 * Pure-Kotlin physiological and 7-segment OCR absurdity validator.
 * Called both right after OCR and live as the user edits values on the confirmation screen.
 */
object MeasurementPlausibilityChecker {

    fun evaluate(
        type: MeasurementType,
        systolic: Int?,
        diastolic: Int?,
        pulse: Int?,
        glucoseMgDl: Int?,
        glucoseContext: GlucoseContext? = null
    ): List<PlausibilityWarning> {
        val warnings = mutableListOf<PlausibilityWarning>()
        when (type) {
            MeasurementType.BLOOD_PRESSURE -> {
                if (systolic != null && diastolic != null) {
                    if (systolic <= diastolic) {
                        warnings.add(
                            PlausibilityWarning(
                                level = WarningLevel.CRITICAL_ABSURD,
                                code = "BP_INVERTED",
                                messageTr = "Büyük tansiyon ($systolic) küçük tansiyondan ($diastolic) küçük veya eşit olamaz.",
                                messageEn = "Systolic ($systolic) cannot be lower than or equal to diastolic ($diastolic)."
                            )
                        )
                    } else {
                        val pulsePressure = systolic - diastolic
                        if (pulsePressure < 15) {
                            warnings.add(
                                PlausibilityWarning(
                                    level = WarningLevel.CRITICAL_ABSURD,
                                    code = "BP_NARROW_PP",
                                    messageTr = "Büyük ve küçük tansiyon farkı çok dar ($pulsePressure mmHg). Küçük tansiyon yanlış okunmuş olabilir, lütfen ekranı kontrol edin.",
                                    messageEn = "Pulse pressure is unusually narrow ($pulsePressure mmHg). Diastolic may be misread — please verify on device."
                                )
                            )
                        } else if (pulsePressure > 100) {
                            val suggestion = suggestLookalikeBp(systolic, diastolic, pulse)
                            val level = if (pulsePressure > 120) WarningLevel.CRITICAL_ABSURD else WarningLevel.WARNING
                            warnings.add(
                                PlausibilityWarning(
                                    level = level,
                                    code = "BP_WIDE_PP",
                                    messageTr = if (suggestion != null) {
                                        "Büyük ve küçük tansiyon farkı çok geniş ($pulsePressure mmHg). 7-segment ekranda bir rakam '8' okunmuş olabilir mi? (${suggestion.label})"
                                    } else {
                                        "Büyük ve küçük tansiyon farkı çok geniş ($pulsePressure mmHg). Lütfen cihaz ekranından kontrol edin."
                                    },
                                    messageEn = if (suggestion != null) {
                                        "Pulse pressure is very wide ($pulsePressure mmHg). Could a 7-segment digit have been misread as '8'? (${suggestion.label})"
                                    } else {
                                        "Pulse pressure is unusually wide ($pulsePressure mmHg). Please verify on device screen."
                                    },
                                    suggestedAlternative = suggestion
                                )
                            )
                        }
                    }
                }

                if (systolic != null && (systolic < 70 || systolic > 230)) {
                    warnings.add(
                        PlausibilityWarning(
                            level = WarningLevel.CRITICAL_ABSURD,
                            code = "BP_EXTREME_SYS",
                            messageTr = "Büyük tansiyon ($systolic mmHg) olağandışı aralıkta. Lütfen cihaz ekranından doğrulayın.",
                            messageEn = "Systolic pressure ($systolic mmHg) is outside the typical range. Please verify on the monitor."
                        )
                    )
                }

                if (diastolic != null && (diastolic < 40 || diastolic > 135)) {
                    warnings.add(
                        PlausibilityWarning(
                            level = WarningLevel.CRITICAL_ABSURD,
                            code = "BP_EXTREME_DIA",
                            messageTr = "Küçük tansiyon ($diastolic mmHg) olağandışı aralıkta. Lütfen cihaz ekranından doğrulayın.",
                            messageEn = "Diastolic pressure ($diastolic mmHg) is outside the typical range. Please verify on the monitor."
                        )
                    )
                }

                if (pulse != null && (pulse < 38 || pulse > 170)) {
                    warnings.add(
                        PlausibilityWarning(
                            level = WarningLevel.CRITICAL_ABSURD,
                            code = "BP_EXTREME_PULSE",
                            messageTr = "Nabız ($pulse atım/dk) olağandışı aralıkta. Lütfen cihaz ekranından doğrulayın.",
                            messageEn = "Pulse ($pulse bpm) is outside the typical range. Please verify on the monitor."
                        )
                    )
                }
            }

            MeasurementType.BLOOD_GLUCOSE -> {
                if (glucoseMgDl != null) {
                    if (glucoseMgDl < 20 || glucoseMgDl > 600) {
                        warnings.add(
                            PlausibilityWarning(
                                level = WarningLevel.CRITICAL_ABSURD,
                                code = "BG_METER_OUT_OF_BOUNDS",
                                messageTr = "Ev tipi şeker cihazları genelde 20–600 mg/dL aralığını ölçer ($glucoseMgDl mg/dL yanlış okunmuş olabilir).",
                                messageEn = "Home glucometers typically measure 20–600 mg/dL ($glucoseMgDl mg/dL may be misread)."
                            )
                        )
                    } else if (glucoseMgDl in 20..45) {
                        warnings.add(
                            PlausibilityWarning(
                                level = WarningLevel.CRITICAL_ABSURD,
                                code = "BG_EXTREME_LOW",
                                messageTr = "Çok düşük kan şekeri ($glucoseMgDl mg/dL) — tehlikeli hipoglisemi veya başka bir ekran/mmol değeri olabilir. Lütfen ekranı kontrol edin.",
                                messageEn = "Critically low glucose ($glucoseMgDl mg/dL) — could be severe hypoglycemia or an un-converted mmol/L reading. Please verify."
                            )
                        )
                    } else if (glucoseMgDl in 400..600) {
                        val alt = suggestLookalikeGlucose(glucoseMgDl)
                        warnings.add(
                            PlausibilityWarning(
                                level = WarningLevel.CRITICAL_ABSURD,
                                code = "BG_EXTREME_HIGH",
                                messageTr = "Çok yüksek kan şekeri ($glucoseMgDl mg/dL). Parlama nedeniyle baştaki rakam hatalı okunmuş olabilir mi? Lütfen ekranı kontrol edin.",
                                messageEn = "Very high glucose ($glucoseMgDl mg/dL). Could glare have altered the leading digit? Please verify on the meter.",
                                suggestedAlternative = alt
                            )
                        )
                    } else if (glucoseContext == GlucoseContext.FASTING && glucoseMgDl >= 300) {
                        warnings.add(
                            PlausibilityWarning(
                                level = WarningLevel.WARNING,
                                code = "BG_HIGH_FASTING",
                                messageTr = "Açlık şekeri ($glucoseMgDl mg/dL) oldukça yüksek görünüyor. Açlık/Tokluk seçimini ve rakamları kontrol edin.",
                                messageEn = "Fasting glucose ($glucoseMgDl mg/dL) looks very high. Please double-check the digits and meal context."
                            )
                        )
                    }
                }
            }
        }
        return warnings
    }

    private fun suggestLookalikeBp(
        systolic: Int,
        diastolic: Int,
        pulse: Int?
    ): AlternativeReading? {
        val sysStr = systolic.toString()
        if (!sysStr.contains('8')) return null

        val replacements = listOf('2', '0', '6', '5', '3')
        for (idx in sysStr.indices) {
            if (sysStr[idx] != '8') continue
            for (rep in replacements) {
                val candidate = sysStr.replaceRange(idx, idx + 1, rep.toString()).toIntOrNull() ?: continue
                val pp = candidate - diastolic
                if (candidate in 90..175 && pp in 25..75) {
                    return AlternativeReading(
                        systolic = candidate,
                        diastolic = diastolic,
                        pulse = pulse,
                        label = "$candidate / $diastolic"
                    )
                }
            }
        }
        return null
    }

    private fun suggestLookalikeGlucose(glucoseMgDl: Int): AlternativeReading? {
        val str = glucoseMgDl.toString()
        if (str.length != 3) return null
        val first = str[0]
        val altFirst = when (first) {
            '4' -> '1'
            '7' -> '1'
            '8' -> '1'
            else -> null
        } ?: return null
        val candidate = (altFirst + str.substring(1)).toIntOrNull() ?: return null
        return if (candidate in 70..250) {
            AlternativeReading(glucoseMgDl = candidate, label = "$candidate mg/dL")
        } else {
            null
        }
    }
}
