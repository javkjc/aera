package com.zeren.aera

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.zeren.aera.data.PromptImage
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

internal fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("DSH Mobile message", text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

internal fun prepareImage(context: Context, uri: Uri): PromptImage {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IOException("Cannot open image")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longest = max(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longest / sample > 3200) sample *= 2
    val bitmap = decodeOrientedBitmap(bytes, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: throw IOException("Cannot decode image")
    val ratio = min(1f, 1600f / max(bitmap.width, bitmap.height))
    val scaled = if (ratio < 1f) {
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
    } else {
        bitmap
    }
    val out = ByteArrayOutputStream()
    var quality = 82
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
    while (out.size() > 3_000_000 && quality > 40) {
        out.reset()
        quality -= 12
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
    }
    val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    return PromptImage("image/jpeg", base64, "image-${System.currentTimeMillis()}.jpg")
}

internal fun readExifOrientation(bytes: ByteArray): Int = runCatching {
    ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL,
    )
}.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

internal data class ExifTransform(val rotation: Int, val mirrorHorizontal: Boolean)

internal fun exifTransform(orientation: Int): ExifTransform? = when (orientation) {
    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(0, true)
    ExifInterface.ORIENTATION_ROTATE_180 -> ExifTransform(180, false)
    ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifTransform(180, true)
    ExifInterface.ORIENTATION_TRANSPOSE -> ExifTransform(90, true)
    ExifInterface.ORIENTATION_ROTATE_90 -> ExifTransform(90, false)
    ExifInterface.ORIENTATION_TRANSVERSE -> ExifTransform(270, true)
    ExifInterface.ORIENTATION_ROTATE_270 -> ExifTransform(270, false)
    else -> null
}

/** Apply the EXIF orientation matrix so portrait phone photos do not render sideways. */
internal fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val transform = exifTransform(orientation) ?: return bitmap
    val matrix = Matrix()
    if (transform.rotation != 0) matrix.setRotate(transform.rotation.toFloat())
    if (transform.mirrorHorizontal) matrix.postScale(-1f, 1f)
    return runCatching {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrDefault(bitmap)
}

internal fun decodeOrientedBitmap(bytes: ByteArray, options: BitmapFactory.Options? = null): Bitmap? {
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    return applyExifOrientation(decoded, readExifOrientation(bytes))
}

internal data class PreparedFile(val name: String, val dataBase64: String)

internal fun readPickedFile(context: Context, uri: Uri): PreparedFile {
    val resolver = context.contentResolver
    var name: String? = null
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) name = cursor.getString(index)
        }
    }
    val displayName = name?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Could not open file")
    if (bytes.size > 20_000_000) throw IOException("File too large (20 MB limit in the app)")
    return PreparedFile(displayName, Base64.encodeToString(bytes, Base64.NO_WRAP))
}

/** Save a decoded attachment as PNG; returns a visible location label or null on failure. */
internal fun saveBitmapToGallery(context: Context, bitmap: Bitmap, name: String): String? {
    val base = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_")
        .ifBlank { "attachment" }.take(80)
    val fileName = "${base}_${System.currentTimeMillis()}.png"
    val resolver = context.contentResolver
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/DSH")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create gallery item")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("Could not encode image")
                } ?: throw IOException("Could not open gallery item")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Pictures/DSH/$fileName"
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "DSH")
                .apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("Could not encode image")
            }
            file.absolutePath
        }
    } catch (t: Throwable) {
        null
    }
}
