package com.zeren.aera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun shortDirectory(path: String?): String? {
    val cleaned = path?.trimEnd('\\', '/')?.takeIf { it.isNotBlank() } ?: return null
    val parts = cleaned.split('\\', '/').filter { it.isNotBlank() }
    return parts.takeLast(2).joinToString("/").ifBlank { null }
}

internal fun snippetPreview(raw: String): String {
    if (raw.isBlank()) return ""
    val cleaned = raw
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("!\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("[`*_#>]+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (cleaned.length > 128) cleaned.take(127).trimEnd() + "…" else cleaned
}

internal fun formatRelativeTime(atMs: Long, nowMs: Long): String {
    if (atMs <= 0L) return ""
    val diff = (nowMs - atMs).coerceAtLeast(0L)
    return when {
        diff < 60_000L -> "now"
        diff < 3_600_000L -> "${diff / 60_000L}m ago"
        diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
        diff < 2 * 86_400_000L -> "yesterday"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000L}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(atMs))
    }
}

internal fun formatRelativeShort(atMs: Long, nowMs: Long): String {
    if (atMs <= 0L) return ""
    val diff = (nowMs - atMs).coerceAtLeast(0L)
    return when {
        diff < 60_000L -> "now"
        diff < 3_600_000L -> "${diff / 60_000L}m"
        diff < 86_400_000L -> "${diff / 3_600_000L}h"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000L}d"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(atMs))
    }
}

internal fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    return when {
        seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
        seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
        else -> "${seconds}s"
    }
}

internal fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

internal fun formatTokens(value: Int): String = when {
    value >= 1_000_000 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
    value >= 1000 -> String.format(Locale.US, "%.1fk", value / 1000.0)
    else -> value.toString()
}

internal fun formatTokenCount(value: Long): String = when {
    value >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", value / 1_000_000_000.0)
    value >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
    value >= 1_000L -> String.format(Locale.US, "%.1fk", value / 1_000.0)
    else -> value.toString()
}

internal val prettyJsonCodec = Json { prettyPrint = true }

internal fun prettyJson(raw: String): String = try {
    prettyJsonCodec.encodeToString(JsonElement.serializer(), prettyJsonCodec.parseToJsonElement(raw))
} catch (t: Throwable) {
    raw
}

internal fun formatByteSize(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.1f KB", bytes / 1_000.0)
    else -> "$bytes B"
}

internal val TRANSCRIPT_VIEW_MODES = listOf("compact", "standard", "detailed", "verbose")

internal fun transcriptViewMode(value: String?): String {
    if (value.isNullOrBlank()) return "detailed"
    val raw = try {
        Json.parseToJsonElement(value).jsonObject["transcriptView"]?.jsonPrimitive?.contentOrNull
    } catch (t: Throwable) {
        null
    }
    return when (raw) {
        "compact", "standard", "detailed", "verbose" -> raw
        "normal", "expanded" -> "detailed"
        else -> "detailed"
    }
}

internal fun shortModelName(name: String): String {
    val short = name.removePrefix("deepseek-")
    return if (short.length > 24) short.take(23) + "…" else short
}

internal fun permissionLabel(value: String): String = when {
    value.isBlank() -> "permissions"
    value.contains("full", ignoreCase = true) -> "Full access"
    value.contains("read", ignoreCase = true) -> "Read only"
    value.contains("workspace", ignoreCase = true) -> "Workspace"
    else -> value
}
