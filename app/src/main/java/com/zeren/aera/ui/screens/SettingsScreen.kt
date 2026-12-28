package com.zeren.aera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.HostProfile
import com.zeren.aera.data.MuxPhase
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.data.UpdateInfo
import com.zeren.aera.data.canInstallPackages
import com.zeren.aera.data.currentVersionCode
import com.zeren.aera.data.downloadUpdate
import com.zeren.aera.data.fetchLatestUpdate
import com.zeren.aera.data.launchApkInstaller
import com.zeren.aera.data.requestInstallPermission
import com.zeren.aera.data.updateApkFile
import com.zeren.aera.ui.DshAppearance
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

internal enum class SettingsPage { ROOT, CONNECTION, REMOTE_CONNECTION, CHAT_DISPLAY, MODELS_DEFAULTS, VOICE, UPDATES, STORAGE, PLUGINS, AGENT_PRESETS, SKILLS, MCP_SERVERS, CONNECTORS, ADVANCED, DIAGNOSTICS }

internal const val VOICE_LOCALE_PREF = AppPreferences.KEY_VOICE_LOCALE
internal const val VOICE_AUTO_SEND_PREF = AppPreferences.KEY_VOICE_AUTO_SEND
internal const val AUTO_FOLLOW_IDLE_PREF = AppPreferences.KEY_AUTO_FOLLOW_IDLE_SECONDS
internal const val AUTO_FOLLOW_DEFAULT_SECONDS = AppPreferences.DEFAULT_AUTO_FOLLOW_IDLE_SECONDS
internal const val KEEP_SCREEN_ON_PREF = AppPreferences.KEY_KEEP_SCREEN_ON
internal const val COMPLETION_HAPTICS_PREF = AppPreferences.KEY_COMPLETION_HAPTICS
internal const val THEME_MODE_PREF = AppPreferences.KEY_THEME_MODE
internal val THEME_MODE_CHOICES = listOf("system" to "System", "dark" to "Dark", "light" to "Light")
internal val AUTO_FOLLOW_CHOICES = listOf(0 to "Off", 10 to "10s", 30 to "30s", 60 to "60s", 120 to "2m")

internal fun effectiveAutoFollowSeconds(stored: Int): Int =
    AppPreferences.normalizeAutoFollowIdleSeconds(stored)

internal fun settingsSearchMatches(title: String, value: String, keywords: String, query: String): Boolean {
    val terms = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty()) return true
    val haystack = "$title $value $keywords".lowercase()
    return terms.all { it in haystack }
}

