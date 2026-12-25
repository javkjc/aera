package com.zeren.aera.ui

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer

private val QrDecodeHints = mapOf(
    DecodeHintType.TRY_HARDER to true,
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
)

/**
 * Copy a CameraX Y plane into a tightly packed luminance buffer. The plane may have padded rows
 * (`rowStride` > width) and interleaved samples (`pixelStride` > 1).
 */
internal fun copyLumaPlane(
    plane: ByteBuffer,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
): ByteArray {
    require(width > 0 && height > 0) { "Invalid frame size: ${width}x$height" }
    require(pixelStride >= 1) { "pixelStride ($pixelStride) must be positive" }
    require(rowStride >= (width - 1) * pixelStride + 1) {
        "rowStride ($rowStride) is too small for $width pixels with pixelStride $pixelStride"
    }
    val luma = ByteArray(width * height)
    val source = plane.duplicate()
    val origin = source.position()
    for (row in 0 until height) {
        val rowStart = origin + row * rowStride
        for (col in 0 until width) {
            luma[row * width + col] = source.get(rowStart + col * pixelStride)
        }
    }
    return luma
}

/**
 * Decode the first QR code in a tightly packed luminance frame. This is pure JVM code: no Android
 * or CameraX types are involved, so the scanner's decoder can be tested without an emulator.
 */
internal fun decodeQrLuma(luma: ByteArray, width: Int, height: Int): String? {
    if (width <= 0 || height <= 0 || luma.size < width * height) return null
    // A bright screen or uneven lighting can confuse one binarizer but not the other.
    for (useHybrid in booleanArrayOf(true, false)) {
        val source = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
        val binary = BinaryBitmap(
            if (useHybrid) HybridBinarizer(source) else GlobalHistogramBinarizer(source),
        )
        try {
            val text = MultiFormatReader().decode(binary, QrDecodeHints).text
            if (!text.isNullOrBlank()) return text
        } catch (_: Exception) {
            // Try the next binarizer.
        }
    }
    return null
}
