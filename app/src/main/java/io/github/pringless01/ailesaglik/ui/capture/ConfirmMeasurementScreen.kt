package io.github.pringless01.ailesaglik.ui.capture

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pringless01.ailesaglik.R
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.HealthEvaluator
import io.github.pringless01.ailesaglik.data.model.HealthSeverity
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.ocr.AlternativeReading
import io.github.pringless01.ailesaglik.ocr.MeasurementPlausibilityChecker
import io.github.pringless01.ailesaglik.ocr.OcrConfidence
import io.github.pringless01.ailesaglik.ocr.OcrFailureReason
import io.github.pringless01.ailesaglik.ocr.PlausibilityWarning
import io.github.pringless01.ailesaglik.ocr.WarningLevel
import io.github.pringless01.ailesaglik.ui.HealthViewModel
import io.github.pringless01.ailesaglik.ui.theme.SeverityElevatedBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityElevatedFg
import io.github.pringless01.ailesaglik.ui.theme.SeverityHighBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityHighFg
import io.github.pringless01.ailesaglik.ui.theme.SeverityLowBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityLowFg
import io.github.pringless01.ailesaglik.ui.theme.SeverityNormalBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityNormalFg
import java.util.Locale

@Composable
fun ConfirmMeasurementScreen(
    fallbackType: MeasurementType,
    viewModel: HealthViewModel,
    onRetake: () -> Unit,
    onSaved: () -> Unit
) {
    val parsed by viewModel.pendingOcrResult.collectAsStateWithLifecycle()
    val allCircles by viewModel.allCircles.collectAsStateWithLifecycle()
    val activeCircle by viewModel.activeCircle.collectAsStateWithLifecycle()
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val type = parsed?.type ?: fallbackType

    val defaultShareIds = remember(allCircles, activeCircle?.circleId, profile?.preferredShareCircleIdsCsv) {
        val validIds = allCircles.map { it.circleId }.toSet()
        val remembered = profile?.preferredShareCircleIdsCsv.orEmpty()
            .split(",")
            .filter { it in validIds }
            .toSet()
        when {
            remembered.isNotEmpty() -> remembered
            activeCircle != null -> setOf(activeCircle!!.circleId)
            allCircles.isNotEmpty() -> setOf(allCircles.last().circleId)
            else -> emptySet()
        }
    }

    var selectedCircleIds by rememberSaveable(allCircles.size, activeCircle?.circleId) {
        mutableStateOf(defaultShareIds.toList())
    }
    var sysText by rememberSaveable(parsed) { mutableStateOf(parsed?.systolic?.toString().orEmpty()) }
    var diaText by rememberSaveable(parsed) { mutableStateOf(parsed?.diastolic?.toString().orEmpty()) }
    var pulseText by rememberSaveable(parsed) { mutableStateOf(parsed?.pulse?.toString().orEmpty()) }
    var glucoseText by rememberSaveable(parsed) { mutableStateOf(parsed?.glucoseMgDl?.toString().orEmpty()) }
    var glucoseContext by rememberSaveable { mutableStateOf(GlucoseContext.FASTING) }
    var noteText by rememberSaveable { mutableStateOf("") }
    var absurdConfirmed by rememberSaveable(sysText, diaText, pulseText, glucoseText) { mutableStateOf(false) }

    ConfirmMeasurementContent(
        type = type,
        confidence = parsed?.confidence ?: OcrConfidence.LOW,
        convertedFromMmol = parsed?.convertedFromMmol == true,
        convertedFromKpa = parsed?.convertedFromKpa == true,
        consensusCount = parsed?.consensusCount ?: 1,
        failureReason = parsed?.failureReason,
        ocrWarnings = parsed?.warnings.orEmpty(),
        alternatives = parsed?.alternatives.orEmpty(),
        availableCircles = allCircles,
        selectedCircleIds = selectedCircleIds.toSet(),
        onToggleCircle = { circleId ->
            val current = selectedCircleIds.toMutableSet()
            if (circleId in current) {
                if (current.size > 1) current.remove(circleId)
            } else {
                current.add(circleId)
            }
            selectedCircleIds = current.toList()
        },
        absurdConfirmed = absurdConfirmed,
        onAbsurdConfirmedChange = { absurdConfirmed = it },
        sysText = sysText,
        diaText = diaText,
        pulseText = pulseText,
        glucoseText = glucoseText,
        glucoseContext = glucoseContext,
        noteText = noteText,
        onSysChange = { sysText = it },
        onDiaChange = { diaText = it },
        onPulseChange = { pulseText = it },
        onGlucoseChange = { glucoseText = it },
        onGlucoseContextChange = { glucoseContext = it },
        onNoteChange = { noteText = it },
        onApplyAlternative = { alt ->
            if (alt.systolic != null) sysText = alt.systolic.toString()
            if (alt.diastolic != null) diaText = alt.diastolic.toString()
            if (alt.pulse != null) pulseText = alt.pulse.toString()
            if (alt.glucoseMgDl != null) glucoseText = alt.glucoseMgDl.toString()
        },
        onRetake = onRetake,
        onSave = { sysInt, diaInt, pulseInt, glucoseInt ->
            viewModel.saveMeasurement(
                type = type,
                systolic = if (type == MeasurementType.BLOOD_PRESSURE) sysInt else null,
                diastolic = if (type == MeasurementType.BLOOD_PRESSURE) diaInt else null,
                pulse = if (type == MeasurementType.BLOOD_PRESSURE) pulseInt else null,
                glucoseMgDl = if (type == MeasurementType.BLOOD_GLUCOSE) glucoseInt else null,
                glucoseContext = if (type == MeasurementType.BLOOD_GLUCOSE) glucoseContext else null,
                note = noteText,
                targetCircleIds = if (allCircles.size > 1) selectedCircleIds else null,
                onSaved = onSaved
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ConfirmMeasurementContent(
    type: MeasurementType,
    confidence: OcrConfidence,
    convertedFromMmol: Boolean,
    sysText: String,
    diaText: String,
    pulseText: String,
    glucoseText: String,
    glucoseContext: GlucoseContext,
    noteText: String,
    onSysChange: (String) -> Unit,
    onDiaChange: (String) -> Unit,
    onPulseChange: (String) -> Unit,
    onGlucoseChange: (String) -> Unit,
    onGlucoseContextChange: (GlucoseContext) -> Unit,
    onNoteChange: (String) -> Unit,
    onRetake: () -> Unit,
    onSave: (sysInt: Int?, diaInt: Int?, pulseInt: Int?, glucoseInt: Int?) -> Unit,
    convertedFromKpa: Boolean = false,
    consensusCount: Int = 1,
    failureReason: OcrFailureReason? = null,
    ocrWarnings: List<PlausibilityWarning> = emptyList(),
    alternatives: List<AlternativeReading> = emptyList(),
    availableCircles: List<FamilyCircleEntity> = emptyList(),
    selectedCircleIds: Set<String> = emptySet(),
    onToggleCircle: (String) -> Unit = {},
    absurdConfirmed: Boolean = false,
    onAbsurdConfirmedChange: (Boolean) -> Unit = {},
    onApplyAlternative: (AlternativeReading) -> Unit = {}
) {
    val sysInt = sysText.toIntOrNull()
    val diaInt = diaText.toIntOrNull()
    val pulseInt = pulseText.toIntOrNull()
    val glucoseInt = glucoseText.toIntOrNull()

    val isTurkish = Locale.getDefault().language == "tr"

    val liveWarnings = remember(type, sysInt, diaInt, pulseInt, glucoseInt, glucoseContext, ocrWarnings) {
        val staticOcrOnly = ocrWarnings.filter {
            it.code.startsWith("BG_CONTROL") || it.code.startsWith("BG_KETONE") || it.code == "BG_MMOL_DROPPED_DOT"
        }
        val dynamic = MeasurementPlausibilityChecker.evaluate(
            type = type,
            systolic = sysInt,
            diastolic = diaInt,
            pulse = pulseInt,
            glucoseMgDl = glucoseInt,
            glucoseContext = glucoseContext
        )
        (staticOcrOnly + dynamic).distinctBy { it.code }
    }

    val hasInvertedBp = liveWarnings.any { it.code == "BP_INVERTED" }
    val hasCriticalAbsurd = liveWarnings.any { it.level == WarningLevel.CRITICAL_ABSURD && it.code != "BP_INVERTED" }

    val basicValid = when (type) {
        MeasurementType.BLOOD_PRESSURE -> sysInt != null && diaInt != null && sysInt in 50..280 && diaInt in 30..180 && !hasInvertedBp
        MeasurementType.BLOOD_GLUCOSE -> glucoseInt != null && glucoseInt in 20..650
    }
    val canSave = basicValid && (!hasCriticalAbsurd || absurdConfirmed)

    val severity = when (type) {
        MeasurementType.BLOOD_PRESSURE -> HealthEvaluator.evaluateBloodPressure(sysInt, diaInt)
        MeasurementType.BLOOD_GLUCOSE -> HealthEvaluator.evaluateGlucose(glucoseInt, glucoseContext)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.confirm_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onRetake) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // OCR confidence / diagnostic failure banner
            val bannerText = when {
                confidence == OcrConfidence.HIGH && consensusCount >= 2 ->
                    stringResource(R.string.confirm_ocr_high_consensus, consensusCount)
                confidence == OcrConfidence.HIGH ->
                    stringResource(R.string.confirm_ocr_high)
                confidence == OcrConfidence.MEDIUM ->
                    stringResource(R.string.confirm_ocr_medium)
                else -> failureReasonMessage(type, failureReason)
            }
            val (bannerBg, bannerFg) = when (confidence) {
                OcrConfidence.HIGH -> SeverityNormalBg to SeverityNormalFg
                OcrConfidence.MEDIUM -> SeverityElevatedBg to SeverityElevatedFg
                OcrConfidence.LOW -> {
                    if (failureReason is OcrFailureReason.DeviceErrorCode ||
                        failureReason is OcrFailureReason.MeterExtremeFlag ||
                        failureReason is OcrFailureReason.OutOfMedicalRange
                    ) {
                        SeverityElevatedBg to SeverityElevatedFg
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                }
            }

            Surface(
                color = bannerBg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = bannerText,
                        color = bannerFg,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (convertedFromMmol) {
                        Text(
                            text = stringResource(R.string.confirm_converted_mmol),
                            color = bannerFg,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (convertedFromKpa) {
                        Text(
                            text = stringResource(R.string.confirm_converted_kpa),
                            color = bannerFg,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // Live reading & color-coded assessment summary card
            if (basicValid) {
                val (sevBg, sevFg, sevLabel) = when (severity) {
                    HealthSeverity.NORMAL -> Triple(SeverityNormalBg, SeverityNormalFg, stringResource(R.string.severity_normal))
                    HealthSeverity.ELEVATED -> Triple(SeverityElevatedBg, SeverityElevatedFg, stringResource(R.string.severity_elevated))
                    HealthSeverity.HIGH -> Triple(SeverityHighBg, SeverityHighFg, stringResource(R.string.severity_high))
                    HealthSeverity.LOW -> Triple(SeverityLowBg, SeverityLowFg, stringResource(R.string.severity_low))
                }
                val liveSummaryValue = when (type) {
                    MeasurementType.BLOOD_PRESSURE -> {
                        if (pulseInt != null) "$sysInt / $diaInt mmHg  •  $pulseInt"
                        else "$sysInt / $diaInt mmHg"
                    }
                    MeasurementType.BLOOD_GLUCOSE -> "$glucoseInt mg/dL"
                }
                Surface(
                    color = sevBg,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, sevFg.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = liveSummaryValue,
                            color = sevFg,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Surface(
                            color = sevFg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.confirm_assessment_label, sevLabel),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // 1-tap alternative OCR candidates from competing passes
            if (alternatives.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.confirm_alternatives_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        alternatives.forEach { alt ->
                            FilterChip(
                                selected = false,
                                onClick = { onApplyAlternative(alt) },
                                label = { Text(stringResource(R.string.confirm_apply_alternative, alt.label)) }
                            )
                        }
                    }
                }
            }

            // Live physiological / absurd-value warning cards
            liveWarnings.forEach { warning ->
                PlausibilityWarningCard(
                    warning = warning,
                    isTurkish = isTurkish,
                    onApplySuggestion = onApplyAlternative
                )
            }

            if (type == MeasurementType.BLOOD_PRESSURE) {
                BigNumberStepperField(
                    label = stringResource(R.string.label_systolic),
                    unit = stringResource(R.string.unit_mmhg),
                    value = sysText,
                    onValueChange = onSysChange,
                    defaultStepBase = 120
                )
                BigNumberStepperField(
                    label = stringResource(R.string.label_diastolic),
                    unit = stringResource(R.string.unit_mmhg),
                    value = diaText,
                    onValueChange = onDiaChange,
                    defaultStepBase = 80
                )
                BigNumberStepperField(
                    label = stringResource(R.string.label_pulse),
                    unit = stringResource(R.string.unit_bpm),
                    value = pulseText,
                    onValueChange = onPulseChange,
                    defaultStepBase = 72
                )
            } else {
                BigNumberStepperField(
                    label = stringResource(R.string.label_glucose),
                    unit = stringResource(R.string.unit_mgdl),
                    value = glucoseText,
                    onValueChange = onGlucoseChange,
                    defaultStepBase = 110
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlucoseContext.entries.forEach { ctx ->
                        val label = when (ctx) {
                            GlucoseContext.FASTING -> stringResource(R.string.glucose_fasting)
                            GlucoseContext.POST_MEAL -> stringResource(R.string.glucose_post_meal)
                            GlucoseContext.RANDOM -> stringResource(R.string.glucose_random)
                        }
                        FilterChip(
                            selected = glucoseContext == ctx,
                            onClick = { onGlucoseContextChange(ctx) },
                            label = { Text(label, fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (basicValid) {
                SeverityPreviewBanner(severity)
            }

            // Safety gate requiring explicit check before saving absurd readings
            if (basicValid && hasCriticalAbsurd) {
                Card(
                    onClick = { onAbsurdConfirmedChange(!absurdConfirmed) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SeverityHighBg),
                    border = BorderStroke(1.5.dp, SeverityHighFg),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = absurdConfirmed,
                            onCheckedChange = onAbsurdConfirmedChange
                        )
                        Text(
                            text = stringResource(R.string.confirm_absurd_gate),
                            color = SeverityHighFg,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (availableCircles.size > 1) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.confirm_share_groups_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableCircles.forEach { circle ->
                                val selected = circle.circleId in selectedCircleIds
                                FilterChip(
                                    selected = selected,
                                    onClick = { onToggleCircle(circle.circleId) },
                                    label = { Text(circle.circleName, fontWeight = FontWeight.SemiBold) }
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = onNoteChange,
                label = { Text(stringResource(R.string.label_note)) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = { onSave(sysInt, diaInt, pulseInt, glucoseInt) },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SeverityNormalFg,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.confirm_save_share),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            OutlinedButton(
                onClick = onRetake,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.confirm_retake), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun failureReasonMessage(
    type: MeasurementType,
    reason: OcrFailureReason?
): String = when (reason) {
    is OcrFailureReason.DeviceErrorCode -> stringResource(R.string.confirm_fail_device_error, reason.code)
    is OcrFailureReason.MeterExtremeFlag -> stringResource(R.string.confirm_fail_extreme_flag, reason.flag)
    is OcrFailureReason.OutOfMedicalRange -> {
        val nums = if (reason.detectedNumbers.isNotEmpty()) {
            val base = reason.detectedNumbers.joinToString(", ")
            if (reason.hintUnit != null) "'$base ${reason.hintUnit}'" else "'$base'"
        } else {
            reason.hintUnit ?: "-"
        }
        val resId = if (type == MeasurementType.BLOOD_PRESSURE) {
            R.string.confirm_fail_out_of_range_bp
        } else {
            R.string.confirm_fail_out_of_range_glucose
        }
        stringResource(resId, nums)
    }
    OcrFailureReason.ImageBlurry -> stringResource(R.string.confirm_fail_blurry)
    OcrFailureReason.ImageGlare -> stringResource(R.string.confirm_fail_glare)
    OcrFailureReason.ImageTooDark -> stringResource(R.string.confirm_fail_dark)
    OcrFailureReason.NoDigitsFound, null -> stringResource(R.string.confirm_ocr_low)
}

@Composable
private fun PlausibilityWarningCard(
    warning: PlausibilityWarning,
    isTurkish: Boolean,
    onApplySuggestion: (AlternativeReading) -> Unit
) {
    val isCritical = warning.level == WarningLevel.CRITICAL_ABSURD
    val bg = if (isCritical) SeverityHighBg else SeverityElevatedBg
    val fg = if (isCritical) SeverityHighFg else SeverityElevatedFg
    val message = if (isTurkish) warning.messageTr else warning.messageEn

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = message,
                    color = fg,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            val suggestion = warning.suggestedAlternative
            if (suggestion != null) {
                OutlinedButton(
                    onClick = { onApplySuggestion(suggestion) },
                    border = BorderStroke(1.dp, fg),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = fg),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.confirm_apply_alternative, suggestion.label),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun BigNumberStepperField(
    label: String,
    unit: String,
    value: String,
    onValueChange: (String) -> Unit,
    defaultStepBase: Int
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(unit, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        val current = value.toIntOrNull() ?: defaultStepBase
                        onValueChange((current - 1).coerceAtLeast(1).toString())
                    },
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "$label azalt", modifier = Modifier.size(28.dp))
                }

                OutlinedTextField(
                    value = value,
                    onValueChange = { input ->
                        onValueChange(input.filter { it.isDigit() }.take(3))
                    },
                    textStyle = TextStyle(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    ),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )

                FilledTonalIconButton(
                    onClick = {
                        val current = value.toIntOrNull() ?: defaultStepBase
                        onValueChange((current + 1).coerceAtMost(650).toString())
                    },
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "$label artır", modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun SeverityPreviewBanner(severity: HealthSeverity) {
    val (bg, fg, label) = when (severity) {
        HealthSeverity.NORMAL -> Triple(SeverityNormalBg, SeverityNormalFg, stringResource(R.string.severity_normal))
        HealthSeverity.ELEVATED -> Triple(SeverityElevatedBg, SeverityElevatedFg, stringResource(R.string.severity_elevated))
        HealthSeverity.HIGH -> Triple(SeverityHighBg, SeverityHighFg, stringResource(R.string.severity_high))
        HealthSeverity.LOW -> Triple(SeverityLowBg, SeverityLowFg, stringResource(R.string.severity_low))
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = stringResource(R.string.confirm_assessment_label, label),
            color = fg,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(12.dp)
        )
    }
}
