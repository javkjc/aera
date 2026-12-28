package com.zeren.aera

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.DisposableEffect
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshException
import com.zeren.aera.data.DshLink
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.MuxPhase
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.NetworkMonitor
import com.zeren.aera.data.OfflineStore
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.UpdateInfo
import com.zeren.aera.data.canInstallPackages
import com.zeren.aera.data.currentVersionCode
import com.zeren.aera.data.downloadUpdate
import com.zeren.aera.data.fetchLatestUpdate
import com.zeren.aera.data.isPublicCleartextHttp
import com.zeren.aera.data.isUpdateNewer
import com.zeren.aera.data.launchApkInstaller
import com.zeren.aera.data.parseQrLoginTicket
import com.zeren.aera.data.requestInstallPermission
import com.zeren.aera.data.updateApkFile
import com.zeren.aera.data.exchangeQrLogin
import com.zeren.aera.ui.DshAppearance
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

internal fun normalizeSessionId(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() }

internal fun extractNotificationSessionId(intent: Intent?): String? =
    normalizeSessionId(intent?.getStringExtra(EXTRA_SESSION_ID))

internal fun resolveNotificationSession(sessions: List<SessionRow>, targetSessionId: String?): SessionRow? {
    val id = normalizeSessionId(targetSessionId) ?: return null
    return sessions.firstOrNull { it.id == id }
}

internal fun extractSharedText(subject: String?, text: String?): String? {
    val cleanSubject = subject?.trim().orEmpty()
    val cleanText = text?.trim().orEmpty()
    return when {
        cleanSubject.isEmpty() && cleanText.isEmpty() -> null
        cleanSubject.isEmpty() -> cleanText
        cleanText.isEmpty() -> cleanSubject
        cleanText.startsWith(cleanSubject) -> cleanText
        else -> "$cleanSubject\n\n$cleanText"
    }
}

internal fun extractSharedMultipleText(
    subject: String?,
    texts: List<String>?,
    streamUris: List<String>?,
): String? {
    val cleanTexts = texts?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.orEmpty()
    val cleanUris = streamUris?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.orEmpty()
    val bodyParts = buildList {
        addAll(cleanTexts)
        if (cleanUris.isNotEmpty()) {
            add(cleanUris.joinToString("\n") { "Shared file: $it" })
        }
    }
    return extractSharedText(
        subject = subject,
        text = bodyParts.joinToString("\n\n").takeIf { it.isNotEmpty() },
    )
}

internal fun extractSharedTextFromIntent(intent: Intent?): String? {
    return when (intent?.action) {
        Intent.ACTION_SEND -> extractSharedText(
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            text = intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        Intent.ACTION_SEND_MULTIPLE -> {
            val streamUris: List<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            extractSharedMultipleText(
                subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                texts = intent.getStringArrayListExtra(Intent.EXTRA_TEXT),
                streamUris = streamUris?.map { it.toString() },
            )
        }
        else -> null
    }
}

internal fun extractAttentionSessionIdFromValue(value: JsonObject?): String? {
    if (value == null) return null
    val nested = value["value"] as? JsonObject
    val attentionArrays = listOfNotNull(
        nested?.get("attentionSessionIds") as? JsonArray,
        value["attentionSessionIds"] as? JsonArray,
    )
    for (arr in attentionArrays) {
        val first = arr.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.let(::normalizeSessionId) }
        if (first != null) return first
    }
    fun hasAttentionFlag(obj: JsonObject?): Boolean {
        if (obj == null) return false
        return listOf("pendingQuestion", "needsAttention", "approval").any { key ->
            (obj[key] as? JsonPrimitive)?.booleanOrNull == true
        }
    }
    if (hasAttentionFlag(nested) || hasAttentionFlag(value)) {
        val id = (nested?.get("sessionId") as? JsonPrimitive)?.contentOrNull
            ?: (value["sessionId"] as? JsonPrimitive)?.contentOrNull
            ?: (nested?.get("id") as? JsonPrimitive)?.contentOrNull
            ?: (value["id"] as? JsonPrimitive)?.contentOrNull
        return normalizeSessionId(id)
    }
    return null
}

