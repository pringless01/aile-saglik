// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.sync.FamilySyncService
import io.github.pringless01.ailesaglik.ui.HealthViewModel
import io.github.pringless01.ailesaglik.ui.about.AboutLegalScreen
import io.github.pringless01.ailesaglik.ui.capture.CaptureScreen
import io.github.pringless01.ailesaglik.ui.capture.ConfirmMeasurementScreen
import io.github.pringless01.ailesaglik.ui.circle.FamilyCircleScreen
import io.github.pringless01.ailesaglik.ui.circle.QrScannerScreen
import io.github.pringless01.ailesaglik.ui.home.HomeScreen
import io.github.pringless01.ailesaglik.ui.onboarding.OnboardingScreen
import io.github.pringless01.ailesaglik.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as HealthApp
        setContent {
            MyApplicationTheme {
                val viewModel: HealthViewModel = viewModel(
                    factory = HealthViewModel.Factory(
                        repository = app.container.syncRepository,
                        ocrEngine = app.container.ocrEngine,
                        updateManager = app.container.updateManager
                    )
                )
                AileSaglikAppRoot(viewModel = viewModel)
            }
        }
    }
}

private object Routes {
    const val HOME = "home"
    const val CAPTURE = "capture/{type}"
    const val CONFIRM = "confirm/{type}"
    const val CIRCLE = "circle"
    const val QR_SCANNER = "qr_scanner"
    const val ABOUT = "about"

    fun capture(type: MeasurementType) = "capture/${type.name}"
    fun confirm(type: MeasurementType) = "confirm/${type.name}"
}

@Composable
private fun AileSaglikAppRoot(viewModel: HealthViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val allCircles by viewModel.allCircles.collectAsStateWithLifecycle()
    val updateState by viewModel.updateUiState.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully by HealthNotificationHelper */ }

    // Request notification permission once onboarding is done and start live service when active
    LaunchedEffect(profile?.onboardingCompleted, profile?.liveSyncEnabled, allCircles.size) {
        val currentProfile = profile ?: return@LaunchedEffect
        if (!currentProfile.onboardingCompleted) return@LaunchedEffect

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (allCircles.isNotEmpty() && currentProfile.liveSyncEnabled) {
            FamilySyncService.start(context)
        }
    }

    val currentProfile = profile
    if (currentProfile == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (!currentProfile.onboardingCompleted) {
        var showAboutFromOnboarding by rememberSaveable { mutableStateOf(false) }
        if (showAboutFromOnboarding) {
            AboutLegalScreen(
                versionName = BuildConfig.VERSION_NAME,
                applicationId = BuildConfig.APPLICATION_ID,
                onBack = { showAboutFromOnboarding = false },
                onDeleteAllData = null
            )
        } else {
            OnboardingScreen(
                onComplete = { name, elderMode ->
                    viewModel.completeOnboarding(name, elderMode)
                },
                onOpenAbout = { showAboutFromOnboarding = true }
            )
        }
        return
    }

    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                viewModel = viewModel,
                onMeasureBloodPressure = { navController.navigate(Routes.capture(MeasurementType.BLOOD_PRESSURE)) },
                onMeasureGlucose = { navController.navigate(Routes.capture(MeasurementType.BLOOD_GLUCOSE)) },
                onManualEntry = { type ->
                    viewModel.prepareManualEntry(type)
                    navController.navigate(Routes.confirm(type))
                },
                onOpenFamilyCircle = { navController.navigate(Routes.CIRCLE) },
                onOpenQrScanner = { navController.navigate(Routes.QR_SCANNER) },
                onOpenAbout = { navController.navigate(Routes.ABOUT) },
                versionName = BuildConfig.VERSION_NAME,
                applicationId = BuildConfig.APPLICATION_ID
            )
        }

        composable(
            route = Routes.CAPTURE,
            arguments = listOf(navArgument("type") { type = NavType.StringType })
        ) { backStackEntry ->
            val typeName = backStackEntry.arguments?.getString("type")
            val type = runCatching { MeasurementType.valueOf(typeName.orEmpty()) }
                .getOrDefault(MeasurementType.BLOOD_PRESSURE)
            CaptureScreen(
                type = type,
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onPhotoAnalyzed = {
                    navController.navigate(Routes.confirm(type))
                }
            )
        }

        composable(
            route = Routes.CONFIRM,
            arguments = listOf(navArgument("type") { type = NavType.StringType })
        ) { backStackEntry ->
            val typeName = backStackEntry.arguments?.getString("type")
            val type = runCatching { MeasurementType.valueOf(typeName.orEmpty()) }
                .getOrDefault(MeasurementType.BLOOD_PRESSURE)
            ConfirmMeasurementScreen(
                fallbackType = type,
                viewModel = viewModel,
                onRetake = { navController.popBackStack() },
                onSaved = {
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }
            )
        }

        composable(Routes.CIRCLE) {
            FamilyCircleScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenQrScanner = { navController.navigate(Routes.QR_SCANNER) }
            )
        }

        composable(Routes.QR_SCANNER) {
            QrScannerScreen(
                onBack = { navController.popBackStack() },
                onQrScanned = { rawQr ->
                    viewModel.joinCircleFromQr(rawQr) {
                        navController.popBackStack()
                    }
                }
            )
        }

        composable(Routes.ABOUT) {
            AboutLegalScreen(
                versionName = BuildConfig.VERSION_NAME,
                applicationId = BuildConfig.APPLICATION_ID,
                updateState = updateState,
                onCheckUpdates = { viewModel.checkForUpdatesManual() },
                onStartUpdateDownload = { viewModel.startUpdateDownload(it) },
                onInstallUpdate = { info, apk -> viewModel.installDownloadedUpdate(info, apk) },
                onOpenInstallPermission = { viewModel.openInstallPermissionSettings() },
                onBack = { navController.popBackStack() },
                onDeleteAllData = {
                    viewModel.deleteAllLocalData {
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    }
                }
            )
        }
    }
}