@Composable
internal fun SettingsScreen(
    client: DshClient,
    onBack: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenDrawer: () -> Unit,
    connection: MuxStatus,
    onRetry: () -> Unit,
    onReauth: () -> Unit,
    onChatsRestored: () -> Unit = {},
    mux: DshMux? = null,
    onSwitchHost: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    var savedHosts by remember { mutableStateOf(prefs.hostProfiles) }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var namespaces by remember { mutableStateOf<List<SettingsNamespace>>(emptyList()) }
    var selected by remember { mutableStateOf<SettingsNamespace?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    var updateUrl by remember { mutableStateOf(prefs.updateManifestUrl) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(SettingsPage.ROOT) }
    var categoryQuery by remember { mutableStateOf("") }
    var transcriptView by remember { mutableStateOf("detailed") }
    var transcriptBusy by remember { mutableStateOf(false) }
    var transcriptError by remember { mutableStateOf<String?>(null) }
    var voiceLocale by remember { mutableStateOf(prefs.voiceLocale) }
    var voiceAutoSend by remember { mutableStateOf(prefs.voiceAutoSend) }
    var voiceSpeechRate by remember { mutableStateOf(prefs.voiceSpeechRate) }
    var voicePitch by remember { mutableStateOf(prefs.voicePitch) }
    var bargeInMode by remember { mutableStateOf(prefs.bargeInMode) }
    var bargeInSensitivity by remember { mutableStateOf(prefs.bargeInSensitivity) }
    var loudspeakerBargeIn by remember { mutableStateOf(prefs.loudspeakerBargeIn) }
    var gatekeeperMode by remember { mutableStateOf(prefs.gatekeeperMode) }
    var computerViewRefreshPreset by remember { mutableStateOf(prefs.computerViewRefreshPreset) }
    var autoFollowSeconds by remember { mutableStateOf(prefs.autoFollowIdleSeconds) }
    var keepScreenOn by remember { mutableStateOf(prefs.keepScreenOn) }
    var completionHaptics by remember { mutableStateOf(prefs.completionHaptics) }
    var notifyTurnCompleted by remember { mutableStateOf(prefs.notifyTurnCompleted) }
    var notifyNeedsInput by remember { mutableStateOf(prefs.notifyNeedsInput) }
    var screenPrivacyLock by remember { mutableStateOf(prefs.screenPrivacyLock) }
    var keepConnectedInBackground by remember { mutableStateOf(prefs.keepConnectedInBackground) }
    var themeMode by remember { mutableStateOf(prefs.themeMode) }
    val installedVersion = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }

    fun loadSettings() {
        loading = true
        error = null
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { client.settingsDescribe().namespaces }.sortedBy { it.ns }
                namespaces = loaded
                transcriptView = transcriptViewMode(loaded.firstOrNull { it.ns == "ui-chat" }?.value)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                error = t.message ?: t.javaClass.simpleName
            } finally {
                loading = false
            }
        }
    }

    fun openNamespaceEditor(nsName: String) {
        editError = null
        selected = namespaces.firstOrNull { it.ns == nsName }
            ?: SettingsNamespace(ns = nsName, value = "{}", revision = 0, applies = null)
    }

    fun setTranscriptView(mode: String) {
        if (transcriptBusy || transcriptView == mode) return
        val ns = namespaces.firstOrNull { it.ns == "ui-chat" }
        if (ns == null) {
            transcriptError = "ui-chat settings are not loaded."
            return
        }
        transcriptBusy = true
        transcriptError = null
        scope.launch {
            try {
                val original = try {
                    Json.parseToJsonElement(ns.value).jsonObject
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    JsonObject(emptyMap())
                }
                val updated = JsonObject(original + ("transcriptView" to JsonPrimitive(mode)))
                withContext(Dispatchers.IO) { client.settingsReplace(ns.ns, updated, ns.revision) }
                transcriptView = mode
                loadSettings()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                transcriptError = t.message ?: t.javaClass.simpleName
            } finally {
                transcriptBusy = false
            }
        }
    }

    LaunchedEffect(Unit) { loadSettings() }
    BackHandler {
        when (page) {
            SettingsPage.ROOT -> onBack()
            SettingsPage.DIAGNOSTICS -> page = SettingsPage.ADVANCED
            else -> page = SettingsPage.ROOT
        }
    }

    fun checkUpdate() {
        if (updateBusy) return
        val manifestUrl = updateUrl.trim()
        if (manifestUrl.isEmpty()) {
            updateStatus = "No update source configured — paste an update manifest URL above (optional)."
            return
        }
        updateBusy = true
        updateStatus = "Checking for updates…"
        scope.launch {
            try {
                val info = withContext(Dispatchers.IO) { fetchLatestUpdate(manifestUrl) }
                if (info == null) {
                    updateStatus = "No update manifest at $manifestUrl"
                } else if (info.versionCode <= currentVersionCode(context)) {
                    updateInfo = null
                    updateStatus = "Up to date — v$installedVersion"
                } else {
                    updateInfo = info
                    updateStatus = "Update v${info.versionName} is available"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                updateStatus = t.message ?: t.javaClass.simpleName
            } finally {
                updateBusy = false
            }
        }
    }

    fun installUpdate() {
        val info = updateInfo ?: return
        if (!canInstallPackages(context)) {
            requestInstallPermission(context)
            updateStatus = "Allow 'Install unknown apps' for Aera, then tap Install update again."
            return
        }
        if (updateBusy) return
        updateBusy = true
        updateStatus = "Downloading v${info.versionName}…"
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { downloadUpdate(info, updateApkFile(context)) }
                updateStatus = "Downloaded — opening the system installer…"
                launchApkInstaller(context, file)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                updateStatus = t.message ?: t.javaClass.simpleName
            } finally {
                updateBusy = false
            }
        }
    }

    val connectionValue = when (connection.phase) {
        MuxPhase.OPEN -> "Connected"
        MuxPhase.CONNECTING -> "Connecting…"
        MuxPhase.RECONNECTING -> "Reconnecting"
        MuxPhase.AUTH_REQUIRED -> "Authentication required"
        else -> "Offline"
    }

    when (page) {
        SettingsPage.ROOT -> {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onOpenDrawer, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Filled.Menu, contentDescription = "Open sidebar", tint = DshPalette.TextSecondary)
                    }
                    Text(
                        "Settings",
                        Modifier.weight(1f).padding(horizontal = 4.dp),
                        style = DshType.ScreenTitle.copy(color = DshPalette.Text),
                    )
                }
                val updateValue = updateInfo?.let { "v${it.versionName} available" } ?: "Installed v$installedVersion"
                val advancedValue = when {
                    loading -> "Loading…"
                    error != null -> "Unavailable"
                    else -> "${namespaces.size} namespaces"
                }
                val activeCategories = listOf(
                    // GENERAL
                    SettingsCategory(
                        "connection", "Connection", connectionValue, Icons.Filled.Shield,
                        SettingsPage.CONNECTION, "host disconnect network authentication reconnect security privacy lock screenshot background keep connected battery optimization",
                        section = "GENERAL",
                    ),
                    SettingsCategory(
                        "chat-display", "Chat & Display", transcriptView.replaceFirstChar { it.uppercaseChar() },
                        Icons.Filled.Palette, SettingsPage.CHAT_DISPLAY,
                        "work details transcript view preview compact auto follow latest idle inactive theme font size screen on haptics",
                        section = "GENERAL",
                    ),
                    SettingsCategory(
                        "models-defaults", "Models & Defaults", defaultModelLabel(namespaces),
                        Icons.Filled.Psychology, SettingsPage.MODELS_DEFAULTS,
                        "model providers default reasoning effort",
                        section = "GENERAL",
                    ),
                    SettingsCategory(
                        "voice", "Voice", voiceLocaleValue(voiceLocale), Icons.Filled.Mic,
                        SettingsPage.VOICE,
                        "microphone speech voice locale auto-send gatekeeper gemini nano gemma litertlm on-device model barge in sensitivity speech rate pitch computer view refresh rate fps smooth balanced saver",
                        section = "GENERAL",
                    ),
                    // EXTENSIONS & HOST
                    SettingsCategory(
                        "plugins", "Plugins", "Installed modules", Icons.Filled.Extension,
                        SettingsPage.PLUGINS, "plugin manager modules enable disable extensions",
                        section = "EXTENSIONS & HOST",
                    ),
                    SettingsCategory(
                        "agent-presets", "Agent presets", "Prompt documents", Icons.Filled.AutoFixHigh,
                        SettingsPage.AGENT_PRESETS, "agent preset prompt documents roster default",
                        section = "EXTENSIONS & HOST",
                    ),
                    SettingsCategory(
                        "skills", "Skills", "Installed skills", Icons.Filled.AutoAwesome,
                        SettingsPage.SKILLS, "skills skill.md instructions roster",
                        section = "EXTENSIONS & HOST",
                    ),
                    SettingsCategory(
                        "mcp-servers", "MCP servers", "Health & restart", Icons.Filled.Dns,
                        SettingsPage.MCP_SERVERS, "mcp server probe restart tools status",
                        section = "EXTENSIONS & HOST",
                    ),
                    SettingsCategory(
                        "connectors", "Connectors & Market", "Accounts & search", Icons.Filled.Link,
                        SettingsPage.CONNECTORS, "connector accounts oauth marketplace plugins search",
                        section = "EXTENSIONS & HOST",
                    ),
                    SettingsCategory(
                        "remote-connection", "Remote & devices", "Live access & peers", Icons.Filled.Devices,
                        SettingsPage.REMOTE_CONNECTION, "remote connection login url devices pairing http",
                        section = "EXTENSIONS & HOST",
                    ),
                    // SYSTEM
                    SettingsCategory(
                        "storage", "Storage & caches", "Local files", Icons.Filled.Storage,
                        SettingsPage.STORAGE, "cache downloads exports clear storage usage",
                        section = "SYSTEM",
                    ),
                    SettingsCategory(
                        "updates", "Updates", updateValue, Icons.Filled.SystemUpdate,
                        SettingsPage.UPDATES, "installed version manifest check install",
                        section = "SYSTEM",
                    ),
                    SettingsCategory(
                        "advanced", "Advanced", advancedValue, Icons.Filled.Tune,
                        SettingsPage.ADVANCED, "raw json settings namespaces crash diagnostics",
                        section = "SYSTEM",
                    ),
                )
                SettingsHubContent(
                    active = activeCategories,
                    upcoming = emptyList(),
                    query = categoryQuery,
                    onQueryChange = { categoryQuery = it },
                    onOpen = { page = it },
                )
            }
        }
        SettingsPage.CONNECTION -> SettingsConnectionPage(
            host = client.link.host,
            activeBaseUrl = client.link.baseUrl,
            connection = connection,
            connectionValue = connectionValue,
            savedHosts = savedHosts,
            screenPrivacyLock = screenPrivacyLock,
            onScreenPrivacyLockChange = { enabled ->
                screenPrivacyLock = enabled
                prefs.screenPrivacyLock = enabled
            },
            keepConnectedInBackground = keepConnectedInBackground,
            onKeepConnectedInBackgroundChange = { enabled ->
                keepConnectedInBackground = enabled
                prefs.keepConnectedInBackground = enabled
            },
            onSwitchHost = onSwitchHost,
            onRemoveHost = { id ->
                prefs.removeHostProfile(id)
                savedHosts = prefs.hostProfiles
            },
            onRetry = onRetry,
            onReauth = onReauth,
            onRequestDisconnect = { confirmDisconnect = true },
            onBack = { page = SettingsPage.ROOT },
        )
        SettingsPage.CHAT_DISPLAY -> SettingsChatDisplayPage(
            transcriptView = transcriptView,
            transcriptBusy = transcriptBusy,
            transcriptError = transcriptError,
            onSelectTranscriptView = ::setTranscriptView,
            autoFollowSeconds = autoFollowSeconds,
            onSelectAutoFollowSeconds = { seconds ->
                autoFollowSeconds = seconds
                prefs.autoFollowIdleSeconds = seconds
            },
            keepScreenOn = keepScreenOn,
            onKeepScreenOnChange = { enabled ->
                keepScreenOn = enabled
                prefs.keepScreenOn = enabled
            },
            completionHaptics = completionHaptics,
            onCompletionHapticsChange = { enabled ->
                completionHaptics = enabled
                prefs.completionHaptics = enabled
            },
            notifyTurnCompleted = notifyTurnCompleted,
            onNotifyTurnCompletedChange = { enabled ->
                notifyTurnCompleted = enabled
                prefs.notifyTurnCompleted = enabled
            },
            notifyNeedsInput = notifyNeedsInput,
            onNotifyNeedsInputChange = { enabled ->
                notifyNeedsInput = enabled
                prefs.notifyNeedsInput = enabled
            },
            themeMode = themeMode,
            onSelectThemeMode = { mode ->
                themeMode = mode
                prefs.themeMode = mode
                DshAppearance.setMode(mode)
            },
            onBack = { page = SettingsPage.ROOT },
        )
        SettingsPage.MODELS_DEFAULTS -> SettingsModelsDefaultsPage(
            client = client,
            namespaces = namespaces,
            onBack = { page = SettingsPage.ROOT },
            onReloadSettings = { loadSettings() },
            appPrefs = prefs,
            onOpenNamespace = ::openNamespaceEditor,
        )
        SettingsPage.VOICE -> SettingsVoicePage(
            voiceLocale = voiceLocale,
            autoSend = voiceAutoSend,
            speechRate = voiceSpeechRate,
            pitch = voicePitch,
            bargeInMode = bargeInMode,
            bargeInSensitivity = bargeInSensitivity,
            loudspeakerBargeIn = loudspeakerBargeIn,
            gatekeeperMode = gatekeeperMode,
            computerViewRefreshPreset = computerViewRefreshPreset,
            onVoiceLocaleChange = { value ->
                voiceLocale = value
                prefs.voiceLocale = value
            },
            onAutoSendChange = { value ->
                voiceAutoSend = value
                prefs.voiceAutoSend = value
            },
            onSpeechRateChange = { value ->
                voiceSpeechRate = value
                prefs.voiceSpeechRate = value
            },
            onPitchChange = { value ->
                voicePitch = value
                prefs.voicePitch = value
            },
            onBargeInModeChange = { value ->
                bargeInMode = value
                prefs.bargeInMode = value
            },
            onBargeInSensitivityChange = { value ->
                bargeInSensitivity = value
                prefs.bargeInSensitivity = value
            },
            onLoudspeakerBargeInChange = { value ->
                loudspeakerBargeIn = value
                prefs.loudspeakerBargeIn = value
            },
            onGatekeeperModeChange = { value ->
                gatekeeperMode = value
                prefs.gatekeeperMode = value
            },
            onComputerViewRefreshPresetChange = { value ->
                computerViewRefreshPreset = value
                prefs.computerViewRefreshPreset = value
            },
            onBack = { page = SettingsPage.ROOT },
        )
        SettingsPage.DIAGNOSTICS -> SettingsDiagnosticsPage(onBack = { page = SettingsPage.ADVANCED })
        SettingsPage.UPDATES -> SettingsUpdatesPage(
            installedVersion = installedVersion,
            installedVersionCode = currentVersionCode(context),
            updateUrl = updateUrl,
            onUpdateUrlChange = { value ->
                updateUrl = value
                prefs.updateManifestUrl = value
            },
            updateBusy = updateBusy,
            updateInfo = updateInfo,
            updateStatus = updateStatus,
            onCheckUpdate = ::checkUpdate,
            onInstallUpdate = ::installUpdate,
            onBack = { page = SettingsPage.ROOT },
        )
        SettingsPage.STORAGE -> SettingsStoragePage(
            onBack = { page = SettingsPage.ROOT },
            onSettingsImported = {
                themeMode = prefs.themeMode
                DshAppearance.setMode(themeMode)
            },
            onChatsRestored = onChatsRestored,
            client = client,
        )
        SettingsPage.PLUGINS -> SettingsPluginsPage(client = client, onBack = { page = SettingsPage.ROOT })
        SettingsPage.REMOTE_CONNECTION -> SettingsRemoteConnectionPage(client = client, onBack = { page = SettingsPage.ROOT })
        SettingsPage.AGENT_PRESETS -> SettingsAgentPresetsPage(client = client, onBack = { page = SettingsPage.ROOT })
        SettingsPage.SKILLS -> SettingsSkillsPage(client = client, onBack = { page = SettingsPage.ROOT })
        SettingsPage.MCP_SERVERS -> SettingsMcpServersPage(
            client = client,
            mux = mux,
            onOpenNamespace = ::openNamespaceEditor,
            onBack = { page = SettingsPage.ROOT },
        )
        SettingsPage.CONNECTORS -> SettingsConnectorsPage(
            client = client,
            mux = mux,
            onOpenNamespace = ::openNamespaceEditor,
            onBack = { page = SettingsPage.ROOT },
        )
        SettingsPage.ADVANCED -> SettingsAdvancedPage(
            namespaces = namespaces,
            loading = loading,
            error = error,
            onOpenDiagnostics = { page = SettingsPage.DIAGNOSTICS },
            onSelectNamespace = { ns ->
                editError = null
                selected = ns
            },
            onBack = { page = SettingsPage.ROOT },
        )
    }

    selected?.let { ns ->
        SettingsFriendlyEditor(
            ns = ns,
            saving = saving,
            error = editError,
            onDismiss = { if (!saving) selected = null },
            onSave = { parsed ->
                saving = true
                editError = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { client.settingsReplace(ns.ns, parsed, ns.revision) }
                        selected = null
                        loadSettings()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        editError = t.message ?: t.javaClass.simpleName
                    } finally {
                        saving = false
                    }
                }
            },
        )
    }
    if (confirmDisconnect) {
        SettingsDisconnectDialog(
            onDismiss = { confirmDisconnect = false },
            onConfirm = {
                confirmDisconnect = false
                onDisconnect()
            },
        )
    }
}
