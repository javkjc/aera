package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class DefaultModelSelection(val provider: String, val model: String, val effort: String?)

internal fun parseDefaultModel(value: String?): DefaultModelSelection? {
    val obj = try {
        Json.parseToJsonElement(value.orEmpty()).jsonObject
    } catch (t: Throwable) {
        return null
    }
    val provider = obj["provider"]?.jsonPrimitive?.contentOrNull ?: return null
    val model = obj["model"]?.jsonPrimitive?.contentOrNull ?: return null
    return DefaultModelSelection(provider, model, obj["reasoningEffort"]?.jsonPrimitive?.contentOrNull)
}

internal fun defaultModelLabel(namespaces: List<SettingsNamespace>): String {
    val selected = parseDefaultModel(namespaces.firstOrNull { it.ns == "agent-default-model" }?.value)
    return selected?.model?.let(::shortModelName)?.takeIf { it.isNotBlank() } ?: "Choose a default"
}

internal fun voiceLocaleValue(locale: String): String = locale.ifBlank { "System default" }

@Composable
internal fun SettingsModelsDefaultsPage(
    client: DshClient,
    namespaces: List<SettingsNamespace>,
    onBack: () -> Unit,
    onReloadSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<ModelGroup>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val defaultNs = namespaces.firstOrNull { it.ns == "agent-default-model" }
    val default = remember(defaultNs?.value) { parseDefaultModel(defaultNs?.value) }
    val activeChoice = remember(groups, default) {
        groups.flatMap { it.models }.firstOrNull {
            it.model == default?.model && (default.provider.isBlank() || it.provider == default.provider)
        }
    }

    fun saveDefault(choice: ModelChoice, effort: String?, message: String) {
        val ns = defaultNs ?: return
        if (saving) return
        if (default?.model == choice.model && default.provider == choice.provider && default.effort == effort) return
        saving = true
        saveError = null
        notice = null
        val original = try {
            Json.parseToJsonElement(ns.value).jsonObject
        } catch (t: Throwable) {
            JsonObject(emptyMap())
        }
        var updated = JsonObject(
            original + ("provider" to JsonPrimitive(choice.provider)) +
                ("model" to JsonPrimitive(choice.model)),
        )
        updated = if (effort != null) {
            JsonObject(updated + ("reasoningEffort" to JsonPrimitive(effort)))
        } else {
            JsonObject(updated - "reasoningEffort")
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) { client.settingsReplace(ns.ns, updated, ns.revision) }
                notice = message
                onReloadSettings()
            } catch (t: Throwable) {
                saveError = t.message ?: t.javaClass.simpleName
            } finally {
                saving = false
            }
        }
    }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            groups = withContext(Dispatchers.IO) { client.modelCatalog() }
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Models & Defaults", "Default model and reasoning for new chats") { onBack() }
        when {
            loading && groups.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text("Loading models…", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                }
            }
            error != null -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(error ?: "", style = DshType.BodySmall.copy(color = DshPalette.Danger))
                TextButton(onClick = { reload++ }) { Text("Retry") }
            }
            else -> LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            ) {
                item(key = "models-default-summary") {
                    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
                        Text("DEFAULT FOR NEW CHATS", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                        Text(
                            activeChoice?.name ?: default?.model ?: "No default model set",
                            Modifier.padding(top = 4.dp),
                            style = DshType.Title.copy(color = DshPalette.Text),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        val detail = listOfNotNull(
                            activeChoice?.let { prettyProviderName(it.providerName) },
                            default?.effort?.let { "reasoning $it" },
                        ).joinToString(" · ")
                        if (detail.isNotBlank()) {
                            Text(detail, style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                        if (activeChoice != null && activeChoice.efforts.isNotEmpty()) {
                            Text(
                                "DEFAULT REASONING",
                                Modifier.padding(top = 12.dp),
                                style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                            )
                            Text(
                                "How much effort new sessions spend thinking before replying.",
                                Modifier.padding(top = 2.dp),
                                style = DshType.Caption.copy(color = DshPalette.TextMuted),
                            )
                            val selectedEffort = default?.effort?.takeIf { it in activeChoice.efforts }
                                ?: activeChoice.defaultEffort
                            Row(
                                Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                activeChoice.efforts.forEach { effort ->
                                    val selected = effort == selectedEffort
                                    Surface(
                                        shape = RoundedCornerShape(50.dp),
                                        color = if (selected) DshPalette.Amber else DshPalette.SurfaceHigh,
                                        modifier = Modifier.clip(RoundedCornerShape(50.dp))
                                            .clickable(enabled = !saving) {
                                                saveDefault(
                                                    activeChoice,
                                                    effort,
                                                    "Default reasoning set to ${effortDisplayName(effort)}.",
                                                )
                                            },
                                    ) {
                                        Text(
                                            effortDisplayName(effort),
                                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            style = DshType.Meta.copy(
                                                color = if (selected) DshPalette.OnAmber else DshPalette.TextSecondary,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            "New sessions start with this model. Existing sessions keep their current model.",
                            Modifier.padding(top = 4.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                        notice?.let {
                            Text(it, Modifier.padding(top = 4.dp), style = DshType.Caption.copy(color = DshPalette.Success))
                        }
                        saveError?.let {
                            Text(it, Modifier.padding(top = 4.dp), style = DshType.Caption.copy(color = DshPalette.Danger))
                        }
                    }
                }
                groupedModelChoices(groups).forEach { group ->
                    item(key = "default-provider-${group.name}") {
                        Text(
                            group.name,
                            Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 2.dp),
                            style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                        )
                    }
                    group.models.forEachIndexed { index, choice ->
                        item(key = "default-model-${choice.provider}/${choice.model}") {
                            DefaultModelRow(
                                choice = choice,
                                isCurrent = default?.model == choice.model && default.provider == choice.provider,
                                enabled = defaultNs != null && !saving,
                                onClick = {
                                    // Tapping the current model must not silently reset its chosen effort.
                                    if (default?.model == choice.model && default.provider == choice.provider) {
                                        return@DefaultModelRow
                                    }
                                    saveDefault(
                                        choice,
                                        choice.defaultEffort ?: choice.efforts.firstOrNull(),
                                        "Default model set to ${choice.name}.",
                                    )
                                },
                            )
                            androidx.compose.material3.HorizontalDivider(color = DshPalette.Divider)
                        }
                    }
                }
                item(key = "models-bottom") { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun DefaultModelRow(
    choice: ModelChoice,
    isCurrent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            choice.name,
            Modifier.weight(1f),
            fontSize = 14.sp,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isCurrent) DshPalette.Amber else DshPalette.Text,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (isCurrent) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Default model",
                tint = DshPalette.Amber,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun SettingsVoicePage(
    voiceLocale: String,
    autoSend: Boolean,
    onVoiceLocaleChange: (String) -> Unit,
    onAutoSendChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Voice", "Speech input and hand-off") { onBack() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("SPEECH LOCALE", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(
                        "Language sent to the phone's speech recognizer. Leave blank to follow the system language (${Locale.getDefault().toLanguageTag()}).",
                        Modifier.padding(top = 6.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    OutlinedTextField(
                        value = voiceLocale,
                        onValueChange = onVoiceLocaleChange,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        placeholder = { Text("System default", fontSize = 12.sp) },
                        singleLine = true,
                        label = { Text("Locale code, e.g. en-US", fontSize = 12.sp) },
                        shape = RoundedCornerShape(10.dp),
                    )
                    TextButton(
                        onClick = { onVoiceLocaleChange("") },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                        enabled = voiceLocale.isNotBlank(),
                    ) { Text("Use system default", fontSize = 12.sp) }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Auto-send recognised speech", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                        Text(
                            "Send as soon as speech recognition returns text. Off inserts the words so you can edit.",
                            Modifier.padding(top = 2.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                    }
                    Switch(checked = autoSend, onCheckedChange = onAutoSendChange)
                }
            }
            Text("Changes apply immediately to voice input.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
        }
    }
}

@Composable
internal fun SettingsDiagnosticsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var crash by remember { mutableStateOf(AppDiagnostics.readCrash(context)) }
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Diagnostics & Crash log", "Local, redacted crash details") { onBack() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("LAST CRASH", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    if (crash == null) {
                        Text(
                            "No crash recorded on this phone.",
                            Modifier.padding(top = 6.dp),
                            style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                        )
                    } else {
                        Text(
                            "last-crash.txt · ${formatRelativeTime(AppDiagnostics.crashModifiedAt(context) ?: 0L, System.currentTimeMillis())}",
                            Modifier.padding(top = 4.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                        Surface(
                            color = DshPalette.ToolBackground,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            Text(
                                crash.orEmpty(),
                                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(10.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = DshPalette.CodeText,
                            )
                        }
                    }
                }
            }
            Button(
                onClick = {
                    AppDiagnostics.copyDiagnostics(context)
                    copied = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Copy diagnostics") }
            if (copied) {
                Text("Diagnostics copied to clipboard.", style = DshType.Caption.copy(color = DshPalette.Success))
            }
            Text(
                "Includes app version, Android/device details and last-crash.txt. Tokens, cookies and user names are redacted. Nothing is uploaded.",
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
            if (crash != null) {
                TextButton(onClick = {
                    AppDiagnostics.clearCrash(context)
                    crash = null
                    copied = false
                }) { Text("Clear crash log", color = DshPalette.TextSecondary) }
            }
        }
    }
}
