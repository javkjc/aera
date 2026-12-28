package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

private const val MAX_NESTED_DEPTH = 4
private const val GENERIC_COMPLEX_SUMMARY = "Structured setting — edit with { } Raw JSON."

internal fun isSensitiveSettingKey(key: String): Boolean {
    val lower = key.lowercase()
    if (lower == "key") return true
    if (
        "apikey" in lower ||
        "api_key" in lower ||
        "api-key" in lower ||
        "secret" in lower ||
        "password" in lower ||
        "authorization" in lower
    ) {
        return true
    }
    val words = key.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.isNotEmpty() }
    return words.any { it == "token" } || lower.endsWith("token")
}

internal fun parseNumericJsonPrimitive(text: String): JsonPrimitive? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    if (!trimmed.contains('.') && !trimmed.contains('e', ignoreCase = true)) {
        trimmed.toLongOrNull()?.let { return JsonPrimitive(it) }
    }
    val number = trimmed.toDoubleOrNull() ?: return null
    if (number.isNaN() || number.isInfinite()) return null
    return JsonPrimitive(number)
}

internal fun emptySkeletonFrom(template: JsonElement): JsonElement = when (template) {
    is JsonObject -> JsonObject(template.mapValues { (_, v) -> emptySkeletonFrom(v) })
    is JsonArray -> JsonArray(emptyList())
    is JsonNull -> JsonPrimitive("")
    is JsonPrimitive -> when {
        template.isString -> JsonPrimitive("")
        template.booleanOrNull != null -> JsonPrimitive(false)
        template.doubleOrNull != null -> if (template.content.contains('.')) JsonPrimitive(0.0) else JsonPrimitive(0)
        else -> JsonPrimitive("")
    }
}

private fun valueText(value: JsonElement?): String = when (value) {
    null, is JsonNull -> ""
    is JsonPrimitive -> value.contentOrNull ?: ""
    else -> value.toString()
}

private fun normalizeNumberDraft(fields: List<FriendlySettingField>, draft: JsonObject): Pair<JsonObject, String?> {
    var next = draft
    for (field in fields.filter { it.kind == FriendlyFieldKind.NUMBER }) {
        val previous = next[field.key] ?: field.defaultValue
        if (previous == null) continue
        val text = valueText(previous)
        val primitive = parseNumericJsonPrimitive(text)
            ?: return draft to "Enter a finite number for “${field.title}”."
        next = JsonObject(next + (field.key to primitive))
    }
    return next to null
}

private fun complexSummaryText(element: JsonElement): String = when (element) {
    is JsonObject -> "${element.size} ${if (element.size == 1) "field" else "fields"}"
    is JsonArray -> "${element.size} ${if (element.size == 1) "item" else "items"}"
    else -> "Value"
}

