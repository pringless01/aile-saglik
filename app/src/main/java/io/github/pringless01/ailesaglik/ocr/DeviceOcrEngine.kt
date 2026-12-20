package io.github.pringless01.ailesaglik.ocr

import android.graphics.Bitmap
import io.github.pringless01.ailesaglik.data.model.MeasurementType
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Multi-pass ensemble OCR engine combining:
 * 1. Exact PreviewView.FILL_CENTER guide-box ROI cropping
 * 2. Pure-Kotlin adaptive thresholding + morphological closing + 7-segment recognizer (dual polarity)
 * 3. ML Kit Text Recognition across raw, contrast-enhanced, binary, inverted-binary, and fallback ROI passes
 * 4. Weighted consensus voting & plausibility validation via [MeasurementDecisionEngine]
 */
class DeviceOcrEngine {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognizeFromBitmap(
        bitmap: Bitmap,
        type: MeasurementType,
        cropToGuideBox: Boolean = true,
        previewAspectRatio: Float? = null,
        liveConsensusSnapshots: List<ParsedMeasurementResult> = emptyList()
    ): ParsedMeasurementResult = withContext(Dispatchers.Default) {
        val roi = if (cropToGuideBox) {
            LcdImagePreprocessor.cropToPreviewGuideBox(bitmap, previewAspectRatio)
        } else {
            bitmap
        }

        val passBlocks = mutableListOf<Pair<OcrSource, List<OcrTextBlock>>>()
        val globalTextParts = mutableListOf<String>()

        var enhanced: Bitmap? = null
        var binaryPrimaryBmp: Bitmap? = null
        var binaryInvertedBmp: Bitmap? = null
        var fallbackBmp: Bitmap? = null

        try {
            val gray = LcdImagePreprocessor.bitmapToGrayImage(roi)
            val quality = LcdPixelPipeline.analyzeQuality(gray)

            val darkOnLightRaw = LcdPixelPipeline.adaptiveThreshold(gray, invert = false)
            val darkOnLight = LcdPixelPipeline.morphologicalClose(darkOnLightRaw)
            val lightOnDarkRaw = LcdPixelPipeline.adaptiveThreshold(gray, invert = true)
            val lightOnDark = LcdPixelPipeline.morphologicalClose(lightOnDarkRaw)

            // Fast pure-Kotlin 7-segment passes on both polarities
            val segDarkBlocks = SevenSegmentRecognizer.recognize(darkOnLight)
            if (segDarkBlocks.isNotEmpty()) {
                passBlocks.add(OcrSource.SEVEN_SEGMENT to segDarkBlocks)
                globalTextParts.add(segDarkBlocks.joinToString(" ") { it.text })
            }
            val segLightBlocks = SevenSegmentRecognizer.recognize(lightOnDark)
            if (segLightBlocks.isNotEmpty()) {
                passBlocks.add(OcrSource.SEVEN_SEGMENT to segLightBlocks)
                globalTextParts.add(segLightBlocks.joinToString(" ") { it.text })
            }

            // ML Kit Pass 1: Cropped raw image
            val rawMlBlocks = runMlKit(roi)
            passBlocks.add(OcrSource.ML_KIT to rawMlBlocks)
            if (rawMlBlocks.isNotEmpty()) {
                globalTextParts.add(rawMlBlocks.joinToString("\n") { it.text })
            }

            // ML Kit Pass 2: Grayscale contrast-enhanced image
            enhanced = LcdImagePreprocessor.enhanceForLcdOcr(roi)
            val enhancedMlBlocks = runMlKit(enhanced)
            passBlocks.add(OcrSource.ML_KIT to enhancedMlBlocks)
            if (enhancedMlBlocks.isNotEmpty()) {
                globalTextParts.add(enhancedMlBlocks.joinToString("\n") { it.text })
            }

            // ML Kit Pass 3: Morphologically closed binary image matching detected polarity
            val primaryBinary = if (quality.detectedPolarity == LcdPolarity.LIGHT_ON_DARK) lightOnDark else darkOnLight
            val secondaryBinary = if (quality.detectedPolarity == LcdPolarity.LIGHT_ON_DARK) darkOnLight else lightOnDark

            binaryPrimaryBmp = LcdImagePreprocessor.binaryToOcrBitmap(primaryBinary)
            val primaryBinMlBlocks = runMlKit(binaryPrimaryBmp)
            passBlocks.add(OcrSource.ML_KIT to primaryBinMlBlocks)
            if (primaryBinMlBlocks.isNotEmpty()) {
                globalTextParts.add(primaryBinMlBlocks.joinToString("\n") { it.text })
            }

            val globalTextSoFar = globalTextParts.joinToString("\n")
            val intermediateResults = passBlocks.map { (_, blocks) ->
                MeasurementOcrParser.parse(blocks, type, globalKeywordsText = globalTextSoFar)
            }
            val hasHighSoFar = intermediateResults.any { it.confidence == OcrConfidence.HIGH }

            // ML Kit Pass 3b: Opposite polarity when dark backlit LCD or earlier passes missed HIGH
            if (quality.detectedPolarity == LcdPolarity.LIGHT_ON_DARK || !hasHighSoFar) {
                binaryInvertedBmp = LcdImagePreprocessor.binaryToOcrBitmap(secondaryBinary)
                val secBinMlBlocks = runMlKit(binaryInvertedBmp)
                passBlocks.add(OcrSource.ML_KIT to secBinMlBlocks)
                if (secBinMlBlocks.isNotEmpty()) {
                    globalTextParts.add(secBinMlBlocks.joinToString("\n") { it.text })
                }
            }

            // ML Kit Pass 4 (Fallback): Inner LCD sub-region for gallery photos OR full-frame fallback for camera crops
            val latestGlobalText = globalTextParts.joinToString("\n")
            val bestSoFar = passBlocks.any { (_, blocks) ->
                MeasurementOcrParser.parse(blocks, type, latestGlobalText).confidence != OcrConfidence.LOW
            }
            if (!bestSoFar) {
                if (!cropToGuideBox) {
                    val inner = LcdPixelPipeline.detectInnerLcdSubRegion(gray)
                    if (inner != null) {
                        fallbackBmp = LcdImagePreprocessor.grayImageToBitmap(inner)
                        val innerBlocks = runMlKit(fallbackBmp)
                        passBlocks.add(OcrSource.ML_KIT to innerBlocks)
                        if (innerBlocks.isNotEmpty()) {
                            globalTextParts.add(innerBlocks.joinToString("\n") { it.text })
                        }
                    }
                } else if (roi !== bitmap) {
                    val fullBlocks = runMlKit(bitmap)
                    passBlocks.add(OcrSource.ML_KIT to fullBlocks)
                    if (fullBlocks.isNotEmpty()) {
                        globalTextParts.add(fullBlocks.joinToString("\n") { it.text })
                    }
                }
            }

            // Re-parse ALL collected block sets with fused global keyword context (e.g. mmol/L, kPa, Err)
            val finalGlobalText = globalTextParts.joinToString("\n").trim()
            val allPassResults = buildList {
                passBlocks.forEach { (_, blocks) ->
                    add(MeasurementOcrParser.parse(blocks, type, globalKeywordsText = finalGlobalText))
                }
                addAll(liveConsensusSnapshots)
            }

            MeasurementDecisionEngine.decideConsensus(
                passResults = allPassResults,
                globalRawText = finalGlobalText,
                quality = quality,
                type = type
            )
        } finally {
            listOfNotNull(enhanced, binaryPrimaryBmp, binaryInvertedBmp, fallbackBmp).forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
            if (roi !== bitmap && !roi.isRecycled) {
                roi.recycle()
            }
        }
    }

