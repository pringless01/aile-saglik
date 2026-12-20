package io.github.pringless01.ailesaglik.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pringless01.ailesaglik.R
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.data.local.MeasurementEntity
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.HealthSeverity
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.data.model.SyncStatus
import io.github.pringless01.ailesaglik.sync.RelayPoolStatus
import io.github.pringless01.ailesaglik.ui.HealthViewModel
import io.github.pringless01.ailesaglik.ui.about.SettingsAndAboutContent
import io.github.pringless01.ailesaglik.ui.circle.FamilyCircleContent
import io.github.pringless01.ailesaglik.ui.theme.BpCardAccent
import io.github.pringless01.ailesaglik.ui.theme.BpCardColor
import io.github.pringless01.ailesaglik.ui.theme.GlucoseCardAccent
import io.github.pringless01.ailesaglik.ui.theme.GlucoseCardColor
import io.github.pringless01.ailesaglik.ui.theme.SeverityElevatedBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityElevatedFg
import io.github.pringless01.ailesaglik.ui.theme.SeverityHighBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityHighFg
import io.github.pringless01.ailesaglik.ui.theme.SeverityLowBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityLowFg
import io.github.pringless01.ailesaglik.ui.theme.SeverityNormalBg
import io.github.pringless01.ailesaglik.ui.theme.SeverityNormalFg
import io.github.pringless01.ailesaglik.update.ReleaseUpdateInfo
import io.github.pringless01.ailesaglik.update.UpdateUiState
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class HomeTab {
    MEASURE,
    HISTORY,
    GROUPS,
    SETTINGS
}

private fun MeasurementEntity.crossPostKey(): String =
    "$authorPubKey|$timestampMillis|$type|$systolic|$diastolic|$glucoseMgDl"

