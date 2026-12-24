package com.zeren.aera.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.io.IOException
import kotlin.math.max

/** Decode a QR code from a picked screenshot entirely on-device (no image leaves the phone). */
fun decodeQrFromImage(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sample > 2200) sample *= 2
    val bitmap = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: throw IOException("Could not open the image")
    return decodeQr(bitmap)
}

private fun decodeQr(bitmap: Bitmap): String? {
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    )
    // Try both binarizers: a screenshot with UI/gradients can confuse one but not the other.
    for (useHybrid in listOf(true, false)) {
        val source = RGBLuminanceSource(width, height, pixels)
        val binary = BinaryBitmap(if (useHybrid) HybridBinarizer(source) else GlobalHistogramBinarizer(source))
        try {
            val result = MultiFormatReader().decode(binary, hints)
            if (!result.text.isNullOrBlank()) return result.text
        } catch (t: Throwable) {
            // not found with this binarizer — try the next
        }
    }
    return null
}
