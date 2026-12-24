package com.zeren.aera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import java.io.File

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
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
                    if (entries.isEmpty()) "Canonical JSONL session export" else "${entries.size} JSONL entries · tap to expand",
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                )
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
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(entries, key = { it.lineNumber }) { entry ->
                            val expanded = expandedLine == entry.lineNumber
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
                                        entry.raw.replace('\n', ' ').take(180),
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
