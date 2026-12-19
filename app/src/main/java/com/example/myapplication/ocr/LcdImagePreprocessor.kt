package com.example.myapplication.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.roundToInt

/**
 * Prepares captured photos of blood pressure and glucometer LCD screens for higher OCR accuracy:
 * 1. Rotates upright based on CameraX rotation degrees.
 * 2. Crops to the central viewfinder guide box so background clutter is excluded.
 * 3. Generates a grayscale high-contrast variant that helps ML Kit read 7-segment LCD digits.
 */
object LcdImagePreprocessor {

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
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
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
