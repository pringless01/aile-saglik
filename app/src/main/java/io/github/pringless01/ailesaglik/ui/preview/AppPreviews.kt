package io.github.pringless01.ailesaglik.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.data.local.MeasurementEntity
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.data.model.SyncStatus
import io.github.pringless01.ailesaglik.ocr.AlternativeReading
import io.github.pringless01.ailesaglik.ocr.AutoCapturePhase
import io.github.pringless01.ailesaglik.ocr.AutoCaptureUiState
import io.github.pringless01.ailesaglik.ocr.LcdPolarity
import io.github.pringless01.ailesaglik.ocr.LcdQualityReport
import io.github.pringless01.ailesaglik.ocr.OcrConfidence
import io.github.pringless01.ailesaglik.sync.RelayPoolStatus
import io.github.pringless01.ailesaglik.sync.RelayState
import io.github.pringless01.ailesaglik.ui.about.SettingsAndAboutContent
import io.github.pringless01.ailesaglik.ui.capture.CaptureViewfinderOverlayContent
import io.github.pringless01.ailesaglik.ui.capture.ConfirmMeasurementContent
import io.github.pringless01.ailesaglik.ui.home.ElderHomeContent
import io.github.pringless01.ailesaglik.ui.home.FamilyDashboardContent
import io.github.pringless01.ailesaglik.ui.theme.MyApplicationTheme
import io.github.pringless01.ailesaglik.update.ReleaseUpdateInfo
import io.github.pringless01.ailesaglik.update.UpdateUiState

private val sampleCircle = FamilyCircleEntity(
    circleId = "abcdef1234567890abcdef1234567890",
    circleName = "Bizim Aile",
    sharedKeyBase64 = "preview-placeholder",
    relaysCsv = FamilyCircleEntity.DEFAULT_NOSTR_RELAYS.joinToString(","),
    createdAtMillis = 1_750_000_000_000L
)

private val sampleRelayStatus = RelayPoolStatus(
    connectedCount = 3,
    totalCount = 4,
    statuses = mapOf(
        "wss://relay.damus.io" to RelayState.CONNECTED,
        "wss://nos.lol" to RelayState.CONNECTED,
        "wss://relay.primal.net" to RelayState.CONNECTED,
        "wss://relay.snort.social" to RelayState.CONNECTING
    )
)

private val sampleMeasurements = listOf(
    MeasurementEntity(
        id = "m1",
        circleId = sampleCircle.circleId,
        authorPubKey = "pk1",
        authorName = "Annem",
        type = MeasurementType.BLOOD_PRESSURE,
        systolic = 124,
        diastolic = 78,
        pulse = 72,
        timestampMillis = 1_766_142_000_000L,
        note = "Sabah ölçümü",
        syncStatus = SyncStatus.SYNCED
    ),
    MeasurementEntity(
        id = "m2",
        circleId = sampleCircle.circleId,
        authorPubKey = "pk1",
        authorName = "Annem",
        type = MeasurementType.BLOOD_GLUCOSE,
        glucoseMgDl = 148,
        glucoseContext = GlucoseContext.FASTING,
        timestampMillis = 1_766_138_400_000L,
        syncStatus = SyncStatus.SYNCED
    ),
    MeasurementEntity(
        id = "m3",
        circleId = sampleCircle.circleId,
        authorPubKey = "pk2",
        authorName = "Musa",
        type = MeasurementType.BLOOD_PRESSURE,
        systolic = 152,
        diastolic = 94,
        pulse = 84,
        timestampMillis = 1_766_134_800_000L,
        syncStatus = SyncStatus.PENDING
    )
)

@Preview(name = "Elder Home - Standard", widthDp = 380, heightDp = 780)
@Composable
fun ElderHomeStandardPreview() {
    MyApplicationTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ElderHomeContent(
                modifier = Modifier,
                memberName = "Annem",
                circle = sampleCircle,
                relayStatus = sampleRelayStatus,
                latestMeasurement = sampleMeasurements.first(),
                onMeasureBloodPressure = {},
                onMeasureGlucose = {},
                onOpenHistory = {},
                onOpenFamilyCircle = {}
            )
        }
    }
}

@Preview(name = "Elder Home - 150% Large Font", fontScale = 1.5f, widthDp = 380, heightDp = 820)
@Composable
fun ElderHomeLargeFontPreview() {
    MyApplicationTheme(darkTheme = false) {
        Surface {
            ElderHomeContent(
                modifier = Modifier,
                circle = sampleCircle,
                relayStatus = sampleRelayStatus,
                latestMeasurement = sampleMeasurements.first(),
                onMeasureBloodPressure = {},
                onMeasureGlucose = {},
                onOpenHistory = {},
                onOpenFamilyCircle = {}
            )
        }
    }
}

@Preview(name = "Family Dashboard - Light", widthDp = 380, heightDp = 780)
@Composable
fun FamilyDashboardLightPreview() {
    MyApplicationTheme(darkTheme = false) {
        Surface {
            FamilyDashboardContent(
                modifier = Modifier,
                circle = sampleCircle,
                relayStatus = sampleRelayStatus,
                measurements = sampleMeasurements,
                selectedFilter = null,
                onSelectFilter = {},
                onMeasureBloodPressure = {},
                onMeasureGlucose = {},
                onOpenFamilyCircle = {},
                onDeleteMeasurement = {}
            )
        }
    }
}

