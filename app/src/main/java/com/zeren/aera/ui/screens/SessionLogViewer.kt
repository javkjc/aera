package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.SessionLogEntry
import com.zeren.aera.data.parseSessionLogEntries
import com.zeren.aera.data.prettySessionLogEntry
import com.zeren.aera.data.readRootSessionLogFromExportZip
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

private val LOG_PREVIEW_FIELDS = listOf(
    "text", "message", "summary", "tool", "name", "command", "error", "status", "role",
)

internal fun sessionLogEntryPreview(entry: SessionLogEntry): String {
    val obj = runCatching { Json.parseToJsonElement(entry.raw) as? JsonObject }.getOrNull()
    if (obj != null) {
        val parts = mutableListOf<String>()
        val role = (obj["role"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val status = (obj["status"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val tool = (obj["tool"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val primary = listOf("text", "message", "summary", "command", "error")
            .firstNotNullOfOrNull { key ->
                (obj[key] as? JsonPrimitive)?.contentOrNull?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }
            }
        if (role != null && role != primary) parts.add(role)
        if (tool != null && tool != primary) parts.add(tool)
        if (status != null && status != primary) parts.add(status)
        if (primary != null) parts.add(primary)
        if (parts.isEmpty()) {
            for (key in LOG_PREVIEW_FIELDS) {
                val value = (obj[key] as? JsonPrimitive)?.contentOrNull?.replace('\n', ' ')?.trim()
                if (!value.isNullOrEmpty()) {
                    parts.add(value)
                    break
                }
            }
        }
        val joined = parts.joinToString(" · ").replace(Regex("\\s+"), " ").trim()
        if (joined.isNotEmpty()) {
            return if (joined.length > 180) joined.take(179).trimEnd() + "…" else joined
        }
    }
    return entry.raw.replace('\n', ' ').trim().take(180)
}

@Composable
internal fun SessionLogDialog(
    client: DshClient,
    sessionId: String,
    title: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<SessionLogEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var expandedLine by remember { mutableStateOf<Int?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(attempt) {
        loading = true
        error = null
        progress = null
        entries = emptyList()
        val zip = File.createTempFile("dsh-session-log-", ".zip", context.cacheDir)
        try {
            val raw = withContext(Dispatchers.IO) {
                client.downloadSessionExport(sessionId, zip) { read, total ->
                    if (total != null && total > 0L) {
                        val fraction = (read.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        scope.launch { progress = fraction }
                    }
                }
                readRootSessionLogFromExportZip(zip)
            }
            entries = parseSessionLogEntries(raw)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            zip.delete()
            loading = false
            progress = null
        }
    }

    val needle = query.trim()
    val filteredEntries = remember(entries, needle) {
        if (needle.isEmpty()) entries
        else entries.filter { entry ->
            entry.type.contains(needle, ignoreCase = true) ||
                entry.raw.contains(needle, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("Session log", style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold))
                        Text(title.ifBlank { sessionId }, style = DshType.Meta.copy(color = DshPalette.TextMuted), maxLines = 1)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close session log") }
                }
                Text(
                    when {
                        entries.isEmpty() -> "Canonical JSONL session export"
                        needle.isEmpty() -> "${entries.size} JSONL entries · tap to expand"
                        else -> "${filteredEntries.size} of ${entries.size} JSONL entries · tap to expand"
                    },
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                )
                if (!loading && error == null && entries.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DshPalette.Surface,
                        border = BorderStroke(1.dp, DshPalette.Divider),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = DshPalette.TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                            Box(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 9.dp)) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Filter by type or content",
                                        style = DshType.BodySmall.copy(color = DshPalette.TextMuted.copy(alpha = 0.75f)),
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                                    cursorBrush = SolidColor(DshPalette.Amber),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }, modifier = Modifier.size(34.dp)) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Clear filter",
                                        tint = DshPalette.TextMuted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = DshPalette.Divider)
                when {
                    loading -> Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        Text(
                            progress?.let { "Downloading session log · ${(it * 100).toInt()}%" } ?: "Preparing session log…",
                            Modifier.padding(top = 10.dp),
                            style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                        )
                    }
                    error != null -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(error ?: "Could not load session log", color = DshPalette.Danger, style = DshType.BodySmall)
                        TextButton(onClick = { attempt += 1 }) { Text("Retry") }
                    }
                    entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("This session log has no entries.", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                    }
                    filteredEntries.isEmpty() -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("No matching log entries.", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { query = "" }) { Text("Clear filter", color = DshPalette.Amber) }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(filteredEntries, key = { it.lineNumber }) { entry ->
                            val expanded = expandedLine == entry.lineNumber
                            val preview = remember(entry.lineNumber, entry.raw) { sessionLogEntryPreview(entry) }
                            Column(
                                Modifier.fillMaxWidth().clickable {
                                    expandedLine = if (expanded) null else entry.lineNumber
                                }.padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "#${entry.lineNumber}",
                                        Modifier.width(42.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextMuted, fontFamily = FontFamily.Monospace),
                                    )
                                    Text(
                                        entry.type,
                                        Modifier.weight(1f),
                                        style = DshType.BodySmall.copy(
                                            color = DshPalette.Text,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                    entry.seq?.let {
                                        Text(
                                            "seq $it",
                                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                        )
                                    }
                                }
                                if (expanded) {
                                    SelectionContainer {
                                        Text(
                                            prettySessionLogEntry(entry),
                                            Modifier.padding(top = 6.dp),
                                            style = DshType.Meta.copy(
                                                color = DshPalette.TextSecondary,
                                                fontFamily = FontFamily.Monospace,
                                                lineHeight = 17.sp,
                                            ),
                                        )
                                    }
                                } else {
                                    Text(
                                        preview,
                                        Modifier.padding(top = 2.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            HorizontalDivider(color = DshPalette.Divider.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}
