package com.zeren.aera

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.ConnectorInfo
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.MarketPluginItem
import com.zeren.aera.data.connectorStateLabel
import com.zeren.aera.data.isPublicCleartextHttp
import com.zeren.aera.data.muxErrorMessage
import com.zeren.aera.data.muxItemValue
import com.zeren.aera.data.parseConnectorList
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject

private enum class MarketFilter(val label: String) { ALL("All"), INSTALLED("Installed"), AVAILABLE("Available") }

@Composable
private fun ConnectorStatusPill(item: ConnectorInfo) {
    val lower = item.state.lowercase()
    val inProgress = lower in setOf("checking", "pending", "authorizing", "connecting") ||
        (item.operationId != null && !item.isConnected)
    val isError = lower in setOf("error", "failed", "expired")
    val (label, bg, fg) = when {
        item.isConnected -> Triple("Connected", DshPalette.SuccessContainer, DshPalette.SuccessText)
        inProgress -> Triple("In progress", DshPalette.Warning.copy(alpha = 0.16f), DshPalette.Warning)
        isError -> Triple(connectorStateLabel(item.state), DshPalette.Danger.copy(alpha = 0.16f), DshPalette.Danger)
        else -> Triple("Not connected", DshPalette.SurfaceHigh, DshPalette.TextMuted)
    }
    Surface(shape = RoundedCornerShape(50.dp), color = bg) {
        Text(
            label,
            Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            style = DshType.Caption.copy(color = fg, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

@Composable
private fun MarketFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
private fun StyledNoticeBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DshPalette.SurfaceHigh,
        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp),
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = DshType.Meta.copy(color = DshPalette.TextSecondary),
        )
    }
}

@Composable
internal fun SettingsConnectorsPage(
    client: DshClient,
    mux: DshMux?,
    onOpenNamespace: ((String) -> Unit)? = null,
    onBack: () -> Unit,
) {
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
            MarketplaceTab(client, onOpenNamespace)
        }
    }
}

