package io.github.pringless01.ailesaglik.ocr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin ssocr-inspired 7-segment LCD digit & number line recognizer.
 * Handles physical segment gaps, upright and right-slanted digits, narrow '1',
 * hooked '7', solid icon rejection, and decimal dot detection.
 */
object SevenSegmentRecognizer {

    private data class Blob(
        var minX: Int,
        var minY: Int,
        var maxX: Int,
        var maxY: Int,
        var area: Int
    ) {
        val width: Int get() = maxX - minX + 1
        val height: Int get() = maxY - minY + 1
        val centerX: Float get() = (minX + maxX) / 2f
        val centerY: Float get() = (minY + maxY) / 2f
        val aspect: Float get() = width.toFloat() / height.coerceAtLeast(1).toFloat()
    }

    private data class RecognizedDigit(
        val char: Char,
        val confidence: Float,
        val blob: Blob
    )

    private class SegmentTemplate(
        val digit: Char,
        val pattern: FloatArray // [a, b, c, d, e, f, g]
    )

    private val TEMPLATES = listOf(
        SegmentTemplate('0', floatArrayOf(1f, 1f, 1f, 1f, 1f, 1f, 0f)),
        SegmentTemplate('1', floatArrayOf(0f, 1f, 1f, 0f, 0f, 0f, 0f)),
        SegmentTemplate('1', floatArrayOf(0f, 0f, 0f, 0f, 1f, 1f, 0f)),
        SegmentTemplate('2', floatArrayOf(1f, 1f, 0f, 1f, 1f, 0f, 1f)),
        SegmentTemplate('3', floatArrayOf(1f, 1f, 1f, 1f, 0f, 0f, 1f)),
        SegmentTemplate('4', floatArrayOf(0f, 1f, 1f, 0f, 0f, 1f, 1f)),
        SegmentTemplate('5', floatArrayOf(1f, 0f, 1f, 1f, 0f, 1f, 1f)),
        SegmentTemplate('6', floatArrayOf(1f, 0f, 1f, 1f, 1f, 1f, 1f)),
        SegmentTemplate('6', floatArrayOf(0f, 0f, 1f, 1f, 1f, 1f, 1f)),
        SegmentTemplate('7', floatArrayOf(1f, 1f, 1f, 0f, 0f, 0f, 0f)),
        SegmentTemplate('7', floatArrayOf(1f, 1f, 1f, 0f, 0f, 1f, 0f)), // Hooked 7 on Omron/Japanese LCDs
        SegmentTemplate('8', floatArrayOf(1f, 1f, 1f, 1f, 1f, 1f, 1f)),
        SegmentTemplate('9', floatArrayOf(1f, 1f, 1f, 1f, 0f, 1f, 1f)),
        SegmentTemplate('9', floatArrayOf(1f, 1f, 1f, 0f, 0f, 1f, 1f))
    )

    private val SHEAR_FACTORS = floatArrayOf(0.0f, 0.12f)

    fun recognize(binary: BinaryImage): List<OcrTextBlock> {
        val rawBlobs = extractConnectedComponents(binary)
        if (rawBlobs.isEmpty()) return emptyList()

        // Separate tiny dot candidates before filtering main digit components
        val nonFrameBlobs = rawBlobs.filterNot {
            it.width > binary.width * 0.75f || it.height > binary.height * 0.85f
        }
        val maxBlobHeight = nonFrameBlobs.maxOfOrNull { it.height } ?: return emptyList()
        val minDigitHeight = max(14, binary.height / 16)
        val minFragmentHeight = max(6, minDigitHeight / 3)
        val maxDotSide = (maxBlobHeight * 0.25f).toInt().coerceAtLeast(3)
        val dotCandidates = mutableListOf<Blob>()
        val mainBlobs = mutableListOf<Blob>()

        for (blob in nonFrameBlobs) {
            val fill = blob.area.toFloat() / (blob.width * blob.height).coerceAtLeast(1).toFloat()
            val looksLikeDot = blob.area >= 4 &&
                blob.height in 2..maxDotSide &&
                blob.width <= maxDotSide &&
                blob.aspect in 0.45f..2.2f &&
                fill >= 0.38f
            if (looksLikeDot) {
                dotCandidates.add(blob)
                continue
            }
            if (blob.area < 8 || blob.height < minFragmentHeight) {
                continue
            }
            mainBlobs.add(blob)
        }

        if (mainBlobs.isEmpty()) return emptyList()

        // Merge vertically fragmented 7-segment halves without collapsing separate display rows
        val mergedBlobs = mergeVerticalFragments(binary, mainBlobs, minDigitHeight)

        // Classify each candidate blob as a 7-segment digit
        val digits = mergedBlobs.mapNotNull { blob ->
            val match = classifyDigit(binary, blob, minDigitHeight) ?: return@mapNotNull null
            RecognizedDigit(match.first, match.second, blob)
        }

        if (digits.isEmpty()) return emptyList()

        return groupIntoLineBlocks(digits, dotCandidates)
    }

