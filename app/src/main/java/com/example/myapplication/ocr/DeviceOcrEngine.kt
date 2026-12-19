package com.example.myapplication.ocr

import android.graphics.Bitmap
import com.example.myapplication.data.model.MeasurementType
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
 * Runs on-device ML Kit OCR on both the cropped original image and a contrast-enhanced LCD variant,
 * returning whichever parsed measurement has the highest confidence.
 */
class DeviceOcrEngine {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognizeFromBitmap(
        bitmap: Bitmap,
        type: MeasurementType,
        cropToGuideBox: Boolean = true
    ): ParsedMeasurementResult = withContext(Dispatchers.Default) {
        val cropped = if (cropToGuideBox) {
            LcdImagePreprocessor.cropCenterGuideBox(bitmap)
        } else {
            bitmap
        }

        val enhanced = LcdImagePreprocessor.enhanceForLcdOcr(cropped)

        val originalResult = runCatching {
            val blocks = extractBlocks(recognizeText(cropped))
            MeasurementOcrParser.parse(blocks, type)
        }.getOrDefault(ParsedMeasurementResult(type = type))

        val enhancedResult = runCatching {
            val blocks = extractBlocks(recognizeText(enhanced))
            MeasurementOcrParser.parse(blocks, type)
        }.getOrDefault(ParsedMeasurementResult(type = type))

        if (enhanced !== cropped && !enhanced.isRecycled) {
            enhanced.recycle()
        }
        if (cropped !== bitmap && !cropped.isRecycled) {
            cropped.recycle()
        }

        if (enhancedResult.score() > originalResult.score()) {
            enhancedResult
        } else {
            originalResult
        }
    }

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
                        width = width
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
