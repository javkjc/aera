package com.zeren.aera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            else -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${presets.size} presets · tap to view prompt",
                        Modifier.weight(1f),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    TextButton(onClick = { reload += 1 }) { Text("Refresh") }
                }
                if (presets.isEmpty()) {
                    Text(
                        "No agent presets reported by this host.",
                        Modifier.padding(24.dp),
                        style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(presets, key = { it.id }) { preset ->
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
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f),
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
                        docLoading -> Column(
                            Modifier.weight(1f).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                        docError != null -> Column(
                            Modifier.weight(1f).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(docError ?: "Could not read preset document", color = DshPalette.Danger, style = DshType.BodySmall)
                        }
                        else -> Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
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
