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
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.zeren.aera.data.ConnectorInfo
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.MarketPluginItem
import com.zeren.aera.data.connectorStateLabel
import com.zeren.aera.data.muxErrorMessage
import com.zeren.aera.data.muxItemValue
import com.zeren.aera.data.parseConnectorList
import kotlinx.serialization.json.buildJsonObject
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsConnectorsPage(client: DshClient, mux: DshMux?, onBack: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Connectors & Market", "Accounts and discoverable plugins", onBack)
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Connectors") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Marketplace") })
        }
        if (tab == 0) {
            ConnectorsListTab(client, mux)
        } else {
            MarketplaceTab(client)
        }
    }
}

@Composable
private fun ConnectorsListTab(client: DshClient, mux: DshMux?) {
    val scope = rememberCoroutineScope()
    var connectors by remember { mutableStateOf<List<ConnectorInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    DisposableEffect(mux, reload) {
        val live = mux
        if (live == null) {
            loading = false
            error = "Live stream unavailable — reconnect to load connectors."
            onDispose { }
        } else {
            loading = true
            error = null
            val stream = live.open("connectorAccounts/watch", buildJsonObject { }) { frame ->
                muxItemValue(frame)?.let { value ->
                    val parsed = parseConnectorList(value)
                    scope.launch {
                        connectors = parsed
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

    fun startConnector(connector: ConnectorInfo) {
        val operation = connector.startOperation ?: return
        busyId = connector.id
        notice = null
        scope.launch {
            try {
                val opId = withContext(Dispatchers.IO) { client.startConnectorAuth(connector.id, operation) }
                notice = "${connector.name}: auth started" + if (opId.isNotBlank()) " · $opId" else ""
                reload += 1
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not start ${connector.name}: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busyId = null
            }
        }
    }

    fun cancelConnector(connector: ConnectorInfo) {
        val opId = connector.operationId ?: return
        busyId = connector.id
        notice = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { client.cancelConnectorAuth(connector.id, opId) }
                notice = "${connector.name}: cancel requested"
                reload += 1
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not cancel ${connector.name}: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busyId = null
            }
        }
    }

    when {
        loading -> LoadingCenter()
        error != null -> RetryCenter(error ?: "Could not load connectors") { reload += 1 }
        else -> Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${connectors.size} connectors · ${connectors.count { it.isConnected }} connected",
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
            if (connectors.isEmpty()) {
                SettingsEmptyState(
                    icon = Icons.Filled.Link,
                    title = "No connectors available",
                    subtitle = "Account integrations reported by this host will appear here.",
                    actionLabel = "Refresh",
                    onAction = { reload += 1 },
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(connectors, key = { it.id }) { item ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        item.name,
                                        style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOfNotNull(item.accountLabel ?: connectorStateLabel(item.state), item.badge).joinToString(" · "),
                                        Modifier.padding(top = 2.dp),
                                        style = DshType.Meta.copy(
                                            color = if (item.isConnected) DshPalette.SuccessText else DshPalette.TextMuted,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (busyId == item.id) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                }
                            }
                            item.description?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    Modifier.padding(top = 3.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            item.error?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    Modifier.padding(top = 3.dp),
                                    style = DshType.Meta.copy(color = DshPalette.Danger),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            item.authUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                Text(
                                    "Authorization: $url",
                                    Modifier.padding(top = 3.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                Modifier.padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (item.startOperation != null) {
                                    TextButton(onClick = { startConnector(item) }, enabled = busyId == null) {
                                        Text(if (item.isConnected) "Reconnect" else "Connect")
                                    }
                                }
                                if (item.operationCancellable && item.operationId != null) {
                                    TextButton(onClick = { cancelConnector(item) }, enabled = busyId == null) {
                                        Text("Cancel", color = DshPalette.TextMuted)
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = DshPalette.Divider)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketplaceTab(client: DshClient) {
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<MarketPluginItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            items = withContext(Dispatchers.IO) { client.marketPlugins(query.trim()) }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    fun mutatePlugin(plugin: MarketPluginItem) {
        busyId = plugin.id
        notice = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (plugin.installed) client.uninstallMarketPlugin(plugin.id)
                    else client.installMarketPlugin(plugin)
                }
                val verb = if (plugin.installed) "Uninstall" else "Install"
                notice = when (result.application) {
                    "applied" -> "$verb applied for ${plugin.name}."
                    "restart-required" -> "$verb queued — restart the DSH host to finish."
                    "failed" -> "$verb failed: ${result.message ?: "host error"}"
                    else -> "$verb result: ${result.application}"
                }
                reload += 1
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Action failed for ${plugin.name}: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                busyId = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search plugins") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { reload += 1 }, enabled = busyId == null) { Text("Search") }
        }
        notice?.let {
            Text(
                it,
                Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                style = DshType.Meta.copy(color = DshPalette.TextSecondary),
            )
        }
        when {
            loading -> LoadingCenter()
            error != null -> {
                val msg = error ?: "Could not load marketplace"
                val isUnconfiguredIndex = msg.contains("no plugin market index", ignoreCase = true) ||
                    msg.contains("market index is configured", ignoreCase = true) ||
                    msg.contains("index is not configured", ignoreCase = true)
                if (isUnconfiguredIndex) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Storefront,
                        title = "Marketplace not configured",
                        subtitle = msg,
                        actionLabel = "Retry",
                        onAction = { reload += 1 },
                    )
                } else {
                    RetryCenter(msg) { reload += 1 }
                }
            }
            items.isEmpty() -> SettingsEmptyState(
                icon = Icons.Filled.Storefront,
                title = "No matching plugins",
                subtitle = "Try a different search term or refresh the index.",
                actionLabel = "Refresh",
                onAction = { reload += 1 },
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(items, key = { it.id }) { plugin ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                plugin.name,
                                style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(
                                    plugin.version?.let { "v$it" },
                                    plugin.publisher,
                                    if (plugin.installed) "Installed" else null,
                                ).joinToString(" · ").ifBlank { plugin.id },
                                Modifier.padding(top = 2.dp),
                                style = DshType.Meta.copy(
                                    color = if (plugin.installed) DshPalette.SuccessText else DshPalette.TextMuted,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            plugin.description?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    Modifier.padding(top = 3.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (busyId == plugin.id) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            TextButton(
                                onClick = { mutatePlugin(plugin) },
                                enabled = busyId == null && (plugin.installed || plugin.installSpec != null),
                            ) {
                                Text(
                                    if (plugin.installed) "Remove" else if (plugin.installSpec != null) "Install" else "Unavailable",
                                    color = if (plugin.installed) DshPalette.TextMuted else DshPalette.Amber,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = DshPalette.Divider)
                }
            }
        }
    }
}

@Composable
private fun LoadingCenter() {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun RetryCenter(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = DshPalette.Danger, style = DshType.BodySmall)
        TextButton(onClick = onRetry) { Text("Retry") }
    }
}
