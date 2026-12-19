package com.example.myapplication.ocr

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

/**
 * Prepares captured photos of blood pressure and glucometer LCD screens for higher OCR accuracy:
 * 1. Rotates upright based on CameraX rotation degrees.
 * 2. Downsamples large gallery images off the main thread to avoid ANR/OOM.
 * 3. Crops to the central viewfinder guide box so background clutter is excluded.
 * 4. Generates a grayscale high-contrast variant that helps ML Kit read 7-segment LCD digits.
 */
object LcdImagePreprocessor {

    fun decodeDownsampledBitmap(
        contentResolver: ContentResolver,
        uri: Uri,
        maxSidePx: Int = 1600
    ): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val maxSide = maxOf(width, height)
                if (maxSide > maxSidePx && maxSide > 0) {
                    val scale = maxSidePx.toFloat() / maxSide.toFloat()
                    val targetW = (width * scale).roundToInt().coerceAtLeast(1)
                    val targetH = (height * scale).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, targetH)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var inSampleSize = 1
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            if (maxDim > maxSidePx) {
                val halfDim = maxDim / 2
                while (halfDim / inSampleSize >= maxSidePx) {
                    inSampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
            }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }
    }.getOrNull()

    fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees % 360 == 0) return source
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun cropCenterGuideBox(
        source: Bitmap,
        widthFraction: Float = 0.86f,
        heightFraction: Float = 0.52f
    ): Bitmap {
        val targetWidth = (source.width * widthFraction).roundToInt().coerceIn(1, source.width)
        val targetHeight = (source.height * heightFraction).roundToInt().coerceIn(1, source.height)
        val left = ((source.width - targetWidth) / 2).coerceAtLeast(0)
        val top = ((source.height - targetHeight) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(source, left, top, targetWidth, targetHeight)
    }

    fun enhanceForLcdOcr(source: Bitmap): Bitmap {
        val output = createBitmap(source.width, source.height)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Grayscale + boosted contrast to make faint dark LCD segments stand out cleanly
        val grayscale = ColorMatrix().apply { setSaturation(0f) }
        val contrast = 1.65f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayscale.postConcat(contrastMatrix)
        paint.colorFilter = ColorMatrixColorFilter(grayscale)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}
