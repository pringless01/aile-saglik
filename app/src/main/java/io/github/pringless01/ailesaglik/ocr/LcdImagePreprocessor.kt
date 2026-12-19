package io.github.pringless01.ailesaglik.ocr

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import kotlin.math.roundToInt

/**
 * Prepares captured photos of blood pressure and glucometer LCD screens for higher OCR accuracy:
 * 1. Decodes gallery images safely with EXIF rotation & API 28+ BitmapFactory fallback.
 * 2. Maps the PreviewView.FILL_CENTER guide overlay accurately onto captured image coordinates.
 * 3. Bridges Bitmap <-> pure-Kotlin GrayImage/BinaryImage buffers for adaptive thresholding & 7-segment OCR.
 */
object LcdImagePreprocessor {

    const val GUIDE_WIDTH_FRAC = 0.86f
    const val GUIDE_HEIGHT_FRAC = 0.44f
    const val GUIDE_VERTICAL_BIAS = 2.2f

    fun decodeDownsampledBitmap(
        contentResolver: ContentResolver,
        uri: Uri,
        maxSidePx: Int = 1600
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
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
            }.getOrNull()
            if (decoded != null) return decoded
        }
        return decodeWithBitmapFactoryAndExif(contentResolver, uri, maxSidePx)
    }

    private fun decodeWithBitmapFactoryAndExif(
        contentResolver: ContentResolver,
        uri: Uri,
        maxSidePx: Int
    ): Bitmap? = runCatching {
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
        val raw = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val orientation = runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val transformed = applyExifOrientation(raw, orientation)
        if (transformed !== raw && !raw.isRecycled) {
            raw.recycle()
        }
        transformed
    }.getOrNull()

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees % 360 == 0) return source
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Exact inverse mapping of PreviewView.ScaleType.FILL_CENTER guide overlay onto source bitmap.
     */
    fun cropToPreviewGuideBox(
        source: Bitmap,
        previewAspectRatio: Float?,
        marginFrac: Float = 0.06f
    ): Bitmap {
        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()
        val visW: Float
        val visH: Float
        val offX: Float
        val offY: Float

        if (previewAspectRatio != null && previewAspectRatio > 0f) {
            val bmpAspect = srcW / srcH
            if (bmpAspect > previewAspectRatio) {
                visH = srcH
                visW = visH * previewAspectRatio
                offX = (srcW - visW) / 2f
                offY = 0f
            } else {
                visW = srcW
                visH = visW / previewAspectRatio
                offX = 0f
                offY = (srcH - visH) / 2f
            }
        } else {
            visW = srcW
            visH = srcH
            offX = 0f
            offY = 0f
        }

        val boxW = visW * GUIDE_WIDTH_FRAC
        val boxH = visH * GUIDE_HEIGHT_FRAC
        val rawLeft = offX + (visW - boxW) / 2f
        val rawTop = offY + (visH - boxH) / GUIDE_VERTICAL_BIAS

        val marginX = boxW * marginFrac
        val marginY = boxH * marginFrac

        val left = (rawLeft - marginX).roundToInt().coerceIn(0, source.width - 1)
        val top = (rawTop - marginY).roundToInt().coerceIn(0, source.height - 1)
        val right = (rawLeft + boxW + marginX).roundToInt().coerceIn(left + 1, source.width)
        val bottom = (rawTop + boxH + marginY).roundToInt().coerceIn(top + 1, source.height)

        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    fun cropCenterGuideBox(
        source: Bitmap,
        widthFraction: Float = GUIDE_WIDTH_FRAC,
        heightFraction: Float = GUIDE_HEIGHT_FRAC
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

    fun bitmapToGrayImage(bitmap: Bitmap, maxWidth: Int = 960): GrayImage {
        val scaled = if (bitmap.width > maxWidth) {
            val scale = maxWidth.toFloat() / bitmap.width.toFloat()
            val newH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, maxWidth, newH, true)
        } else {
            bitmap
        }

        val w = scaled.width
        val h = scaled.height
        val argb = IntArray(w * h)
        scaled.getPixels(argb, 0, w, 0, 0, w, h)
        if (scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }

        // Green/red weighted luminance maximizes contrast on reflective green/gray/amber LCDs
        val lum = IntArray(w * h)
        for (i in argb.indices) {
            val c = argb[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = (0.25f * r + 0.65f * g + 0.10f * b).roundToInt().coerceIn(0, 255)
        }
        return GrayImage(w, h, lum)
    }

    fun grayImageToBitmap(gray: GrayImage): Bitmap {
        val argb = IntArray(gray.width * gray.height)
        for (i in argb.indices) {
            val v = gray.pixels[i].coerceIn(0, 255)
            argb[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return createBitmap(gray.width, gray.height).apply {
            setPixels(argb, 0, gray.width, 0, 0, gray.width, gray.height)
        }
    }

    fun binaryToOcrBitmap(binary: BinaryImage, borderPx: Int = 16): Bitmap {
        val outW = binary.width + borderPx * 2
        val outH = binary.height + borderPx * 2
        val pixels = IntArray(outW * outH) { Color.WHITE }

        for (y in 0 until binary.height) {
            val srcOff = y * binary.width
            val dstOff = (y + borderPx) * outW + borderPx
            for (x in 0 until binary.width) {
                if (binary.data[srcOff + x].toInt() != 0) {
                    pixels[dstOff + x] = Color.BLACK
                }
            }
        }
        return createBitmap(outW, outH).apply {
            setPixels(pixels, 0, outW, 0, 0, outW, outH)
        }
    }
}
