package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.PermissionOption
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType

internal data class ProviderModelGroup(val name: String, val models: List<ModelChoice>)

internal fun prettyProviderName(raw: String): String {
    val cleaned = raw.trim()
    if (cleaned.isEmpty()) return "Other"
    if (cleaned.any { it.isWhitespace() }) return cleaned
    return cleaned.split('-', '_', '.').filter { it.isNotBlank() }.joinToString(" ") { part ->
        when (part.lowercase()) {
            "api" -> "API"
            "ai" -> "AI"
            "deepseek" -> "DeepSeek"
            "openai" -> "OpenAI"
            "qwen" -> "Qwen"
            "glm" -> "GLM"
            "kimi" -> "Kimi"
            "anthropic" -> "Anthropic"
            "google" -> "Google"
            else -> part.replaceFirstChar { it.uppercaseChar() }
        }
    }
}

internal fun groupedModelChoices(groups: List<ModelGroup>): List<ProviderModelGroup> {
    val grouped = linkedMapOf<String, MutableList<ModelChoice>>()
    for (group in groups) {
        val provider = prettyProviderName(group.name.ifBlank { group.id })
        val models = grouped.getOrPut(provider) { mutableListOf() }
        for (choice in group.models) {
            if (models.none { it.provider == choice.provider && it.model == choice.model }) {
                models.add(choice)
            }
        }
    }
    return grouped.map { (name, models) -> ProviderModelGroup(name, models) }
}

internal fun modelRowEffort(choice: ModelChoice, currentEffort: String?): String? {
    val efforts = choice.efforts
    if (efforts.isEmpty()) return null
    return choice.defaultEffort?.takeIf { it in efforts }
        ?: currentEffort?.takeIf { it in efforts }
        ?: efforts.firstOrNull()
}

