package io.github.pringless01.ailesaglik.ocr

import kotlin.math.abs

class GrayImage(
    val width: Int,
    val height: Int,
    val pixels: IntArray
) {
    init {
        require(width > 0 && height > 0) { "Invalid GrayImage dimensions: ${width}x$height" }
        require(pixels.size == width * height) { "Pixel buffer size mismatch" }
    }

    fun get(x: Int, y: Int): Int = pixels[y * width + x]
}

class BinaryImage(
    val width: Int,
    val height: Int,
    val data: ByteArray
) {
    init {
        require(width > 0 && height > 0) { "Invalid BinaryImage dimensions: ${width}x$height" }
        require(data.size == width * height) { "Binary buffer size mismatch" }
    }

    fun isForeground(x: Int, y: Int): Boolean = data[y * width + x].toInt() != 0
}

enum class LcdPolarity {
    DARK_ON_LIGHT,
    LIGHT_ON_DARK
}

data class LcdQualityReport(
    val sharpnessScore: Double,
    val glareRatio: Double,
    val meanLuminance: Double,
    val detectedPolarity: LcdPolarity,
    val isBlurry: Boolean,
    val hasHeavyGlare: Boolean,
    val isTooDark: Boolean
)

/**
 * Pure-Kotlin image processing pipeline for reflective and backlit 7-segment LCD screens.
 * Uses zero Android Bitmap dependencies so it runs identically on-device and in JVM unit tests.
 */
object LcdPixelPipeline {

    fun analyzeQuality(gray: GrayImage): LcdQualityReport {
        val w = gray.width
        val h = gray.height
        val pixels = gray.pixels

        // 1. Laplacian variance on interior region (sampled if image is large for speed)
        val step = if (w > 400 || h > 400) 2 else 1
        var lapSum = 0.0
        var lapSqSum = 0.0
        var lapCount = 0

        var y = step
        while (y < h - step) {
            val rowOff = y * w
            val upOff = (y - step) * w
            val downOff = (y + step) * w
            var x = step
            while (x < w - step) {
                val c = pixels[rowOff + x]
                val lap = (4 * c - pixels[rowOff + x - step] - pixels[rowOff + x + step] -
                    pixels[upOff + x] - pixels[downOff + x]).toDouble()
                lapSum += abs(lap)
                lapSqSum += lap * lap
                lapCount++
                x += step
            }
            y += step
        }

        val sharpness = if (lapCount > 0) {
            val meanLap = lapSum / lapCount
            (lapSqSum / lapCount) - (meanLap * meanLap)
        } else {
            0.0
        }

        // 2. Central 70% luminance statistics & histogram for median polarity detection
        val xStart = (w * 0.15f).toInt().coerceIn(0, w - 1)
        val xEnd = (w * 0.85f).toInt().coerceIn(xStart + 1, w)
        val yStart = (h * 0.15f).toInt().coerceIn(0, h - 1)
        val yEnd = (h * 0.85f).toInt().coerceIn(yStart + 1, h)

        val histogram = IntArray(256)
        var sumLum = 0L
        var glareCount = 0
        var total = 0

        for (cy in yStart until yEnd) {
            val off = cy * w
            for (cx in xStart until xEnd) {
                val lum = pixels[off + cx].coerceIn(0, 255)
                histogram[lum]++
                sumLum += lum
                if (lum >= 248) glareCount++
                total++
            }
        }

        val meanLum = if (total > 0) sumLum.toDouble() / total else 128.0
        val glareRatio = if (total > 0) glareCount.toDouble() / total else 0.0

        var cumulative = 0
        val medianTarget = total / 2
        var medianLum = 128
        for (i in 0..255) {
            cumulative += histogram[i]
            if (cumulative >= medianTarget) {
                medianLum = i
                break
            }
        }

        val polarity = if (medianLum < 95) LcdPolarity.LIGHT_ON_DARK else LcdPolarity.DARK_ON_LIGHT

        return LcdQualityReport(
            sharpnessScore = sharpness,
            glareRatio = glareRatio,
            meanLuminance = meanLum,
            detectedPolarity = polarity,
            isBlurry = sharpness < 18.0,
            hasHeavyGlare = glareRatio > 0.24,
            isTooDark = meanLum < 32.0
        )
    }