private fun deduplicateCrossPosted(items: List<MeasurementEntity>): List<MeasurementEntity> =
    items.distinctBy { it.crossPostKey() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HealthViewModel,
    onMeasureBloodPressure: () -> Unit,
    onMeasureGlucose: () -> Unit,
    onManualEntry: (MeasurementType) -> Unit = {},
    onOpenFamilyCircle: () -> Unit = {},
    onOpenQrScanner: () -> Unit = onOpenFamilyCircle,
    onOpenAbout: () -> Unit = {},
    versionName: String = "",
    applicationId: String = ""
) {
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val allCircles by viewModel.allCircles.collectAsStateWithLifecycle()
    val circle by viewModel.activeCircle.collectAsStateWithLifecycle()
    val measurements by viewModel.measurements.collectAsStateWithLifecycle()
    val relayStatus by viewModel.relayPoolStatus.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedMemberFilter.collectAsStateWithLifecycle()
    val selectedCircleId by viewModel.selectedDashboardCircleId.collectAsStateWithLifecycle()
    val selectedTypeFilter by viewModel.selectedTypeFilter.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val updateState by viewModel.updateUiState.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val linkErrorText = stringResource(R.string.about_link_open_error)

    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedbackMessage()
        }
    }

    var currentTab by rememberSaveable {
        mutableStateOf(if (profile?.elderModeEnabled != false) HomeTab.MEASURE else HomeTab.HISTORY)
    }

    val dismissedTag = profile?.dismissedUpdateTag.orEmpty()
    val visibleUpdateState = when (val s = updateState) {
        is UpdateUiState.Available -> if (s.info.tagName == dismissedTag) UpdateUiState.Idle else s
        is UpdateUiState.Downloading,
        is UpdateUiState.NeedsInstallPermission,
        is UpdateUiState.ReadyToInstall -> s
        else -> UpdateUiState.Idle
    }

    val dedupedLatest = remember(measurements) {
        deduplicateCrossPosted(measurements).firstOrNull()
    }

    val topTitle = when (currentTab) {
        HomeTab.MEASURE -> stringResource(R.string.app_name)
        HomeTab.HISTORY -> stringResource(R.string.nav_history)
        HomeTab.GROUPS -> stringResource(R.string.circle_title)
        HomeTab.SETTINGS -> stringResource(R.string.settings_title)
    }
    val topSubtitle = when (currentTab) {
        HomeTab.MEASURE -> profile?.memberName?.takeIf { it.isNotBlank() }
        HomeTab.HISTORY -> circle?.circleName?.let { name ->
            if (allCircles.size > 1) "$name  •  +${allCircles.size - 1}" else name
        }
        HomeTab.GROUPS, HomeTab.SETTINGS -> null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Column {
                        Text(
                            text = topTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (!topSubtitle.isNullOrBlank()) {
                            Text(
                                text = topSubtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (allCircles.isNotEmpty() && currentTab != HomeTab.SETTINGS) {
                        IconButton(onClick = { viewModel.syncNow() }, enabled = !isSyncing) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = stringResource(R.string.circle_sync_now)
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = currentTab == HomeTab.MEASURE,
                    onClick = { currentTab = HomeTab.MEASURE },
                    icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_measure), fontWeight = FontWeight.SemiBold) }
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.HISTORY,
                    onClick = { currentTab = HomeTab.HISTORY },
                    icon = { Icon(Icons.Default.Assessment, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_history), fontWeight = FontWeight.SemiBold) }
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.GROUPS,
                    onClick = { currentTab = HomeTab.GROUPS },
                    icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                    label = { Text(stringResource(R.string.nav_groups), fontWeight = FontWeight.SemiBold) }
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.SETTINGS,
                    onClick = { currentTab = HomeTab.SETTINGS },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (visibleUpdateState !is UpdateUiState.Idle) {
                                    Badge()
                                }
                            }
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null)
                        }
                    },
                    label = { Text(stringResource(R.string.nav_settings), fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { padding ->
        when (currentTab) {
            HomeTab.MEASURE -> {
                ElderHomeContent(
                    modifier = Modifier.padding(padding),
                    memberName = profile?.memberName.orEmpty(),
                    circle = circle,
                    allCircles = allCircles,
                    relayStatus = relayStatus,
                    latestMeasurement = dedupedLatest,
                    updateState = visibleUpdateState,
                    onStartUpdate = { viewModel.startUpdateDownload(it) },
                    onInstallUpdate = { info, apk -> viewModel.installDownloadedUpdate(info, apk) },
                    onOpenInstallPermission = { viewModel.openInstallPermissionSettings() },
                    onDismissUpdate = { viewModel.dismissUpdateBanner(it) },
                    onMeasureBloodPressure = onMeasureBloodPressure,
                    onMeasureGlucose = onMeasureGlucose,
                    onManualEntry = onManualEntry,
                    onOpenHistory = { currentTab = HomeTab.HISTORY },
                    onOpenFamilyCircle = { currentTab = HomeTab.GROUPS }
                )
            }
            HomeTab.HISTORY -> {
                FamilyDashboardContent(
                    modifier = Modifier.padding(padding),
                    circle = circle,
                    allCircles = allCircles,
                    selectedCircleId = selectedCircleId,
                    onSelectCircleFilter = viewModel::selectDashboardGroupFilter,
                    relayStatus = relayStatus,
                    measurements = measurements,
                    selectedFilter = selectedFilter,
                    onSelectFilter = viewModel::selectMemberFilter,
                    selectedTypeFilter = selectedTypeFilter,
                    onSelectTypeFilter = viewModel::selectTypeFilter,
                    updateState = visibleUpdateState,
                    onStartUpdate = { viewModel.startUpdateDownload(it) },
                    onInstallUpdate = { info, apk -> viewModel.installDownloadedUpdate(info, apk) },
                    onOpenInstallPermission = { viewModel.openInstallPermissionSettings() },
                    onDismissUpdate = { viewModel.dismissUpdateBanner(it) },
                    onMeasureBloodPressure = onMeasureBloodPressure,
                    onMeasureGlucose = onMeasureGlucose,
                    onOpenFamilyCircle = { currentTab = HomeTab.GROUPS },
                    onDeleteMeasurement = viewModel::deleteMeasurement
                )
            }
            HomeTab.GROUPS -> {
                FamilyCircleContent(
                    modifier = Modifier.padding(padding),
                    allCircles = allCircles,
                    activeCircle = circle,
                    relayStatus = relayStatus,
                    liveSyncEnabled = profile?.liveSyncEnabled ?: true,
                    isSyncing = isSyncing,
                    buildInviteUri = viewModel::buildInviteUri,
                    offerRemoteInvite = viewModel::offerRemoteInvite,
                    joinFromCode = viewModel::joinCircleFromCode,
                    onSelectCircle = viewModel::selectCircle,
                    onCreateCircle = viewModel::createCircle,
                    onLeaveCircle = viewModel::leaveCircle,
                    onSyncNow = viewModel::syncNow,
                    onLiveSyncChange = viewModel::setLiveSyncEnabled,
                    onOpenQrScanner = onOpenQrScanner
                )
            }
            HomeTab.SETTINGS -> {
                SettingsAndAboutContent(
                    modifier = Modifier.padding(padding),
                    versionName = versionName,
                    applicationId = applicationId,
                    memberName = profile?.memberName.orEmpty(),
                    elderModeDefault = profile?.elderModeEnabled ?: true,
                    autoCaptureEnabled = profile?.autoCaptureEnabled ?: true,
                    onUpdateMemberName = viewModel::updateMemberName,
                    onElderModeDefaultChange = viewModel::setElderMode,
                    onAutoCaptureChange = viewModel::setAutoCaptureEnabled,
                    onDeleteAllData = {
                        viewModel.deleteAllLocalData {
                            currentTab = HomeTab.MEASURE
                        }
                    },
                    updateState = updateState,
                    onCheckUpdates = { viewModel.checkForUpdatesManual() },
                    onStartUpdateDownload = { viewModel.startUpdateDownload(it) },
                    onInstallUpdate = { info, apk -> viewModel.installDownloadedUpdate(info, apk) },
                    onOpenInstallPermission = { viewModel.openInstallPermissionSettings() },
                    onLinkOpenFailed = {
                        coroutineScope.launch { snackbarHostState.showSnackbar(linkErrorText) }
                    }
                )
            }
        }
    }
}

@Composable
internal fun UpdateBannerCard(
    updateState: UpdateUiState,
    onStartUpdate: (ReleaseUpdateInfo) -> Unit,
    onInstallUpdate: (ReleaseUpdateInfo, File) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onDismiss: (String) -> Unit
) {
    when (updateState) {
        is UpdateUiState.Available -> {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.update_available_title, updateState.info.versionLabel),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = stringResource(R.string.update_data_safe_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onStartUpdate(updateState.info) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.update_now_button), fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { onDismiss(updateState.info.tagName) }) {
                            Text(stringResource(R.string.update_later_button))
                        }
                    }
                }
            }
        }
        is UpdateUiState.Downloading -> {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_downloading, updateState.progressPercent),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    LinearProgressIndicator(
                        progress = { updateState.progressPercent.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        is UpdateUiState.NeedsInstallPermission -> {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = SeverityElevatedBg),
                border = BorderStroke(1.dp, SeverityElevatedFg.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_grant_install_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = SeverityElevatedFg,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = onOpenInstallPermission,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.update_grant_install_perm), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        is UpdateUiState.ReadyToInstall -> {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = SeverityNormalBg),
                border = BorderStroke(1.dp, SeverityNormalFg.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_data_safe_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = SeverityNormalFg,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = { onInstallUpdate(updateState.info, updateState.apkFile) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SeverityNormalFg,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.update_install_ready), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        else -> Unit
    }
}

@Composable
internal fun ElderHomeContent(
    modifier: Modifier,
    circle: FamilyCircleEntity?,
    relayStatus: RelayPoolStatus,
    latestMeasurement: MeasurementEntity?,
    onMeasureBloodPressure: () -> Unit,
    onMeasureGlucose: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFamilyCircle: () -> Unit,
    memberName: String = "",
    onManualEntry: (MeasurementType) -> Unit = {},
    allCircles: List<FamilyCircleEntity> = listOfNotNull(circle),
    updateState: UpdateUiState = UpdateUiState.Idle,
    onStartUpdate: (ReleaseUpdateInfo) -> Unit = {},
    onInstallUpdate: (ReleaseUpdateInfo, File) -> Unit = { _, _ -> },
    onOpenInstallPermission: () -> Unit = {},
    onDismissUpdate: (String) -> Unit = {}
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = if (memberName.isNotBlank()) {
                stringResource(R.string.home_greeting, memberName)
            } else {
                stringResource(R.string.home_greeting_default)
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        UpdateBannerCard(
            updateState = updateState,
            onStartUpdate = onStartUpdate,
            onInstallUpdate = onInstallUpdate,
            onOpenInstallPermission = onOpenInstallPermission,
            onDismiss = onDismissUpdate
        )

        CircleStatusBanner(
            circle = circle,
            totalCircleCount = allCircles.size,
            relayStatus = relayStatus,
            onClick = onOpenFamilyCircle
        )

        HeroMeasurementCard(
            title = stringResource(R.string.home_measure_bp),
            subtitle = stringResource(R.string.home_measure_bp_sub),
            icon = Icons.Default.Favorite,
            startColor = BpCardColor,
            endColor = BpCardAccent,
            onPrimaryClick = onMeasureBloodPressure,
            onManualClick = { onManualEntry(MeasurementType.BLOOD_PRESSURE) }
        )

        HeroMeasurementCard(
            title = stringResource(R.string.home_measure_glucose),
            subtitle = stringResource(R.string.home_measure_glucose_sub),
            icon = Icons.Default.Bloodtype,
            startColor = GlucoseCardColor,
            endColor = GlucoseCardAccent,
            onPrimaryClick = onMeasureGlucose,
            onManualClick = { onManualEntry(MeasurementType.BLOOD_GLUCOSE) }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.home_latest_measurement),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (latestMeasurement != null) {
                TextButton(onClick = onOpenHistory) {
                    Text(stringResource(R.string.home_see_all), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (latestMeasurement != null) {
            MeasurementCard(measurement = latestMeasurement, onDelete = null)
        } else {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_no_measurements),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.home_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun HeroMeasurementCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    onPrimaryClick: () -> Unit,
    onManualClick: () -> Unit
) {
    Card(
        onClick = onPrimaryClick,
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = false) {}
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(startColor, endColor)))
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.22f),
                        shape = CircleShape,
                        modifier = Modifier.size(60.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = subtitle,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                val manualLabel = stringResource(R.string.home_manual_entry_chip)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.home_camera_read_chip),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Surface(
                        onClick = onManualClick,
                        color = Color.Black.copy(alpha = 0.26f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            contentDescription = "$title — $manualLabel"
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = manualLabel,
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FamilyDashboardContent(
    modifier: Modifier,
    circle: FamilyCircleEntity?,
    relayStatus: RelayPoolStatus,
    measurements: List<MeasurementEntity>,
    selectedFilter: String?,
    onSelectFilter: (String?) -> Unit,
    onMeasureBloodPressure: () -> Unit,
    onMeasureGlucose: () -> Unit,
    onOpenFamilyCircle: () -> Unit,
    onDeleteMeasurement: (String) -> Unit,
    allCircles: List<FamilyCircleEntity> = listOfNotNull(circle),
    selectedCircleId: String? = null,
    onSelectCircleFilter: (String?) -> Unit = {},
    selectedTypeFilter: MeasurementType? = null,
    onSelectTypeFilter: (MeasurementType?) -> Unit = {},
    updateState: UpdateUiState = UpdateUiState.Idle,
    onStartUpdate: (ReleaseUpdateInfo) -> Unit = {},
    onInstallUpdate: (ReleaseUpdateInfo, File) -> Unit = { _, _ -> },
    onOpenInstallPermission: () -> Unit = {},
    onDismissUpdate: (String) -> Unit = {}
) {
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    val deleteId = pendingDeleteId
    if (deleteId != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.card_delete_title)) },
            text = { Text(stringResource(R.string.card_delete_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMeasurement(deleteId)
                        pendingDeleteId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Text(stringResource(R.string.card_delete_confirm), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.about_cancel))
                }
            }
        )
    }

    val circleNamesById = remember(allCircles) {
        allCircles.associate { it.circleId to it.circleName }
    }
    val groupFiltered = remember(measurements, selectedCircleId) {
        if (selectedCircleId == null) {
            deduplicateCrossPosted(measurements)
        } else {
            measurements.filter { it.circleId == selectedCircleId }
        }
    }
    val members = remember(groupFiltered) {
        groupFiltered.map { it.authorName }.distinct().sorted()
    }
    val filtered = remember(groupFiltered, selectedFilter, selectedTypeFilter) {
        groupFiltered.filter { item ->
            (selectedFilter == null || item.authorName == selectedFilter) &&
                (selectedTypeFilter == null || item.type == selectedTypeFilter)
        }
    }

    val latestBp = remember(groupFiltered, selectedFilter) {
        groupFiltered.firstOrNull {
            it.type == MeasurementType.BLOOD_PRESSURE &&
                (selectedFilter == null || it.authorName == selectedFilter)
        }
    }
    val latestGlucose = remember(groupFiltered, selectedFilter) {
        groupFiltered.firstOrNull {
            it.type == MeasurementType.BLOOD_GLUCOSE &&
                (selectedFilter == null || it.authorName == selectedFilter)
        }
    }

    val todayLabel = stringResource(R.string.date_today)
    val yesterdayLabel = stringResource(R.string.date_yesterday)
    val groupedByDay = remember(filtered, todayLabel, yesterdayLabel) {
        filtered.groupBy { formatDayHeader(it.timestampMillis, todayLabel, yesterdayLabel) }
    }

    val showFiltersCard = allCircles.size > 1 || members.size > 1 || groupFiltered.isNotEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (updateState !is UpdateUiState.Idle) {
            item(key = "update_banner") {
                UpdateBannerCard(
                    updateState = updateState,
                    onStartUpdate = onStartUpdate,
                    onInstallUpdate = onInstallUpdate,
                    onOpenInstallPermission = onOpenInstallPermission,
                    onDismiss = onDismissUpdate
                )
            }
        }

        // Compact quick-capture bar
        item(key = "quick_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onMeasureBloodPressure,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BpCardColor,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.label_blood_pressure), fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onMeasureGlucose,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlucoseCardColor,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.label_blood_glucose), fontWeight = FontWeight.Bold)
                }
            }
        }

        // At-a-glance latest BP & Glucose summary row
        if (groupFiltered.isNotEmpty()) {
            item(key = "summary_overview") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryMetricTile(
                        title = stringResource(R.string.dashboard_summary_bp),
                        measurement = latestBp,
                        accentColor = BpCardColor,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricTile(
                        title = stringResource(R.string.dashboard_summary_glucose),
                        measurement = latestGlucose,
                        accentColor = GlucoseCardColor,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Clean grouped filter card
        if (showFiltersCard) {
            item(key = "filters_card") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (allCircles.size > 1) {
                            FilterRowLabel(stringResource(R.string.dashboard_filter_group))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedCircleId == null,
                                        onClick = { onSelectCircleFilter(null) },
                                        label = { Text(stringResource(R.string.home_all_groups), fontWeight = FontWeight.SemiBold) }
                                    )
                                }
                                items(allCircles, key = { it.circleId }) { grp ->
                                    FilterChip(
                                        selected = selectedCircleId == grp.circleId,
                                        onClick = { onSelectCircleFilter(grp.circleId) },
                                        leadingIcon = {
                                            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text(grp.circleName, fontWeight = FontWeight.SemiBold) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = onOpenFamilyCircle,
                                        label = {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = stringResource(R.string.circle_add_or_join_title),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        if (members.size > 1) {
                            val memberFilterTitle = stringResource(R.string.dashboard_filter_member)
                            val allLabel = stringResource(R.string.home_filter_all)
                            FilterRowLabel(memberFilterTitle)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedFilter == null,
                                        onClick = { onSelectFilter(null) },
                                        label = { Text(allLabel) },
                                        modifier = Modifier.semantics {
                                            contentDescription = "$memberFilterTitle: $allLabel"
                                        }
                                    )
                                }
                                items(members) { member ->
                                    FilterChip(
                                        selected = selectedFilter == member,
                                        onClick = { onSelectFilter(member) },
                                        label = { Text(member) }
                                    )
                                }
                            }
                        }

                        if (groupFiltered.isNotEmpty()) {
                            val typeFilterTitle = stringResource(R.string.dashboard_filter_type)
                            val allLabel = stringResource(R.string.home_filter_all)
                            FilterRowLabel(typeFilterTitle)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedTypeFilter == null,
                                        onClick = { onSelectTypeFilter(null) },
                                        label = { Text(allLabel) },
                                        modifier = Modifier.semantics {
                                            contentDescription = "$typeFilterTitle: $allLabel"
                                        }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = selectedTypeFilter == MeasurementType.BLOOD_PRESSURE,
                                        onClick = { onSelectTypeFilter(MeasurementType.BLOOD_PRESSURE) },
                                        label = { Text(stringResource(R.string.label_blood_pressure)) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = selectedTypeFilter == MeasurementType.BLOOD_GLUCOSE,
                                        onClick = { onSelectTypeFilter(MeasurementType.BLOOD_GLUCOSE) },
                                        label = { Text(stringResource(R.string.label_blood_glucose)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "empty_state") {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.home_no_measurements),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.home_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            groupedByDay.forEach { (dayLabel, dayItems) ->
                item(key = "header_$dayLabel") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = dayLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.date_count_suffix, dayItems.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                items(dayItems, key = { it.id }) { item ->
                    val groupLabel = if (allCircles.size > 1 && selectedCircleId == null) {
                        circleNamesById[item.circleId]
                    } else {
                        null
                    }
                    MeasurementCard(
                        measurement = item,
                        groupLabel = groupLabel,
                        onDelete = { pendingDeleteId = item.id }
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterRowLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SummaryMetricTile(
    title: String,
    measurement: MeasurementEntity?,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (measurement == null) {
                Text(
                    text = "—",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val (badgeBg, badgeFg, badgeLabel) = severityBadge(measurement.severity())
                val primaryVal = when (measurement.type) {
                    MeasurementType.BLOOD_PRESSURE -> "${measurement.systolic ?: "-"} / ${measurement.diastolic ?: "-"}"
                    MeasurementType.BLOOD_GLUCOSE -> "${measurement.glucoseMgDl ?: "-"} mg/dL"
                }
                Text(
                    text = primaryVal,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = badgeLabel,
                            color = badgeFg,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = measurement.authorName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CircleStatusBanner(
    circle: FamilyCircleEntity?,
    totalCircleCount: Int,
    relayStatus: RelayPoolStatus,
    onClick: () -> Unit
) {
    val connected = relayStatus.connectedCount > 0
    val dotColor = when {
        circle == null -> Color(0xFF9E9E9E)
        connected -> SeverityNormalFg
        else -> Color(0xFFEF6C00)
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = circle?.circleName ?: stringResource(R.string.home_family_circle),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (totalCircleCount > 1) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.home_extra_groups_suffix, totalCircleCount - 1),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (circle == null) {
                        stringResource(R.string.home_group_empty_sub)
                    } else if (connected) {
                        stringResource(R.string.home_group_connected_sub)
                    } else {
                        stringResource(
                            R.string.circle_connected_relays,
                            relayStatus.connectedCount,
                            relayStatus.totalCount.coerceAtLeast(circle.relayList().size)
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.QrCode2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun MeasurementCard(
    measurement: MeasurementEntity,
    onDelete: (() -> Unit)?,
    groupLabel: String? = null
) {
    val (badgeBg, badgeFg, badgeLabel) = severityBadge(measurement.severity())
    val accentColor = if (measurement.type == MeasurementType.BLOOD_PRESSURE) BpCardColor else GlucoseCardColor
    val initial = remember(measurement.authorName) {
        measurement.authorName.trim().firstOrNull()?.uppercase() ?: "?"
    }
    val formattedTime = remember(measurement.timestampMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(measurement.timestampMillis))
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Avatar + Author + Group pill + Time | Severity badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = accentColor,
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initial,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = measurement.authorName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (!groupLabel.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = groupLabel,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        color = badgeFg,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Structured Value Box
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                when (measurement.type) {
                    MeasurementType.BLOOD_PRESSURE -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.card_bp_caption),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${measurement.systolic ?: "-"} / ${measurement.diastolic ?: "-"}",
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = stringResource(R.string.unit_mmhg),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                            }
                            if (measurement.pulse != null) {
                                VerticalDivider(
                                    modifier = Modifier.height(38.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.card_pulse_caption),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${measurement.pulse}",
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = stringResource(R.string.unit_bpm),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    MeasurementType.BLOOD_GLUCOSE -> {
                        val ctxText = when (measurement.glucoseContext) {
                            GlucoseContext.FASTING -> stringResource(R.string.glucose_fasting)
                            GlucoseContext.POST_MEAL -> stringResource(R.string.glucose_post_meal)
                            GlucoseContext.RANDOM, null -> stringResource(R.string.glucose_random)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${measurement.glucoseMgDl ?: "-"}",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = stringResource(R.string.unit_mgdl),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = ctxText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (!measurement.note.isNullOrBlank()) {
                Text(
                    text = measurement.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Footer: Sync state label + Delete button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val synced = measurement.syncStatus == SyncStatus.SYNCED
                    Icon(
                        imageVector = if (synced) Icons.Default.CheckCircle else Icons.Default.Schedule,
                        contentDescription = null,
                        tint = if (synced) SeverityNormalFg else Color(0xFFEF6C00),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(
                            if (synced) R.string.card_status_synced else R.string.card_status_local
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "${measurement.authorName} $formattedTime ölçümünü sil",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun severityBadge(severity: HealthSeverity): Triple<Color, Color, String> = when (severity) {
    HealthSeverity.NORMAL -> Triple(SeverityNormalBg, SeverityNormalFg, stringResource(R.string.severity_normal))
    HealthSeverity.ELEVATED -> Triple(SeverityElevatedBg, SeverityElevatedFg, stringResource(R.string.severity_elevated))
    HealthSeverity.HIGH -> Triple(SeverityHighBg, SeverityHighFg, stringResource(R.string.severity_high))
    HealthSeverity.LOW -> Triple(SeverityLowBg, SeverityLowFg, stringResource(R.string.severity_low))
}

private fun formatDayHeader(
    timestampMillis: Long,
    todayLabel: String,
    yesterdayLabel: String
): String {
    val cal = Calendar.getInstance()
    val todayYear = cal.get(Calendar.YEAR)
    val todayDay = cal.get(Calendar.DAY_OF_YEAR)

    val itemCal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    val itemYear = itemCal.get(Calendar.YEAR)
    val itemDay = itemCal.get(Calendar.DAY_OF_YEAR)

    return when {
        itemYear == todayYear && itemDay == todayDay -> todayLabel
        itemYear == todayYear && itemDay == todayDay - 1 -> yesterdayLabel
        else -> SimpleDateFormat("dd MMMM yyyy", Locale.getDefault()).format(Date(timestampMillis))
    }
}
