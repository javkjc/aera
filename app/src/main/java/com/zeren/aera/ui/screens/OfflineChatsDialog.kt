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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.OfflineHistorySnapshot
import com.zeren.aera.data.OfflineStore
import com.zeren.aera.data.SessionRow
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import com.zeren.aera.ui.MarkdownText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OfflineChatsDialog(
    sessions: List<SessionRow>,
    store: OfflineStore,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf<SessionRow?>(null) }
    var history by remember { mutableStateOf<OfflineHistorySnapshot?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }

    fun openSession(row: SessionRow) {
        opened = row
        history = null
        error = null
        attempt += 1
    }

    androidx.compose.runtime.LaunchedEffect(opened?.id, attempt) {
        val row = opened ?: return@LaunchedEffect
        loading = true
        error = null
        try {
            val loaded = withContext(Dispatchers.IO) { store.loadHistory(row.id) }
            history = loaded
            if (loaded == null) error = "No saved messages for this chat yet."
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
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
                    if (opened != null) {
                        IconButton(onClick = {
                            opened = null
                            history = null
                            error = null
                        }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to saved chats") }
                    }
                    Column(Modifier.weight(1f).padding(start = if (opened == null) 10.dp else 0.dp)) {
                        Text(
                            opened?.title ?: "Saved chats",
                            style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (opened == null) "Read-only copies from your last connection" else "Read-only offline history",
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close saved chats") }
                }
                HorizontalDivider(color = DshPalette.Divider)
                if (opened == null) {
                    if (sessions.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No saved chats", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(sessions.sortedByDescending { it.lastActivityAt }, key = { it.id }) { row ->
                                Column(
                                    Modifier.fillMaxWidth().clickable { openSession(row) }.padding(horizontal = 16.dp, vertical = 11.dp),
                                ) {
                                    Text(
                                        row.title.ifBlank { "Untitled chat" },
                                        style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(Modifier.padding(top = 2.dp)) {
                                        row.cwd?.takeIf { it.isNotBlank() }?.let {
                                            Text(
                                                it,
                                                Modifier.weight(1f),
                                                style = DshType.Meta.copy(color = DshPalette.TextMuted, fontFamily = FontFamily.Monospace),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (row.running) {
                                            Text("last known running", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                                        }
                                    }
                                }
                                HorizontalDivider(color = DshPalette.Divider.copy(alpha = 0.5f))
                            }
                        }
                    }
                } else {
                    when {
                        loading -> Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                        error != null -> Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(error ?: "Could not read saved chat", color = DshPalette.TextMuted, style = DshType.BodySmall)
                            if (history == null && opened != null) {
                                TextButton(onClick = { attempt += 1 }) { Text("Retry") }
                            }
                        }
                        history != null -> {
                            val snapshot = history
                            if (snapshot == null || snapshot.lines.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("No saved messages for this chat yet.", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                                }
                            } else {
                                OfflineMessageList(snapshot)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineMessageList(snapshot: OfflineHistorySnapshot) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "offline-copy-note") {
            Text(
                "Saved copy · ${snapshot.lines.size} messages",
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
            )
        }
        itemsIndexed(
            snapshot.lines.sortedBy { it.seq },
            key = { index, line -> "${line.seq}|${line.role}|$index" },
        ) { _, line ->
            OfflineMessage(line)
        }
    }
}

@Composable
private fun OfflineMessage(line: ChatLine) {
    when (line.role) {
        "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
                color = DshPalette.UserBubble,
                border = androidx.compose.foundation.BorderStroke(1.dp, DshPalette.UserBubbleBorder),
                modifier = Modifier.widthIn(max = 338.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (line.images.isNotEmpty()) {
                        Text(
                            "Images: " + line.images.joinToString { it.name ?: it.attachmentId.take(12) },
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                        )
                    }
                    if (line.files.isNotEmpty()) {
                        Text(
                            "Files: " + line.files.joinToString { it.name },
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                        )
                    }
                    if (line.text.isNotBlank()) Text(line.text, style = DshType.BodySmall.copy(color = DshPalette.Text))
                }
            }
        }
        "assistant" -> if (line.text.isNotBlank()) MarkdownText(line.text)
        "reasoning" -> Surface(
            shape = RoundedCornerShape(8.dp),
            color = DshPalette.SurfaceHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(10.dp)) {
                Text("REASONING", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                if (line.text.isNotBlank()) Text(line.text, style = DshType.Meta.copy(color = DshPalette.TextSecondary))
            }
        }
        else -> {
            val body = listOfNotNull(line.text.takeIf { it.isNotBlank() }, line.detail, line.result).joinToString("\n")
            if (body.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = DshPalette.SurfaceHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(line.role.replace('_', ' ').uppercase(), style = DshType.Meta.copy(color = DshPalette.TextMuted))
                        Text(body, style = DshType.Meta.copy(color = DshPalette.TextSecondary))
                    }
                }
            }
        }
    }
}
