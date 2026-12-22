package io.github.pringless01.ailesaglik.sync

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Decodes family-invite QR codes from a camera frame's luminance (Y) plane with ZXing.
 *
 * Replaces ML Kit Barcode Scanning, whose bundled native library added ~3-6 MB per ABI.
 * QR finder patterns are rotation invariant, so the frame does not need to be rotated upright.
 */
object QrFrameDecoder {

    private val hints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8"
    )

    /**
     * @param luminance Y-plane bytes laid out with [rowStride] bytes per row (at least
     *   `rowStride * height` bytes).
     */
    fun decode(luminance: ByteArray, rowStride: Int, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || rowStride < width) return null
        if (luminance.size < rowStride * height) return null
        val source = PlanarYUVLuminanceSource(
            luminance, rowStride, height, 0, 0, width, height, false
        )
        return try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            null
        }
    }
}