@Preview(name = "Family Dashboard - Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 380, heightDp = 780)
@Composable
fun FamilyDashboardDarkPreview() {
    MyApplicationTheme(darkTheme = true) {
        Surface {
            FamilyDashboardContent(
                modifier = Modifier,
                circle = sampleCircle,
                relayStatus = sampleRelayStatus,
                measurements = sampleMeasurements,
                selectedFilter = null,
                onSelectFilter = {},
                onMeasureBloodPressure = {},
                onMeasureGlucose = {},
                onOpenFamilyCircle = {},
                onDeleteMeasurement = {}
            )
        }
    }
}

@Preview(name = "Confirm Screen - 150% Large Font", fontScale = 1.5f, widthDp = 380, heightDp = 820)
@Composable
fun ConfirmMeasurementLargeFontPreview() {
    MyApplicationTheme(darkTheme = false) {
        ConfirmMeasurementContent(
            type = MeasurementType.BLOOD_PRESSURE,
            confidence = OcrConfidence.HIGH,
            convertedFromMmol = false,
            sysText = "128",
            diaText = "82",
            pulseText = "74",
            glucoseText = "",
            glucoseContext = GlucoseContext.FASTING,
            noteText = "Sabah ölçümü",
            onSysChange = {},
            onDiaChange = {},
            onPulseChange = {},
            onGlucoseChange = {},
            onGlucoseContextChange = {},
            onNoteChange = {},
            onRetake = {},
            onSave = { _, _, _, _ -> }
        )
    }
}

@Preview(name = "Confirm Screen - Absurd Value Warning", widthDp = 380, heightDp = 820)
@Composable
fun ConfirmAbsurdWarningPreview() {
    MyApplicationTheme(darkTheme = false) {
        ConfirmMeasurementContent(
            type = MeasurementType.BLOOD_PRESSURE,
            confidence = OcrConfidence.MEDIUM,
            convertedFromMmol = false,
            consensusCount = 1,
            alternatives = listOf(AlternativeReading(systolic = 125, diastolic = 78, pulse = 72, label = "125 / 78 (72)")),
            sysText = "185",
            diaText = "78",
            pulseText = "72",
            glucoseText = "",
            glucoseContext = GlucoseContext.FASTING,
            noteText = "",
            onSysChange = {},
            onDiaChange = {},
            onPulseChange = {},
            onGlucoseChange = {},
            onGlucoseContextChange = {},
            onNoteChange = {},
            onRetake = {},
            onSave = { _, _, _, _ -> }
        )
    }
}

@Preview(name = "About & Legal Screen", widthDp = 380, heightDp = 960)
@Composable
fun AboutLegalPreview() {
    MyApplicationTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SettingsAndAboutContent(
                versionName = "0.23.0",
                applicationId = "io.github.pringless01.ailesaglik",
                memberName = "Musa",
                elderModeDefault = false,
                autoCaptureEnabled = true,
                onCheckUpdates = {},
                onDeleteAllData = {}
            )
        }
    }
}

@Preview(name = "Capture Screen - Auto Lock", widthDp = 380, heightDp = 820)
@Composable
fun CaptureAutoLockPreview() {
    MyApplicationTheme(darkTheme = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF1F2A2A))
        ) {
            CaptureViewfinderOverlayContent(
                type = MeasurementType.BLOOD_PRESSURE,
                autoCaptureState = AutoCaptureUiState(
                    enabled = true,
                    phase = AutoCapturePhase.LOCKING,
                    progress = 0.67f,
                    candidateLabel = "128 / 82 (72)"
                ),
                liveQuality = LcdQualityReport(
                    sharpnessScore = 85.0,
                    glareRatio = 0.02,
                    meanLuminance = 135.0,
                    detectedPolarity = LcdPolarity.DARK_ON_LIGHT,
                    isBlurry = false,
                    hasHeavyGlare = false,
                    isTooDark = false
                ),
                liveAnalysisSupported = true,
                isAnalyzing = false,
                isCaptureInFlight = false,
                captureError = null,
                onTakePhoto = {},
                onPickGallery = {},
                onManualEntry = {}
            )
        }
    }
}

@Preview(name = "Family Dashboard - Multi-Group & Update", widthDp = 380, heightDp = 820)
@Composable
fun FamilyDashboardMultiGroupUpdatePreview() {
    val secondCircle = FamilyCircleEntity(
        circleId = "1234567890abcdef1234567890abcdef",
        circleName = "Anneannemler",
        sharedKeyBase64 = "preview-placeholder-2",
        relaysCsv = FamilyCircleEntity.DEFAULT_NOSTR_RELAYS.joinToString(","),
        createdAtMillis = 1_750_000_100_000L
    )
    MyApplicationTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            FamilyDashboardContent(
                modifier = Modifier,
                circle = sampleCircle,
                allCircles = listOf(sampleCircle, secondCircle),
                selectedCircleId = null,
                relayStatus = sampleRelayStatus,
                measurements = sampleMeasurements,
                selectedFilter = null,
                onSelectFilter = {},
                updateState = UpdateUiState.Available(
                    ReleaseUpdateInfo(
                        tagName = "v0.23.0",
                        versionLabel = "0.23.0",
                        title = "Aile Sağlık v0.23.0",
                        notes = "PDF rapor ve sesli okuma eklendi.",
                        apkDownloadUrl = "https://github.com/pringless01/aile-saglik/releases/download/v0.23.0/app.apk",
                        apkSizeBytes = 72_000_000L,
                        htmlUrl = "https://github.com/pringless01/aile-saglik/releases/tag/v0.23.0"
                    )
                ),
                onMeasureBloodPressure = {},
                onMeasureGlucose = {},
                onOpenFamilyCircle = {},
                onDeleteMeasurement = {}
            )
        }
    }
}
