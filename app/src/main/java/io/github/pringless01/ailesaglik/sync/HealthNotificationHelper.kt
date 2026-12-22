package io.github.pringless01.ailesaglik.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.pringless01.ailesaglik.MainActivity
import io.github.pringless01.ailesaglik.R
import io.github.pringless01.ailesaglik.data.local.MeasurementEntity
import io.github.pringless01.ailesaglik.data.model.GlucoseContext
import io.github.pringless01.ailesaglik.data.model.MeasurementType

class HealthNotificationHelper(private val context: Context) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val serviceChannel = NotificationChannel(
            CHANNEL_SYNC_SERVICE,
            context.getString(R.string.notif_channel_service),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
        }

        val updatesChannel = NotificationChannel(
            CHANNEL_UPDATES,
            context.getString(R.string.notif_channel_updates),
            NotificationManager.IMPORTANCE_HIGH
        )

        val criticalChannel = NotificationChannel(
            CHANNEL_CRITICAL,
            context.getString(R.string.notif_channel_critical),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableVibration(true)
        }

        val remindersChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            context.getString(R.string.notif_channel_reminders),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            enableVibration(true)
        }

        manager.createNotificationChannels(
            listOf(serviceChannel, updatesChannel, criticalChannel, remindersChannel)
        )
    }

    fun showMeasurementReminder(morning: Boolean) {
        postSimple(
            channelId = CHANNEL_REMINDERS,
            notificationId = if (morning) REMINDER_MORNING_NOTIFICATION_ID else REMINDER_EVENING_NOTIFICATION_ID,
            title = context.getString(R.string.notif_reminder_title),
            body = context.getString(R.string.notif_reminder_body)
        )
    }

    fun showMissedMeasurementAlert(memberName: String, memberKey: String) {
        postSimple(
            channelId = CHANNEL_UPDATES,
            notificationId = ("missed:$memberKey").hashCode(),
            title = context.getString(R.string.notif_missed_title, memberName),
            body = context.getString(R.string.notif_missed_body)
        )
    }

    private fun postSimple(channelId: String, notificationId: Int, title: String, body: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_health)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission may be revoked concurrently on Android 13+
        }
    }

    fun buildForegroundServiceNotification(): Notification {
        ensureChannels()
        return NotificationCompat.Builder(context, CHANNEL_SYNC_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_health)
            .setContentTitle(context.getString(R.string.notif_service_title))
            .setContentText(context.getString(R.string.notif_service_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent())
            .build()
    }

    fun showMeasurementNotification(
        measurement: MeasurementEntity,
        circleName: String? = null
    ) {
        if (!canPostNotifications()) return
        ensureChannels()

        val isCritical = measurement.isCritical()
        val channelId = if (isCritical) CHANNEL_CRITICAL else CHANNEL_UPDATES
        val groupPrefix = if (!circleName.isNullOrBlank()) "[$circleName] " else ""
        val prefix = groupPrefix + if (isCritical) context.getString(R.string.notif_critical_prefix) else ""

        val (title, body) = when (measurement.type) {
            MeasurementType.BLOOD_PRESSURE -> {
                val t = prefix + context.getString(R.string.notif_new_bp_title, measurement.authorName)
                val sys = measurement.systolic ?: 0
                val dia = measurement.diastolic ?: 0
                val b = if (measurement.pulse != null) {
                    context.getString(R.string.notif_new_bp_body, sys, dia, measurement.pulse)
                } else {
                    context.getString(R.string.notif_new_bp_body_no_pulse, sys, dia)
                }
                t to b
            }
            MeasurementType.BLOOD_GLUCOSE -> {
                val t = prefix + context.getString(R.string.notif_new_glucose_title, measurement.authorName)
                val ctxLabel = when (measurement.glucoseContext) {
                    GlucoseContext.FASTING -> context.getString(R.string.glucose_fasting)
                    GlucoseContext.POST_MEAL -> context.getString(R.string.glucose_post_meal)
                    GlucoseContext.RANDOM, null -> context.getString(R.string.glucose_random)
                }
                val b = context.getString(R.string.notif_new_glucose_body, measurement.glucoseMgDl ?: 0, ctxLabel)
                t to b
            }
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_health)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(if (isCritical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent())
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            NotificationManagerCompat.from(context).notify(measurement.id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission may be revoked concurrently on Android 13+
        }
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_SYNC_SERVICE = "aile_saglik_sync_service"
        const val CHANNEL_UPDATES = "aile_saglik_updates"
        const val CHANNEL_CRITICAL = "aile_saglik_critical"
        const val CHANNEL_REMINDERS = "aile_saglik_reminders"
        private const val REMINDER_MORNING_NOTIFICATION_ID = 4301
        private const val REMINDER_EVENING_NOTIFICATION_ID = 4302
        const val SERVICE_NOTIFICATION_ID = 4201
    }
}
