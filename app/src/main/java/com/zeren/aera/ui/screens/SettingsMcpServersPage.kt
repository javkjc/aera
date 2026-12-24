package com.zeren.aera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.McpServerStatus
import com.zeren.aera.data.mcpStateLabel
import com.zeren.aera.data.muxErrorMessage
import com.zeren.aera.data.muxItemValue
import com.zeren.aera.data.parseMcpServerList
import kotlinx.serialization.json.buildJsonObject
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsMcpServersPage(client: DshClient, mux: DshMux?, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<McpServerStatus>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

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
                    TextButton(onClick = { reload += 1 }, enabled = busyId == null) { Text("Refresh") }
                }
                notice?.let {
                    Text(
                        it,
                        Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                    )
                }
                if (servers.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Dns,
                        title = "No MCP servers configured",
                        subtitle = "Tool servers connected to your host will appear here.",
                        actionLabel = "Refresh",
                        onAction = { reload += 1 },
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(servers, key = { it.id }) { server ->
                            val rowBusy = busyId == server.id
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            server.name,
                                            style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            listOfNotNull(
                                                mcpStateLabel(server.state),
                                                server.transport,
                                                server.toolCount?.let { "$it tools" },
                                            ).joinToString(" · "),
                                            Modifier.padding(top = 2.dp),
                                            style = DshType.Meta.copy(
                                                color = if (server.isHealthy) DshPalette.SuccessText else DshPalette.TextMuted,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (rowBusy) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    }
                                }
                                server.error?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        Modifier.padding(top = 3.dp),
                                        style = DshType.Meta.copy(color = DshPalette.Danger),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    Modifier.padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TextButton(
                                        onClick = { probe(server) },
                                        enabled = busyId == null,
                                    ) { Text("Probe") }
                                    TextButton(
                                        onClick = { restart(server) },
                                        enabled = server.restartable && busyId == null,
                                    ) { Text("Restart") }
                                }
                            }
                            HorizontalDivider(color = DshPalette.Divider)
                        }
                    }
                }
            }
        }
    }
}
