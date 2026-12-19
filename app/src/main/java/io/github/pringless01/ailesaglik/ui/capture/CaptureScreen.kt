package io.github.pringless01.ailesaglik.ui.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pringless01.ailesaglik.R
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import io.github.pringless01.ailesaglik.ocr.GrayImage
import io.github.pringless01.ailesaglik.ocr.LcdImagePreprocessor
import io.github.pringless01.ailesaglik.ui.HealthViewModel
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun Context.openAppSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null)
    )
    startActivity(intent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    type: MeasurementType,
    viewModel: HealthViewModel,
    onBack: () -> Unit,
    onPhotoAnalyzed: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isAnalyzing by viewModel.isAnalyzingPhoto.collectAsStateWithLifecycle()
    val liveQuality by viewModel.liveQualityReport.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(type) {
        viewModel.clearLivePreReads()
    }
    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedbackMessage()
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var previewAspectRatio by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
            analysisExecutor.shutdown()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            permissionDeniedOnce = true
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzeGalleryUri(
                contentResolver = context.contentResolver,
                uri = uri,
                type = type,
                onComplete = onPhotoAnalyzed
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (type == MeasurementType.BLOOD_PRESSURE) {
                            stringResource(R.string.label_blood_pressure)
                        } else {
                            stringResource(R.string.label_blood_glucose)
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
                actions = {
                    if (hasCameraPermission) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                boundCamera?.cameraControl?.enableTorch(next)
                            }
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = "Flaş"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.75f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        }
    ) { padding ->
        if (!hasCameraPermission) {
            val activity = context.findActivity()
            val permanentlyDenied = permissionDeniedOnce &&
                activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.capture_camera_permission_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.capture_camera_permission_desc),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = {
                        if (permanentlyDenied) {
                            context.openAppSettings()
                        } else {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (permanentlyDenied) R.string.capture_open_settings
                            else R.string.capture_grant_permission
                        ),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.capture_pick_gallery))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        viewModel.prepareManualEntry(type)
                        onPhotoAnalyzed()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.capture_manual_entry))
                }
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size ->
                        if (size.height > 0 && size.width > 0) {
                            previewAspectRatio = size.width.toFloat() / size.height.toFloat()
                        }
                    },
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener(
                        {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                            imageCapture = capture

                            val liveAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            liveAnalysis.setAnalyzer(analysisExecutor) { image ->
                                try {
                                    if (!isAnalyzing) {
                                        val gray = extractUprightGuideGray(image, previewAspectRatio)
                                        if (gray != null) {
                                            viewModel.onLiveFrameAnalyzed(gray, type)
                                        }
                                    }
                                } finally {
                                    image.close()
                                }
                            }

                            try {
                                cameraProvider.unbindAll()
                                boundCamera = cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    capture,
                                    liveAnalysis
                                )
                            } catch (_: IllegalArgumentException) {
                                // Legacy 2-stream hardware fallback (preview + capture only)
                                runCatching {
                                    cameraProvider.unbindAll()
                                    boundCamera = cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        capture
                                    )
                                }.onFailure { err ->
                                    captureError = err.message
                                }
                            } catch (err: Exception) {
                                captureError = err.message
                            }
                        },
                        ContextCompat.getMainExecutor(ctx)
                    )
                    previewView
                }
            )

            // Guide box overlay for aligning the LCD screen (uses exact shared crop constants)
            GuideFrameOverlay(modifier = Modifier.fillMaxSize())

            // Instruction pill at top
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Text(
                    text = if (type == MeasurementType.BLOOD_PRESSURE) {
                        stringResource(R.string.capture_guide_bp)
                    } else {
                        stringResource(R.string.capture_guide_glucose)
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            if (captureError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Text(
                        text = captureError.orEmpty(),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Bottom elder-friendly capture controls + live quality feedback chip
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.74f))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                liveQuality?.let { quality ->
                    val (chipBg, chipTextRes) = when {
                        quality.isTooDark -> Color(0xFFD84315) to R.string.capture_quality_dark
                        quality.hasHeavyGlare -> Color(0xFFEF6C00) to R.string.capture_quality_glare
                        quality.isBlurry -> Color(0xFFEF6C00) to R.string.capture_quality_blurry
                        else -> Color(0xFF0D5B26) to R.string.capture_quality_ok
                    }
                    Surface(
                        color = chipBg,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = stringResource(chipTextRes),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        val capture = imageCapture ?: return@Button
                        captureError = null
                        val aspectSnapshot = previewAspectRatio
                        capture.takePicture(
                            cameraExecutor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val rotation = image.imageInfo.rotationDegrees
                                    val rawBitmap = runCatching { image.toBitmap() }.getOrNull()
                                    image.close()
                                    if (rawBitmap != null) {
                                        val upright = LcdImagePreprocessor.rotateBitmap(rawBitmap, rotation)
                                        if (upright !== rawBitmap && !rawBitmap.isRecycled) {
                                            rawBitmap.recycle()
                                        }
                                        ContextCompat.getMainExecutor(context).execute {
                                            viewModel.analyzeBitmap(
                                                bitmap = upright,
                                                type = type,
                                                cropToGuideBox = true,
                                                previewAspectRatio = aspectSnapshot,
                                                onComplete = onPhotoAnalyzed
                                            )
                                        }
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    ContextCompat.getMainExecutor(context).execute {
                                        captureError = exception.message
                                    }
                                }
                            }
                        )
                    },
                    enabled = !isAnalyzing,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                        .semantics(mergeDescendants = true) {}
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.capture_take_photo),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isAnalyzing,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.capture_pick_gallery))
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.prepareManualEntry(type)
                            onPhotoAnalyzed()
                        },
                        enabled = !isAnalyzing,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.capture_manual_entry))
                    }
                }
            }

            if (isAnalyzing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 5.dp)
                        Text(
                            text = stringResource(R.string.capture_analyzing),
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Extracts an upright, downsampled [GrayImage] directly from CameraX YUV_420_888 plane 0
 * (respecting rowStride, pixelStride, and rotationDegrees) without allocating a Bitmap.
 */
private fun extractUprightGuideGray(
    image: ImageProxy,
    previewAspectRatio: Float?
): GrayImage? = runCatching {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val rawW = image.width
    val rawH = image.height
    val rotation = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

    val uprightW = if (rotation == 90 || rotation == 270) rawH else rawW
    val uprightH = if (rotation == 90 || rotation == 270) rawW else rawH

    val visW: Float
    val visH: Float
    val offX: Float
    val offY: Float
    if (previewAspectRatio != null && previewAspectRatio > 0f) {
        val srcAspect = uprightW.toFloat() / uprightH.toFloat()
        if (srcAspect > previewAspectRatio) {
            visH = uprightH.toFloat()
            visW = visH * previewAspectRatio
            offX = (uprightW - visW) / 2f
            offY = 0f
        } else {
            visW = uprightW.toFloat()
            visH = visW / previewAspectRatio
            offX = 0f
            offY = (uprightH - visH) / 2f
        }
    } else {
        visW = uprightW.toFloat()
        visH = uprightH.toFloat()
        offX = 0f
        offY = 0f
    }

    val boxW = visW * LcdImagePreprocessor.GUIDE_WIDTH_FRAC
    val boxH = visH * LcdImagePreprocessor.GUIDE_HEIGHT_FRAC
    val left = (offX + (visW - boxW) / 2f).roundToInt().coerceIn(0, uprightW - 1)
    val top = (offY + (visH - boxH) / LcdImagePreprocessor.GUIDE_VERTICAL_BIAS).roundToInt().coerceIn(0, uprightH - 1)
    val cropW = boxW.roundToInt().coerceIn(1, uprightW - left)
    val cropH = boxH.roundToInt().coerceIn(1, uprightH - top)

    val step = maxOf(1, cropW / 380)
    val outW = (cropW / step).coerceAtLeast(1)
    val outH = (cropH / step).coerceAtLeast(1)
    val out = IntArray(outW * outH)
    val limit = buffer.limit()

    for (oy in 0 until outH) {
        val uy = top + oy * step
        val dstOff = oy * outW
        for (ox in 0 until outW) {
            val ux = left + ox * step
            val sx: Int
            val sy: Int
            when (rotation) {
                90 -> {
                    sx = uy
                    sy = rawH - 1 - ux
                }
                180 -> {
                    sx = rawW - 1 - ux
                    sy = rawH - 1 - uy
                }
                270 -> {
                    sx = rawW - 1 - uy
                    sy = ux
                }
                else -> {
                    sx = ux
                    sy = uy
                }
            }
            val pos = sy * rowStride + sx * pixelStride
            if (pos in 0 until limit) {
                out[dstOff + ox] = buffer.get(pos).toInt() and 0xFF
            }
        }
    }
    GrayImage(outW, outH, out)
}.getOrNull()

@Composable
private fun GuideFrameOverlay(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    ) {
        val boxWidth = size.width * LcdImagePreprocessor.GUIDE_WIDTH_FRAC
        val boxHeight = size.height * LcdImagePreprocessor.GUIDE_HEIGHT_FRAC
        val left = (size.width - boxWidth) / 2f
        val top = (size.height - boxHeight) / LcdImagePreprocessor.GUIDE_VERTICAL_BIAS

        drawRect(color = Color.Black.copy(alpha = 0.48f))
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(boxWidth, boxHeight),
            cornerRadius = CornerRadius(28f, 28f),
            blendMode = BlendMode.Clear
        )
        drawRoundRect(
            color = Color(0xFF4DD0E1),
            topLeft = Offset(left, top),
            size = Size(boxWidth, boxHeight),
            cornerRadius = CornerRadius(28f, 28f),
            style = Stroke(width = 6f)
        )
    }
}