    /**
     * Lightweight hybrid live-viewfinder OCR combining dual-polarity pure-Kotlin 7-segment
     * recognition with a single fast ML Kit pass on the downsampled guide-box gray image.
     */
    suspend fun recognizeLiveGuideFrame(
        gray: GrayImage,
        type: MeasurementType
    ): LiveFrameOcrOutcome = withContext(Dispatchers.Default) {
        val quality = LcdPixelPipeline.analyzeQuality(gray)
        if (quality.isTooDark || quality.sharpnessScore < 5.5) {
            return@withContext LiveFrameOcrOutcome(quality = quality, parsed = null)
        }

        val enhancedGray = LcdPixelPipeline.stretchContrast(gray)
        val passBlocks = mutableListOf<Pair<OcrSource, List<OcrTextBlock>>>()
        val globalTextParts = mutableListOf<String>()

        val darkOnLight = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(enhancedGray, invert = false)
        )
        val lightOnDark = LcdPixelPipeline.morphologicalClose(
            LcdPixelPipeline.adaptiveThreshold(enhancedGray, invert = true)
        )

        val segDarkBlocks = SevenSegmentRecognizer.recognize(darkOnLight)
        if (segDarkBlocks.isNotEmpty()) {
            passBlocks.add(OcrSource.SEVEN_SEGMENT to segDarkBlocks)
            globalTextParts.add(segDarkBlocks.joinToString(" ") { it.text })
        }
        val segLightBlocks = SevenSegmentRecognizer.recognize(lightOnDark)
        if (segLightBlocks.isNotEmpty()) {
            passBlocks.add(OcrSource.SEVEN_SEGMENT to segLightBlocks)
            globalTextParts.add(segLightBlocks.joinToString(" ") { it.text })
        }

