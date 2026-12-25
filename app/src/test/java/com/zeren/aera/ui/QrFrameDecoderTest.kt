package com.zeren.aera.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class QrFrameDecoderTest {
    private val payload = "https://example.invalid/?token=fixture"
    private val size = 360

    @Test
    fun decodesQrFromLuminanceFrame() {
        val luma = qrLuma(payload)

        assertEquals(payload, decodeQrLuma(luma, size, size))
    }

    @Test
    fun decodesQrFromPaddedYPlane() {
        val luma = qrLuma(payload)
        val pixelStride = 2
        val rowStride = size * pixelStride + 48
        val plane = ByteArray(rowStride * size + size * pixelStride)
        for (row in 0 until size) {
            for (col in 0 until size) {
                plane[row * rowStride + col * pixelStride] = luma[row * size + col]
            }
        }

        val copied = copyLumaPlane(ByteBuffer.wrap(plane), size, size, rowStride, pixelStride)

        assertEquals(payload, decodeQrLuma(copied, size, size))
    }

    @Test
    fun decodesRotatedQrFromLuminanceFrame() {
        val luma = qrLuma(payload)
        val rotated = ByteArray(size * size)
        for (row in 0 until size) {
            for (col in 0 until size) {
                rotated[col * size + (size - row - 1)] = luma[row * size + col]
            }
        }

        assertEquals(payload, decodeQrLuma(rotated, size, size))
    }

    @Test
    fun blankOrTruncatedFrameReturnsNull() {
        assertNull(decodeQrLuma(ByteArray(size * size) { 255.toByte() }, size, size))
        assertNull(decodeQrLuma(ByteArray(size * size - 1), size, size))
        assertNull(decodeQrLuma(ByteArray(0), 0, 0))
    }

    private fun qrLuma(text: String): ByteArray {
        val matrix = QRCodeWriter().encode(
            text,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(EncodeHintType.MARGIN to 4),
        )
        return ByteArray(size * size) { index ->
            if (matrix[index % size, index / size]) 0.toByte() else 255.toByte()
        }
    }
}
