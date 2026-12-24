package com.zeren.aera

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.AgentPreset
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DirectoryListing
import com.zeren.aera.data.directoryListing
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.PermissionOption
import com.zeren.aera.data.SessionRow
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

internal fun recentWorkspaceFolders(sessions: List<SessionRow>, limit: Int = 6): List<String> =
    sessions.sortedByDescending { it.lastActivityAt }
        .mapNotNull { it.cwd?.trim()?.takeIf { path -> path.isNotBlank() } }
        .distinct()
        .take(limit)

internal fun folderShortName(path: String): String =
    path.trimEnd('\\', '/').substringAfterLast('\\').substringAfterLast('/').ifBlank { "Host default" }

@Composable
private fun NewChatSettingChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = DshPalette.SurfaceHigh.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
        modifier = Modifier.clip(RoundedCornerShape(50.dp)).clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = DshPalette.Amber, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text("$label · $value", style = DshType.Caption.copy(color = DshPalette.TextSecondary), maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewChatScreen(
    client: DshClient,
    recentCwds: List<String>,
    onOpenDrawer: () -> Unit,
    onBack: () -> Unit,
    onSend: (
        cwd: String,
        preset: String,
        text: String,
        model: ModelChoice?,
        effort: String?,
        permission: String,
    ) -> Unit,
    busy: Boolean,
    error: String?,
) {
    var input by remember { mutableStateOf("") }
    var cwd by remember { mutableStateOf(recentCwds.firstOrNull().orEmpty()) }
    var preset by remember { mutableStateOf("standard") }
    var showFolder by remember { mutableStateOf(false) }
    var showFolderBrowser by remember { mutableStateOf(false) }
    var showPreset by remember { mutableStateOf(false) }
    var folderDraft by remember { mutableStateOf(cwd) }
    var presets by remember { mutableStateOf<List<AgentPreset>>(emptyList()) }
    var presetsLoading by remember { mutableStateOf(true) }
    var presetsError by remember { mutableStateOf<String?>(null) }
    var modelGroups by remember { mutableStateOf<List<ModelGroup>>(emptyList()) }
    var modelLoading by remember { mutableStateOf(true) }
    var modelError by remember { mutableStateOf<String?>(null) }
    var defaultModel by remember { mutableStateOf<DefaultModelSelection?>(null) }
    var showModel by remember { mutableStateOf(false) }
    var overrideModel by remember { mutableStateOf<ModelChoice?>(null) }
    var overrideEffort by remember { mutableStateOf<String?>(null) }
    var showPermission by remember { mutableStateOf(false) }
    var permissionOptions by remember { mutableStateOf<List<PermissionOption>>(emptyList()) }
    var permissionChoice by remember { mutableStateOf<PermissionOption?>(null) }
    var permissionError by remember { mutableStateOf<String?>(null) }
    var permissionConfirm by remember { mutableStateOf<PermissionOption?>(null) }
    var autoSendPending by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!heard.isNullOrBlank()) {
                input = if (input.isBlank()) heard else input + " " + heard
                localError = null
                if (prefs.voiceAutoSend) autoSendPending = true
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            presets = withContext(Dispatchers.IO) { client.agentPresets() }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            presetsError = t.message ?: t.javaClass.simpleName
        } finally {
            presetsLoading = false
        }
        try {
            modelGroups = withContext(Dispatchers.IO) { client.modelCatalog() }
            val values = withContext(Dispatchers.IO) {
                client.settingsDescribe().namespaces.firstOrNull { it.ns == "agent-default-model" }?.value
            }
            defaultModel = parseDefaultModel(values)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            modelError = t.message ?: t.javaClass.simpleName
        } finally {
            modelLoading = false
        }
    }
    LaunchedEffect(showPermission) {
        if (showPermission && permissionOptions.isEmpty()) {
            try {
                permissionOptions = withContext(Dispatchers.IO) { client.permissionCatalog() }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                permissionError = t.message ?: t.javaClass.simpleName
            }
        }
    }
    BackHandler { if (!busy) onBack() }

    val defaultChoice = modelGroups.asSequence().flatMap { it.models.asSequence() }.firstOrNull { choice ->
        defaultModel != null &&
            choice.model == defaultModel?.model &&
            (defaultModel?.provider.isNullOrBlank() || choice.provider == defaultModel?.provider)
    }
    val selectedModel = overrideModel ?: defaultChoice
    val selectedEffort = if (overrideModel != null) {
        overrideEffort ?: overrideModel?.defaultEffort
    } else {
        defaultModel?.effort?.takeIf { it in defaultChoice?.efforts.orEmpty() } ?: defaultChoice?.defaultEffort
    }
    val modelSummary = when {
        selectedModel != null -> shortModelName(selectedModel.model) +
            selectedEffort?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        modelLoading -> "Loading model…"
        modelError != null -> "Model unavailable"
        defaultModel != null -> shortModelName(defaultModel?.model.orEmpty()) +
            selectedEffort?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        else -> "Default model"
    }

    fun submitMessage() {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSend(
            cwd.trim(),
            preset,
            text,
            overrideModel ?: defaultChoice,
            selectedEffort,
            permissionChoice?.value.orEmpty(),
        )
    }

    LaunchedEffect(autoSendPending, busy, input) {
        if (autoSendPending && !busy && input.isNotBlank()) {
            autoSendPending = false
            submitMessage()
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(42.dp)) {
                Icon(Icons.Filled.Menu, contentDescription = "Open sidebar", tint = DshPalette.TextSecondary)
            }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("New chat", style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold))
                Text("Not sent yet", style = DshType.Caption.copy(color = DshPalette.TextMuted))
            }
        }
        androidx.compose.material3.HorizontalDivider(color = DshPalette.Divider)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text(
                    "What should we work on?",
                    style = DshType.ScreenTitle.copy(color = DshPalette.Text),
                    fontSize = 22.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Folder and preset are optional — change them below before you send.",
                    Modifier.padding(top = 6.dp),
                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    textAlign = TextAlign.Center,
                )
            }
        }
        (localError ?: error)?.let {
            Text(it, Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), color = DshPalette.Danger, fontSize = 12.sp)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NewChatSettingChip(Icons.Filled.Folder, "Folder", folderShortName(cwd)) {
                folderDraft = cwd
                showFolder = true
            }
            NewChatSettingChip(Icons.Filled.Psychology, "Preset", preset) { showPreset = true }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = DshPalette.Surface,
            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 6.dp, bottom = 2.dp),
                    textStyle = DshType.Body.copy(color = DshPalette.Text),
                    cursorBrush = SolidColor(DshPalette.Amber),
                    maxLines = 5,
                    enabled = !busy,
                    decorationBox = { innerTextField ->
                        Box(Modifier.fillMaxWidth()) {
                            if (input.isEmpty()) {
                                Text("Message Aera…", style = DshType.Body.copy(color = DshPalette.TextMuted))
                            }
                            innerTextField()
                        }
                    },
                )
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    DockIconButton(
                        icon = Icons.Filled.Shield,
                        description = "Permission: ${permissionChoice?.let { permissionLabel(it.value) } ?: "Default"}",
                        enabled = !busy,
                        onClick = {
                            permissionError = null
                            showPermission = true
                        },
                    )
                    DockIconButton(
                        icon = Icons.Filled.Mic,
                        description = "Voice input",
                        enabled = !busy,
                        onClick = {
                            try {
                                speechLauncher.launch(
                                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(
                                            RecognizerIntent.EXTRA_LANGUAGE,
                                            prefs.voiceLocale.ifBlank { Locale.getDefault().toLanguageTag() },
                                        )
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message")
                                    },
                                )
                            } catch (t: Throwable) {
                                localError = "Voice input unavailable: ${t.message ?: t.javaClass.simpleName}"
                            }
                        },
                    )
                    Surface(
                        shape = RoundedCornerShape(50.dp),
                        color = DshPalette.SurfaceHigh.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50.dp))
                            .clickable(enabled = !busy) { showModel = true },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = DshPalette.Amber,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                modelSummary,
                                style = DshType.Caption.copy(color = DshPalette.TextSecondary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (busy) {
                        Spacer(Modifier.width(4.dp))
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(4.dp))
                    }
                    DockIconButton(
                        icon = Icons.AutoMirrored.Filled.Send,
                        description = "Send message",
                        onClick = { submitMessage() },
                        enabled = input.isNotBlank() && !busy,
                        filled = true,
                    )
                }
            }
        }
    }

    if (showModel) {
        ModelPickerDialog(
            groups = modelGroups,
            loading = modelLoading,
            error = modelError,
            currentModel = selectedModel?.model ?: defaultModel?.model.orEmpty(),
            currentProvider = selectedModel?.provider ?: defaultModel?.provider.orEmpty(),
            currentEffort = selectedEffort,
            onDismiss = { showModel = false },
            onPick = { choice, effort ->
                overrideModel = choice
                overrideEffort = effort
                showModel = false
            },
        )
    }
    if (showPermission) {
        PermissionPickerDialog(
            options = permissionOptions,
            current = permissionChoice?.value.orEmpty(),
            error = permissionError,
            busy = false,
            onDismiss = { showPermission = false },
            onPick = { option ->
                showPermission = false
                if (option.value.contains("full", ignoreCase = true) || option.value == "auto") {
                    permissionConfirm = option
                } else {
                    permissionChoice = option
                }
            },
        )
    }
    permissionConfirm?.let { option ->
        PermissionConfirmDialog(
            option = option,
            busy = false,
            error = null,
            onCancel = { permissionConfirm = null },
            onConfirm = {
                permissionChoice = option
                permissionConfirm = null
            },
        )
    }

    if (showFolder) {
        ModalBottomSheet(
            onDismissRequest = { showFolder = false },
            containerColor = DshPalette.Surface,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 18.dp).padding(bottom = 14.dp),
            ) {
                Text("Folder", style = DshType.Title.copy(color = DshPalette.Text))
                Text("Recent working directories", Modifier.padding(top = 2.dp), style = DshType.Caption.copy(color = DshPalette.TextMuted))
                TextButton(
                    onClick = {
                        showFolder = false
                        showFolderBrowser = true
                    },
                    modifier = Modifier.padding(top = 2.dp),
                ) { Text("Browse host folders") }
                Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    recentCwds.distinct().forEach { path ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    cwd = path
                                    showFolder = false
                                }
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = DshPalette.Amber, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(folderShortName(path), style = DshType.BodySmall.copy(color = DshPalette.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(path, style = DshType.Caption.copy(color = DshPalette.TextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (cwd == path) Icon(Icons.Filled.Check, contentDescription = "Selected folder", tint = DshPalette.Amber, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (recentCwds.isEmpty()) {
                        Text("No recent folders yet — the host default will be used.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    }
                }
                OutlinedTextField(
                    value = folderDraft,
                    onValueChange = { folderDraft = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    label = { Text("Folder path", fontSize = 12.sp) },
                    placeholder = { Text("Leave blank for host default", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        cwd = ""
                        showFolder = false
                    }) { Text("Use host default") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = {
                        cwd = folderDraft.trim()
                        showFolder = false
                    }) { Text("Use this folder") }
                }
            }
        }
    }

    if (showFolderBrowser) {
        FolderBrowserSheet(
            client = client,
            initialPath = cwd.takeIf { it.isNotBlank() },
            onDismiss = {
                showFolderBrowser = false
                showFolder = true
            },
            onSelect = { chosen ->
                cwd = chosen
                showFolderBrowser = false
            },
        )
    }

    if (showPreset) {
        ModalBottomSheet(
            onDismissRequest = { showPreset = false },
            containerColor = DshPalette.Surface,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 18.dp).padding(bottom = 14.dp),
            ) {
                Text("Preset", style = DshType.Title.copy(color = DshPalette.Text))
                Text("Agent preset for this new chat", Modifier.padding(top = 2.dp), style = DshType.Caption.copy(color = DshPalette.TextMuted))
                if (presetsLoading) {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading presets…", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    }
                }
                presetsError?.let {
                    Text("Preset list unavailable: $it", Modifier.padding(top = 8.dp), style = DshType.Meta.copy(color = DshPalette.Danger))
                }
                Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    presets.forEach { item ->
                        val enabled = item.broken == null
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = enabled) {
                                    preset = item.id
                                    showPreset = false
                                }
                                .padding(horizontal = 6.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.name.ifBlank { item.id },
                                    style = DshType.BodySmall.copy(color = if (enabled) DshPalette.Text else DshPalette.TextMuted),
                                )
                                item.description?.let {
                                    Text(it, style = DshType.Caption.copy(color = DshPalette.TextMuted))
                                }
                                item.broken?.let {
                                    Text("Unavailable: $it", style = DshType.Caption.copy(color = DshPalette.Danger))
                                }
                            }
                            if (preset == item.id) Icon(Icons.Filled.Check, contentDescription = "Selected preset", tint = DshPalette.Amber, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderBrowserSheet(
    client: DshClient,
    initialPath: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var path by remember { mutableStateOf(initialPath) }
    var listing by remember { mutableStateOf<DirectoryListing?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }

    LaunchedEffect(path, retryTick) {
        busy = true
        error = null
        try {
            listing = withContext(Dispatchers.IO) { client.directoryListing(path) }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            listing = null
            error = t.message ?: t.javaClass.simpleName
        } finally {
            busy = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DshPalette.Surface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 18.dp).padding(bottom = 14.dp),
        ) {
            Text("Browse folders", style = DshType.Title.copy(color = DshPalette.Text))
            Text("Choose a directory on the host.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
            Spacer(Modifier.height(8.dp))
            when {
                busy -> Row(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Reading folders…", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                }
                error != null -> {
                    Text(error ?: "Could not list this folder.", style = DshType.BodySmall.copy(color = DshPalette.Danger))
                    Row(Modifier.padding(top = 4.dp)) {
                        TextButton(onClick = { path = null }) { Text("Go to home") }
                        TextButton(onClick = { retryTick += 1 }) { Text("Retry") }
                    }
                }
                listing != null -> {
                    val current = listing!!
                    Text(current.path, style = DshType.MonoSmall.copy(color = DshPalette.TextSecondary), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        TextButton(
                            onClick = { path = current.crumbs.dropLast(1).lastOrNull()?.path },
                            enabled = current.crumbs.size > 1,
                        ) { Text("Up") }
                        TextButton(onClick = { path = null }) { Text("Home") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { onSelect(current.path) }) { Text("Use this folder") }
                    }
                    val entries = current.entries.filterNot { it.hidden }
                    Column(Modifier.fillMaxWidth().heightIn(max = 330.dp).verticalScroll(rememberScrollState())) {
                        if (entries.isEmpty()) {
                            Text("No subfolders here.", style = DshType.Meta.copy(color = DshPalette.TextMuted), modifier = Modifier.padding(vertical = 8.dp))
                        }
                        entries.forEach { entry ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { path = entry.path }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Folder, contentDescription = null, tint = DshPalette.Amber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(entry.name, Modifier.weight(1f), style = DshType.BodySmall.copy(color = DshPalette.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (current.truncated) {
                        Text("This listing was truncated by the host.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                    }
                }
            }
        }
    }
}