        var grayBmp: Bitmap? = null
        try {
            grayBmp = LcdImagePreprocessor.grayImageToBitmap(enhancedGray)
            val mlBlocks = runMlKit(grayBmp)
            if (mlBlocks.isNotEmpty()) {
                passBlocks.add(OcrSource.ML_KIT to mlBlocks)
                globalTextParts.add(mlBlocks.joinToString("\n") { it.text })
            }
        } finally {
            if (grayBmp != null && !grayBmp.isRecycled) {
                grayBmp.recycle()
            }
        }

        if (passBlocks.isEmpty()) {
            return@withContext LiveFrameOcrOutcome(quality = quality, parsed = null)
        }

        val finalGlobalText = globalTextParts.joinToString("\n").trim()
        val allPassResults = passBlocks.map { (_, blocks) ->
            MeasurementOcrParser.parse(blocks, type, globalKeywordsText = finalGlobalText)
        }
        val decided = MeasurementDecisionEngine.decideConsensus(
            passResults = allPassResults,
            globalRawText = finalGlobalText,
            quality = quality,
            type = type
        )
        val safeIntegers = if (
            decided.failureReason is OcrFailureReason.OutOfMedicalRange ||
            decided.failureReason is OcrFailureReason.DeviceErrorCode ||
            decided.failureReason is OcrFailureReason.MeterExtremeFlag
        ) {
            emptyList()
        } else {
            MeasurementOcrParser.extractPlausibleLiveNumbers(passBlocks.flatMap { it.second })
        }
        LiveFrameOcrOutcome(
            quality = quality,
            parsed = decided,
            observedIntegers = safeIntegers
        )
    }

    private suspend fun runMlKit(bitmap: Bitmap): List<OcrTextBlock> =
        runCatching { extractBlocks(recognizeText(bitmap)) }.getOrDefault(emptyList())

    private suspend fun recognizeText(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { continuation ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }

    private fun extractBlocks(visionText: Text): List<OcrTextBlock> {
        val result = mutableListOf<OcrTextBlock>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox
                val centerY = box?.exactCenterY() ?: 0f
                val centerX = box?.exactCenterX() ?: 0f
                val height = box?.height()?.toFloat() ?: 24f
                val width = box?.width()?.toFloat() ?: 24f
                result.add(
                    OcrTextBlock(
                        text = line.text,
                        centerY = centerY,
                        centerX = centerX,
                        height = height,
                        width = width,
                        source = OcrSource.ML_KIT
                    )
                )
            }
        }
        return result
    }

    fun close() {
        recognizer.close()
    }
}
