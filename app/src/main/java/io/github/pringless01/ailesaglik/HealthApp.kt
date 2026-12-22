// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik

import android.app.Application
import android.content.Context
import io.github.pringless01.ailesaglik.data.local.HealthDatabase
import io.github.pringless01.ailesaglik.data.local.UserPreferencesRepository
import io.github.pringless01.ailesaglik.ocr.DeviceOcrEngine
import io.github.pringless01.ailesaglik.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import io.github.pringless01.ailesaglik.sync.AndroidKeystoreSecretProtector
import io.github.pringless01.ailesaglik.sync.FamilySyncRepository
import io.github.pringless01.ailesaglik.sync.HealthNotificationHelper
import io.github.pringless01.ailesaglik.sync.NostrRelayPool
import io.github.pringless01.ailesaglik.sync.SecretProtector
import io.github.pringless01.ailesaglik.update.AppUpdateManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val secretProtector: SecretProtector by lazy { AndroidKeystoreSecretProtector() }
    val database: HealthDatabase by lazy { HealthDatabase.getInstance(appContext) }
    val userPreferences: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext, secretProtector)
    }
    val relayPool: NostrRelayPool by lazy { NostrRelayPool() }
    val notificationHelper: HealthNotificationHelper by lazy { HealthNotificationHelper(appContext) }
    val ocrEngine: DeviceOcrEngine by lazy { DeviceOcrEngine() }
    val updateManager: AppUpdateManager by lazy { AppUpdateManager(appContext) }

    val syncRepository: FamilySyncRepository by lazy {
        FamilySyncRepository(
            context = appContext,
            healthDao = database.healthDao(),
            prefs = userPreferences,
            relayPool = relayPool,
            notificationHelper = notificationHelper,
            secretProtector = secretProtector
        )
    }
}

class HealthApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationHelper.ensureChannels()
        // Keep reminder alarms armed even if a boot/update broadcast was missed.
        appScope.launch {
            runCatching {
                ReminderScheduler.syncWith(this@HealthApp, container.userPreferences.getProfileSnapshot())
            }
        }
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
