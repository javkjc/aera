package com.zeren.aera

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.PluginModule
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PluginFilter(val label: String) { ALL("All"), ENABLED("Enabled"), DISABLED("Disabled") }

@Composable
internal fun SettingsPluginsPage(client: DshClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var plugins by remember { mutableStateOf<List<PluginModule>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(PluginFilter.ALL) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            plugins = withContext(Dispatchers.IO) { client.pluginModules() }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    val needle = query.trim()
    val filteredPlugins = remember(plugins, needle, filter) {
        plugins.filter { plugin ->
            val matchesFilter = when (filter) {
                PluginFilter.ALL -> true
                PluginFilter.ENABLED -> plugin.enabled
                PluginFilter.DISABLED -> !plugin.enabled
            }
            val matchesQuery = needle.isEmpty() ||
                plugin.title?.contains(needle, ignoreCase = true) == true ||
                plugin.moduleName.contains(needle, ignoreCase = true) ||
                plugin.description?.contains(needle, ignoreCase = true) == true
            matchesFilter && matchesQuery
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Plugins", "Installed DSH modules", onBack)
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
                Text(error ?: "Could not load plugins", color = DshPalette.Danger, style = DshType.BodySmall)
                TextButton(onClick = { reload += 1 }) { Text("Retry") }
            }
            else -> Column(Modifier.fillMaxSize()) {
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
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PluginFilter.entries.forEachIndexed { idx, option ->
                        if (idx > 0) Spacer(Modifier.width(7.dp))
                        PluginFilterChip(option.label, selected = filter == option) {
                            filter = option
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { reload += 1 }, enabled = busyId == null) { Text("Refresh") }
                }
                Text(
                    if (needle.isEmpty() && filter == PluginFilter.ALL) {
                        "${plugins.size} modules · ${plugins.count { !it.enabled }} disabled"
                    } else {
                        "${filteredPlugins.size} of ${plugins.size} modules"
                    },
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                )
                notice?.let {
                    Text(
                        it,
                        Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                    )
                }
                if (plugins.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Extension,
                        title = "No plugins installed",
                        subtitle = "Modules reported by this host will appear here.",
                        actionLabel = "Refresh",
                        onAction = { reload += 1 },
                    )
                } else if (filteredPlugins.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Search,
                        title = "No matching plugins",
                        subtitle = "Try another search term or switch the status filter.",
                        actionLabel = "Clear filters",
                        onAction = {
                            query = ""
                            filter = PluginFilter.ALL
                        },
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(filteredPlugins, key = { it.id }) { plugin ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        plugin.title ?: plugin.moduleName,
                                        style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOfNotNull(
                                            plugin.moduleName,
                                            plugin.phase?.let { "phase: $it" },
                                            plugin.readOnlyReason?.let { "read-only: $it" },
                                        ).joinToString(" · "),
                                        Modifier.padding(top = 2.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                        maxLines = 2,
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
                                    plugin.diagnostic?.takeIf { it.isNotBlank() }?.let {
                                        Text(
                                            it,
                                            Modifier.padding(top = 3.dp),
                                            style = DshType.Meta.copy(color = DshPalette.Danger),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Switch(
                                    checked = plugin.enabled,
                                    enabled = plugin.readOnlyReason == null && busyId == null,
                                    onCheckedChange = { target ->
                                        busyId = plugin.id
                                        notice = null
                                        scope.launch {
                                            try {
                                                val result = withContext(Dispatchers.IO) {
                                                    client.setPluginEnabled(plugin.id, target)
                                                }
                                                notice = when (result.application) {
                                                    "applied" -> if (result.changed) "Updated ${plugin.title ?: plugin.moduleName}." else "No change."
                                                    "restart-required" -> "Change applied — restart the DSH host to finish."
                                                    "failed" -> "Host could not update plugin: ${result.message ?: "failed"}"
                                                    "overridden" -> "This module is overridden by profile configuration."
                                                    "cancelled" -> "Plugin update was cancelled."
                                                    else -> "Host result: ${result.application}"
                                                }
                                                reload += 1
                                            } catch (t: Throwable) {
                                                if (t is CancellationException) throw t
                                                notice = "Could not update plugin: ${t.message ?: t.javaClass.simpleName}"
                                            } finally {
                                                busyId = null
                                            }
                                        }
                                    },
                                )
                            }
                            HorizontalDivider(color = DshPalette.Divider)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
