package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.AgentPreset
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.QueueItem
import com.zeren.aera.data.SessionRow
import com.zeren.aera.ui.DshPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun NewSessionDialog(
    client: DshClient,
    defaultCwd: String,
    onDismiss: () -> Unit,
    onCreated: (SessionRow) -> Unit,
) {
    var cwd by remember { mutableStateOf(defaultCwd) }
    var presets by remember { mutableStateOf<List<AgentPreset>>(emptyList()) }
    var loadingPresets by remember { mutableStateOf(true) }
    var presetError by remember { mutableStateOf<String?>(null) }
    var selectedPreset by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            val list = withContext(Dispatchers.IO) { client.agentPresets() }
            presets = list
            selectedPreset = list.firstOrNull { it.isDefault && it.broken == null }?.id
                ?: list.firstOrNull { it.broken == null }?.id
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            presetError = t.message ?: t.javaClass.simpleName
        } finally {
            loadingPresets = false
        }
    }

    Dialog(onDismissRequest = { if (!creating) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
        ) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Text("New session", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Choose a working directory and agent preset for a fresh chat.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = cwd,
                    onValueChange = { cwd = it },
                    label = { Text("Working directory (cwd)") },
                    singleLine = true,
                    enabled = !creating,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text("Agent preset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                if (loadingPresets) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading presets…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                presetError?.let { message ->
                    Text("Preset list failed: $message", fontSize = 11.sp, color = DshPalette.Danger)
                    Text("The host default preset will be used.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                presets.forEach { preset ->
                    val enabled = preset.broken == null && !creating
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = enabled) { selectedPreset = preset.id }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedPreset == preset.id,
                            onClick = { if (enabled) selectedPreset = preset.id },
                            enabled = enabled,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                preset.name,
                                fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            preset.description?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            preset.broken?.let { Text("Unavailable: $it", fontSize = 11.sp, color = DshPalette.Danger) }
                        }
                    }
                }
                if (!loadingPresets && presetError == null && presets.isEmpty()) {
                    Text("No presets returned — the host default will be used.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 11.sp, color = DshPalette.Danger) }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !creating) { Text("Cancel") }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = {
                            creating = true
                            error = null
                            scope.launch {
                                try {
                                    val id = withContext(Dispatchers.IO) { client.createSession(cwd.trim(), selectedPreset) }
                                    val row = withContext(Dispatchers.IO) {
                                        runCatching { client.listSessions().firstOrNull { it.id == id } }.getOrNull()
                                    } ?: SessionRow(id, "New session", false, cwd.trim())
                                    onCreated(row)
                                } catch (t: Throwable) {
                                    if (t is CancellationException) throw t
                                    error = t.message ?: t.javaClass.simpleName
                                } finally {
                                    creating = false
                                }
                            }
                        },
                        enabled = !creating && cwd.isNotBlank(),
                    ) {
                        if (creating) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Create session")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditMessageDialog(
    initialText: String,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp),
        ) {
            Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())) {
                Text("Edit message", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Creates a new branch from just before this message and sends your edit there. " +
                        "The original session stays untouched. Text only — attachments are not carried.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Your message") },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                )
                error?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 11.sp, color = DshPalette.Danger) }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = { onConfirm(text.trim()) },
                        enabled = !busy && text.isNotBlank(),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Branch & send")
                    }
                }
            }
        }
    }
}

@Composable
internal fun RenameSessionDialog(
    initialTitle: String,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("Rename session", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Session title") },
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 11.sp, color = DshPalette.Danger) }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
                    Spacer(Modifier.width(4.dp))
                    Button(onClick = { onConfirm(title.trim()) }, enabled = !busy && title.isNotBlank()) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Rename")
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArchiveSessionDialog(
    title: String,
    running: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("Archive session?", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(
                    "“$title” will be removed from Chats. Its log stays on the host and can be restored from DSH Web's archived list.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (running) {
                    Spacer(Modifier.height(6.dp))
                    Text("This also stops the currently running turn.", fontSize = 12.sp, color = DshPalette.Warning)
                }
                error?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 11.sp, color = DshPalette.Danger) }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
                    Spacer(Modifier.width(4.dp))
                    Button(onClick = onConfirm, enabled = !busy) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Archive")
                    }
                }
            }
        }
    }
}

@Composable
internal fun QueueEditDialog(item: QueueItem, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(item.id) { mutableStateOf(item.text) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Edit queued message", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 120.dp),
                    maxLines = 8,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { onSave(text.trim()) }, enabled = text.isNotBlank()) { Text("Save") }
                }
            }
        }
    }
}
