package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.AgentPreset
import com.zeren.aera.data.AgentPresetDocument
import com.zeren.aera.data.DshClient
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import com.zeren.aera.ui.MarkdownText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsAgentPresetsPage(client: DshClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var presets by remember { mutableStateOf<List<AgentPreset>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf<AgentPreset?>(null) }
    var document by remember { mutableStateOf<AgentPresetDocument?>(null) }
    var docLoading by remember { mutableStateOf(false) }
    var docError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            presets = withContext(Dispatchers.IO) { client.agentPresets() }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    fun openPreset(preset: AgentPreset) {
        opened = preset
        document = null
        docError = null
        docLoading = true
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { client.agentPresetDocument(preset.id) }
                if (opened?.id == preset.id) document = loaded
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (opened?.id == preset.id) docError = t.message ?: t.javaClass.simpleName
            } finally {
                if (opened?.id == preset.id) docLoading = false
            }
        }
    }

    val needle = query.trim()
    val filteredPresets = remember(presets, needle) {
        if (needle.isEmpty()) presets
        else presets.filter { preset ->
            preset.name.contains(needle, ignoreCase = true) ||
                preset.id.contains(needle, ignoreCase = true) ||
                preset.description?.contains(needle, ignoreCase = true) == true
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Agent presets", "Roster and read-only prompt documents", onBack)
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
                Text(error ?: "Could not load presets", color = DshPalette.Danger, style = DshType.BodySmall)
                TextButton(onClick = { reload += 1 }) { Text("Retry") }
            }
            else -> Column(Modifier.fillMaxSize()) {
                if (presets.size > 5) {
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
                                        "Search agent presets",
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
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (needle.isEmpty()) "${presets.size} presets · tap to view prompt"
                        else "${filteredPresets.size} of ${presets.size} presets",
                        Modifier.weight(1f),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    TextButton(onClick = { reload += 1 }) { Text("Refresh") }
                }
                if (presets.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.AutoFixHigh,
                        title = "No agent presets",
                        subtitle = "Agent presets reported by this host will appear here.",
                        actionLabel = "Refresh",
                        onAction = { reload += 1 },
                    )
                } else if (filteredPresets.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Search,
                        title = "No matching presets",
                        subtitle = "Try another search term or clear your filter.",
                        actionLabel = "Clear search",
                        onAction = { query = "" },
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(filteredPresets, key = { it.id }) { preset ->
                            Row(
                                Modifier.fillMaxWidth().clickable { openPreset(preset) }.padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            preset.name,
                                            Modifier.weight(1f, fill = false),
                                            style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (preset.isDefault) {
                                            Text(
                                                "Default",
                                                Modifier.padding(start = 8.dp),
                                                style = DshType.Caption.copy(color = DshPalette.Amber, fontWeight = FontWeight.SemiBold),
                                            )
                                        }
                                    }
                                    if (!preset.id.equals(preset.name, ignoreCase = true)) {
                                        Text(
                                            preset.id,
                                            Modifier.padding(top = 2.dp),
                                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                        )
                                    }
                                    preset.description?.takeIf { it.isNotBlank() }?.let {
                                        Text(
                                            it,
                                            Modifier.padding(top = 3.dp),
                                            style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    preset.broken?.takeIf { it.isNotBlank() }?.let {
                                        Text(
                                            "Broken: $it",
                                            Modifier.padding(top = 3.dp),
                                            style = DshType.Meta.copy(color = DshPalette.Danger),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = DshPalette.TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            HorizontalDivider(color = DshPalette.Divider)
                        }
                    }
                }
            }
        }
    }

    opened?.let { preset ->
        Dialog(onDismissRequest = { opened = null }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                document?.name ?: preset.name,
                                style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(preset.id, style = DshType.Meta.copy(color = DshPalette.TextMuted), maxLines = 1)
                        }
                        IconButton(onClick = { opened = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close preset")
                        }
                    }
                    document?.description?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            Modifier.padding(top = 4.dp),
                            style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DshPalette.Divider)
                    when {
                        docLoading -> Box(
                            Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                        docError != null -> Text(
                            docError ?: "Could not read preset document",
                            Modifier.padding(vertical = 8.dp),
                            color = DshPalette.Danger,
                            style = DshType.BodySmall,
                        )
                        else -> Column(
                            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                        ) {
                            val content = document?.content.orEmpty()
                            if (content.isBlank()) {
                                Text("This preset has no readable document.", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                            } else {
                                MarkdownText(content)
                            }
                        }
                    }
                }
            }
        }
    }
}