    private fun extractConnectedComponents(binary: BinaryImage): List<Blob> {
        val w = binary.width
        val h = binary.height
        val data = binary.data
        val visited = BooleanArray(w * h)
        val blobs = mutableListOf<Blob>()

        // Iterative DFS stack using primitive IntArray to avoid StackOverflowError and boxing
        val stack = IntArray(min(w * h, 65_536))
        var dynStack: IntArray = stack

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val startIdx = rowOff + x
                if (data[startIdx].toInt() == 0 || visited[startIdx]) continue

                var top = 0
                visited[startIdx] = true
                dynStack[top++] = startIdx

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                var area = 0

                while (top > 0) {
                    val idx = dynStack[--top]
                    val cy = idx / w
                    val cx = idx - cy * w
                    area++
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    val nyStart = max(0, cy - 1)
                    val nyEnd = min(h - 1, cy + 1)
                    val nxStart = max(0, cx - 1)
                    val nxEnd = min(w - 1, cx + 1)

                    for (ny in nyStart..nyEnd) {
                        val nRow = ny * w
                        for (nx in nxStart..nxEnd) {
                            val nIdx = nRow + nx
                            if (data[nIdx].toInt() != 0 && !visited[nIdx]) {
                                visited[nIdx] = true
                                if (top >= dynStack.size) {
                                    dynStack = dynStack.copyOf(dynStack.size * 2)
                                }
                                dynStack[top++] = nIdx
                            }
                        }
                    }
                }

                if (area >= 4) {
                    blobs.add(Blob(minX, minY, maxX, maxY, area))
                }
            }
        }
        return blobs
    }

    private fun mergeVerticalFragments(
        binary: BinaryImage,
        initial: List<Blob>,
        minDigitHeight: Int
    ): List<Blob> {
        val working = initial.map { it.copy() }.toMutableList()
        val maxRefHeight = working
            .filter { it.aspect in 0.36f..0.88f }
            .maxOfOrNull { it.height }
            ?: working.maxOfOrNull { it.height }
            ?: return working

        var mergedAny = true
        while (mergedAny) {
            mergedAny = false
            outer@ for (i in working.indices) {
                val a = working[i]
                for (j in (i + 1) until working.size) {
                    val b = working[j]
                    val upper = if (a.centerY <= b.centerY) a else b
                    val lower = if (a.centerY <= b.centerY) b else a

                    val gapY = lower.minY - upper.maxY
                    val minH = min(upper.height, lower.height)
                    val maxW = max(upper.width, lower.width)
                    val maxAllowedGap = max(6, (minH * 0.38f).roundToInt())
                    if (gapY < -(minH * 0.20f).roundToInt() || gapY > maxAllowedGap) continue

                    val tolX = maxOf(4, (maxW * 0.25f).roundToInt(), (minH * 0.18f).roundToInt())
                    val lowerInUpper = lower.minX >= upper.minX - tolX && lower.maxX <= upper.maxX + tolX
                    val upperInLower = upper.minX >= lower.minX - tolX && upper.maxX <= lower.maxX + tolX
                    if (!lowerInUpper && !upperInLower) continue

                    val combMinX = min(upper.minX, lower.minX)
                    val combMaxX = max(upper.maxX, lower.maxX)
                    val combMinY = min(upper.minY, lower.minY)
                    val combMaxY = max(upper.maxY, lower.maxY)
                    val combW = combMaxX - combMinX + 1
                    val combH = combMaxY - combMinY + 1
                    val combAspect = combW.toFloat() / combH.coerceAtLeast(1).toFloat()

                    if (combAspect > 0.90f || combH > (maxRefHeight * 1.18f).roundToInt() || combH > binary.height * 0.72f) continue

                    val upperIsFullDigit = upper.height >= maxRefHeight * 0.70f &&
                        (classifyDigit(binary, upper, minDigitHeight)?.second ?: 0f) >= 0.78f
                    val lowerIsFullDigit = lower.height >= maxRefHeight * 0.70f &&
                        (classifyDigit(binary, lower, minDigitHeight)?.second ?: 0f) >= 0.78f
                    if (upperIsFullDigit || lowerIsFullDigit) continue

                    // Merge lower into upper
                    upper.minX = combMinX
                    upper.minY = combMinY
                    upper.maxX = combMaxX
                    upper.maxY = combMaxY
                    upper.area += lower.area
                    working.removeAt(j)
                    mergedAny = true
                    break@outer
                }
            }
        }
        return working
    }

    private fun classifyDigit(
        binary: BinaryImage,
        blob: Blob,
        minDigitHeight: Int
    ): Pair<Char, Float>? {
        val h = blob.height
        val w = blob.width
        if (h < minDigitHeight) return null

        val aspect = blob.aspect
        if (aspect !in 0.10f..0.92f) return null

        // Narrow digit '1' fast path (continuous or split vertical bar)
        if (aspect < 0.34f) {
            val fillDensity = blob.area.toFloat() / (w * h).coerceAtLeast(1).toFloat()
            if (fillDensity >= 0.42f) {
                return '1' to 0.88f
            }
        }

        var bestDigit = ' '
        var bestScore = -1f

        for (shear in SHEAR_FACTORS) {
            // Reject solid icons/blotches (heart, battery, cuff symbol) by sampling interior holes
            val upperHole = sampleZoneDensity(binary, blob, 0.33f, 0.67f, 0.21f, 0.38f, shear)
            val lowerHole = sampleZoneDensity(binary, blob, 0.33f, 0.67f, 0.62f, 0.79f, shear)
            if (upperHole > 0.55f && lowerHole > 0.55f) continue

            val vec = floatArrayOf(
                sampleZoneDensity(binary, blob, 0.22f, 0.78f, 0.00f, 0.18f, shear), // a: top
                sampleZoneDensity(binary, blob, 0.70f, 1.00f, 0.14f, 0.47f, shear), // b: top-right
                sampleZoneDensity(binary, blob, 0.70f, 1.00f, 0.53f, 0.86f, shear), // c: bottom-right
                sampleZoneDensity(binary, blob, 0.22f, 0.78f, 0.82f, 1.00f, shear), // d: bottom
                sampleZoneDensity(binary, blob, 0.00f, 0.30f, 0.53f, 0.86f, shear), // e: bottom-left
                sampleZoneDensity(binary, blob, 0.00f, 0.30f, 0.14f, 0.47f, shear), // f: top-left
                sampleZoneDensity(binary, blob, 0.22f, 0.78f, 0.41f, 0.59f, shear)  // g: middle
            )

            // Normalize relative to active segment strength (handles thin or slightly faded LCD bars)
            val maxActive = vec.maxOrNull() ?: 0f
            if (maxActive < 0.25f) continue
            val normalized = FloatArray(7) { idx ->
                val v = vec[idx] / maxActive
                when {
                    v >= 0.42f -> 1f
                    v <= 0.22f -> 0f
                    else -> (v - 0.22f) / 0.20f
                }
            }

            // Guard against spurious narrow blobs being mistaken for '0'/'8'
            if (aspect < 0.36f && (normalized[1] > 0.5f && normalized[2] > 0.5f)) {
                val leftEnergy = (normalized[4] + normalized[5]) / 2f
                if (leftEnergy < 0.3f) {
                    if (0.85f > bestScore) {
                        bestDigit = '1'
                        bestScore = 0.85f
                    }
                    continue
                }
            }

            for (template in TEMPLATES) {
                var sumMatch = 0f
                for (i in 0..6) {
                    sumMatch += 1f - abs(normalized[i] - template.pattern[i])
                }
                val score = sumMatch / 7f
                if (score > bestScore) {
                    bestScore = score
                    bestDigit = template.digit
                }
            }
        }

        return if (bestScore >= 0.72f && bestDigit != ' ') {
            bestDigit to bestScore
        } else {
            null
        }
    }

    private fun sampleZoneDensity(
        binary: BinaryImage,
        blob: Blob,
        x0Frac: Float,
        x1Frac: Float,
        y0Frac: Float,
        y1Frac: Float,
        shear: Float
    ): Float {
        val w = blob.width
        val h = blob.height
        val xStart = blob.minX + (w * x0Frac).toInt()
        val xEnd = (blob.minX + (w * x1Frac).roundToInt()).coerceAtMost(blob.maxX + 1)
        val yStart = blob.minY + (h * y0Frac).toInt()
        val yEnd = (blob.minY + (h * y1Frac).roundToInt()).coerceAtMost(blob.maxY + 1)
        if (xEnd <= xStart || yEnd <= yStart) return 0f

        val centerY = blob.centerY
        var fg = 0
        var total = 0

        for (y in yStart until yEnd) {
            val rowShift = (shear * (centerY - y)).roundToInt()
            for (x in xStart until xEnd) {
                val sx = (x + rowShift).coerceIn(0, binary.width - 1)
                if (binary.isForeground(sx, y)) {
                    fg++
                }
                total++
            }
        }
        return if (total > 0) fg.toFloat() / total.toFloat() else 0f
    }

    private fun groupIntoLineBlocks(
        digits: List<RecognizedDigit>,
        dotCandidates: List<Blob>
    ): List<OcrTextBlock> {
        val sortedByY = digits.sortedBy { it.blob.centerY }
        val rows = mutableListOf<MutableList<RecognizedDigit>>()

        for (d in sortedByY) {
            val targetRow = rows.firstOrNull { row ->
                val avgY = row.map { it.blob.centerY }.average().toFloat()
                val avgH = row.map { it.blob.height }.average().toFloat()
                val ratio = d.blob.height.toFloat() / avgH.coerceAtLeast(1f)
                abs(d.blob.centerY - avgY) <= avgH * 0.38f && ratio in 0.60f..1.65f
            }
            if (targetRow != null) {
                targetRow.add(d)
            } else {
                rows.add(mutableListOf(d))
            }
        }

        val blocks = mutableListOf<OcrTextBlock>()
        for (row in rows) {
            val byX = row.sortedBy { it.blob.minX }
            val groups = mutableListOf<MutableList<RecognizedDigit>>()
            for (d in byX) {
                val current = groups.lastOrNull()
                if (current == null) {
                    groups.add(mutableListOf(d))
                } else {
                    val prev = current.last()
                    val avgH = max(prev.blob.height, d.blob.height).toFloat()
                    val gapX = d.blob.minX - prev.blob.maxX
                    if (gapX <= avgH * 0.95f) {
                        current.add(d)
                    } else {
                        groups.add(mutableListOf(d))
                    }
                }
            }

            for (group in groups) {
                val avgH = group.map { it.blob.height }.average().toFloat()
                val baselineMaxY = group.maxOf { it.blob.maxY }.toFloat()
                val sb = StringBuilder()
                for (idx in group.indices) {
                    sb.append(group[idx].char)
                    if (idx < group.size - 1) {
                        val left = group[idx].blob
                        val right = group[idx + 1].blob
                        val hasDecimalDot = dotCandidates.any { dot ->
                            val dotH = dot.height.toFloat()
                            val dotInHeightRange = dotH in (avgH * 0.08f)..(avgH * 0.32f)
                            val dotAspectOk = dot.aspect in 0.45f..2.0f
                            val dotBetweenX = dot.centerX in (left.maxX - avgH * 0.1f)..(right.minX + avgH * 0.1f)
                            val dotNearBaseline = dot.centerY in (baselineMaxY - avgH * 0.35f)..(baselineMaxY + avgH * 0.10f)
                            dotInHeightRange && dotAspectOk && dotBetweenX && dotNearBaseline
                        }
                        if (hasDecimalDot) {
                            sb.append('.')
                        }
                    }
                }

                val minX = group.minOf { it.blob.minX }.toFloat()
                val maxX = group.maxOf { it.blob.maxX }.toFloat()
                val minY = group.minOf { it.blob.minY }.toFloat()
                val maxY = group.maxOf { it.blob.maxY }.toFloat()

                blocks.add(
                    OcrTextBlock(
                        text = sb.toString(),
                        centerY = (minY + maxY) / 2f,
                        centerX = (minX + maxX) / 2f,
                        height = (maxY - minY + 1f),
                        width = (maxX - minX + 1f),
                        source = OcrSource.SEVEN_SEGMENT
                    )
                )
            }
        }
        return blocks
    }
}
