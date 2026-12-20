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
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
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
import io.github.pringless01.ailesaglik.ui.theme.BpCardColor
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onOpenFamilyCircle: () -> Unit,
    onOpenAbout: () -> Unit = {}
) {
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val allCircles by viewModel.allCircles.collectAsStateWithLifecycle()
    val circle by viewModel.activeCircle.collectAsStateWithLifecycle()
    val measurements by viewModel.measurements.collectAsStateWithLifecycle()
    val relayStatus by viewModel.relayPoolStatus.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedMemberFilter.collectAsStateWithLifecycle()
    val selectedCircleId by viewModel.selectedDashboardCircleId.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val updateState by viewModel.updateUiState.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedbackMessage()
        }
    }

    val elderMode = profile?.elderModeEnabled ?: true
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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.Bold
                        )
                        val name = profile?.memberName.orEmpty()
                        if (name.isNotBlank()) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (allCircles.isNotEmpty()) {
                        IconButton(onClick = { viewModel.syncNow() }, enabled = !isSyncing) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.circle_sync_now))
                            }
                        }
                    }
                    IconButton(onClick = onOpenFamilyCircle) {
                        Icon(Icons.Default.QrCode2, contentDescription = stringResource(R.string.home_family_circle))
                    }
                    IconButton(onClick = onOpenAbout) {
                        Icon(Icons.Default.Info, contentDescription = stringResource(R.string.about_title))
                    }
                    TextButton(onClick = { viewModel.setElderMode(!elderMode) }) {
                        Text(
                            text = stringResource(
                                if (elderMode) R.string.home_switch_to_family
                                else R.string.home_switch_to_elder
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (elderMode) {
            ElderHomeContent(
                modifier = Modifier.padding(padding),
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
                onOpenHistory = { viewModel.setElderMode(false) },
                onOpenFamilyCircle = onOpenFamilyCircle
            )
        } else {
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
                updateState = visibleUpdateState,
                onStartUpdate = { viewModel.startUpdateDownload(it) },
                onInstallUpdate = { info, apk -> viewModel.installDownloadedUpdate(info, apk) },
                onOpenInstallPermission = { viewModel.openInstallPermissionSettings() },
                onDismissUpdate = { viewModel.dismissUpdateBanner(it) },
                onMeasureBloodPressure = onMeasureBloodPressure,
                onMeasureGlucose = onMeasureGlucose,
                onOpenFamilyCircle = onOpenFamilyCircle,
                onDeleteMeasurement = viewModel::deleteMeasurement
            )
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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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

        BigActionCard(
            title = stringResource(R.string.home_measure_bp),
            subtitle = stringResource(R.string.home_measure_bp_sub),
            icon = Icons.Default.Favorite,
            containerColor = BpCardColor,
            onClick = onMeasureBloodPressure,
            modifier = Modifier.heightIn(min = 140.dp)
        )

        BigActionCard(
            title = stringResource(R.string.home_measure_glucose),
            subtitle = stringResource(R.string.home_measure_glucose_sub),
            icon = Icons.Default.Bloodtype,
            containerColor = GlucoseCardColor,
            onClick = onMeasureGlucose,
            modifier = Modifier.heightIn(min = 140.dp)
        )

        if (latestMeasurement != null) {
            Text(
                text = stringResource(R.string.home_latest_measurement),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            MeasurementCard(measurement = latestMeasurement, onDelete = null)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onOpenHistory,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.History, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.home_history), fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onOpenFamilyCircle,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Groups, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.circle_title), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BigActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 128.dp)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                color = Color.White.copy(alpha = 0.2f),
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.92f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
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
    updateState: UpdateUiState = UpdateUiState.Idle,
    onStartUpdate: (ReleaseUpdateInfo) -> Unit = {},
    onInstallUpdate: (ReleaseUpdateInfo, File) -> Unit = { _, _ -> },
    onOpenInstallPermission: () -> Unit = {},
    onDismissUpdate: (String) -> Unit = {}
) {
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
    val filtered = remember(groupFiltered, selectedFilter) {
        if (selectedFilter == null) groupFiltered
        else groupFiltered.filter { it.authorName == selectedFilter }
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                        .height(50.dp)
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
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.label_blood_glucose), fontWeight = FontWeight.Bold)
                }
            }

            // WhatsApp-style multi-group filter bar
            if (allCircles.size > 1) {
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
                                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.circle_add_or_join_title), modifier = Modifier.size(18.dp))
                            }
                        )
                    }
                }
            }

            if (members.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedFilter == null,
                            onClick = { onSelectFilter(null) },
                            label = { Text(stringResource(R.string.home_filter_all)) }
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
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.home_no_measurements),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { item ->
                    val groupLabel = if (allCircles.size > 1 && selectedCircleId == null) {
                        circleNamesById[item.circleId]
                    } else {
                        null
                    }
                    MeasurementCard(
                        measurement = item,
                        groupLabel = groupLabel,
                        onDelete = { onDeleteMeasurement(item.id) }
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
        connected -> Color(0xFF2E7D32)
        else -> Color(0xFFEF6C00)
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                        stringResource(R.string.circle_not_joined)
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
            Icon(Icons.Default.QrCode2, contentDescription = null)
        }
    }
}

@Composable
fun MeasurementCard(
    measurement: MeasurementEntity,
    onDelete: (() -> Unit)?,
    groupLabel: String? = null
) {
    val severity = measurement.severity()
    val (badgeBg, badgeFg, badgeLabel) = when (severity) {
        HealthSeverity.NORMAL -> Triple(SeverityNormalBg, SeverityNormalFg, stringResource(R.string.severity_normal))
        HealthSeverity.ELEVATED -> Triple(SeverityElevatedBg, SeverityElevatedFg, stringResource(R.string.severity_elevated))
        HealthSeverity.HIGH -> Triple(SeverityHighBg, SeverityHighFg, stringResource(R.string.severity_high))
        HealthSeverity.LOW -> Triple(SeverityLowBg, SeverityLowFg, stringResource(R.string.severity_low))
    }

    val formattedTime = remember(measurement.timestampMillis) {
        SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(measurement.timestampMillis))
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (measurement.type == MeasurementType.BLOOD_PRESSURE) {
                            Icons.Default.Favorite
                        } else {
                            Icons.Default.Bloodtype
                        },
                        contentDescription = null,
                        tint = if (measurement.type == MeasurementType.BLOOD_PRESSURE) BpCardColor else GlucoseCardColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = measurement.authorName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (!groupLabel.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = groupLabel,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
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

            when (measurement.type) {
                MeasurementType.BLOOD_PRESSURE -> {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "${measurement.systolic ?: "-"} / ${measurement.diastolic ?: "-"}",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = stringResource(R.string.unit_mmhg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        if (measurement.pulse != null) {
                            Text(
                                text = "• ${measurement.pulse} ${stringResource(R.string.unit_bpm)}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 3.dp)
                            )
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
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${measurement.glucoseMgDl ?: "-"}",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${stringResource(R.string.unit_mgdl)} • $ctxText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (measurement.syncStatus == SyncStatus.SYNCED) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.Schedule
                        },
                        contentDescription = null,
                        tint = if (measurement.syncStatus == SyncStatus.SYNCED) SeverityNormalFg else Color(0xFFEF6C00),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = formattedTime,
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
