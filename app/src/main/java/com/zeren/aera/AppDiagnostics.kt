package com.zeren.aera

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Local, redacted crash log + diagnostics clipboard. Never uploads anything. */
internal object AppDiagnostics {
    private const val CRASH_FILE = "last-crash.txt"
    @Volatile private var installed = false

    fun installCrashHandler(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrash(app, thread, throwable)
            } catch (_: Throwable) {
                // A diagnostics failure must never replace the original crash.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun stamp(ms: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    internal fun redact(input: String): String {
        var out = input
        out = Regex("(?im)^(authorization|cookie|set-cookie|cf-access-client-secret|x-api-key)\\s*:.*$").replace(out) {
            "${it.groupValues[1]}: [REDACTED]"
        }
        out = Regex("(?i)(cf-access-client-secret|x-api-key)\\s*:\\s*[^\\s,\"';<>]+").replace(out) {
            "${it.groupValues[1]}: [REDACTED]"
        }
        out = Regex("(?i)(token|api[_-]?key|password|secret)\\s*([:=])\\s*[^\\s&\"'<>]+").replace(out) {
            "${it.groupValues[1]}${it.groupValues[2]}[REDACTED]"
        }
        out = Regex("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+").replace(out, "Bearer [REDACTED]")
        out = Regex("\\bsk-[A-Za-z0-9_-]{12,}").replace(out, "sk-[REDACTED]")
        out = Regex("(?i)(https?://[^\\s?]+)\\?[^\\s]+").replace(out, "$1?[REDACTED]")
        out = Regex("""(?i)([A-Z]:\\Users\\)[^\\\s]+""").replace(out) {
            "${it.groupValues[1]}<redacted>"
        }
        out = Regex("(?i)(/(?:Users|home)/)[^/\\s]+").replace(out, "$1<redacted>")
        return out
    }

    private fun crashText(context: Context, thread: Thread, throwable: Throwable): String = buildString {
        appendLine("DSH Mobile crash log")
        appendLine("time=${stamp()}")
        appendLine("version=${context.packageManager.getPackageInfo(context.packageName, 0).versionName}")
        appendLine("thread=${thread.name}")
        appendLine("exception=${throwable.javaClass.name}")
        appendLine(throwable.stackTraceToString().trimEnd())
    }

    fun writeCrash(context: Context, thread: Thread, throwable: Throwable) {
        File(context.filesDir, CRASH_FILE).writeText(redact(crashText(context, thread, throwable)))
    }

    fun readCrash(context: Context): String? =
        File(context.filesDir, CRASH_FILE).takeIf { it.isFile }?.readText()

    fun crashModifiedAt(context: Context): Long? =
        File(context.filesDir, CRASH_FILE).takeIf { it.isFile }?.lastModified()

    fun clearCrash(context: Context) {
        File(context.filesDir, CRASH_FILE).delete()
    }

    @Suppress("DEPRECATION")
    fun diagnosticsText(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        return buildString {
            appendLine("DSH Mobile diagnostics")
            appendLine("generated=${stamp()}")
            appendLine("versionName=${info.versionName}")
            appendLine("versionCode=$code")
            appendLine("android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("device=${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("last-crash=${readCrash(context)?.let { "present" } ?: "none"}")
            readCrash(context)?.let { crash ->
                appendLine("--- last-crash.txt ---")
                appendLine(crash)
            }
        }
    }

    fun copyDiagnostics(context: Context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DSH Mobile diagnostics", diagnosticsText(context)))
    }
}
