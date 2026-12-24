package com.zeren.aera.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val url: String,
    val sha256: String,
)

fun isUpdateNewer(currentVersionCode: Int, info: UpdateInfo?): Boolean =
    info != null && info.versionCode > currentVersionCode

/** Read a latest.json served anywhere the phone can reach (user-configured URL). */
fun fetchLatestUpdate(manifestUrl: String): UpdateInfo? {
    val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    val request = Request.Builder().url(manifestUrl.trim()).build()
    client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val text = response.body?.string() ?: return null
        val obj = Json.parseToJsonElement(text).jsonObject
        val versionCode = obj["versionCode"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return null
        val url = obj["url"]?.jsonPrimitive?.contentOrNull ?: return null
        val sha256 = obj["sha256"]?.jsonPrimitive?.contentOrNull ?: return null
        return UpdateInfo(
            versionCode = versionCode,
            versionName = obj["versionName"]?.jsonPrimitive?.contentOrNull ?: versionCode.toString(),
            url = url,
            sha256 = sha256,
        )
    }
}

fun currentVersionCode(context: Context): Int {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
}

fun updateApkFile(context: Context): File =
    File(File(context.cacheDir, "updates").apply { mkdirs() }, "dsh-mobile-update.apk")

/** Download the APK, check its SHA-256, and return the ready-to-install file. */
fun downloadUpdate(info: UpdateInfo, destination: File): File {
    val temp = File(destination.parentFile, destination.name + ".tmp")
    val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    client.newCall(Request.Builder().url(info.url).build()).execute().use { response ->
        if (!response.isSuccessful) throw IOException("Download failed: HTTP ${response.code}")
        val body = response.body ?: throw IOException("Download returned an empty body")
        temp.outputStream().use { out -> body.byteStream().use { it.copyTo(out) } }
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(temp.readBytes())
        .joinToString("") { "%02x".format(it) }
    if (!digest.equals(info.sha256, ignoreCase = true)) {
        temp.delete()
        throw IOException("SHA-256 mismatch — download discarded")
    }
    if (destination.exists()) destination.delete()
    if (!temp.renameTo(destination)) throw IOException("Could not move the downloaded APK")
    return destination
}

fun canInstallPackages(context: Context): Boolean =
    Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

fun requestInstallPermission(context: Context) {
    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

fun launchApkInstaller(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
