package com.example.myapplication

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.myapplication.data.model.MeasurementType
import com.example.myapplication.sync.FamilySyncService
import com.example.myapplication.ui.HealthViewModel
import com.example.myapplication.ui.capture.CaptureScreen
import com.example.myapplication.ui.capture.ConfirmMeasurementScreen
import com.example.myapplication.ui.circle.FamilyCircleScreen
import com.example.myapplication.ui.circle.QrScannerScreen
import com.example.myapplication.ui.home.HomeScreen
import com.example.myapplication.ui.onboarding.OnboardingScreen
import com.example.myapplication.ui.theme.MyApplicationTheme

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
                        ocrEngine = app.container.ocrEngine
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

    fun capture(type: MeasurementType) = "capture/${type.name}"
    fun confirm(type: MeasurementType) = "confirm/${type.name}"
}

@Composable
private fun AileSaglikAppRoot(viewModel: HealthViewModel) {
    val context = LocalContext.current
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val circle by viewModel.activeCircle.collectAsStateWithLifecycle()

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully by HealthNotificationHelper */ }

    // Request notification permission once onboarding is done and start live service when active
    LaunchedEffect(profile?.onboardingCompleted, profile?.liveSyncEnabled, circle?.circleId) {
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

        if (circle != null && currentProfile.liveSyncEnabled) {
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
        OnboardingScreen(
            onComplete = { name, elderMode ->
                viewModel.completeOnboarding(name, elderMode)
            }
        )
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
                onOpenFamilyCircle = { navController.navigate(Routes.CIRCLE) }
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
    }
}
