package com.zeren.aera

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.BARGE_IN_HANDS_FREE
import com.zeren.aera.data.BARGE_IN_SENSITIVITY_HIGH
import com.zeren.aera.data.BARGE_IN_SENSITIVITY_LOW
import com.zeren.aera.data.BARGE_IN_SENSITIVITY_MEDIUM
import com.zeren.aera.data.BARGE_IN_TAP_ONLY
import com.zeren.aera.data.BARGE_IN_WAKE
import com.zeren.aera.data.CV_REFRESH_BALANCED
import com.zeren.aera.data.CV_REFRESH_SAVER
import com.zeren.aera.data.CV_REFRESH_SMOOTH
import com.zeren.aera.data.CompositeOnDeviceAi
import com.zeren.aera.data.DEFAULT_BARGE_IN_SENSITIVITY
import com.zeren.aera.data.DEFAULT_CV_REFRESH_PRESET
import com.zeren.aera.data.DEFAULT_GATEKEEPER_MODE
import com.zeren.aera.data.DEFAULT_VOICE_PITCH
import com.zeren.aera.data.DEFAULT_VOICE_SPEECH_RATE
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.GATEKEEPER_AUTO
import com.zeren.aera.data.GATEKEEPER_OFF
import com.zeren.aera.data.GATEKEEPER_RULES
import com.zeren.aera.data.GeminiNanoDownloadState
import com.zeren.aera.data.LocalModelStore
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.OnDeviceAiStatus
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.data.isConfiguredImageModelStale
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsModelsDefaultsPage(
    client: DshClient,
    namespaces: List<SettingsNamespace>,
    onBack: () -> Unit,
    onReloadSettings: () -> Unit,
    appPrefs: AppPreferences? = null,
    onOpenNamespace: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resolvedPrefs = remember(appPrefs, context) { appPrefs ?: AppPreferences(context) }
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<ModelGroup>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var imageModelProvider by remember(resolvedPrefs) { mutableStateOf(resolvedPrefs.imageModelProvider) }
    var imageModelId by remember(resolvedPrefs) { mutableStateOf(resolvedPrefs.imageModelId) }
    var imageModelName by remember(resolvedPrefs) { mutableStateOf(resolvedPrefs.imageModelName) }
    var showImageModelPicker by remember { mutableStateOf(false) }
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
                item(key = "models-image-model") {
                    val hasImageModel = imageModelProvider.isNotBlank() && imageModelId.isNotBlank()
                    val imageModelStale = isConfiguredImageModelStale(
                        groups = groups,
                        catalogLoaded = !loading && error == null,
                        provider = imageModelProvider,
                        modelId = imageModelId,
                    )
                    val imageModelLabel = if (hasImageModel) {
                        imageModelName.ifBlank { imageModelId }
                    } else {
                        "None (off)"
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = DshPalette.SurfaceRaised,
                        border = BorderStroke(
                            1.dp,
                            if (imageModelStale) DshPalette.Warning.copy(alpha = 0.65f) else DshPalette.Outline.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showImageModelPicker = true },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    "IMAGE GENERATION MODEL",
                                    style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                                )
                                Text(
                                    imageModelLabel,
                                    Modifier.padding(top = 4.dp),
                                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (imageModelStale) {
                                    Row(
                                        Modifier.padding(top = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            "Not available on this host",
                                            style = DshType.Caption.copy(
                                                color = DshPalette.Warning,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                        TextButton(
                                            onClick = {
                                                resolvedPrefs.clearImageModel()
                                                imageModelProvider = ""
                                                imageModelId = ""
                                                imageModelName = ""
                                            },
                                        ) {
                                            Text("Clear", fontSize = 12.sp)
                                        }
                                    }
                                }
                                Text(
                                    "Used automatically for image-generation requests, then restores your chat model.",
                                    Modifier.padding(top = 2.dp),
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                            }
                            OutlinedButton(onClick = { showImageModelPicker = true }) {
                                Text(if (hasImageModel) "Change" else "Choose", fontSize = 12.sp)
                            }
                        }
                    }
                }
                if (onOpenNamespace != null) {
                    item(key = "models-providers") {
                        val providerNamespaces = remember(namespaces) {
                            val llm = namespaces.map { it.ns }.filter { it.startsWith("llm-") }.sorted()
                            val ordered = if ("llm-pi-ai" in llm) {
                                listOf("llm-pi-ai") + llm.filter { it != "llm-pi-ai" }
                            } else {
                                llm
                            }
                            ordered.ifEmpty { listOf("llm-pi-ai") }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DshPalette.SurfaceRaised,
                            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                                Text(
                                    "MODEL PROVIDERS & API KEYS",
                                    style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                                )
                                Text(
                                    "Add custom models, base URLs, and API keys directly in Aera.",
                                    Modifier.padding(top = 4.dp),
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                                Row(
                                    Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    providerNamespaces.forEach { nsName ->
                                        val isPrimary = nsName == "llm-pi-ai"
                                        Surface(
                                            shape = RoundedCornerShape(50.dp),
                                            color = if (isPrimary) DshPalette.AmberContainer else DshPalette.SurfaceHigh,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isPrimary) DshPalette.Amber.copy(alpha = 0.45f)
                                                else DshPalette.Outline.copy(alpha = 0.55f),
                                            ),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50.dp))
                                                .clickable { onOpenNamespace(nsName) },
                                        ) {
                                            Text(
                                                friendlyNamespaceTitle(nsName),
                                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                style = DshType.Meta.copy(
                                                    color = if (isPrimary) DshPalette.Text else DshPalette.TextSecondary,
                                                    fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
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
                            HorizontalDivider(color = DshPalette.Divider)
                        }
                    }
                }
                item(key = "models-bottom") { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
    if (showImageModelPicker) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val hasImageModel = imageModelProvider.isNotBlank() && imageModelId.isNotBlank()
        val providerGroups = remember(groups) { groupedModelChoices(groups) }
        ModalBottomSheet(
            onDismissRequest = { showImageModelPicker = false },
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
                        Text("IMAGE GENERATION MODEL", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                        Text(
                            "Used automatically for image-generation requests, then restores your chat model.",
                            Modifier.padding(top = 3.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                    }
                    IconButton(onClick = { showImageModelPicker = false }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close image model picker",
                            modifier = Modifier.size(16.dp),
                            tint = DshPalette.TextMuted,
                        )
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(top = 8.dp)) {
                    item(key = "image-model-none") {
                        val selected = !hasImageModel
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    resolvedPrefs.clearImageModel()
                                    imageModelProvider = ""
                                    imageModelId = ""
                                    imageModelName = ""
                                    showImageModelPicker = false
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "None (off)",
                                Modifier.weight(1f),
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) DshPalette.Amber else DshPalette.Text,
                            )
                            if (selected) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = DshPalette.Amber,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        HorizontalDivider(color = DshPalette.Divider)
                    }
                    providerGroups.forEach { group ->
                        item(key = "image-provider-${group.name}") {
                            Text(
                                group.name,
                                Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 2.dp),
                                style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                            )
                        }
                        group.models.forEach { choice ->
                            item(key = "image-model-${choice.provider}/${choice.model}") {
                                val selected = imageModelProvider.equals(choice.provider, ignoreCase = true) &&
                                    imageModelId == choice.model
                                DefaultModelRow(
                                    choice = choice,
                                    isCurrent = selected,
                                    enabled = true,
                                    onClick = {
                                        resolvedPrefs.imageModelProvider = choice.provider
                                        resolvedPrefs.imageModelId = choice.model
                                        resolvedPrefs.imageModelName = choice.name
                                        imageModelProvider = choice.provider
                                        imageModelId = choice.model
                                        imageModelName = choice.name
                                        showImageModelPicker = false
                                    },
                                )
                                HorizontalDivider(color = DshPalette.Divider)
                            }
                        }
                    }
                }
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
    speechRate: Float,
    pitch: Float,
    bargeInMode: String,
    bargeInSensitivity: String = DEFAULT_BARGE_IN_SENSITIVITY,
    loudspeakerBargeIn: Boolean = AppPreferences.DEFAULT_LOUDSPEAKER_BARGE_IN,
    gatekeeperMode: String = DEFAULT_GATEKEEPER_MODE,
    computerViewRefreshPreset: String = DEFAULT_CV_REFRESH_PRESET,
    onVoiceLocaleChange: (String) -> Unit,
    onAutoSendChange: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onBargeInModeChange: (String) -> Unit,
    onBargeInSensitivityChange: (String) -> Unit = {},
    onLoudspeakerBargeInChange: (Boolean) -> Unit = {},
    onGatekeeperModeChange: (String) -> Unit = {},
    onComputerViewRefreshPresetChange: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Voice", "Speech input and Live playback") { onBack() }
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
                Column(Modifier.padding(16.dp)) {
                    Text("INTERRUPTION MODE", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(
                        "Choose how Live mode handles interruptions when you talk while Aera is speaking or working.",
                        Modifier.padding(top = 6.dp, bottom = 8.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            BARGE_IN_HANDS_FREE to "Hands-free",
                            BARGE_IN_WAKE to "Wake (\"Aera\")",
                            BARGE_IN_TAP_ONLY to "Tap only",
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = bargeInMode == value,
                                onClick = { onBargeInModeChange(value) },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                    }
                    val helperText = when (bargeInMode) {
                        BARGE_IN_WAKE ->
                            "Ignores side conversations — only sends/steers when you say \"Aera …\" (or \"stop\" / \"cancel\")."
                        BARGE_IN_TAP_ONLY ->
                            "Disables automatic mic interruption; use the Interrupt button when you want to speak."
                        else ->
                            "Any sustained speech interrupts (best in a quiet room or with earbuds)."
                    }
                    Text(
                        helperText,
                        Modifier.padding(top = 6.dp),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    )
                    if (bargeInMode != BARGE_IN_TAP_ONLY) {
                        Text(
                            "Barge-in sensitivity",
                            Modifier.padding(top = 12.dp, bottom = 4.dp),
                            style = DshType.TitleSmall.copy(color = DshPalette.Text),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                BARGE_IN_SENSITIVITY_LOW to "Low",
                                BARGE_IN_SENSITIVITY_MEDIUM to "Medium",
                                BARGE_IN_SENSITIVITY_HIGH to "High",
                            ).forEach { (value, label) ->
                                FilterChip(
                                    selected = bargeInSensitivity == value,
                                    onClick = { onBargeInSensitivityChange(value) },
                                    label = { Text(label, fontSize = 12.sp) },
                                )
                            }
                        }
                        Text(
                            when (bargeInSensitivity) {
                                BARGE_IN_SENSITIVITY_HIGH -> "Triggers easily on softer speech (best in quiet spaces)."
                                BARGE_IN_SENSITIVITY_LOW -> "Requires stronger voice above room/speaker echo to interrupt."
                                else -> "Balanced threshold that adapts above post-AEC speaker echo."
                            },
                            Modifier.padding(top = 2.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Text(
                                    "Loudspeaker hands-free interrupt",
                                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                )
                                Text(
                                    "Uses hardware echo cancellation so you can interrupt Aera mid-sentence without earbuds.",
                                    Modifier.padding(top = 2.dp),
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                            }
                            Switch(checked = loudspeakerBargeIn, onCheckedChange = onLoudspeakerBargeInChange)
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("COMPUTER VIEW REFRESH RATE", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(
                        "Desktop capture cadence while Live mode, computer-use tools, or Take over are active.",
                        Modifier.padding(top = 6.dp, bottom = 8.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            CV_REFRESH_SMOOTH to "Smooth ~6 fps",
                            CV_REFRESH_BALANCED to "Balanced ~3 fps",
                            CV_REFRESH_SAVER to "Data saver",
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = computerViewRefreshPreset == value,
                                onClick = { onComputerViewRefreshPresetChange(value) },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                    }
                    Text(
                        when (computerViewRefreshPreset) {
                            CV_REFRESH_SMOOTH -> "Lowest latency (~160–180 ms active, 600 ms preview). Uses more bandwidth."
                            CV_REFRESH_SAVER -> "Lower bandwidth (~500–850 ms active, 1.4 s preview)."
                            else -> "Recommended balance (~320–360 ms active, 850 ms preview)."
                        },
                        Modifier.padding(top = 4.dp),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    )
                }
            }
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val onDeviceAi = remember(context) { CompositeOnDeviceAi(context) }
            var modelRevision by remember { mutableIntStateOf(0) }
            var aiStatus by remember { mutableStateOf(OnDeviceAiStatus.RULES_ONLY) }
            var modelSizeBytes by remember { mutableLongStateOf(0L) }
            val nanoDownloading by GeminiNanoDownloadState.isDownloading.collectAsState()
            val nanoDownloadedBytes by GeminiNanoDownloadState.downloadedBytes.collectAsState()
            val nanoDownloadError by GeminiNanoDownloadState.lastError.collectAsState()
            var localDownloading by remember { mutableStateOf(false) }
            var localDownloadBytes by remember { mutableLongStateOf(0L) }
            var localDownloadTotalBytes by remember { mutableLongStateOf(-1L) }
            var localDownloadJob by remember { mutableStateOf<Job?>(null) }
            var localImporting by remember { mutableStateOf(false) }
            var modelActionError by remember { mutableStateOf<String?>(null) }

            DisposableEffect(onDeviceAi) {
                onDispose {
                    localDownloadJob?.cancel()
                    if (!GeminiNanoDownloadState.detachIfActive(onDeviceAi)) {
                        onDeviceAi.close()
                    }
                }
            }

            LaunchedEffect(gatekeeperMode, modelRevision, nanoDownloading) {
                aiStatus = onDeviceAi.resolveStatus()
                modelSizeBytes = LocalModelStore.modelSizeBytes(context)
                while (aiStatus == OnDeviceAiStatus.GEMINI_NANO_DOWNLOADING || nanoDownloading) {
                    delay(1_500L)
                    aiStatus = onDeviceAi.resolveStatus()
                }
            }

            val importModelLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri == null || localDownloading || localImporting) return@rememberLauncherForActivityResult
                localImporting = true
                modelActionError = null
                GeminiNanoDownloadState.clearError()
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            LocalModelStore.importFromUri(context, uri)
                        }
                        modelRevision++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        modelActionError = t.message ?: t.javaClass.simpleName
                    } finally {
                        localImporting = false
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("ON-DEVICE GATEKEEPER", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(
                        "Optional on-device voice filter, local command handler, and concise speech presenter.",
                        Modifier.padding(top = 6.dp, bottom = 8.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            GATEKEEPER_OFF to "Off",
                            GATEKEEPER_RULES to "Rules",
                            GATEKEEPER_AUTO to "Auto",
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = gatekeeperMode == value,
                                onClick = { onGatekeeperModeChange(value) },
                                label = { Text(label, fontSize = 12.sp) },
                            )
                        }
                    }
                    val formatMb = String.format(Locale.US, "%.0f", modelSizeBytes / (1024.0 * 1024.0))
                    val gatekeeperStatus: String? = when (gatekeeperMode) {
                        GATEKEEPER_RULES ->
                            "Active: Rules only (0 MB, instant). Filters voice noise, strips filler, and handles local commands."
                        GATEKEEPER_AUTO -> when {
                            nanoDownloading -> null
                            aiStatus == OnDeviceAiStatus.GEMINI_NANO_AVAILABLE ->
                                "Active: Gemini Nano (AICore, 0 MB in app)"
                            aiStatus == OnDeviceAiStatus.GEMINI_NANO_DOWNLOADABLE ->
                                "Gemini Nano supported — tap below to download via AICore (0 MB in app)"
                            aiStatus == OnDeviceAiStatus.GEMINI_NANO_DOWNLOADING ->
                                "Downloading Gemini Nano via AICore…"
                            aiStatus == OnDeviceAiStatus.LITERT_READY ->
                                "Active: Local Gemma model ($formatMb MB on device)"
                            else ->
                                "Active: Rules only — no local model installed. Zero downloads required; never blocks sending."
                        }
                        else ->
                            "Off — voice and text go straight to DSH."
                    }
                    if (gatekeeperStatus != null) {
                        Text(
                            gatekeeperStatus,
                            Modifier.padding(top = 6.dp),
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                    }

                    if (gatekeeperMode == GATEKEEPER_AUTO) {
                        when {
                            nanoDownloading -> {
                                Spacer(Modifier.height(10.dp))
                                val progressLabel = if (nanoDownloadedBytes > 0L) {
                                    "Downloading Gemini Nano via AICore… ${formatByteSize(nanoDownloadedBytes)}"
                                } else {
                                    "Downloading Gemini Nano via AICore…"
                                }
                                Text(progressLabel, style = DshType.Caption.copy(color = DshPalette.TextMuted))
                                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                            }
                            aiStatus == OnDeviceAiStatus.GEMINI_NANO_DOWNLOADABLE -> {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        modelActionError = null
                                        GeminiNanoDownloadState.startDownload(onDeviceAi)
                                    },
                                    enabled = !localDownloading && !localImporting,
                                ) {
                                    Text("Download Gemini Nano", fontSize = 12.sp)
                                }
                            }
                            aiStatus == OnDeviceAiStatus.GEMINI_NANO_DOWNLOADING -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
                            }
                            aiStatus == OnDeviceAiStatus.LITERT_READY -> {
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        onDeviceAi.unloadLocalModel()
                                        LocalModelStore.deleteModel(context)
                                        modelActionError = null
                                        GeminiNanoDownloadState.clearError()
                                        modelRevision++
                                    },
                                ) {
                                    Text("Delete model", fontSize = 12.sp)
                                }
                            }
                            aiStatus == OnDeviceAiStatus.RULES_ONLY -> {
                                Spacer(Modifier.height(10.dp))
                                if (localDownloading) {
                                    val readMb = localDownloadBytes / (1024.0 * 1024.0)
                                    val progressLabel = if (localDownloadTotalBytes > 0L) {
                                        val totalMb = localDownloadTotalBytes / (1024.0 * 1024.0)
                                        String.format(Locale.US, "Downloading Gemma 3 1B… %.1f / %.1f MB", readMb, totalMb)
                                    } else {
                                        String.format(Locale.US, "Downloading Gemma 3 1B… %.1f MB", readMb)
                                    }
                                    Text(progressLabel, style = DshType.Caption.copy(color = DshPalette.TextMuted))
                                    if (localDownloadTotalBytes > 0L) {
                                        LinearProgressIndicator(
                                            progress = { (localDownloadBytes.toFloat() / localDownloadTotalBytes.toFloat()).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                        )
                                    } else {
                                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                                    }
                                    TextButton(
                                        onClick = { localDownloadJob?.cancel() },
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                                    ) {
                                        Text("Cancel", fontSize = 12.sp)
                                    }
                                } else if (localImporting) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Text("Importing .litertlm model…", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                localDownloading = true
                                                localDownloadBytes = 0L
                                                localDownloadTotalBytes = -1L
                                                modelActionError = null
                                                GeminiNanoDownloadState.clearError()
                                                localDownloadJob = scope.launch {
                                                    try {
                                                        var lastUiBytes = 0L
                                                        runInterruptible(Dispatchers.IO) {
                                                            LocalModelStore.downloadFromUrl(
                                                                context,
                                                                LocalModelStore.DEFAULT_GEMMA_3_1B_URL,
                                                            ) { read, total ->
                                                                if (read - lastUiBytes >= 262_144L || (total > 0L && read >= total)) {
                                                                    lastUiBytes = read
                                                                    localDownloadBytes = read
                                                                    localDownloadTotalBytes = total
                                                                }
                                                            }
                                                        }
                                                        modelRevision++
                                                    } catch (e: CancellationException) {
                                                        throw e
                                                    } catch (t: Throwable) {
                                                        modelActionError = t.message ?: t.javaClass.simpleName
                                                    } finally {
                                                        localDownloading = false
                                                        localDownloadJob = null
                                                    }
                                                }
                                            },
                                            enabled = !nanoDownloading && !localImporting,
                                        ) {
                                            Text("Download Gemma 3 1B (~584 MB)", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { importModelLauncher.launch(arrayOf("*/*")) },
                                            enabled = !nanoDownloading && !localDownloading,
                                        ) {
                                            Text("Import .litertlm file", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            aiStatus == OnDeviceAiStatus.GEMINI_NANO_AVAILABLE -> Unit
                        }
                        (modelActionError ?: nanoDownloadError)?.let { err ->
                            Text(
                                err,
                                Modifier.padding(top = 6.dp),
                                style = DshType.Caption.copy(color = DshPalette.Danger),
                            )
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("LIVE VOICE PLAYBACK", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Speech speed", Modifier.weight(1f), style = DshType.TitleSmall.copy(color = DshPalette.Text))
                        Text("%.2fx".format(speechRate), style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    }
                    Slider(
                        value = speechRate,
                        onValueChange = onSpeechRateChange,
                        valueRange = 0.75f..1.50f,
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Voice pitch", Modifier.weight(1f), style = DshType.TitleSmall.copy(color = DshPalette.Text))
                        Text("%.2fx".format(pitch), style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    }
                    Slider(
                        value = pitch,
                        onValueChange = onPitchChange,
                        valueRange = 0.75f..1.25f,
                    )
                    TextButton(
                        onClick = {
                            onSpeechRateChange(DEFAULT_VOICE_SPEECH_RATE)
                            onPitchChange(DEFAULT_VOICE_PITCH)
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                    ) { Text("Reset voice defaults", fontSize = 12.sp) }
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
            Text("Changes apply immediately to voice input and Live playback.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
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