    /**
     * Expands low-contrast reflective LCD dynamic range using 2nd..98th percentile stretching
     * computed over the central 80% region of the image.
     */
    fun stretchContrast(gray: GrayImage): GrayImage {
        val w = gray.width
        val h = gray.height
        val pixels = gray.pixels
        val xStart = (w * 0.10f).toInt().coerceIn(0, w - 1)
        val xEnd = (w * 0.90f).toInt().coerceIn(xStart + 1, w)
        val yStart = (h * 0.10f).toInt().coerceIn(0, h - 1)
        val yEnd = (h * 0.90f).toInt().coerceIn(yStart + 1, h)

        val histogram = IntArray(256)
        var total = 0
        for (y in yStart until yEnd) {
            val rowOff = y * w
            for (x in xStart until xEnd) {
                histogram[pixels[rowOff + x].coerceIn(0, 255)]++
                total++
            }
        }
        if (total == 0) return gray

        val loTarget = (total * 0.02).toInt()
        val hiTarget = (total * 0.98).toInt()
        var cumulative = 0
        var lo = 0
        var hi = 255
        var foundLo = false
        for (i in 0..255) {
            cumulative += histogram[i]
            if (!foundLo && cumulative >= loTarget) {
                lo = i
                foundLo = true
            }
            if (cumulative >= hiTarget) {
                hi = i
                break
            }
        }

        val span = hi - lo
        if (span < 18) return gray

        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            out[i] = ((pixels[i] - lo) * 255 / span).coerceIn(0, 255)
        }
        return GrayImage(w, h, out)
    }

    /**
     * Bradley-Roth style adaptive thresholding using a 1-indexed integral image in O(W*H).
     */
    fun adaptiveThreshold(
        gray: GrayImage,
        invert: Boolean,
        windowRadius: Int = (maxOf(gray.width, gray.height) / 28).coerceIn(8, 36),
        contrastDelta: Float = 0.11f
    ): BinaryImage {
        val w = gray.width
        val h = gray.height
        val stride = w + 1
        val integral = LongArray(stride * (h + 1))

        for (y in 0 until h) {
            var rowSum = 0L
            val srcOff = y * w
            val curRow = (y + 1) * stride
            val prevRow = y * stride
            for (x in 0 until w) {
                rowSum += gray.pixels[srcOff + x].coerceIn(0, 255)
                integral[curRow + x + 1] = integral[prevRow + x + 1] + rowSum
            }
        }

        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val y1 = (y - windowRadius).coerceAtLeast(0)
            val y2 = (y + windowRadius).coerceAtMost(h - 1)
            val rowTop = y1 * stride
            val rowBot = (y2 + 1) * stride
            val outOff = y * w
            for (x in 0 until w) {
                val x1 = (x - windowRadius).coerceAtLeast(0)
                val x2 = (x + windowRadius).coerceAtMost(w - 1)
                val count = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = integral[rowBot + x2 + 1] -
                    integral[rowTop + x2 + 1] -
                    integral[rowBot + x1] +
                    integral[rowTop + x1]
                val localMean = sum.toFloat() / count.toFloat()
                val lum = gray.pixels[outOff + x].toFloat()

                val isFg = if (!invert) {
                    lum < localMean * (1f - contrastDelta) - 4f
                } else {
                    lum > localMean * (1f + contrastDelta) + 8f
                }
                if (isFg) {
                    out[outOff + x] = 1
                }
            }
        }
        return BinaryImage(w, h, out)
    }

    /**
     * Separable rectangular morphological closing (dilate H -> dilate V -> erode H -> erode V)
     * to bridge small physical gaps between 7-segment LCD bars without merging neighboring digits.
     */
    fun morphologicalClose(
        binary: BinaryImage,
        radiusX: Int = (binary.width / 360).coerceIn(1, 3),
        radiusY: Int = (binary.height / 220).coerceIn(1, 4)
    ): BinaryImage {
        if (radiusX <= 0 && radiusY <= 0) return binary
        val dilH = dilateHorizontal(binary.data, binary.width, binary.height, radiusX)
        val dilV = dilateVertical(dilH, binary.width, binary.height, radiusY)
        val eroH = erodeHorizontal(dilV, binary.width, binary.height, radiusX)
        val eroV = erodeVertical(eroH, binary.width, binary.height, radiusY)
        return BinaryImage(binary.width, binary.height, eroV)
    }

    /**
     * Detects a distinct high-contrast rectangular LCD sub-region inside a wider bezel photo
     * using horizontal/vertical gradient energy projections.
     */
    fun detectInnerLcdSubRegion(gray: GrayImage): GrayImage? {
        val w = gray.width
        val h = gray.height
        if (w < 60 || h < 60) return null

        val rowEnergy = DoubleArray(h)
        val colEnergy = DoubleArray(w)

        for (y in 1 until h - 1) {
            val rowOff = y * w
            val upOff = (y - 1) * w
            val downOff = (y + 1) * w
            for (x in 1 until w - 1) {
                val gx = abs(gray.pixels[rowOff + x + 1] - gray.pixels[rowOff + x - 1])
                val gy = abs(gray.pixels[downOff + x] - gray.pixels[upOff + x])
                val e = (gx + gy).toDouble()
                rowEnergy[y] += e
                colEnergy[x] += e
            }
        }

        val maxRow = rowEnergy.maxOrNull() ?: return null
        val maxCol = colEnergy.maxOrNull() ?: return null
        if (maxRow <= 0.0 || maxCol <= 0.0) return null

        val rowThreshold = maxRow * 0.25
        val colThreshold = maxCol * 0.25

        val top = rowEnergy.indexOfFirst { it >= rowThreshold }.takeIf { it >= 0 } ?: return null
        val bottom = rowEnergy.indexOfLast { it >= rowThreshold }.takeIf { it > top } ?: return null
        val left = colEnergy.indexOfFirst { it >= colThreshold }.takeIf { it >= 0 } ?: return null
        val right = colEnergy.indexOfLast { it >= colThreshold }.takeIf { it > left } ?: return null

        val padX = ((right - left) * 0.06f).toInt()
        val padY = ((bottom - top) * 0.06f).toInt()
        val cl = (left - padX).coerceAtLeast(0)
        val ct = (top - padY).coerceAtLeast(0)
        val cr = (right + padX).coerceAtMost(w - 1)
        val cb = (bottom + padY).coerceAtMost(h - 1)

        val subW = cr - cl + 1
        val subH = cb - ct + 1
        val areaRatio = (subW.toDouble() * subH.toDouble()) / (w.toDouble() * h.toDouble())
        if (areaRatio !in 0.20..0.80 || subW < 32 || subH < 32) return null

        val cropped = IntArray(subW * subH)
        for (sy in 0 until subH) {
            System.arraycopy(gray.pixels, (ct + sy) * w + cl, cropped, sy * subW, subW)
        }
        return GrayImage(subW, subH, cropped)
    }

    private fun dilateHorizontal(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return src
        val dst = ByteArray(w * h)
        for (y in 0 until h) {
            val off = y * w
            for (x in 0 until w) {
                val x1 = (x - r).coerceAtLeast(0)
                val x2 = (x + r).coerceAtMost(w - 1)
                var hit: Byte = 0
                for (k in x1..x2) {
                    if (src[off + k].toInt() != 0) {
                        hit = 1
                        break
                    }
                }
                dst[off + x] = hit
            }
        }
        return dst
    }

    private fun dilateVertical(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return src
        val dst = ByteArray(w * h)
        for (y in 0 until h) {
            val y1 = (y - r).coerceAtLeast(0)
            val y2 = (y + r).coerceAtMost(h - 1)
            val dstOff = y * w
            for (x in 0 until w) {
                var hit: Byte = 0
                for (k in y1..y2) {
                    if (src[k * w + x].toInt() != 0) {
                        hit = 1
                        break
                    }
                }
                dst[dstOff + x] = hit
            }
        }
        return dst
    }

    private fun erodeHorizontal(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return src
        val dst = ByteArray(w * h)
        for (y in 0 until h) {
            val off = y * w
            for (x in 0 until w) {
                val x1 = (x - r).coerceAtLeast(0)
                val x2 = (x + r).coerceAtMost(w - 1)
                var allSet: Byte = 1
                for (k in x1..x2) {
                    if (src[off + k].toInt() == 0) {
                        allSet = 0
                        break
                    }
                }
                dst[off + x] = allSet
            }
        }
        return dst
    }

    private fun erodeVertical(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return src
        val dst = ByteArray(w * h)
        for (y in 0 until h) {
            val y1 = (y - r).coerceAtLeast(0)
            val y2 = (y + r).coerceAtMost(h - 1)
            val dstOff = y * w
            for (x in 0 until w) {
                var allSet: Byte = 1
                for (k in y1..y2) {
                    if (src[k * w + x].toInt() == 0) {
                        allSet = 0
                        break
                    }
                }
                dst[dstOff + x] = allSet
            }
        }
        return dst
    }
}
