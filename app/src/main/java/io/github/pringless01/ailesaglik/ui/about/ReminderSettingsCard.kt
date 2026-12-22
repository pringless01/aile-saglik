// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.ui.about

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.pringless01.ailesaglik.R
import io.github.pringless01.ailesaglik.ui.theme.MyApplicationTheme

data class ReminderSettingsState(
    val morningEnabled: Boolean = false,
    val morningMinute: Int = 9 * 60,
    val eveningEnabled: Boolean = false,
    val eveningMinute: Int = 20 * 60,
    val missedAlertEnabled: Boolean = true
)

@Composable
internal fun ReminderSettingsCard(
    state: ReminderSettingsState,
    onReminderChange: (morning: Boolean, enabled: Boolean, minuteOfDay: Int) -> Unit,
    onMissedAlertChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsGranted = granted }

    fun ensureNotificationPermission() {
        if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun pickTime(morning: Boolean, currentMinute: Int) {
        TimePickerDialog(
            context,
            { _, hour, minute ->
                ensureNotificationPermission()
                onReminderChange(morning, true, hour * 60 + minute)
            },
            currentMinute / 60,
            currentMinute % 60,
            DateFormat.is24HourFormat(context)
        ).show()
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = stringResource(R.string.settings_reminders_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            ReminderRow(
                title = stringResource(R.string.settings_reminder_morning),
                enabled = state.morningEnabled,
                minuteOfDay = state.morningMinute,
                onToggle = { enabled ->
                    if (enabled) ensureNotificationPermission()
                    onReminderChange(true, enabled, state.morningMinute)
                },
                onPickTime = { pickTime(true, state.morningMinute) }
            )
            ReminderRow(
                title = stringResource(R.string.settings_reminder_evening),
                enabled = state.eveningEnabled,
                minuteOfDay = state.eveningMinute,
                onToggle = { enabled ->
                    if (enabled) ensureNotificationPermission()
                    onReminderChange(false, enabled, state.eveningMinute)
                },
                onPickTime = { pickTime(false, state.eveningMinute) }
            )
            Text(
                text = stringResource(R.string.settings_reminder_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_missed_alert_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.settings_missed_alert_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.missedAlertEnabled, onCheckedChange = onMissedAlertChange)
            }

            val anyEnabled = state.morningEnabled || state.eveningEnabled || state.missedAlertEnabled
            if (anyEnabled && !notificationsGranted) {
                Text(
                    text = stringResource(R.string.settings_notifications_off),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ReminderRow(
    title: String,
    enabled: Boolean,
    minuteOfDay: Int,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit
) {
    val timeLabel = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)
    val changeTimeLabel = stringResource(R.string.settings_reminder_change_time)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        OutlinedButton(
            onClick = onPickTime,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.semantics { contentDescription = "$changeTimeLabel: $timeLabel" }
        ) {
            Text(timeLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Preview(showBackground = true)
@Composable
private fun ReminderSettingsCardPreview() {
    MyApplicationTheme {
        ReminderSettingsCard(
            state = ReminderSettingsState(morningEnabled = true),
            onReminderChange = { _, _, _ -> },
            onMissedAlertChange = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