@Composable
private fun ConnectorsListTab(client: DshClient, mux: DshMux?) {
    val context = LocalContext.current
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
            notice?.let { StyledNoticeBanner(it) }
            if (connectors.isEmpty()) {
                SettingsEmptyState(
                    icon = Icons.Filled.Link,
                    title = "No connectors available",
                    subtitle = "Account integrations reported by this host will appear here.",
                    actionLabel = "Refresh",
                    onAction = { reload += 1 },
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(connectors, key = { it.id }) { item ->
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
                                            item.name,
                                            style = DshType.TitleSmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val accountDetail = listOfNotNull(item.accountLabel, item.badge).joinToString(" · ")
                                        if (accountDetail.isNotBlank()) {
                                            Text(
                                                accountDetail,
                                                Modifier.padding(top = 2.dp),
                                                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (busyId == item.id) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    ConnectorStatusPill(item)
                                }
                                item.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        Modifier.padding(top = 6.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                item.error?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        Modifier.padding(top = 6.dp),
                                        style = DshType.Meta.copy(color = DshPalette.Danger),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                item.authUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                    val canOpen = url.startsWith("https://", ignoreCase = true) ||
                                        (url.startsWith("http://", ignoreCase = true) && !isPublicCleartextHttp(url))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = DshPalette.SurfaceHigh,
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                            Text(
                                                url,
                                                style = DshType.MonoSmall.copy(color = DshPalette.TextSecondary),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Row(
                                                Modifier.padding(top = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                            )
                                                        }.onFailure {
                                                            notice = "Could not open authorization link."
                                                        }
                                                    },
                                                    enabled = canOpen,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                ) {
                                                    Text("Open link", fontSize = 12.sp)
                                                }
                                                TextButton(
                                                    onClick = {
                                                        copyText(context, url)
                                                        notice = "Copied authorization link."
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                ) {
                                                    Text("Copy link", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (item.startOperation != null || (item.operationCancellable && item.operationId != null)) {
                                    Row(
                                        Modifier.padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (item.startOperation != null) {
                                            OutlinedButton(
                                                onClick = { startConnector(item) },
                                                enabled = busyId == null,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            ) {
                                                Text(if (item.isConnected) "Reconnect" else "Connect", fontSize = 12.sp)
                                            }
                                        }
                                        if (item.operationCancellable && item.operationId != null) {
                                            TextButton(
                                                onClick = { cancelConnector(item) },
                                                enabled = busyId == null,
                                            ) {
                                                Text("Cancel", color = DshPalette.TextMuted)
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
}

@Composable
private fun MarketplaceTab(
    client: DshClient,
    onOpenNamespace: ((String) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(MarketFilter.ALL) }
    var items by remember { mutableStateOf<List<MarketPluginItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var reload by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf<MarketPluginItem?>(null) }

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

    val filteredItems = remember(items, filter) {
        when (filter) {
            MarketFilter.ALL -> items
            MarketFilter.INSTALLED -> items.filter { it.installed }
            MarketFilter.AVAILABLE -> items.filter { !it.installed }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DshPalette.Surface,
            border = BorderStroke(1.dp, DshPalette.Divider),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp),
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
                            "Search plugins",
                            style = DshType.BodySmall.copy(color = DshPalette.TextMuted.copy(alpha = 0.75f)),
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                        cursorBrush = SolidColor(DshPalette.Amber),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { reload += 1 }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            query = ""
                            reload += 1
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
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
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MarketFilter.entries.forEachIndexed { idx, option ->
                if (idx > 0) Spacer(Modifier.width(7.dp))
                MarketFilterChip(option.label, selected = filter == option) {
                    filter = option
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { reload += 1 }, enabled = busyId == null) { Text("Refresh") }
        }
        notice?.let { StyledNoticeBanner(it) }
        when {
            loading -> LoadingCenter()
            error != null -> {
                val msg = error ?: "Could not load marketplace"
                val isUnconfiguredIndex = msg.contains("no plugin market index", ignoreCase = true) ||
                    msg.contains("market index is configured", ignoreCase = true) ||
                    msg.contains("index is not configured", ignoreCase = true)
                if (isUnconfiguredIndex) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = DshPalette.Amber.copy(alpha = 0.12f),
                            modifier = Modifier.size(56.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Storefront,
                                    contentDescription = null,
                                    tint = DshPalette.Amber,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Marketplace not configured",
                            style = DshType.TitleSmall.copy(color = DshPalette.Text),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            msg,
                            style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (onOpenNamespace != null) {
                                Button(onClick = { onOpenNamespace("plugin-market") }) {
                                    Text("Configure marketplace")
                                }
                            }
                            TextButton(onClick = { reload += 1 }) {
                                Text("Retry")
                            }
                        }
                    }
                } else {
                    RetryCenter(msg) { reload += 1 }
                }
            }
            filteredItems.isEmpty() -> SettingsEmptyState(
                icon = Icons.Filled.Storefront,
                title = "No matching plugins",
                subtitle = if (items.isNotEmpty() && filter != MarketFilter.ALL) {
                    "Switch the filter or search term to view other plugins."
                } else {
                    "Try a different search term or refresh the index."
                },
                actionLabel = if (filter != MarketFilter.ALL) "Show all" else "Refresh",
                onAction = {
                    if (filter != MarketFilter.ALL) filter = MarketFilter.ALL else reload += 1
                },
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filteredItems, key = { it.id }) { plugin ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DshPalette.SurfaceRaised,
                        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        plugin.name,
                                        Modifier.weight(1f, fill = false),
                                        style = DshType.TitleSmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (plugin.installed) {
                                        Surface(shape = RoundedCornerShape(50.dp), color = DshPalette.SuccessContainer) {
                                            Text(
                                                "Installed",
                                                Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                style = DshType.Caption.copy(
                                                    color = DshPalette.SuccessText,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    listOfNotNull(
                                        plugin.version?.let { "v$it" },
                                        plugin.publisher,
                                    ).joinToString(" · ").ifBlank { plugin.id },
                                    Modifier.padding(top = 2.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                plugin.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        Modifier.padding(top = 4.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (busyId == plugin.id) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        if (plugin.installed) {
                                            confirmRemove = plugin
                                        } else {
                                            mutatePlugin(plugin)
                                        }
                                    },
                                    enabled = busyId == null && (plugin.installed || plugin.installSpec != null),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        if (plugin.installed) "Remove" else if (plugin.installSpec != null) "Install" else "Unavailable",
                                        fontSize = 12.sp,
                                        color = if (plugin.installed) DshPalette.TextMuted else DshPalette.Amber,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${target.name}?") },
            text = {
                Text(
                    "This uninstalls ${target.name} from the connected DSH host.",
                    style = DshType.BodySmall.copy(color = DshPalette.TextSecondary),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemove = null
                        mutatePlugin(target)
                    },
                ) {
                    Text("Remove", color = DshPalette.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) {
                    Text("Cancel")
                }
            },
        )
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