internal fun mergeDraftWithSharedText(existingDraft: String, sharedText: String): String {
    val cleanShared = sharedText.trim()
    if (cleanShared.isEmpty()) return existingDraft
    val cleanExisting = existingDraft.trimEnd()
    return if (cleanExisting.isEmpty()) cleanShared else "$cleanExisting\n\n$cleanShared"
}

internal const val PUBLIC_CLEARTEXT_DSH_ERROR =
    "Public DSH hosts must use https:// (http:// is only allowed for localhost, LAN, or Tailscale)."
private const val BG_KEEP_ALIVE_GRACE_MS = 5 * 60_000L

internal fun validateDshLaunchUrl(baseUrl: String): String? =
    if (isPublicCleartextHttp(baseUrl)) PUBLIC_CLEARTEXT_DSH_ERROR else null

class MainActivity : ComponentActivity() {
    private var pendingSessionId by mutableStateOf<String?>(null)
    private var pendingSharedText by mutableStateOf<String?>(null)

    private fun handleIncomingIntent(intent: Intent?) {
        extractNotificationSessionId(intent)?.let { pendingSessionId = it }
        extractSharedTextFromIntent(intent)?.let { pendingSharedText = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppDiagnostics.installCrashHandler(applicationContext)
        ensureNotificationChannels(applicationContext)
        handleIncomingIntent(intent)
        setContent {
            val appPrefs = remember { AppPreferences(this) }
            var screenPrivacyLock by remember { mutableStateOf(appPrefs.screenPrivacyLock) }
            DisposableEffect(appPrefs) {
                val sharedPrefs = getSharedPreferences(AppPreferences.PREFS_NAME, Context.MODE_PRIVATE)
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == AppPreferences.KEY_SCREEN_PRIVACY_LOCK || key == null) {
                        screenPrivacyLock = appPrefs.screenPrivacyLock
                    }
                }
                sharedPrefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { sharedPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            LaunchedEffect(screenPrivacyLock) {
                if (screenPrivacyLock) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            DshTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    DshApp(
                        pendingSessionId = pendingSessionId,
                        onConsumePendingSessionId = { pendingSessionId = null },
                        pendingSharedText = pendingSharedText,
                        onConsumePendingSharedText = { pendingSharedText = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }
}

internal val DshColors: ColorScheme get() = darkColorScheme(
    primary = DshPalette.Amber,
    onPrimary = DshPalette.OnAmber,
    background = DshPalette.Ink,
    onBackground = DshPalette.Text,
    surface = DshPalette.Surface,
    onSurface = DshPalette.Text,
    surfaceVariant = DshPalette.SurfaceVariant,
    onSurfaceVariant = DshPalette.TextSecondary,
    outline = DshPalette.Outline,
    secondaryContainer = DshPalette.SecondaryContainer,
    onSecondaryContainer = DshPalette.Text,
    tertiary = DshPalette.Tertiary,
    onTertiary = DshPalette.OnTertiary,
    surfaceContainerLowest = DshPalette.Ink,
    surfaceContainerLow = DshPalette.Surface,
    surfaceContainer = DshPalette.SurfaceRaised,
    surfaceContainerHigh = DshPalette.SurfaceHigh,
    surfaceContainerHighest = DshPalette.SurfaceVariant,
)

private sealed interface RootScreen {
    object NewChat : RootScreen
    object Jobs : RootScreen
    data class Chat(val session: SessionRow) : RootScreen
    object Settings : RootScreen
    object Chats : RootScreen
}

@Composable
fun DshTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DshColors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DshApp(
    pendingSessionId: String? = null,
    onConsumePendingSessionId: () -> Unit = {},
    pendingSharedText: String? = null,
    onConsumePendingSharedText: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val offlineStore = remember { OfflineStore(context) }
    val systemDark = isSystemInDarkTheme()
    val themeMode = prefs.themeMode
    LaunchedEffect(themeMode, systemDark) {
        DshAppearance.setSystemDark(systemDark)
        DshAppearance.setMode(themeMode)
    }
    var linkInput by remember { mutableStateOf(prefs.launchLink) }
    var drawerQuery by remember { mutableStateOf("") }
    var client by remember { mutableStateOf<DshClient?>(null) }
    var mux by remember { mutableStateOf<DshMux?>(null) }
    var muxStatus by remember { mutableStateOf(MuxStatus(MuxPhase.IDLE)) }
    var archivedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sessions by remember { mutableStateOf<List<SessionRow>>(emptyList()) }
    var cachedSessions by remember { mutableStateOf(offlineStore.loadSessions()) }
    var showOfflineChats by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<SessionRow?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var jobsOpen by remember { mutableStateOf(false) }
    var newChatOpen by remember { mutableStateOf(false) }
    var newChatBusy by remember { mutableStateOf(false) }
    var newChatError by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var installingUpdate by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var updateResumeTick by remember { mutableStateOf(0) }
    var attentionSessionId by remember { mutableStateOf<String?>(null) }
    var dismissedCompatWarningBaseUrl by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val keepAliveJobRef = remember { AtomicReference<Job?>(null) }
    val latestMux by rememberUpdatedState(mux)
    val latestMuxStatus by rememberUpdatedState(muxStatus)
    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {}
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            (prefs.notifyTurnCompleted || prefs.notifyNeedsInput) &&
            !hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> dshAppInForeground = true
                Lifecycle.Event.ON_STOP -> {
                    dshAppInForeground = false
                    if (prefs.keepConnectedInBackground && latestMuxStatus.phase == MuxPhase.OPEN) {
                        keepAliveJobRef.getAndSet(null)?.cancel()
                        val job = scope.launch {
                            TurnForegroundService.startKeepAlive(context, "Connected to DSH")
                            try {
                                delay(BG_KEEP_ALIVE_GRACE_MS)
                            } finally {
                                TurnForegroundService.stopKeepAlive(context)
                            }
                        }
                        keepAliveJobRef.set(job)
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    updateResumeTick += 1
                    keepAliveJobRef.getAndSet(null)?.cancel()
                    TurnForegroundService.stopKeepAlive(context)
                    val activeMux = latestMux
                    if (activeMux != null && latestMuxStatus.phase != MuxPhase.OPEN) {
                        activeMux.retryNow()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            dshAppInForeground = false
            keepAliveJobRef.getAndSet(null)?.cancel()
            TurnForegroundService.stopKeepAlive(context)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    DisposableEffect(mux) {
        val activeMux = mux ?: return@DisposableEffect onDispose {}
        val monitor = NetworkMonitor(context) { online -> activeMux.setOffline(!online) }
        monitor.start()
        onDispose { monitor.stop() }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    fun startMux(built: DshClient): DshMux {
        val live = DshMux(built)
        live.onStatus = { st -> scope.launch { if (mux === live) muxStatus = st } }
        muxStatus = MuxStatus(MuxPhase.CONNECTING)
        live.start()
        return live
    }

    fun startAppUpdate() {
        val info = availableUpdate ?: return
        if (installingUpdate) return
        if (!canInstallPackages(context)) {
            updateMessage = "Allow installs from Aera, then tap Update again."
            requestInstallPermission(context)
            return
        }
        installingUpdate = true
        updateMessage = "Downloading v${info.versionName}…"
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { downloadUpdate(info, updateApkFile(context)) }
                updateMessage = "Verified — opening the system installer…"
                launchApkInstaller(context, file)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val msg = t.message ?: t.javaClass.simpleName
                updateMessage = msg
                scope.launch { snackbarHostState.showSnackbar("Update failed: $msg") }
            } finally {
                installingUpdate = false
            }
        }
    }

    fun connectAndLoad(linkText: String, persist: Boolean) {
        val link = DshLink.parse(linkText)
        if (link == null) {
            error = "Paste a full DSH Web launch link: http(s)://host[:port][/path]/?token=…"
            return
        }
        validateDshLaunchUrl(link.baseUrl)?.let { validationError ->
            error = validationError
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                val built = withContext(Dispatchers.IO) { DshClient(link).also { it.connect() } }
                val rows = withContext(Dispatchers.IO) { built.listSessions() }
                val live = startMux(built)
                sessions = rows
                cachedSessions = rows
                withContext(Dispatchers.IO) { runCatching { offlineStore.saveSessions(rows) } }
                mux = live
                client = built
                archivedIds = emptySet()
                if (persist) {
                    prefs.launchLink = linkText
                }
                // Seed the current host even on the startup auto-reconnect, so upgrades
                // with a legacy launch link still get a saved profile to switch/remove.
                prefs.saveHostProfile(link, linkText)
                showOfflineChats = false
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    fun connectWithQr(qrText: String) {
        val preParsedBase = DshLink.parse(qrText)?.baseUrl ?: parseQrLoginTicket(qrText)?.link?.baseUrl
        if (preParsedBase != null) {
            validateDshLaunchUrl(preParsedBase)?.let { validationError ->
                error = validationError
                return
            }
        }
        busy = true
        error = null
        scope.launch {
            try {
                val link = withContext(Dispatchers.IO) { exchangeQrLogin(qrText) }
                validateDshLaunchUrl(link.baseUrl)?.let { throw DshException(it) }
                val built = withContext(Dispatchers.IO) { DshClient(link).also { it.connect() } }
                val rows = withContext(Dispatchers.IO) { built.listSessions() }
                val live = startMux(built)
                sessions = rows
                cachedSessions = rows
                withContext(Dispatchers.IO) { runCatching { offlineStore.saveSessions(rows) } }
                mux = live
                client = built
                archivedIds = emptySet()
                val saved = link.launchLinkText()
                linkInput = saved
                prefs.launchLink = saved
                prefs.saveHostProfile(link, saved)
                showOfflineChats = false
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    fun refreshSessions() {
        val active = client ?: return
        busy = true
        error = null
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { active.listSessions() }
                sessions = fresh
                cachedSessions = fresh
                withContext(Dispatchers.IO) { runCatching { offlineStore.saveSessions(fresh) } }
                selected?.let { cur -> fresh.firstOrNull { it.id == cur.id }?.let { selected = it } }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    fun disconnect() {
        keepAliveJobRef.getAndSet(null)?.cancel()
        TurnForegroundService.stopKeepAlive(context)
        try {
            mux?.stop()
        } catch (t: Throwable) {
            // ignore
        }
        mux = null
        client = null
        sessions = emptyList()
        cachedSessions = emptyList()
        selected = null
        settingsOpen = false
        jobsOpen = false
        newChatOpen = false
        newChatBusy = false
        newChatError = null
        error = null
        busy = false
        linkInput = ""
        muxStatus = MuxStatus(MuxPhase.IDLE)
        archivedIds = emptySet()
        attentionSessionId = null
        prefs.clearLaunchLink()
        scope.launch(Dispatchers.IO) {
            runCatching { offlineStore.clearAll() }
            runCatching { File(context.cacheDir, "updates").deleteRecursively() }
            runCatching { File(context.cacheDir, "exports").deleteRecursively() }
        }
    }

    /** A 401/403 is not a transient network error: send the user back to onboarding. */
    fun requireReauth() {
        keepAliveJobRef.getAndSet(null)?.cancel()
        TurnForegroundService.stopKeepAlive(context)
        try {
            mux?.stop()
        } catch (t: Throwable) {
            // ignore
        }
        mux = null
        client = null
        sessions = emptyList()
        selected = null
        settingsOpen = false
        jobsOpen = false
        newChatOpen = false
        newChatBusy = false
        newChatError = null
        busy = false
        muxStatus = MuxStatus(MuxPhase.IDLE)
        archivedIds = emptySet()
        attentionSessionId = null
        error = "The host rejected the saved credential (HTTP 401/403). Paste a fresh DSH launch link or upload a new QR screenshot."
        prefs.clearLaunchLink()
    }

    LaunchedEffect(Unit) {
        if (client == null && linkInput.isNotBlank()) connectAndLoad(linkInput, false)
    }

    LaunchedEffect(selected?.id) {
        val currentId = selected?.id
        if (currentId != null && currentId == attentionSessionId) {
            attentionSessionId = null
        }
    }

    LaunchedEffect(client, sessions, archivedIds, pendingSessionId) {
        val targetId = pendingSessionId ?: return@LaunchedEffect
        if (client == null) return@LaunchedEffect
        val visible = sessions.filterNot { it.id in archivedIds }
        val match = resolveNotificationSession(visible, targetId)
            ?: resolveNotificationSession(sessions, targetId)
        if (match != null) {
            selected = match
            settingsOpen = false
            jobsOpen = false
            newChatOpen = false
            if (match.id == attentionSessionId) attentionSessionId = null
        }
        onConsumePendingSessionId()
    }

    LaunchedEffect(client, sessions, archivedIds, selected, pendingSessionId, pendingSharedText) {
        if (client == null) return@LaunchedEffect
        if (pendingSessionId != null) return@LaunchedEffect
        val shared = pendingSharedText ?: return@LaunchedEffect
        if (selected != null) return@LaunchedEffect
        val visible = sessions.filterNot { it.id in archivedIds }
        val target = visible.maxByOrNull { it.lastActivityAt } ?: return@LaunchedEffect
        val merged = mergeDraftWithSharedText(prefs.getDraft(target.id), shared)
        prefs.setDraft(target.id, merged)
        selected = target
        settingsOpen = false
        jobsOpen = false
        newChatOpen = false
        onConsumePendingSharedText()
        snackbarHostState.showSnackbar("Shared text added to draft")
    }

    LaunchedEffect(client, settingsOpen, updateResumeTick) {
        if (settingsOpen) return@LaunchedEffect
        availableUpdate?.let { pending ->
            if (!isUpdateNewer(currentVersionCode(context), pending)) {
                availableUpdate = null
                updateMessage = null
            }
        }
        val manifestUrl = prefs.updateManifestUrl
        if (manifestUrl.isEmpty()) return@LaunchedEffect
        val info = try {
            withContext(Dispatchers.IO) { fetchLatestUpdate(manifestUrl) }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            null
        } ?: return@LaunchedEffect
        if (isUpdateNewer(currentVersionCode(context), info)) {
            availableUpdate = info
            updateMessage = null
        } else {
            availableUpdate = null
            updateMessage = null
        }
    }

    LaunchedEffect(mux) {
        val live = mux ?: return@LaunchedEffect
        val stream = live.open("workspace/follow", buildJsonObject { }) { frame ->
            if (frame["type"]?.jsonPrimitive?.contentOrNull == "item") {
                val value = frame["value"] as? JsonObject
                val kind = value?.get("type")?.jsonPrimitive?.contentOrNull
                val archived = when (kind) {
                    "baseline", "replace" -> (value?.get("value") as? JsonObject)?.get("archivedSessionIds") as? JsonArray
                    "archived" -> value?.get("archivedSessionIds") as? JsonArray
                    else -> null
                }
                if (archived != null) {
                    val ids = archived.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
                    scope.launch { archivedIds = ids }
                }
                val flaggedSessionId = extractAttentionSessionIdFromValue(value)
                if (flaggedSessionId != null) {
                    scope.launch {
                        if (selected?.id != flaggedSessionId) {
                            attentionSessionId = flaggedSessionId
                        }
                    }
                }
            }
        }
        try {
            delay(Long.MAX_VALUE)
        } finally {
            live.cancel(stream)
        }
    }

    val active = client
    val visibleSessions = sessions.filterNot { it.id in archivedIds }
    if (active == null) {
        if (showOfflineChats && cachedSessions.isNotEmpty()) {
            OfflineChatsDialog(
                sessions = cachedSessions,
                store = offlineStore,
                onDismiss = { showOfflineChats = false },
            )
        } else {
            OnboardingScreen(
                linkInput, { linkInput = it }, busy, error,
                onConnect = { connectAndLoad(linkInput, true) },
                onQrDecoded = { qrText -> connectWithQr(qrText) },
                cachedSessions = cachedSessions,
                onOpenCachedChats = {
                    if (cachedSessions.isNotEmpty()) showOfflineChats = true
                },
            )
        }
    } else {
        val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }
        val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
        val recentCwds = remember(visibleSessions) { recentWorkspaceFolders(visibleSessions) }

        fun submitNewChat(
            cwd: String,
            preset: String,
            text: String,
            model: ModelChoice?,
            effort: String?,
            permission: String,
        ) {
            if (newChatBusy) return
            val api = client ?: return
            newChatBusy = true
            newChatError = null
            scope.launch {
                try {
                    val id = withContext(Dispatchers.IO) {
                        api.createSession(cwd.trim().ifBlank { null }, preset.trim().ifBlank { null })
                    }
                    if (model != null) {
                        withContext(Dispatchers.IO) { api.selectModel(id, model, effort) }
                    }
                    if (permission.isNotBlank()) {
                        withContext(Dispatchers.IO) { api.setPermission(id, permission) }
                    }
                    val rows = withContext(Dispatchers.IO) { api.listSessions() }
                    val row = rows.firstOrNull { it.id == id }
                        ?: SessionRow(id, "New session", false, cwd.trim())
                    withContext(Dispatchers.IO) { api.prompt(id, text) }
                    sessions = rows
                    selected = row
                    newChatOpen = false
                    refreshSessions()
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    newChatError = t.message ?: t.javaClass.simpleName
                } finally {
                    newChatBusy = false
                }
            }
        }

        val rootScreen: RootScreen = when {
            newChatOpen -> RootScreen.NewChat
            jobsOpen -> RootScreen.Jobs
            selected != null -> RootScreen.Chat(selected!!)
            settingsOpen -> RootScreen.Settings
            else -> RootScreen.Chats
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = DshPalette.Surface,
                    modifier = Modifier.widthIn(max = 304.dp),
                ) {
                    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
                        Row(
                            Modifier.padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_dsh_logo),
                                contentDescription = "Aera logo",
                                modifier = Modifier.size(32.dp).clip(
                                    RoundedCornerShape(8.dp),
                                ),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Aera", style = DshType.Title.copy(color = DshPalette.Text))
                                Text(
                                    active.link.host,
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Column(
                            Modifier.padding(horizontal = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            DrawerNewChatItem {
                                selected = null
                                settingsOpen = false
                                jobsOpen = false
                                newChatOpen = true
                                newChatError = null
                                closeDrawer()
                            }
                            Spacer(Modifier.height(4.dp))
                            DrawerNavItem(
                                label = "Chats",
                                icon = Icons.Filled.AutoAwesome,
                                selected = selected == null && !settingsOpen && !jobsOpen && !newChatOpen,
                                onClick = {
                                    selected = null
                                    settingsOpen = false
                                    jobsOpen = false
                                    newChatOpen = false
                                    closeDrawer()
                                },
                            )
                            DrawerNavItem(
                                label = "Jobs & Schedules",
                                icon = Icons.Filled.Schedule,
                                selected = jobsOpen,
                                onClick = {
                                    selected = null
                                    settingsOpen = false
                                    jobsOpen = true
                                    newChatOpen = false
                                    closeDrawer()
                                },
                            )
                        }
                        HorizontalDivider(
                            Modifier.padding(top = 10.dp, bottom = 2.dp),
                            color = DshPalette.Divider,
                        )
                        val drawerNow = System.currentTimeMillis()
                        val drawerNeedle = drawerQuery.trim()
                        val drawerSessions = if (drawerNeedle.isEmpty()) {
                            visibleSessions
                        } else {
                            visibleSessions.filter { row ->
                                row.title.contains(drawerNeedle, ignoreCase = true) ||
                                    row.cwd?.contains(drawerNeedle, ignoreCase = true) == true
                            }
                        }
                        if (visibleSessions.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = DshPalette.SurfaceRaised,
                                border = BorderStroke(1.dp, DshPalette.Divider),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = DshPalette.TextMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 9.dp)) {
                                        if (drawerQuery.isEmpty()) {
                                            Text(
                                                "Filter chats",
                                                style = DshType.BodySmall.copy(color = DshPalette.TextMuted.copy(alpha = 0.75f)),
                                            )
                                        }
                                        BasicTextField(
                                            value = drawerQuery,
                                            onValueChange = { drawerQuery = it },
                                            singleLine = true,
                                            textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                                            cursorBrush = SolidColor(DshPalette.Amber),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (drawerQuery.isNotEmpty()) {
                                        IconButton(onClick = { drawerQuery = "" }, modifier = Modifier.size(32.dp)) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "Clear filter",
                                                tint = DshPalette.TextMuted,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        val grouped = drawerSessions
                            .sortedWith(compareByDescending<SessionRow> { it.running }.thenByDescending { it.lastActivityAt })
                            .groupBy { drawerGroupLabel(it.lastActivityAt, drawerNow) }
                        if (visibleSessions.isEmpty()) {
                            Box(
                                Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("No chats yet", style = DshType.Body.copy(color = DshPalette.TextMuted))
                            }
                        } else if (drawerSessions.isEmpty()) {
                            Column(
                                Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    "No chats match “$drawerNeedle”.",
                                    style = DshType.Body.copy(color = DshPalette.TextMuted),
                                )
                                TextButton(onClick = { drawerQuery = "" }) { Text("Clear filter") }
                            }
                        } else {
                            LazyColumn(
                                Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                grouped.forEach { (label, rows) ->
                                    item(key = "drawer-group-$label") {
                                        Text(
                                            label.uppercase(Locale.getDefault()),
                                            style = DshType.SectionTitle.copy(color = DshPalette.TextMuted),
                                            modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 3.dp),
                                        )
                                    }
                                    items(rows, key = { it.id }) { row ->
                                        DrawerSessionItem(
                                            row = row,
                                            selected = selected?.id == row.id,
                                            now = drawerNow,
                                            onClick = {
                                                selected = row
                                                settingsOpen = false
                                                jobsOpen = false
                                                newChatOpen = false
                                                closeDrawer()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        DrawerConnectionFooter(
                            host = active.link.host,
                            connection = muxStatus,
                            settingsSelected = settingsOpen,
                            onSettings = {
                                selected = null
                                jobsOpen = false
                                newChatOpen = false
                                settingsOpen = true
                                closeDrawer()
                            },
                        )
                    }
                }
            },
        ) {
            val attentionSession = attentionSessionId?.let { id ->
                visibleSessions.firstOrNull { it.id == id }
            }
            val compatWarning = active.hostCompatWarning?.takeIf {
                it.isNotBlank() && dismissedCompatWarningBaseUrl != active.link.baseUrl
            }
            val hasTopBanner = availableUpdate != null ||
                (attentionSession != null && attentionSession.id != selected?.id) ||
                compatWarning != null
            Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                availableUpdate?.let { info ->
                    UpdateAvailableBanner(
                        versionName = info.versionName,
                        busy = installingUpdate,
                        message = updateMessage,
                        onUpdate = { startAppUpdate() },
                    )
                }
                if (attentionSession != null && attentionSession.id != selected?.id) {
                    AttentionBanner(
                        title = "Needs attention",
                        subtitle = attentionSession.title.ifBlank { "Untitled" },
                        actionLabel = "Open",
                        onClick = {
                            selected = attentionSession
                            settingsOpen = false
                            jobsOpen = false
                            newChatOpen = false
                            attentionSessionId = null
                        },
                        onDismiss = { attentionSessionId = null },
                    )
                }
                if (compatWarning != null) {
                    AttentionBanner(
                        title = "Host compatibility notice",
                        subtitle = compatWarning,
                        actionLabel = "OK",
                        onClick = { dismissedCompatWarningBaseUrl = active.link.baseUrl },
                        onDismiss = { dismissedCompatWarningBaseUrl = active.link.baseUrl },
                    )
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().then(
                        if (hasTopBanner) {
                            Modifier.consumeWindowInsets(WindowInsets.statusBars)
                        } else {
                            Modifier
                        },
                    ),
                ) {
                    AnimatedContent(
                        targetState = rootScreen,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "main screen",
            ) { screen ->
                when (screen) {
                RootScreen.NewChat -> NewChatScreen(
                    client = active,
                    recentCwds = recentCwds,
                    onOpenDrawer = openDrawer,
                    onBack = { if (!newChatBusy) newChatOpen = false },
                    onSend = { cwd, preset, text, model, effort, permission ->
                        submitNewChat(cwd, preset, text, model, effort, permission)
                    },
                    busy = newChatBusy,
                    error = newChatError,
                )
                RootScreen.Jobs -> JobsSchedulesScreen(
                    client = active,
                    mux = mux,
                    sessions = visibleSessions,
                    onOpenDrawer = openDrawer,
                    connection = muxStatus,
                    onRetry = { mux?.retryNow() },
                    onReauth = { requireReauth() },
                )
                is RootScreen.Chat -> {
                    val sel = screen.session
                    key(sel.id) {
                        ChatScreen(
                            active, mux, sel,
                            onBack = { selected = null },
                            onOpenDrawer = openDrawer,
                            connection = muxStatus,
                            onRetry = { mux?.retryNow() },
                            onReauth = { requireReauth() },
                            onOpenSession = { row ->
                                sessions = listOf(row) + sessions.filterNot { it.id == row.id }
                                selected = row
                                refreshSessions()
                            },
                            onRenamed = { row ->
                                sessions = sessions.map { if (it.id == row.id) row else it }
                                if (selected?.id == row.id) selected = row
                            },
                            onArchived = { id ->
                                archivedIds = archivedIds + id
                                sessions = sessions.filterNot { it.id == id }
                                selected = null
                                refreshSessions()
                            },
                            pendingSharedText = pendingSharedText,
                            onConsumeSharedText = onConsumePendingSharedText,
                        )
                    }
                }
                RootScreen.Settings -> SettingsScreen(
                    active,
                    onBack = { settingsOpen = false },
                    onDisconnect = { disconnect() },
                    onOpenDrawer = openDrawer,
                    connection = muxStatus,
                    onRetry = { mux?.retryNow() },
                    onReauth = { requireReauth() },
                    onChatsRestored = { cachedSessions = offlineStore.loadSessions() },
                    mux = mux,
                    onSwitchHost = { targetLink ->
                        mux?.stop()
                        mux = null
                        selected = null
                        settingsOpen = false
                        linkInput = targetLink
                        connectAndLoad(targetLink, persist = true)
                    },
                )
                RootScreen.Chats -> SessionsScreen(
                    active, visibleSessions,
                    onOpen = {
                        newChatOpen = false
                        selected = it
                    },
                    onRefresh = { refreshSessions() },
                    busy = busy,
                    onSettings = {
                        selected = null
                        jobsOpen = false
                        newChatOpen = false
                        settingsOpen = true
                    },
                    onOpenDrawer = openDrawer,
                    connection = muxStatus,
                    onRetry = { mux?.retryNow() },
                    onReauth = { requireReauth() },
                    onNewChat = {
                        selected = null
                        settingsOpen = false
                        jobsOpen = false
                        newChatOpen = true
                        newChatError = null
                    },
                    archivedSessions = sessions.filter { it.id in archivedIds },
                    onUnarchive = { row ->
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { active.unarchiveSession(row.id) }
                                archivedIds = archivedIds - row.id
                                refreshSessions()
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                val msg = "Could not restore chat: ${t.message ?: t.javaClass.simpleName}"
                                error = msg
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                )
                }
            }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
            }
        }
    }
}