internal fun effortDisplayName(effort: String): String = when (effort.lowercase()) {
    "off" -> "Off"
    "low" -> "Low"
    "medium" -> "Medium"
    "high" -> "High"
    "max" -> "Max"
    "xhigh" -> "Extra high"
    else -> effort.replaceFirstChar { it.uppercaseChar() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelPickerDialog(
    groups: List<ModelGroup>,
    loading: Boolean,
    error: String?,
    currentModel: String,
    currentProvider: String,
    currentEffort: String?,
    applying: Boolean = false,
    onDismiss: () -> Unit,
    onPick: (ModelChoice, String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draftModel by remember(currentModel, currentProvider, currentEffort) { mutableStateOf(currentModel) }
    var draftProvider by remember(currentModel, currentProvider, currentEffort) { mutableStateOf(currentProvider) }
    var draftEffort by remember(currentModel, currentProvider, currentEffort) { mutableStateOf(currentEffort) }
    val draftChoice = groups.asSequence().flatMap { it.models }.firstOrNull { choice ->
        choice.model == draftModel &&
            (draftProvider.isBlank() || choice.provider == draftProvider)
    }
    val draftName = draftChoice?.name ?: draftModel.ifBlank { "No active model" }
    val draftProviderName = draftChoice?.providerName?.let(::prettyProviderName)?.takeIf { it.isNotBlank() }
        ?: draftProvider.takeIf { it.isNotBlank() }?.let(::prettyProviderName).orEmpty()
    val draftEfforts = draftChoice?.efforts.orEmpty()
    val shownEffort = draftEffort?.takeIf { it in draftEfforts } ?: draftChoice?.defaultEffort
    val providerGroups = remember(groups) { groupedModelChoices(groups) }
    val changed = draftModel != currentModel || draftProvider != currentProvider || draftEffort != currentEffort
    val canApply = changed && !applying && draftChoice != null

    ModalBottomSheet(
        onDismissRequest = { if (!applying) onDismiss() },
        sheetState = sheetState,
        containerColor = DshPalette.Surface,
        contentColor = DshPalette.Text,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier.fillMaxWidth().wrapContentHeight()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 18.dp).padding(bottom = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ACTIVE MODEL", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(
                        draftName,
                        Modifier.padding(top = 3.dp),
                        style = DshType.Title.copy(fontSize = 19.sp, color = DshPalette.Text),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (draftProviderName.isNotBlank()) {
                        Text(
                            draftProviderName,
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onDismiss, enabled = !applying, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close model picker",
                        modifier = Modifier.size(16.dp),
                        tint = DshPalette.TextMuted,
                    )
                }
            }
            if (draftEfforts.isNotEmpty()) {
                Text(
                    "Reasoning effort",
                    Modifier.padding(top = 12.dp),
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                )
                Surface(
                    shape = RoundedCornerShape(50.dp),
                    color = DshPalette.SurfaceHigh,
                    border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        draftEfforts.forEach { effort ->
                            val selected = effort == shownEffort
                            val isDefault = effort == draftChoice?.defaultEffort
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = if (selected) DshPalette.Amber else DshPalette.SurfaceHigh,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(50.dp))
                                    .clickable(enabled = !applying) { draftEffort = effort },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        effortDisplayName(effort),
                                        style = DshType.Meta.copy(
                                            color = if (selected) DshPalette.OnAmber else DshPalette.TextSecondary,
                                        ),
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                    )
                                    if (isDefault) {
                                        Spacer(Modifier.width(4.dp))
                                        Box(
                                            Modifier.size(4.dp).clip(CircleShape).background(
                                                if (selected) DshPalette.OnAmber.copy(alpha = 0.55f)
                                                else DshPalette.Amber.copy(alpha = 0.8f),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (error != null) {
                Text(
                    error,
                    Modifier.padding(top = 8.dp),
                    color = DshPalette.Danger,
                    fontSize = 12.sp,
                )
            }
            when {
                loading && providerGroups.isEmpty() -> Box(
                    Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                providerGroups.isEmpty() -> Box(
                    Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No models returned by the host.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                }
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    providerGroups.forEach { group ->
                        item(key = "provider-${group.name}") {
                            Text(
                                group.name,
                                Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
                                style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                            )
                        }
                        group.models.forEachIndexed { index, choice ->
                            item(key = "model-${choice.provider}/${choice.model}") {
                                ModelRow(choice, draftModel, draftProvider, enabled = !applying) {
                                    draftModel = choice.model
                                    draftProvider = choice.provider
                                    draftEffort = modelRowEffort(choice, draftEffort)
                                }
                                if (index != group.models.lastIndex) {
                                    HorizontalDivider(Modifier.padding(horizontal = 4.dp), color = DshPalette.Divider)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    val choice = draftChoice ?: return@Button
                    onPick(choice, draftEffort)
                },
                enabled = canApply,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (applying) "Applying…" else "Apply") }
            Text(
                "Pick a model and effort, then Apply.",
                Modifier.padding(top = 4.dp),
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
        }
    }
}

@Composable
internal fun ModelRow(
    choice: ModelChoice,
    selectedModel: String,
    selectedProvider: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val selected = choice.model == selectedModel &&
        (selectedProvider.isBlank() || choice.provider == selectedProvider)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            choice.name,
            Modifier.weight(1f),
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) DshPalette.Amber else DshPalette.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Selected model",
                tint = DshPalette.Amber,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PermissionPickerDialog(
    options: List<PermissionOption>,
    current: String,
    error: String?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onPick: (PermissionOption) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        containerColor = DshPalette.Surface,
        contentColor = DshPalette.Text,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier.fillMaxWidth().wrapContentHeight()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 18.dp).padding(bottom = 14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Permissions",
                        style = DshType.Title.copy(fontSize = 19.sp, color = DshPalette.Text),
                    )
                    Text(
                        "Current: $current",
                        Modifier.padding(top = 2.dp),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    )
                }
                IconButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close permissions picker",
                        modifier = Modifier.size(16.dp),
                        tint = DshPalette.TextMuted,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (options.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(options.size, key = { options[it].value }) { index ->
                        val option = options[index]
                        val selected = option.value == current
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !busy) { onPick(option) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    option.name + if (selected) " · current" else "",
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) DshPalette.Amber else DshPalette.Text,
                                )
                                option.description?.let {
                                    Text(
                                        it,
                                        Modifier.padding(top = 2.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                    )
                                }
                            }
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Selected permission",
                                    tint = DshPalette.Amber,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (index != options.lastIndex) {
                            HorizontalDivider(Modifier.padding(horizontal = 4.dp), color = DshPalette.Divider)
                        }
                    }
                }
            }
            error?.let {
                Text(it, Modifier.padding(top = 8.dp), color = DshPalette.Danger, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun PermissionConfirmDialog(
    option: PermissionOption,
    busy: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text(
                    "Enable ${option.name}?",
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "This grants broad write access — the agent can change files outside the workspace and may bypass approval prompts. Only enable it if you trust what the session is doing.",
                    Modifier.padding(top = 8.dp),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                option.description?.let {
                    Text(it, Modifier.padding(top = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { Text(it, Modifier.padding(top = 4.dp), color = DshPalette.Danger, fontSize = 12.sp) }
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onCancel, enabled = !busy) { Text("Cancel") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = onConfirm, enabled = !busy) { Text(if (busy) "Applying…" else "Enable") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttachmentMenuDialog(onDismiss: () -> Unit, onImage: () -> Unit, onFile: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DshPalette.Surface,
        contentColor = DshPalette.Text,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier.fillMaxWidth().wrapContentHeight()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 18.dp).padding(bottom = 14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Add attachment",
                    Modifier.weight(1f),
                    style = DshType.Title.copy(fontSize = 19.sp, color = DshPalette.Text),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close attachment menu",
                        modifier = Modifier.size(16.dp),
                        tint = DshPalette.TextMuted,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = onImage, modifier = Modifier.fillMaxWidth()) { Text("Add image(s)") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onFile, modifier = Modifier.fillMaxWidth()) { Text("Add file") }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(top = 4.dp)) {
                Text("Cancel")
            }
        }
    }
}
