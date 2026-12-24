package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.parseSessionProjectionValues
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionsScreen(
    client: DshClient,
    sessions: List<SessionRow>,
    onOpen: (SessionRow) -> Unit,
    onRefresh: () -> Unit,
    busy: Boolean,
    onSettings: () -> Unit,
    onOpenDrawer: () -> Unit,
    connection: MuxStatus,
    onRetry: () -> Unit,
    onReauth: () -> Unit,
    onNewChat: () -> Unit,
    archivedSessions: List<SessionRow> = emptyList(),
    onUnarchive: (SessionRow) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var runningOnly by remember { mutableStateOf(false) }
    var showArchived by remember { mutableStateOf(false) }
    var snippets by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    var pinnedIds by remember { mutableStateOf(prefs.pinnedSessionIds) }

    fun togglePin(id: String) {
        val next = if (id in pinnedIds) pinnedIds - id else pinnedIds + id
        pinnedIds = next
        prefs.pinnedSessionIds = next
    }

    LaunchedEffect(sessions.map { it.id to it.lastActivityAt }) {
        for (row in sessions.filter { it.id !in snippets }.take(40)) {
            try {
                val values = withContext(Dispatchers.IO) { client.sessionProjections(row.id) }
                    ?: continue
                val last = parseSessionProjectionValues(values).turnOutline.lastOrNull()
                val raw = last?.response?.takeIf { it.isNotBlank() } ?: last?.prompt.orEmpty()
                val preview = snippetPreview(raw)
                if (preview.isNotBlank()) snippets = snippets + (row.id to preview)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // A missing preview must never block the session list.
            }
        }
    }

    val now = System.currentTimeMillis()
    val needle = query.trim()
    val baseSessions = if (showArchived) archivedSessions else sessions
    val filteredSessions = if (runningOnly) baseSessions.filter { it.running } else baseSessions
    val shownSessions = if (needle.isEmpty()) filteredSessions else filteredSessions.filter { row ->
        row.title.contains(needle, ignoreCase = true) ||
            row.cwd?.contains(needle, ignoreCase = true) == true ||
            snippets[row.id]?.contains(needle, ignoreCase = true) == true
    }
    val pinnedSessions = if (showArchived) emptyList() else shownSessions.filter { it.id in pinnedIds }
    val unpinnedSessions = if (showArchived) shownSessions else shownSessions.filterNot { it.id in pinnedIds }
    val sessionsBySection = unpinnedSessions.groupBy { sessionSectionLabel(it.lastActivityAt, now) }
    val sections = listOf("Today", "Yesterday", "This week", "Earlier")
        .mapNotNull { label -> sessionsBySection[label]?.let { label to it } }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(44.dp)) {
                Icon(
                    Icons.Filled.Menu,
                    contentDescription = "Open sidebar",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f).padding(start = 2.dp)) {
                Text("Chats", style = DshType.ScreenTitle.copy(color = DshPalette.Text))
                Text(
                    "${client.link.host} · ${if (sessions.size == 1) "1 session" else "${sessions.size} sessions"}",
                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                )
            }
            IconButton(onClick = onRefresh, enabled = !busy) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = "Refresh sessions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onNewChat,
                modifier = Modifier.size(44.dp).background(DshPalette.AmberContainer, CircleShape),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "New session", tint = DshPalette.Text)
            }
        }
        ConnectionPill(
            status = connection,
            onRetry = onRetry,
            onReauth = onReauth,
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DshPalette.Surface,
            border = BorderStroke(1.dp, DshPalette.Divider),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = DshPalette.TextMuted,
                    modifier = Modifier.size(17.dp),
                )
                Box(Modifier.weight(1f).padding(horizontal = 10.dp).padding(vertical = 11.dp)) {
                    if (query.isEmpty()) {
                        Text(
                            "Search chats",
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
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = DshPalette.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SessionFilterChip("All", selected = !runningOnly && !showArchived) {
                runningOnly = false
                showArchived = false
            }
            Spacer(Modifier.width(7.dp))
            SessionFilterChip("Running", selected = runningOnly) {
                runningOnly = true
                showArchived = false
            }
            Spacer(Modifier.width(7.dp))
            SessionFilterChip("Archived", selected = showArchived) {
                showArchived = true
                runningOnly = false
            }
            Spacer(Modifier.weight(1f))
            if (needle.isNotEmpty() || runningOnly) {
                Text(
                    "${shownSessions.size} found",
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PullToRefreshBox(
                isRefreshing = busy,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
            when {
                baseSessions.isEmpty() && busy -> SessionListSkeleton()
                baseSessions.isEmpty() -> SessionsEmptyState(
                    title = if (showArchived) "No archived chats" else "No chats yet",
                    body = if (showArchived) {
                        "Chats you archive will appear here, ready to restore."
                    } else {
                        "Start a conversation and it will appear here."
                    },
                    actionLabel = if (showArchived) "Show all chats" else "New chat",
                    onAction = { if (showArchived) showArchived = false else onNewChat() },
                )
                shownSessions.isEmpty() -> SessionsEmptyState(
                    title = "No chats found",
                    body = if (needle.isNotEmpty()) {
                        "Nothing matches “$needle”. Try another title, folder, or message text."
                    } else {
                        "No running chats right now."
                    },
                    actionLabel = when {
                        needle.isNotEmpty() -> "Clear search"
                        runningOnly -> "Show all chats"
                        else -> "New chat"
                    },
                    onAction = {
                        if (needle.isNotEmpty()) query = ""
                        if (runningOnly) runningOnly = false
                    },
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                ) {
                    if (pinnedSessions.isNotEmpty()) {
                        item(key = "section-pinned") {
                            SessionSectionHeader("Pinned", pinnedSessions.size)
                        }
                        items(pinnedSessions, key = { it.id }) { row ->
                            Box(Modifier.animateItem()) {
                                SessionFlatRow(
                                    row = row,
                                    snippet = snippets[row.id],
                                    now = now,
                                    onClick = { onOpen(row) },
                                    pinned = true,
                                    onTogglePin = { togglePin(row.id) },
                                )
                            }
                        }
                    }
                    sections.forEach { (label, rows) ->
                        item(key = "section-$label") {
                            SessionSectionHeader(label, rows.size)
                        }
                        items(rows, key = { it.id }) { row ->
                            Box(Modifier.animateItem()) {
                                SessionFlatRow(
                                    row = row,
                                    snippet = snippets[row.id],
                                    now = now,
                                    onClick = { onOpen(row) },
                                    pinned = !showArchived && row.id in pinnedIds,
                                    onTogglePin = if (showArchived) null else ({ togglePin(row.id) }),
                                    onRestore = if (showArchived) ({ onUnarchive(row) }) else null,
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SessionFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50.dp)
    Surface(
        shape = shape,
        color = if (selected) DshPalette.AmberContainer else DshPalette.Surface,
        border = if (selected) null else BorderStroke(1.dp, DshPalette.Divider),
                modifier = Modifier.clip(shape).selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.Button,
                ),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
            style = DshType.Meta.copy(
                color = if (selected) DshPalette.Text else DshPalette.TextMuted,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun SessionSectionHeader(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp).padding(top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label.uppercase(),
            style = DshType.SectionTitle.copy(color = DshPalette.TextMuted, letterSpacing = 1.1.sp),
        )
        Spacer(Modifier.weight(1f))
        Text("$count", style = DshType.Caption.copy(color = DshPalette.TextMuted.copy(alpha = 0.8f)))
    }
}

@Composable
internal fun SessionFlatRow(
    row: SessionRow,
    snippet: String?,
    now: Long,
    onClick: () -> Unit,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = DshPalette.Surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(shape).semantics(mergeDescendants = true) { role = Role.Button }.clickable { onClick() },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    row.title.ifBlank { "Untitled" },
                    style = DshType.Title.copy(color = DshPalette.Text),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!snippet.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        snippet,
                        style = DshType.BodySmall.copy(color = DshPalette.TextSecondary, lineHeight = 19.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (row.running) {
                        Surface(shape = CircleShape, color = DshPalette.SuccessContainer) {
                            Row(
                                Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PulsingDot(DshPalette.Success, 5.dp)
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Running",
                                    style = DshType.Caption.copy(color = DshPalette.SuccessText, fontWeight = FontWeight.Medium),
                                )
                            }
                        }
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(
                        formatRelativeTime(row.lastActivityAt, now),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    shortDirectory(row.cwd)?.let { dir ->
                        Text("  ·  ", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                        Text(
                            dir,
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            onTogglePin?.let { toggle ->
                IconButton(onClick = toggle, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = if (pinned) "Unpin chat" else "Pin chat",
                        tint = if (pinned) DshPalette.Amber else DshPalette.TextMuted.copy(alpha = 0.45f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            onRestore?.let { restore ->
                TextButton(onClick = restore, modifier = Modifier.height(34.dp)) { Text("Restore", fontSize = 11.sp) }
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = DshPalette.TextMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal const val PINNED_SESSION_IDS_PREF = AppPreferences.KEY_PINNED_SESSION_IDS

@Composable
private fun SessionsEmptyState(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = DshType.Title.copy(color = DshPalette.Text))
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun SessionListSkeleton() {
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        repeat(4) { index ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DshPalette.Surface,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Box(
                        Modifier.fillMaxWidth(if (index % 2 == 0) 0.64f else 0.5f)
                            .height(16.dp).clip(RoundedCornerShape(6.dp)).background(DshPalette.SurfaceHigh),
                    )
                    Spacer(Modifier.height(11.dp))
                    Box(
                        Modifier.fillMaxWidth(0.88f)
                            .height(10.dp).clip(RoundedCornerShape(5.dp)).background(DshPalette.SurfaceHigh),
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth(0.42f)
                            .height(10.dp).clip(RoundedCornerShape(5.dp)).background(DshPalette.SurfaceHigh),
                    )
                }
            }
        }
    }
}

internal fun sessionSectionLabel(
    lastActivityAt: Long,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val day = Instant.ofEpochMilli(lastActivityAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        day == today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        day.isAfter(today.minusDays(7)) -> "This week"
        else -> "Earlier"
    }
}
