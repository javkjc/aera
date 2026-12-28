package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.McpServerStatus
import com.zeren.aera.data.mcpStateLabel
import com.zeren.aera.data.muxErrorMessage
import com.zeren.aera.data.muxItemValue
import com.zeren.aera.data.parseMcpServerList
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject

private enum class McpFilter(val label: String) { ALL("All"), HEALTHY("Healthy"), UNHEALTHY("Unhealthy") }

@Composable
private fun McpStatusPill(server: McpServerStatus) {
    val lower = server.state.lowercase()
    val (bg, fg) = when {
        server.isHealthy -> DshPalette.SuccessContainer to DshPalette.SuccessText
        lower in setOf("connecting", "starting", "restarting", "reconnecting", "waiting-credentials", "waiting-authorization") ->
            DshPalette.Warning.copy(alpha = 0.16f) to DshPalette.Warning
        lower in setOf("error", "failed", "unhealthy") ->
            DshPalette.Danger.copy(alpha = 0.16f) to DshPalette.Danger
        else -> DshPalette.SurfaceHigh to DshPalette.TextMuted
    }
    Surface(shape = RoundedCornerShape(50.dp), color = bg) {
        Text(
            mcpStateLabel(server.state),
            Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            style = DshType.Caption.copy(color = fg, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

@Composable
private fun McpFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50.dp)
    Surface(
        shape = shape,
        color = if (selected) DshPalette.AmberContainer else DshPalette.Surface,
        border = if (selected) null else BorderStroke(1.dp, DshPalette.Divider),
        modifier = Modifier.clip(shape).clickable(onClick = onClick),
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
internal fun SettingsMcpServersPage(
    client: DshClient,
    mux: DshMux?,
    onOpenNamespace: ((String) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<McpServerStatus>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(McpFilter.ALL) }

    DisposableEffect(mux, reload) {
        val live = mux
        if (live == null) {
            loading = false
            error = "Live stream unavailable — reconnect to load MCP servers."
            onDispose { }
        } else {
            loading = true
            error = null
            val stream = live.open("mcpManager/watch", buildJsonObject { }) { frame ->
                muxItemValue(frame)?.let { value ->
                    val parsed = parseMcpServerList(value)
                    scope.launch {
                        servers = parsed
                        loading = false
                        error = null
                    }
                }
                muxErrorMessage(frame)?.let { message ->
                    scope.launch {
                        loading = false
                        error = message
                    }
                }
            }
            onDispose { live.cancel(stream) }
        }
    }

    fun probe(server: McpServerStatus) {
        busyId = server.id
        notice = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { client.probeMcpServer(server.id) }
                val parts = listOfNotNull(
                    if (result.ok) "Probe OK" else "Probe failed",
                    result.state?.let(::mcpStateLabel),
                    result.latencyMs?.let { "${it} ms" },
                    result.toolCount?.let { "$it tools" },
                    result.message?.takeIf { it.isNotBlank() },
                )
                notice = "${server.name}: ${parts.joinToString(" · ")}"
                reload += 1
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not probe ${server.name}: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busyId = null
            }
        }
    }

    fun restart(server: McpServerStatus) {
        busyId = server.id
        notice = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { client.restartMcpServer(server.id) }
                val detail = listOfNotNull(
                    if (result.ok) "Restarted" else "Restart failed",
                    result.state?.let(::mcpStateLabel),
                    result.message?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                notice = "${server.name}: $detail"
                reload += 1
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not restart ${server.name}: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busyId = null
            }
        }
    }

    val needle = query.trim()
    val filteredServers = remember(servers, needle, filter) {
        servers.filter { server ->
            val matchesFilter = when (filter) {
                McpFilter.ALL -> true
                McpFilter.HEALTHY -> server.isHealthy
                McpFilter.UNHEALTHY -> !server.isHealthy
            }
            val matchesQuery = needle.isEmpty() ||
                server.name.contains(needle, ignoreCase = true) ||
                server.id.contains(needle, ignoreCase = true) ||
                server.transport?.contains(needle, ignoreCase = true) == true
            matchesFilter && matchesQuery
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("MCP servers", "Connected tool servers", onBack)
        when {
            loading -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            error != null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error ?: "Could not load MCP servers", color = DshPalette.Danger, style = DshType.BodySmall)
                TextButton(onClick = { reload += 1 }) { Text("Retry") }
            }
            else -> Column(Modifier.fillMaxSize()) {
                val unhealthy = servers.count { !it.isHealthy }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${servers.size} servers · $unhealthy unhealthy",
                        Modifier.weight(1f),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    if (onOpenNamespace != null) {
                        TextButton(
                            onClick = { onOpenNamespace("mcp-manager") },
                            enabled = busyId == null,
                        ) {
                            Text("Configure", color = DshPalette.Amber)
                        }
                    }
                    TextButton(onClick = { reload += 1 }, enabled = busyId == null) { Text("Refresh") }
                }
                if (servers.size > 3) {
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
                            Box(Modifier.weight(1f).padding(horizontal = 10.dp).padding(vertical = 10.dp)) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Search MCP servers",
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
                }
                if (servers.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        McpFilter.entries.forEach { option ->
                            McpFilterChip(option.label, selected = filter == option) {
                                filter = option
                            }
                        }
                    }
                }
                notice?.let {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DshPalette.SurfaceHigh,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(
                            it,
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                        )
                    }
                }
                if (servers.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Dns,
                        title = "No MCP servers configured",
                        subtitle = "Tool servers connected to your host will appear here.",
                        actionLabel = if (onOpenNamespace != null) "Configure MCP servers" else "Refresh",
                        onAction = {
                            if (onOpenNamespace != null) onOpenNamespace("mcp-manager") else reload += 1
                        },
                    )
                } else if (filteredServers.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Search,
                        title = "No matching MCP servers",
                        subtitle = "Try another search term or switch the status filter.",
                        actionLabel = "Clear filters",
                        onAction = {
                            query = ""
                            filter = McpFilter.ALL
                        },
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(filteredServers, key = { it.id }) { server ->
                            val rowBusy = busyId == server.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = DshPalette.SurfaceRaised,
                                border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                server.name,
                                                style = DshType.TitleSmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val meta = listOfNotNull(
                                                server.transport?.takeIf { it.isNotBlank() },
                                                server.toolCount?.let { "$it ${if (it == 1) "tool" else "tools"}" },
                                            ).joinToString(" · ")
                                            if (meta.isNotBlank()) {
                                                Text(
                                                    meta,
                                                    Modifier.padding(top = 2.dp),
                                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (rowBusy) {
                                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        McpStatusPill(server)
                                    }
                                    server.error?.takeIf { it.isNotBlank() }?.let { err ->
                                        Text(
                                            err,
                                            Modifier.padding(top = 6.dp),
                                            style = DshType.Meta.copy(color = DshPalette.Danger),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = { probe(server) },
                                            enabled = busyId == null,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        ) {
                                            Text("Probe", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { restart(server) },
                                            enabled = server.restartable && busyId == null,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        ) {
                                            Text("Restart", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
