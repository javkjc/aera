package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

private fun valueText(value: JsonElement?): String = when (value) {
    null -> ""
    is JsonPrimitive -> value.contentOrNull ?: ""
    else -> value.toString()
}

private fun normalizeNumberDraft(fields: List<FriendlySettingField>, draft: JsonObject): Pair<JsonObject, String?> {
    var next = draft
    for (field in fields.filter { it.kind == FriendlyFieldKind.NUMBER }) {
        val previous = next[field.key] ?: field.defaultValue
        if (previous == null) continue
        val text = valueText(previous)
        val number = text.toDoubleOrNull() ?: return draft to "Enter a number for “${field.title}”."
        if (number.isNaN() || number.isInfinite()) return draft to "Enter a finite number for “${field.title}”."
        next = JsonObject(next + (field.key to JsonPrimitive(number)))
    }
    return next to null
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
            shape = RoundedCornerShape(10.dp),
        )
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
    val shownError = localError ?: error

    fun toggleRaw() {
        localError = null
        if (!rawMode) {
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
            normalizeNumberDraft(fields, draft).also { (_, message) -> localError = message }.first
        }
        if (candidate != null) onSave(candidate)
    }

    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.93f),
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
                Spacer(Modifier.height(4.dp))
                when {
                    rawMode -> OutlinedTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        enabled = !saving,
                    )
                    fields.isEmpty() -> Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            "This namespace has no friendly fields. Use { } Raw JSON to edit it.",
                            style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                        )
                    }
                    else -> Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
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
                                FriendlyFieldKind.COMPLEX -> Column(
                                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                ) {
                                    Text(field.title, style = DshType.TitleSmall.copy(color = DshPalette.Text))
                                    Text(
                                        field.summary,
                                        Modifier.padding(top = 2.dp),
                                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                    )
                                }
                            }
                        }
                    }
                }
                shownError?.let {
                    Text(
                        it,
                        Modifier.padding(top = 4.dp),
                        color = DshPalette.Danger,
                        fontSize = 12.sp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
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
