// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.pringless01.ailesaglik.data.model.UserProfile

/**
 * Schedules the daily morning/evening measurement reminders with AlarmManager.
 *
 * `setAndAllowWhileIdle` fires even in Doze (within a few minutes of the requested time) without
 * needing the exact-alarm permission, which is plenty for a "time to measure" nudge.
 * Each alarm re-schedules the next day's alarm when it fires (see [ReminderReceiver]).
 */
object ReminderScheduler {

    const val ACTION_REMIND = "io.github.pringless01.ailesaglik.action.MEASUREMENT_REMINDER"
    const val EXTRA_MORNING = "morning"

    fun syncWith(context: Context, profile: UserProfile) {
        update(context, morning = true, enabled = profile.reminderMorningEnabled, minute = profile.reminderMorningMinute)
        update(context, morning = false, enabled = profile.reminderEveningEnabled, minute = profile.reminderEveningMinute)
    }

    fun update(context: Context, morning: Boolean, enabled: Boolean, minute: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = pendingIntent(context, morning)
        alarmManager.cancel(pendingIntent)
        if (!enabled) return
        val triggerAt = ReminderRules.nextTriggerMillis(System.currentTimeMillis(), minute)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
    }

    fun cancelAll(context: Context) {
        update(context, morning = true, enabled = false, minute = 0)
        update(context, morning = false, enabled = false, minute = 0)
    }

    private fun pendingIntent(context: Context, morning: Boolean): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_MORNING, morning)
        return PendingIntent.getBroadcast(
            context,
            if (morning) REQUEST_MORNING else REQUEST_EVENING,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private const val REQUEST_MORNING = 7301
    private const val REQUEST_EVENING = 7302
}
