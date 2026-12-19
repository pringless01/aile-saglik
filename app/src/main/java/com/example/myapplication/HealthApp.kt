package com.example.myapplication

import android.app.Application
import android.content.Context
import com.example.myapplication.data.local.HealthDatabase
import com.example.myapplication.data.local.UserPreferencesRepository
import com.example.myapplication.ocr.DeviceOcrEngine
import com.example.myapplication.sync.FamilySyncRepository
import com.example.myapplication.sync.HealthNotificationHelper
import com.example.myapplication.sync.NostrRelayPool

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: HealthDatabase = HealthDatabase.getInstance(appContext)
    val userPreferences: UserPreferencesRepository = UserPreferencesRepository(appContext)
    val relayPool: NostrRelayPool = NostrRelayPool()
    val notificationHelper: HealthNotificationHelper = HealthNotificationHelper(appContext)
    val ocrEngine: DeviceOcrEngine = DeviceOcrEngine()

    val syncRepository: FamilySyncRepository = FamilySyncRepository(
        context = appContext,
        healthDao = database.healthDao(),
        prefs = userPreferences,
        relayPool = relayPool,
        notificationHelper = notificationHelper
    )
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
