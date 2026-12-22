package io.github.pringless01.ailesaglik.sync

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.pringless01.ailesaglik.HealthApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lightweight foreground service keeping public Nostr relay WebSockets alive so family members
 * receive instant notifications without requiring any self-hosted server or FCM backend.
 */
class FamilySyncService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as HealthApp
        val notification = app.container.notificationHelper.buildForegroundServiceNotification()

        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    HealthNotificationHelper.SERVICE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(HealthNotificationHelper.SERVICE_NOTIFICATION_ID, notification)
            }
        }.onFailure { err ->
            // e.g. ForegroundServiceStartNotAllowedException after the daily dataSync quota is used
            // up (Android 15+), or a background START_STICKY restart. WorkManager keeps syncing.
            Log.w(TAG, "Could not start foreground sync: ${err.message}")
        }.isSuccess
        if (!promoted) {
            SyncWorker.enqueueImmediateSync(this)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            app.container.syncRepository.startLiveSession()
        }

        return START_STICKY
    }

    /**
     * Android 15+ limits `dataSync` foreground services to ~6 hours per 24h. If we don't stop here
     * the system crashes the app with ForegroundServiceDidNotStopInTimeException.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.i(TAG, "dataSync foreground time limit reached; falling back to WorkManager")
        SyncWorker.enqueueImmediateSync(this)
        stopSelf()
    }

    override fun onDestroy() {
        val app = application as HealthApp
        app.container.syncRepository.stopLiveSession()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "FamilySyncService"

        fun start(context: Context) {
            val intent = Intent(context, FamilySyncService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FamilySyncService::class.java)
            context.stopService(intent)
        }
    }
}
