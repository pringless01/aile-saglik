// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.pringless01.ailesaglik.HealthApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Shows the daily measurement reminder and re-arms the alarms after it fires, after a reboot,
 * after an app update, or when the clock/time zone changes.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? HealthApp ?: return
        val pending = goAsync()
        scope.launch {
            try {
                val container = app.container
                val profile = container.userPreferences.getProfileSnapshot()
                if (intent.action == ReminderScheduler.ACTION_REMIND) {
                    val morning = intent.getBooleanExtra(ReminderScheduler.EXTRA_MORNING, true)
                    val enabled = if (morning) profile.reminderMorningEnabled else profile.reminderEveningEnabled
                    val lastOwn = profile.nostrPublicKeyHex.takeIf { it.isNotBlank() }
                        ?.let { container.database.healthDao().getLatestMeasurementMillisBy(it) }
                    if (enabled && !ReminderRules.shouldSkipReminder(lastOwn, System.currentTimeMillis())) {
                        container.notificationHelper.showMeasurementReminder(morning)
                    }
                }
                ReminderScheduler.syncWith(context, profile)
            } catch (err: Exception) {
                Log.w(TAG, "Reminder handling failed: ${err.message}")
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ReminderReceiver"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