@Composable
private fun FriendlySwitch(field: FriendlySettingField, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(field.title, style = DshType.TitleSmall.copy(color = DshPalette.Text))
            Text(field.summary, Modifier.padding(top = 2.dp), style = DshType.Caption.copy(color = DshPalette.TextMuted))
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun FriendlyEnum(field: FriendlySettingField, selectedValue: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(field.title, style = DshType.TitleSmall.copy(color = DshPalette.Text))
        Text(field.summary, Modifier.padding(top = 2.dp), style = DshType.Caption.copy(color = DshPalette.TextMuted))
        Row(
            Modifier.padding(top = 7.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            field.choices.forEach { choice ->
                val selected = choice.value == selectedValue
                Surface(
                    shape = RoundedCornerShape(50.dp),
                    color = if (selected) DshPalette.Amber else DshPalette.SurfaceHigh,
                    border = if (selected) null else BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.55f)),
                    modifier = Modifier.clip(RoundedCornerShape(50.dp)).clickable { onSelect(choice.value) },
                ) {
                    Text(
                        choice.label,
                        Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        style = DshType.Meta.copy(
                            color = if (selected) DshPalette.OnAmber else DshPalette.TextSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendlyTextField(
    field: FriendlySettingField,
    value: String,
    number: Boolean,
    onChange: (String) -> Unit,
) {
    val sensitive = !number && isSensitiveSettingKey(field.key)
    var revealed by remember(field.key, sensitive) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(field.title, style = DshType.TitleSmall.copy(color = DshPalette.Text))
        Text(field.summary, Modifier.padding(top = 2.dp), style = DshType.Caption.copy(color = DshPalette.TextMuted))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
            singleLine = true,
            textStyle = DshType.Mono.copy(color = DshPalette.Text),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
            visualTransformation = if (sensitive && !revealed) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            trailingIcon = if (sensitive) {
                {
                    IconButton(onClick = { revealed = !revealed }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (revealed) "Hide ${field.title}" else "Show ${field.title}",
                            tint = DshPalette.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(10.dp),
        )
    }
}

@Composable
private fun NestedStringField(
    label: String,
    value: String,
    sensitive: Boolean,
    enabled: Boolean,
    placeholder: String? = null,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    var revealed by remember(label, sensitive) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f),
                style = DshType.Meta.copy(color = DshPalette.TextSecondary, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onRemove, enabled = enabled, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Remove $label",
                    tint = DshPalette.TextMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            singleLine = true,
            enabled = enabled,
            textStyle = DshType.Mono.copy(color = DshPalette.Text),
            placeholder = placeholder?.let { hint ->
                { Text(hint, style = DshType.Mono.copy(color = DshPalette.TextMuted)) }
            },
            visualTransformation = if (sensitive && !revealed) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            trailingIcon = if (sensitive) {
                {
                    IconButton(onClick = { revealed = !revealed }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (revealed) "Hide $label" else "Show $label",
                            tint = DshPalette.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(10.dp),
        )
    }
}

@Composable
private fun NestedNumericField(
    label: String,
    value: JsonPrimitive,
    path: String,
    enabled: Boolean,
    onValueChange: (JsonPrimitive) -> Unit,
    onErrorChange: (String, String?) -> Unit,
    onRemove: () -> Unit,
) {
    var text by remember(path) { mutableStateOf(valueText(value)) }
    var lastEmitted by remember(path) { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != lastEmitted) {
            text = valueText(value)
            lastEmitted = value
        }
    }
    DisposableEffect(path) {
        onDispose { onErrorChange(path, null) }
    }
    val parsed = parseNumericJsonPrimitive(text)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                Modifier.weight(1f),
                style = DshType.Meta.copy(color = DshPalette.TextSecondary, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onRemove, enabled = enabled, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Remove $label",
                    tint = DshPalette.TextMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { next ->
                text = next
                val nextPrimitive = parseNumericJsonPrimitive(next)
                if (nextPrimitive != null) {
                    lastEmitted = nextPrimitive
                    onErrorChange(path, null)
                    onValueChange(nextPrimitive)
                } else {
                    onErrorChange(path, "Enter a valid number for “$label”.")
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            singleLine = true,
            enabled = enabled,
            isError = parsed == null,
            textStyle = DshType.Mono.copy(color = DshPalette.Text),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(10.dp),
        )
        if (parsed == null) {
            Text(
                "Enter a valid number",
                Modifier.padding(top = 2.dp),
                style = DshType.Caption.copy(color = DshPalette.Danger),
            )
        }
    }
}

@Composable
private fun NestedBooleanRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f).padding(end = 8.dp),
            style = DshType.Meta.copy(color = DshPalette.TextSecondary, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        IconButton(onClick = onRemove, enabled = enabled, modifier = Modifier.size(28.dp)) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "Remove $label",
                tint = DshPalette.TextMuted,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun DepthLimitNotice() {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = DshPalette.SurfaceHigh,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(
            "Edit in Raw JSON",
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            style = DshType.Caption.copy(color = DshPalette.TextMuted),
        )
    }
}

@Composable
private fun CollapsibleNestedCard(
    title: String,
    summary: String,
    expanded: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DshPalette.SurfaceRaised,
        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = DshPalette.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    title,
                    Modifier.weight(1f),
                    style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    summary,
                    Modifier.padding(horizontal = 6.dp),
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                )
                IconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Delete $title",
                        tint = DshPalette.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (expanded) {
                HorizontalDivider(color = DshPalette.Divider)
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun AddKeyEntryDialog(
    existingKeys: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var keyName by remember { mutableStateOf("") }
    val trimmed = keyName.trim()
    val duplicate = trimmed.isNotEmpty() && trimmed in existingKeys
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Add entry", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                Text(
                    "Enter a key name for the new entry.",
                    Modifier.padding(top = 2.dp),
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                )
                OutlinedTextField(
                    value = keyName,
                    onValueChange = { keyName = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    singleLine = true,
                    isError = duplicate,
                    placeholder = { Text("e.g. openai", style = DshType.Mono.copy(color = DshPalette.TextMuted)) },
                    textStyle = DshType.Mono.copy(color = DshPalette.Text),
                    shape = RoundedCornerShape(10.dp),
                )
                if (duplicate) {
                    Text(
                        "“$trimmed” already exists.",
                        Modifier.padding(top = 4.dp),
                        style = DshType.Caption.copy(color = DshPalette.Danger),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { onConfirm(trimmed) },
                        enabled = trimmed.isNotEmpty() && !duplicate,
                    ) {
                        Text("Add")
                    }
                }
            }
        }
    }
}

@Composable
private fun JsonObjectEditor(
    obj: JsonObject,
    depth: Int,
    path: String,
    enabled: Boolean,
    onChange: (JsonObject) -> Unit,
    onErrorChange: (String, String?) -> Unit,
) {
    if (depth > MAX_NESTED_DEPTH) {
        DepthLimitNotice()
        return
    }
    var showAddDialog by remember { mutableStateOf(false) }
    var lastAddedKey by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth()) {
        if (obj.isEmpty() && depth > 0) {
            Text(
                "No entries yet.",
                Modifier.padding(vertical = 4.dp),
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
        }
        obj.entries.forEach { (key, value) ->
            val entryPath = "$path.$key"
            when (value) {
                is JsonObject -> {
                    var expanded by remember(entryPath) { mutableStateOf(key == lastAddedKey || obj.size <= 3) }
                    CollapsibleNestedCard(
                        title = key,
                        summary = complexSummaryText(value),
                        expanded = expanded,
                        enabled = enabled,
                        onToggle = { expanded = !expanded },
                        onDelete = { onChange(JsonObject(obj - key)) },
                    ) {
                        JsonObjectEditor(
                            obj = value,
                            depth = depth + 1,
                            path = entryPath,
                            enabled = enabled,
                            onChange = { updated -> onChange(JsonObject(obj + (key to updated))) },
                            onErrorChange = onErrorChange,
                        )
                    }
                }
                is JsonArray -> {
                    var expanded by remember(entryPath) { mutableStateOf(key == lastAddedKey || obj.size <= 3) }
                    CollapsibleNestedCard(
                        title = key,
                        summary = complexSummaryText(value),
                        expanded = expanded,
                        enabled = enabled,
                        onToggle = { expanded = !expanded },
                        onDelete = { onChange(JsonObject(obj - key)) },
                    ) {
                        JsonArrayEditor(
                            arr = value,
                            depth = depth + 1,
                            path = entryPath,
                            enabled = enabled,
                            onChange = { updated -> onChange(JsonObject(obj + (key to updated))) },
                            onErrorChange = onErrorChange,
                        )
                    }
                }
                is JsonNull -> {
                    NestedStringField(
                        label = key,
                        value = "",
                        sensitive = isSensitiveSettingKey(key),
                        enabled = enabled,
                        placeholder = "null",
                        onValueChange = { text -> onChange(JsonObject(obj + (key to JsonPrimitive(text)))) },
                        onRemove = { onChange(JsonObject(obj - key)) },
                    )
                }
                is JsonPrimitive -> {
                    val boolValue = if (!value.isString) value.booleanOrNull else null
                    val numValue = if (!value.isString && boolValue == null) value.doubleOrNull else null
                    when {
                        boolValue != null -> NestedBooleanRow(
                            label = key,
                            checked = boolValue,
                            enabled = enabled,
                            onCheckedChange = { checked -> onChange(JsonObject(obj + (key to JsonPrimitive(checked)))) },
                            onRemove = { onChange(JsonObject(obj - key)) },
                        )
                        numValue != null -> NestedNumericField(
                            label = key,
                            value = value,
                            path = entryPath,
                            enabled = enabled,
                            onValueChange = { updated -> onChange(JsonObject(obj + (key to updated))) },
                            onErrorChange = onErrorChange,
                            onRemove = { onChange(JsonObject(obj - key)) },
                        )
                        else -> NestedStringField(
                            label = key,
                            value = value.contentOrNull ?: "",
                            sensitive = isSensitiveSettingKey(key),
                            enabled = enabled,
                            onValueChange = { text -> onChange(JsonObject(obj + (key to JsonPrimitive(text)))) },
                            onRemove = { onChange(JsonObject(obj - key)) },
                        )
                    }
                }
            }
        }
        TextButton(
            onClick = { showAddDialog = true },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text("+ Add entry", color = DshPalette.Amber, style = DshType.Meta, fontWeight = FontWeight.Medium)
        }
    }

    if (showAddDialog) {
        AddKeyEntryDialog(
            existingKeys = obj.keys,
            onDismiss = { showAddDialog = false },
            onConfirm = { newKey ->
                val sibling = obj.values.firstOrNull()
                val newValue = if (sibling != null) emptySkeletonFrom(sibling) else JsonPrimitive("")
                lastAddedKey = newKey
                showAddDialog = false
                onChange(JsonObject(obj + (newKey to newValue)))
            },
        )
    }
}

@Composable
private fun JsonArrayEditor(
    arr: JsonArray,
    depth: Int,
    path: String,
    enabled: Boolean,
    onChange: (JsonArray) -> Unit,
    onErrorChange: (String, String?) -> Unit,
) {
    if (depth > MAX_NESTED_DEPTH) {
        DepthLimitNotice()
        return
    }
    var lastAddedIndex by remember { mutableStateOf<Int?>(null) }

    fun replaceAt(index: Int, updated: JsonElement) {
        val next = arr.toMutableList()
        next[index] = updated
        onChange(JsonArray(next))
    }

    fun removeAt(index: Int) {
        val next = arr.toMutableList()
        next.removeAt(index)
        onChange(JsonArray(next))
    }

    Column(Modifier.fillMaxWidth()) {
        if (arr.isEmpty()) {
            Text(
                "No items yet.",
                Modifier.padding(vertical = 4.dp),
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
        }
        arr.forEachIndexed { index, item ->
            val itemPath = "$path[$index]"
            when (item) {
                is JsonObject -> {
                    val hint = (item["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (item["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (item["title"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                    val headerTitle = if (hint != null) "#${index + 1} · $hint" else "Item #${index + 1}"
                    var expanded by remember(itemPath) {
                        mutableStateOf(index == lastAddedIndex || arr.size <= 3)
                    }
                    CollapsibleNestedCard(
                        title = headerTitle,
                        summary = complexSummaryText(item),
                        expanded = expanded,
                        enabled = enabled,
                        onToggle = { expanded = !expanded },
                        onDelete = { removeAt(index) },
                    ) {
                        JsonObjectEditor(
                            obj = item,
                            depth = depth + 1,
                            path = itemPath,
                            enabled = enabled,
                            onChange = { updated -> replaceAt(index, updated) },
                            onErrorChange = onErrorChange,
                        )
                    }
                }
                is JsonArray -> {
                    var expanded by remember(itemPath) {
                        mutableStateOf(index == lastAddedIndex || arr.size <= 3)
                    }
                    CollapsibleNestedCard(
                        title = "Item #${index + 1}",
                        summary = complexSummaryText(item),
                        expanded = expanded,
                        enabled = enabled,
                        onToggle = { expanded = !expanded },
                        onDelete = { removeAt(index) },
                    ) {
                        JsonArrayEditor(
                            arr = item,
                            depth = depth + 1,
                            path = itemPath,
                            enabled = enabled,
                            onChange = { updated -> replaceAt(index, updated) },
                            onErrorChange = onErrorChange,
                        )
                    }
                }
                is JsonNull -> {
                    NestedStringField(
                        label = "Item #${index + 1}",
                        value = "",
                        sensitive = false,
                        enabled = enabled,
                        placeholder = "null",
                        onValueChange = { text -> replaceAt(index, JsonPrimitive(text)) },
                        onRemove = { removeAt(index) },
                    )
                }
                is JsonPrimitive -> {
                    val boolValue = if (!item.isString) item.booleanOrNull else null
                    val numValue = if (!item.isString && boolValue == null) item.doubleOrNull else null
                    when {
                        boolValue != null -> NestedBooleanRow(
                            label = "Item #${index + 1}",
                            checked = boolValue,
                            enabled = enabled,
                            onCheckedChange = { checked -> replaceAt(index, JsonPrimitive(checked)) },
                            onRemove = { removeAt(index) },
                        )
                        numValue != null -> NestedNumericField(
                            label = "Item #${index + 1}",
                            value = item,
                            path = itemPath,
                            enabled = enabled,
                            onValueChange = { updated -> replaceAt(index, updated) },
                            onErrorChange = onErrorChange,
                            onRemove = { removeAt(index) },
                        )
                        else -> NestedStringField(
                            label = "Item #${index + 1}",
                            value = item.contentOrNull ?: "",
                            sensitive = false,
                            enabled = enabled,
                            onValueChange = { text -> replaceAt(index, JsonPrimitive(text)) },
                            onRemove = { removeAt(index) },
                        )
                    }
                }
            }
        }
        TextButton(
            onClick = {
                val template = arr.firstOrNull { it is JsonObject } ?: arr.firstOrNull()
                val newItem = if (template != null) emptySkeletonFrom(template) else JsonPrimitive("")
                lastAddedIndex = arr.size
                onChange(JsonArray(arr + newItem))
            },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text("+ Add item", color = DshPalette.Amber, style = DshType.Meta, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun RawJsonToggle(active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else DshPalette.SurfaceHigh,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else DshPalette.Outline.copy(alpha = 0.55f),
        ),
        modifier = Modifier.clip(RoundedCornerShape(50.dp)).clickable(onClick = onClick),
    ) {
        Text(
            "{ } Raw JSON",
            Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            style = DshType.Caption,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.primary else DshPalette.TextSecondary,
        )
    }
}

@Composable
internal fun SettingsFriendlyEditor(
    ns: SettingsNamespace,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (JsonObject) -> Unit,
) {
    val original = remember(ns.ns, ns.revision) {
        runCatching { Json.parseToJsonElement(ns.value).jsonObject }.getOrElse { JsonObject(emptyMap()) }
    }
    val fields = remember(ns.ns, ns.revision) { friendlySettingsFields(ns) }
    var draft by remember(ns.ns, ns.revision) { mutableStateOf(original) }
    var rawMode by remember(ns.ns, ns.revision) { mutableStateOf(false) }
    var rawText by remember(ns.ns, ns.revision) { mutableStateOf(prettyJson(ns.value)) }
    var localError by remember(ns.ns, ns.revision) { mutableStateOf<String?>(null) }
    val nestedErrors = remember(ns.ns, ns.revision) { mutableStateMapOf<String, String>() }
    val shownError = localError ?: error

    fun setNestedError(path: String, message: String?) {
        if (message == null) nestedErrors.remove(path) else nestedErrors[path] = message
    }

    fun toggleRaw() {
        localError = null
        if (!rawMode) {
            val nestedErr = nestedErrors.values.firstOrNull()
            if (nestedErr != null) {
                localError = nestedErr
                return
            }
            val (normalized, validationError) = normalizeNumberDraft(fields, draft)
            if (validationError != null) {
                localError = validationError
                return
            }
            rawText = prettyJson(normalized.toString())
            rawMode = true
        } else {
            val parsed = try {
                Json.parseToJsonElement(rawText).jsonObject
            } catch (t: Throwable) {
                localError = "Invalid JSON: ${t.message ?: t.javaClass.simpleName}"
                return
            }
            nestedErrors.clear()
            draft = parsed
            rawMode = false
        }
    }

    fun save() {
        localError = null
        val candidate: JsonObject? = if (rawMode) {
            try {
                Json.parseToJsonElement(rawText).jsonObject
            } catch (t: Throwable) {
                localError = "Invalid JSON: ${t.message ?: t.javaClass.simpleName}"
                null
            }
        } else {
            val nestedErr = nestedErrors.values.firstOrNull()
            if (nestedErr != null) {
                localError = nestedErr
                null
            } else {
                normalizeNumberDraft(fields, draft).also { (_, message) -> localError = message }.first
            }
        }
        if (candidate != null) onSave(candidate)
    }

    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            friendlyNamespaceTitle(ns.ns),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DshPalette.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            ns.ns + " · " + if (ns.revision > 0) "Modified · rev ${ns.revision}" else "Default values",
                            Modifier.padding(top = 2.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RawJsonToggle(rawMode) { toggleRaw() }
                    IconButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close settings editor",
                            modifier = Modifier.size(16.dp),
                            tint = DshPalette.TextMuted,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                when {
                    rawMode -> OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        modifier = Modifier.weight(1f, fill = false).heightIn(min = 200.dp).fillMaxWidth(),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        enabled = !saving,
                    )
                    fields.isEmpty() -> Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                "No entries configured yet.",
                                Modifier.padding(bottom = 4.dp),
                                style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                            )
                        }
                        JsonObjectEditor(
                            obj = draft,
                            depth = 0,
                            path = "root",
                            enabled = !saving,
                            onChange = { draft = it },
                            onErrorChange = ::setNestedError,
                        )
                    }
                    else -> Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    ) {
                        fields.forEach { field ->
                            val current = draft[field.key] ?: field.defaultValue
                            when (field.kind) {
                                FriendlyFieldKind.SWITCH -> FriendlySwitch(
                                    field,
                                    checked = (current as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false,
                                ) { checked ->
                                    draft = JsonObject(draft + (field.key to JsonPrimitive(checked)))
                                }
                                FriendlyFieldKind.ENUM -> FriendlyEnum(
                                    field,
                                    selectedValue = valueText(current),
                                ) { selected ->
                                    draft = JsonObject(draft + (field.key to JsonPrimitive(selected)))
                                }
                                FriendlyFieldKind.TEXT -> FriendlyTextField(
                                    field,
                                    value = valueText(current),
                                    number = false,
                                ) { text ->
                                    draft = JsonObject(draft + (field.key to JsonPrimitive(text)))
                                }
                                FriendlyFieldKind.NUMBER -> FriendlyTextField(
                                    field,
                                    value = valueText(current),
                                    number = true,
                                ) { text ->
                                    draft = JsonObject(draft + (field.key to JsonPrimitive(text)))
                                }
                                FriendlyFieldKind.COMPLEX -> {
                                    val effectiveValue = current
                                        ?: if (field.complexKind == "array") JsonArray(emptyList()) else JsonObject(emptyMap())
                                    val summaryText = if (field.summary != GENERIC_COMPLEX_SUMMARY) {
                                        field.summary
                                    } else {
                                        complexSummaryText(effectiveValue)
                                    }
                                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                        Text(field.title, style = DshType.TitleSmall.copy(color = DshPalette.Text))
                                        Text(
                                            summaryText,
                                            Modifier.padding(top = 2.dp, bottom = 4.dp),
                                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                        )
                                        when (effectiveValue) {
                                            is JsonObject -> JsonObjectEditor(
                                                obj = effectiveValue,
                                                depth = 0,
                                                path = field.key,
                                                enabled = !saving,
                                                onChange = { updated ->
                                                    draft = JsonObject(draft + (field.key to updated))
                                                },
                                                onErrorChange = ::setNestedError,
                                            )
                                            is JsonArray -> JsonArrayEditor(
                                                arr = effectiveValue,
                                                depth = 0,
                                                path = field.key,
                                                enabled = !saving,
                                                onChange = { updated ->
                                                    draft = JsonObject(draft + (field.key to updated))
                                                },
                                                onErrorChange = ::setNestedError,
                                            )
                                            is JsonNull -> NestedStringField(
                                                label = field.key,
                                                value = "",
                                                sensitive = isSensitiveSettingKey(field.key),
                                                enabled = !saving,
                                                placeholder = "null",
                                                onValueChange = { text ->
                                                    draft = JsonObject(draft + (field.key to JsonPrimitive(text)))
                                                },
                                                onRemove = {
                                                    draft = JsonObject(draft - field.key)
                                                },
                                            )
                                            is JsonPrimitive -> {
                                                val boolValue = if (!effectiveValue.isString) effectiveValue.booleanOrNull else null
                                                val numValue = if (!effectiveValue.isString && boolValue == null) effectiveValue.doubleOrNull else null
                                                when {
                                                    boolValue != null -> NestedBooleanRow(
                                                        label = field.key,
                                                        checked = boolValue,
                                                        enabled = !saving,
                                                        onCheckedChange = { checked ->
                                                            draft = JsonObject(draft + (field.key to JsonPrimitive(checked)))
                                                        },
                                                        onRemove = { draft = JsonObject(draft - field.key) },
                                                    )
                                                    numValue != null -> NestedNumericField(
                                                        label = field.key,
                                                        value = effectiveValue,
                                                        path = field.key,
                                                        enabled = !saving,
                                                        onValueChange = { updated ->
                                                            draft = JsonObject(draft + (field.key to updated))
                                                        },
                                                        onErrorChange = ::setNestedError,
                                                        onRemove = { draft = JsonObject(draft - field.key) },
                                                    )
                                                    else -> NestedStringField(
                                                        label = field.key,
                                                        value = effectiveValue.contentOrNull ?: "",
                                                        sensitive = isSensitiveSettingKey(field.key),
                                                        enabled = !saving,
                                                        onValueChange = { text ->
                                                            draft = JsonObject(draft + (field.key to JsonPrimitive(text)))
                                                        },
                                                        onRemove = { draft = JsonObject(draft - field.key) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                shownError?.let {
                    Text(
                        it,
                        Modifier.padding(top = 6.dp),
                        color = DshPalette.Danger,
                        fontSize = 12.sp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { save() }, enabled = !saving) {
                        Text(if (saving) "Saving…" else "Save")
                    }
                }
            }
        }
    }
}
