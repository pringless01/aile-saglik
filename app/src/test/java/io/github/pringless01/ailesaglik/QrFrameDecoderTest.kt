package io.github.pringless01.ailesaglik

import com.google.common.truth.Truth.assertThat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.pringless01.ailesaglik.sync.QrFrameDecoder
import org.junit.Test

class QrFrameDecoderTest {

    private val invite =
        "saglik://join?v=1&id=0123456789abcdef0123456789abcdef&k=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=" +
            "&n=Ailem%20%C3%87ember&r=wss%3A%2F%2Fnos.lol"

    /** Renders a QR code centered in a grey frame, emulating a camera Y plane with row padding. */
    private fun frame(
        text: String,
        width: Int = 640,
        height: Int = 480,
        qrSize: Int = 300,
        rowStride: Int = width + 64,
        rotate90: Boolean = false
    ): ByteArray {
        val matrix = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, qrSize, qrSize, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
        )
        val bytes = ByteArray(rowStride * height) { 0x80.toByte() }
        val left = (width - qrSize) / 2
        val top = (height - qrSize) / 2
        for (y in 0 until qrSize) {
            for (x in 0 until qrSize) {
                val (sx, sy) = if (rotate90) (qrSize - 1 - y) to x else x to y
                val dark = matrix[sx, sy]
                bytes[(top + y) * rowStride + left + x] = if (dark) 0x10 else 0xF0.toByte()
            }
        }
        return bytes
    }

    @Test
    fun decodesInviteWithRowPadding() {
        val decoded = QrFrameDecoder.decode(frame(invite), rowStride = 704, width = 640, height = 480)
        assertThat(decoded).isEqualTo(invite)
    }

    @Test
    fun decodesRotatedQr() {
        val decoded = QrFrameDecoder.decode(
            frame(invite, rotate90 = true), rowStride = 704, width = 640, height = 480
        )
        assertThat(decoded).isEqualTo(invite)
    }

    @Test
    fun returnsNullForBlankFrame() {
        val blank = ByteArray(640 * 480) { 0x80.toByte() }
        assertThat(QrFrameDecoder.decode(blank, rowStride = 640, width = 640, height = 480)).isNull()
    }

    @Test
    fun rejectsTooSmallBuffer() {
        assertThat(QrFrameDecoder.decode(ByteArray(10), rowStride = 640, width = 640, height = 480)).isNull()
    }
}
