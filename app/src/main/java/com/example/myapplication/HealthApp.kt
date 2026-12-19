package com.example.myapplication

import android.app.Application
import android.content.Context
import com.example.myapplication.data.local.HealthDatabase
import com.example.myapplication.data.local.UserPreferencesRepository
import com.example.myapplication.ocr.DeviceOcrEngine
import com.example.myapplication.sync.AndroidKeystoreSecretProtector
import com.example.myapplication.sync.FamilySyncRepository
import com.example.myapplication.sync.HealthNotificationHelper
import com.example.myapplication.sync.NostrRelayPool
import com.example.myapplication.sync.SecretProtector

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
    }
}
