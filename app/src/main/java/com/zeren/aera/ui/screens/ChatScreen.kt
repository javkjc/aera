package com.zeren.aera

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.MuxPhase
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.CompositeOnDeviceAi
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.DuplexPhase
import com.zeren.aera.data.GATEKEEPER_OFF
import com.zeren.aera.data.GatekeeperContext
import com.zeren.aera.data.GatekeeperDecision
import com.zeren.aera.data.LocalGatekeeperAction
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.OutboxStore
import com.zeren.aera.data.OfflineHistorySnapshot
import com.zeren.aera.data.OfflineStore
import com.zeren.aera.data.RulesGatekeeper
import com.zeren.aera.data.VoiceReasoningTier
import com.zeren.aera.data.activeAtTokenEnd
import com.zeren.aera.data.canAutoResume
import com.zeren.aera.data.chatExportJson
import com.zeren.aera.data.chatExportMarkdown
import com.zeren.aera.data.formatNeedsInputCallout
import com.zeren.aera.data.formatVoiceTurnPrompt
import com.zeren.aera.data.isActiveComputerUseTool
import com.zeren.aera.data.isImageGenerationRequest
import com.zeren.aera.data.parseAttachWaitFrame
import com.zeren.aera.data.sanitizeForSpeech
import com.zeren.aera.data.shouldOpenComputerViewForVoice
import com.zeren.aera.data.shouldTryGatekeeperModel
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import com.zeren.aera.ui.DuplexVoiceManager
import com.zeren.aera.ui.dialogs.ComputerViewDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.Locale

@Composable
internal fun ChatScreen(
    client: DshClient,
    mux: DshMux?,
    session: SessionRow,
    onBack: () -> Unit,
    onOpenDrawer: () -> Unit,
    connection: MuxStatus,
    onRetry: () -> Unit,
    onReauth: () -> Unit,
    onOpenSession: (SessionRow) -> Unit,
    onRenamed: (SessionRow) -> Unit,
    onArchived: (String) -> Unit,
    pendingSharedText: String? = null,
    onConsumeSharedText: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val appPrefs = remember(context) { AppPreferences(context) }
    val outboxStore = remember(context) { OutboxStore(context) }
    val offlineStore = remember(context) { OfflineStore(context) }
    val cachedHistory = remember(session.id) { offlineStore.loadHistory(session.id) }

    val autoFollowSeconds = remember(session.id) { appPrefs.autoFollowIdleSeconds }
    val keepScreenOn = remember(session.id) { appPrefs.keepScreenOn }
    val completionHaptics = remember(session.id) { appPrefs.completionHaptics }
    val notifyTurnDone = remember(session.id) { appPrefs.notifyTurnCompleted }
    val notifyInput = remember(session.id) { appPrefs.notifyNeedsInput }
    val artifactProbeHosts = remember(client.link.host) {
        buildSet {
            add(client.link.host)
            val manifestUrl = appPrefs.updateManifestUrl
            Uri.parse(manifestUrl).host?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
    }

    val controller = remember(session.id) {
        ChatController(
            client = client,
            initialSession = session,
            scope = scope,
            initialDraft = appPrefs.getDraft(session.id),
            onSaveDraft = { sid, text -> appPrefs.setDraft(sid, text) },
            initialOutbox = outboxStore.get(session.id),
            onSaveOutbox = { pending -> outboxStore.put(session.id, pending) },
            onSavePendingModelRestore = { sid, provider, model, effort ->
                appPrefs.savePendingImageModelRestore(sid, provider, model, effort)
            },
            onLoadPendingModelRestore = { sid -> appPrefs.getPendingImageModelRestore(sid) },
            onClearPendingModelRestore = { sid -> appPrefs.clearPendingImageModelRestore(sid) },
            onOpenSession = onOpenSession,
            onRenamed = onRenamed,
            onArchived = onArchived,
            onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            onCompletionHaptic = {
                if (completionHaptics) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
            onTurnCompleted = { preview ->
                if (shouldPostNotification(notifyTurnDone, dshAppInForeground)) {
                    notifyTurnCompleted(context, session.id, session.title, preview)
                }
            },
            onNeedsInput = { reason ->
                if (shouldPostNotification(notifyInput, dshAppInForeground)) {
                    notifyNeedsInput(context, session.id, session.title, reason)
                }
            },
        ).also { restored ->
            cachedHistory?.let { snapshot ->
                restored.lines = snapshot.lines
                restored.hasMoreHistory = snapshot.hasMore
            }
        }
    }
    controller.session = session
    controller.onOpenSession = onOpenSession
    controller.onRenamed = onRenamed
    controller.onArchived = onArchived

    LaunchedEffect(controller.lines, controller.hasMoreHistory, session.id) {
        if (controller.lines.isEmpty()) return@LaunchedEffect
        delay(700)
        val snapshot = OfflineHistorySnapshot(
            sessionId = session.id,
            savedAtMs = System.currentTimeMillis(),
            lines = controller.lines,
            hasMore = controller.hasMoreHistory,
        )
        withContext(Dispatchers.IO) { runCatching { offlineStore.saveHistory(snapshot) } }
    }

    LaunchedEffect(connection.phase) {
        if (connection.phase == MuxPhase.OPEN && controller.outbox != null) {
            delay(500)
            controller.retryOutbox()
        }
    }

    val listState = rememberLazyListState()
    var showWorkspaceBrowser by remember(session.id) { mutableStateOf(false) }
    var showSessionLogViewer by remember(session.id) { mutableStateOf(false) }
    var showComputerView by remember(session.id) { mutableStateOf(false) }
    var initialScrollDone by remember { mutableStateOf(false) }
    var followTail by remember(session.id) { mutableStateOf(true) }
    var scrollEndTick by remember(session.id) { mutableStateOf(0) }

    LaunchedEffect(pendingSharedText) {
        val shared = pendingSharedText ?: return@LaunchedEffect
        val merged = mergeDraftWithSharedText(controller.input, shared)
        controller.updateInput(merged)
        onConsumeSharedText()
    }

    DisposableEffect(session.id, controller.sending) {
        val activeTurn = controller.sending
        if (activeTurn) {
            TurnForegroundService.startForTurn(context, session.title)
        }
        onDispose {
            if (activeTurn) {
                TurnForegroundService.stopForTurn(context)
            }
        }
    }

    val atBottom by remember {
        derivedStateOf {
            // Last-item visibility isn't enough: a long final answer can still have more to read
            // below. Only treat the list as at-tail when it truly cannot scroll further.
            val info = listState.layoutInfo
            info.totalItemsCount == 0 || !listState.canScrollForward
        }
    }
    val feedItems = remember(controller.lines, controller.detailsMode) {
        buildFeedItems(controller.lines, controller.detailsMode)
    }
    val activeMention = remember(controller.input) { activeAtTokenEnd(controller.input) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            controller.attachPreparedImages { uris.map { prepareImage(context, it) } }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            controller.uploadPickedFile { readPickedFile(context, uri) }
        }
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!heard.isNullOrBlank()) {
                controller.onVoiceResult(heard, autoSend = appPrefs.voiceAutoSend)
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val onDeviceAi = remember(context) { CompositeOnDeviceAi(context) }
    DisposableEffect(onDeviceAi) {
        onDispose { onDeviceAi.close() }
    }
    var computerViewActiveApp by remember(session.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(showComputerView) {
        if (showComputerView) {
            onDeviceAi.unloadLocalModel()
        } else {
            computerViewActiveApp = null
        }
    }
    var liveModeActive by remember(session.id) { mutableStateOf(false) }
    var heldVoiceTranscript by remember(session.id) { mutableStateOf<String?>(null) }
    var gatekeeperNotice by remember(session.id) { mutableStateOf<String?>(null) }
    var localReplyOriginalTranscript by remember(session.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(gatekeeperNotice, heldVoiceTranscript, localReplyOriginalTranscript) {
        if (heldVoiceTranscript == null && gatekeeperNotice != null) {
            delay(if (localReplyOriginalTranscript != null) 6_000L else 4_500L)
            gatekeeperNotice = null
            localReplyOriginalTranscript = null
        }
    }
    val latestConnection by rememberUpdatedState(connection)
    var activeGatekeeperJob by remember(session.id) { mutableStateOf<Job?>(null) }
    val duplex = remember(session.id) {
        var manager: DuplexVoiceManager? = null
        fun sendVoiceTextWithTier(text: String, tier: VoiceReasoningTier) {
            val prompt = formatVoiceTurnPrompt(text)
            val shouldDelegateImage = appPrefs.hasImageModel() &&
                !controller.sending &&
                isImageGenerationRequest(text)
            if (!shouldDelegateImage &&
                (tier == VoiceReasoningTier.DEFAULT || controller.manualEffortLocked || controller.sending)
            ) {
                controller.steerWithVoice(prompt)
                return
            }
            val effortJob = scope.launch {
                val currentJob = coroutineContext[Job]
                try {
                    val delegated = if (shouldDelegateImage) {
                        controller.maybeDelegateToImageModel(
                            prompt = text,
                            imageProvider = appPrefs.imageModelProvider,
                            imageModelId = appPrefs.imageModelId,
                        )
                    } else {
                        false
                    }
                    if (!delegated && tier != VoiceReasoningTier.DEFAULT && !controller.manualEffortLocked) {
                        controller.ensureVoiceReasoningTier(tier)
                    }
                    if (manager?.isActive != true || manager?.phase == DuplexPhase.PAUSED) {
                        return@launch
                    }
                    controller.steerWithVoice(prompt)
                } finally {
                    if (activeGatekeeperJob === currentJob) {
                        activeGatekeeperJob = null
                    }
                }
            }
            if (effortJob.isActive) {
                activeGatekeeperJob = effortJob
            }
        }
        fun applyGatekeeperDecision(decision: GatekeeperDecision) {
            when (decision) {
                is GatekeeperDecision.HandleLocal -> {
                    localReplyOriginalTranscript = null
                    when (decision.action) {
                        LocalGatekeeperAction.STOP_TURN -> {
                            if (controller.sending) controller.stop()
                            manager?.resumeListeningAfterFilter()
                        }
                        LocalGatekeeperAction.PAUSE_VOICE -> manager?.pause(reason = "Mic muted · tap")
                        LocalGatekeeperAction.OPEN_COMPUTER_VIEW -> {
                            showComputerView = true
                            manager?.resumeListeningAfterFilter()
                        }
                        LocalGatekeeperAction.CLOSE_COMPUTER_VIEW -> {
                            showComputerView = false
                            manager?.resumeListeningAfterFilter()
                        }
                    }
                    gatekeeperNotice = decision.feedback
                }
                is GatekeeperDecision.DropNoise -> {
                    localReplyOriginalTranscript = null
                    gatekeeperNotice = decision.reason
                    manager?.resumeListeningAfterFilter()
                }
                is GatekeeperDecision.HoldForClarify -> {
                    localReplyOriginalTranscript = null
                    heldVoiceTranscript = decision.rawText
                    gatekeeperNotice = decision.reason
                    manager?.resumeListeningAfterFilter()
                }
                is GatekeeperDecision.ReplyLocally -> {
                    heldVoiceTranscript = null
                    localReplyOriginalTranscript = decision.originalTranscript
                    gatekeeperNotice = decision.feedback
                    manager?.speakLocalReply(decision.spokenReply)
                }
                is GatekeeperDecision.CleanAndSend -> {
                    heldVoiceTranscript = null
                    localReplyOriginalTranscript = null
                    gatekeeperNotice = if (decision.originalText.length <= 48 && decision.cleanedText.length <= 48) {
                        "Fixed: \"${decision.originalText}\" → \"${decision.cleanedText}\""
                    } else {
                        "Cleaned: ${decision.cleanedText}"
                    }
                    if (liveModeActive && shouldOpenComputerViewForVoice(decision.cleanedText)) {
                        showComputerView = true
                    }
                    sendVoiceTextWithTier(decision.cleanedText, decision.reasoningTier)
                }
                is GatekeeperDecision.PassThrough -> {
                    heldVoiceTranscript = null
                    localReplyOriginalTranscript = null
                    gatekeeperNotice = "Heard: ${decision.text}"
                    if (liveModeActive && shouldOpenComputerViewForVoice(decision.text)) {
                        showComputerView = true
                    }
                    sendVoiceTextWithTier(decision.text, decision.reasoningTier)
                }
            }
        }
        DuplexVoiceManager(
            context = context,
            localeTagProvider = { appPrefs.voiceLocale },
            speechRateProvider = { appPrefs.voiceSpeechRate },
            pitchProvider = { appPrefs.voicePitch },
            bargeInModeProvider = { appPrefs.bargeInMode },
            bargeInSensitivityProvider = { appPrefs.bargeInSensitivity },
            loudspeakerBargeInProvider = { appPrefs.loudspeakerBargeIn },
            conciseLongSpeechProvider = { appPrefs.gatekeeperMode != GATEKEEPER_OFF },
            gatekeeperActiveProvider = { appPrefs.gatekeeperMode != GATEKEEPER_OFF },
            speechScope = scope,
            conciseSpeechSummarizer = { text ->
                onDeviceAi.presentLongReplyForSpeech(text, appPrefs.gatekeeperMode)
            },
            onTranscript = { heard ->
                activeGatekeeperJob?.cancel()
                activeGatekeeperJob = null
                localReplyOriginalTranscript = null
                val mode = appPrefs.gatekeeperMode
                val gkContext = GatekeeperContext(
                    isVoice = true,
                    connected = latestConnection.phase == MuxPhase.OPEN,
                    turnInProgress = controller.sending,
                    computerViewOpen = showComputerView,
                    hasAttachments = controller.pendingImages.isNotEmpty() || controller.pendingFiles.isNotEmpty(),
                )
                val rulesDecision = RulesGatekeeper.evaluateSync(heard, gkContext)
                if (rulesDecision is GatekeeperDecision.HandleLocal) {
                    applyGatekeeperDecision(rulesDecision)
                } else if (mode == GATEKEEPER_OFF) {
                    if (liveModeActive && shouldOpenComputerViewForVoice(heard)) {
                        showComputerView = true
                    }
                    sendVoiceTextWithTier(heard, VoiceReasoningTier.DEFAULT)
                } else {
                    val shouldTryModel = shouldTryGatekeeperModel(mode, rulesDecision, gkContext, heard)
                    if (!shouldTryModel) {
                        applyGatekeeperDecision(rulesDecision)
                    } else {
                        val activeAppHint = if (showComputerView) computerViewActiveApp else null
                        val launchedJob = scope.launch {
                            val currentJob = coroutineContext[Job]
                            try {
                                val decision = try {
                                    onDeviceAi.evaluateVoice(
                                        heard = heard,
                                        context = gkContext,
                                        mode = mode,
                                        activeAppHint = activeAppHint,
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    rulesDecision
                                }
                                if (manager?.isActive != true || manager?.phase == DuplexPhase.PAUSED) {
                                    return@launch
                                }
                                applyGatekeeperDecision(decision)
                            } finally {
                                if (activeGatekeeperJob === currentJob) {
                                    activeGatekeeperJob = null
                                }
                            }
                        }
                        if (launchedJob.isActive) {
                            activeGatekeeperJob = launchedJob
                        }
                    }
                }
            },
            onInterruptTurn = {
                activeGatekeeperJob?.cancel()
                activeGatekeeperJob = null
                if (controller.sending) controller.stop()
            },
            onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
        ).also { manager = it }
    }
    fun escalateLocalReplyToDeepSeek(original: String) {
        localReplyOriginalTranscript = null
        gatekeeperNotice = null
        duplex.stopLocalSpeech()
        if (liveModeActive && shouldOpenComputerViewForVoice(original)) {
            showComputerView = true
        }
        controller.steerWithVoice(formatVoiceTurnPrompt(original))
    }
    LaunchedEffect(duplex.phase) {
        if (duplex.phase == DuplexPhase.PAUSED || duplex.phase == DuplexPhase.OFF) {
            activeGatekeeperJob?.cancel()
            activeGatekeeperJob = null
        }
    }
    LaunchedEffect(duplex.isActive) {
        if (duplex.isActive) {
            onDeviceAi.warmup()
        }
    }
    val chatView = LocalView.current
    DisposableEffect(chatView, keepScreenOn, controller.sending, duplex.isActive, showComputerView) {
        chatView.keepScreenOn = keepScreenOn && (controller.sending || duplex.isActive || showComputerView)
        onDispose { chatView.keepScreenOn = false }
    }
    controller.onNeedsInput = { reason ->
        if (shouldPostNotification(notifyInput, dshAppInForeground)) {
            notifyNeedsInput(context, session.id, session.title, reason)
        }
        if (duplex.isActive) {
            duplex.speakCallout(formatNeedsInputCallout(reason))
        }
    }
    val recordAudioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            duplex.start()
        } else {
            liveModeActive = false
            controller.error = "Microphone permission is required for Live voice."
        }
    }
    var isForeground by remember(session.id) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val latestLiveModeActive by rememberUpdatedState(liveModeActive)
    DisposableEffect(lifecycleOwner, duplex, onDeviceAi) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isForeground = true
                    if (latestLiveModeActive &&
                        canAutoResume(duplex.phase, duplex.pausedByUser, duplex.pausedForAudioFocus) &&
                        latestConnection.phase == MuxPhase.OPEN
                    ) {
                        duplex.resume()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                    if (duplex.isActive && duplex.phase != DuplexPhase.PAUSED) {
                        duplex.pause(reason = "Paused in background · tap", automatic = true)
                    }
                    onDeviceAi.unloadLocalModel()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            activeGatekeeperJob?.cancel()
            activeGatekeeperJob = null
            duplex.release()
        }
    }
    val lastAssistantIndex = controller.lines.indexOfLast { it.role == "assistant" }
    val lastAssistantLine = if (lastAssistantIndex >= 0) controller.lines[lastAssistantIndex] else null
    val lastAssistantText = lastAssistantLine?.text.orEmpty()
    val lastAssistantKey = "$lastAssistantIndex:${lastAssistantText.hashCode()}"
    LaunchedEffect(controller.sending, controller.liveText, lastAssistantText, lastAssistantKey, duplex.phase) {
        duplex.onTurnState(controller.sending, controller.liveText, lastAssistantText, lastAssistantKey)
    }
    LaunchedEffect(controller.lines, controller.sending, liveModeActive, duplex.isActive) {
        if (liveModeActive && duplex.isActive && !showComputerView &&
            isActiveComputerUseTool(controller.lines, controller.sending)
        ) {
            showComputerView = true
        }
    }
    var turnStartAssistantKey by remember(session.id) { mutableStateOf<String?>(null) }
    var settledComputerViewCaption by remember(session.id) { mutableStateOf<String?>(null) }
    var prevSendingForCaption by remember(session.id) { mutableStateOf(false) }
    LaunchedEffect(controller.sending) {
        if (controller.sending) {
            if (!prevSendingForCaption) {
                turnStartAssistantKey = lastAssistantKey
                settledComputerViewCaption = null
            }
            prevSendingForCaption = true
        } else {
            val hadActiveTurn = prevSendingForCaption
            prevSendingForCaption = false
            if (hadActiveTurn) {
                val rawFinal = controller.liveText.ifBlank {
                    if (turnStartAssistantKey != null && lastAssistantKey != turnStartAssistantKey) {
                        lastAssistantText
                    } else {
                        ""
                    }
                }
                val cleanFinal = sanitizeForSpeech(rawFinal).trim().take(220)
                if (cleanFinal.isNotBlank()) {
                    settledComputerViewCaption = cleanFinal
                    delay(6_000L)
                    settledComputerViewCaption = null
                }
            }
        }
    }
    LaunchedEffect(controller.sending, duplex.isActive) {
        if (!controller.sending || !duplex.isActive) return@LaunchedEffect
        delay(2_500L)
        if (controller.sending &&
            duplex.isActive &&
            duplex.phase == DuplexPhase.THINKING &&
            !duplex.hasSpokenInCurrentTurn &&
            controller.liveText.isBlank()
        ) {
            duplex.speakCallout("One sec, checking that.")
        }
    }
    LaunchedEffect(connection.phase, duplex.phase, isForeground, liveModeActive) {
        if (connection.phase != MuxPhase.OPEN && duplex.isActive && duplex.phase != DuplexPhase.PAUSED) {
            duplex.pause(reason = "Paused — reconnecting to DSH…", automatic = true)
        } else if (connection.phase == MuxPhase.OPEN &&
            liveModeActive &&
            canAutoResume(duplex.phase, duplex.pausedByUser, duplex.pausedForAudioFocus) &&
            isForeground
        ) {
            duplex.resume()
        }
    }
    fun startDuplexWithPermission() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            duplex.start()
        } else {
            recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    fun toggleDuplexVoice() {
        controller.showChatMenu = false
        if (duplex.isActive) {
            liveModeActive = false
            duplex.stop()
        } else {
            if (connection.phase != MuxPhase.OPEN) {
                controller.error = "Reconnecting to DSH — try Live again once connected."
                return
            }
            startDuplexWithPermission()
        }
    }
    fun startLive() {
        controller.showChatMenu = false
        if (liveModeActive && duplex.isActive) {
            liveModeActive = false
            duplex.stop()
        } else {
            if (connection.phase != MuxPhase.OPEN) {
                controller.error = "Reconnecting to DSH — try Live again once connected."
                return
            }
            liveModeActive = true
            if (!duplex.isActive) {
                startDuplexWithPermission()
            }
        }
    }

    fun loadOlder() {
        val headerOffset = if (controller.hasMoreHistory) 1 else 0
        val firstFeedIndex = (listState.firstVisibleItemIndex - headerOffset).coerceAtLeast(0)
        val anchor = feedItems.getOrNull(firstFeedIndex)?.let { item ->
            feedItemKey(item) to
                if (listState.firstVisibleItemIndex >= headerOffset) listState.firstVisibleItemScrollOffset else 0
        }
        controller.loadOlder(anchor)
    }

    fun shareChatExport(json: Boolean = false) {
        controller.showChatMenu = false
        if (controller.exportingChat) return
        controller.error = null
        controller.exportingChat = true
        controller.exportProgress = "Loading full history…"
        scope.launch {
            try {
                val all = controller.loadAllHistoryForExport()
                controller.exportProgress = "Preparing share file…"
                val (body, file) = withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val exported = if (json) {
                        chatExportJson(session, all, now)
                    } else {
                        chatExportMarkdown(session, all, now)
                    }
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    val target = File(dir, "dsh-chat-${session.id.take(8)}-$now.${if (json) "json" else "md"}")
                    target.writeText(exported)
                    exported to target
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = if (json) "application/json" else "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, session.title.ifBlank { "Untitled chat" })
                    putExtra(Intent.EXTRA_TEXT, body.take(20_000))
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Chat export", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                controller.exportProgress = "Opening share sheet…"
                context.startActivity(Intent.createChooser(send, "Share chat export"))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val message = "Could not export chat: ${t.message ?: t.javaClass.simpleName}"
                controller.error = message
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } finally {
                controller.exportingChat = false
                controller.exportProgress = ""
            }
        }
    }

    fun shareSessionLog() {
        controller.showChatMenu = false
        if (controller.exportingChat) return
        controller.error = null
        controller.exportingChat = true
        controller.exportProgress = "Preparing session log…"
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val target = File(
                        dir,
                        "dsh-session-${session.id.take(8)}-${System.currentTimeMillis()}.zip",
                    )
                    client.downloadSessionExport(session.id, target)
                    target
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_SUBJECT, "Session log: ${session.title.ifBlank { "Untitled chat" }}")
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Session log", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                controller.exportProgress = "Opening share sheet…"
                context.startActivity(Intent.createChooser(send, "Share session log"))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val message = "Could not export session log: ${t.message ?: t.javaClass.simpleName}"
                controller.error = message
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } finally {
                controller.exportingChat = false
                controller.exportProgress = ""
            }
        }
    }

    fun jumpToTurn(targetSeq: Long) {
        controller.showInfo = false
        scope.launch {
            try {
                val index = controller.loadHistoryForTurn(targetSeq)
                if (index < 0) return@launch
                followTail = false
                delay(50)
                listState.scrollToItem(index + if (controller.hasMoreHistory) 1 else 0)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                controller.error = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun jumpToLatest() {
        followTail = true
        scope.launch {
            withFrameNanos { }
            val count = listState.layoutInfo.totalItemsCount
            if (count == 0) return@launch
            val lastIndex = count - 1
            listState.scrollToItem(lastIndex)
            withFrameNanos { }
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            if (last != null && last.index == lastIndex) {
                val overflow = last.offset + last.size - info.viewportEndOffset
                if (overflow > 0) listState.scrollBy(overflow.toFloat())
            }
        }
    }

    DisposableEffect(session.id) {
        val stream = mux?.open(
            "session/follow",
            buildJsonObject {
                putJsonObject("request") {
                    putJsonObject("address") {
                        put("kind", "session")
                        put("sessionId", session.id)
                    }
                    put("assistantStream", true)
                    put("maxMessages", 30)
                }
            },
        ) { frame -> scope.launch { controller.handleFrame(frame) } }
        // Forwarded Host events ($events): blocking user-question waterfalls arrive here.
        val eventsStream = mux?.open("\$events", buildJsonObject { }) { frame ->
            scope.launch { controller.handleFrame(frame) }
        }
        if (stream == null) {
            controller.loading = false
            controller.error = "Live stream not available — go back and reconnect."
        }
        onDispose {
            if (stream != null) mux.cancel(stream)
            if (eventsStream != null) mux.cancel(eventsStream)
        }
    }

    LaunchedEffect(controller.sending) {
        controller.elapsed = 0
        if (controller.sending) {
            while (true) {
                delay(1000)
                controller.elapsed += 1
            }
        }
    }

    LaunchedEffect(controller.loading, controller.lines.size) {
        if (!controller.loading && !initialScrollDone && controller.lines.isNotEmpty()) {
            delay(120)
            val count = listState.layoutInfo.totalItemsCount
            if (count > 0) listState.scrollToItem(count - 1)
            initialScrollDone = true
        }
    }

    LaunchedEffect(controller.loading, session.id) {
        if (!controller.loading) {
            controller.checkInitialRunning()
        }
    }

    LaunchedEffect(feedItems, controller.historyAnchor, controller.hasMoreHistory) {
        val anchor = controller.historyAnchor ?: return@LaunchedEffect
        val index = anchoredFeedTopIndex(feedItems, anchor.first, controller.hasMoreHistory)
        if (index >= 0) {
            listState.scrollToItem(index, anchor.second)
        }
        controller.historyAnchor = null
    }

    LaunchedEffect(
        listState.firstVisibleItemIndex,
        controller.hasMoreHistory,
        controller.loadingOlder,
        initialScrollDone,
        controller.historyAnchor,
    ) {
        if (controller.historyAnchor == null && initialScrollDone && controller.hasMoreHistory &&
            !controller.loadingOlder && listState.firstVisibleItemIndex <= 1) {
            loadOlder()
        }
    }

    LaunchedEffect(controller.question?.waitCallId, controller.question?.timed, mux) {
        val active = controller.question
        val callId = active?.waitCallId
        controller.questionRemainingMs = null
        if (active == null || !active.timed || callId.isNullOrBlank() || mux == null) {
            return@LaunchedEffect
        }
        val claim = mux.open("userQuestions/attachWait", buildJsonObject {
            put("agentId", session.id)
            put("callId", callId)
        }) { frame ->
            val remaining = parseAttachWaitFrame(frame) ?: return@open
            scope.launch { controller.questionRemainingMs = remaining }
        }
        try {
            while (true) {
                delay(250)
                controller.questionRemainingMs = controller.questionRemainingMs?.let { (it - 250).coerceAtLeast(0L) }
            }
        } finally {
            mux.cancel(claim)
        }
    }

    // Follow the tail until the user scrolls away from it. Observe only the scroll-gesture state:
    // streaming changes firstVisibleItemIndex as layout grows, and observing the index here would
    // reset the idle-return countdown every time a new chunk arrived.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) {
                followTail = atBottom
                scrollEndTick += 1
            }
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { Triple(controller.lines.size, controller.liveText.length, controller.liveReasoning.length) }
            .collect {
                if (followTail && !listState.isScrollInProgress && !controller.loading) {
                    // A frame lets the new item reach layout before we jump to the new end.
                    withFrameNanos { }
                    val count = listState.layoutInfo.totalItemsCount
                    if (count > 0) {
                        // scrollToItem is immediate: a new text-delta cannot cancel a pending
                        // animation halfway and leave us stuck just above the bottom.
                        val lastIndex = count - 1
                        listState.scrollToItem(lastIndex)
                        // Landing the last item's top is not enough for a tall streaming reply:
                        // advance through its overflow so the newest lines are visible.
                        withFrameNanos { }
                        val info = listState.layoutInfo
                        val last = info.visibleItemsInfo.lastOrNull()
                        if (last != null && last.index == lastIndex) {
                            val overflow = last.offset + last.size - info.viewportEndOffset
                            if (overflow > 0) listState.scrollBy(overflow.toFloat())
                        }
                    }
                }
            }
    }

    var delegatingImageSend by remember(session.id) { mutableStateOf(false) }
    fun sendComposerMessage() {
        if (delegatingImageSend) return
        val text = controller.input.trim()
        if (appPrefs.hasImageModel() &&
            !controller.sending &&
            !text.startsWith("/") &&
            isImageGenerationRequest(text)
        ) {
            delegatingImageSend = true
            scope.launch {
                try {
                    controller.maybeDelegateToImageModel(
                        prompt = text,
                        imageProvider = appPrefs.imageModelProvider,
                        imageModelId = appPrefs.imageModelId,
                    )
                } finally {
                    delegatingImageSend = false
                }
                controller.send()
            }
        } else {
            controller.send()
        }
    }

    var wasSendingForModelRestore by remember(session.id) { mutableStateOf(false) }
    LaunchedEffect(controller.sending) {
        if (controller.sending) {
            wasSendingForModelRestore = true
        } else if (wasSendingForModelRestore) {
            wasSendingForModelRestore = false
            controller.restoreModelAfterDelegationIfNeeded()
        }
    }
    DisposableEffect(session.id) {
        onDispose {
            wasSendingForModelRestore = false
        }
    }

    LaunchedEffect(controller.autoSendPending, controller.sending) {
        if (controller.autoSendPending && !controller.sending && controller.input.isNotBlank()) {
            controller.autoSendPending = false
            sendComposerMessage()
        }
    }

    // If the user has scrolled away, quietly return to newest after the configured idle delay.
    // Scrolling again restarts this effect (scrollEndTick), so the countdown follows the last scroll.
    LaunchedEffect(followTail, scrollEndTick, autoFollowSeconds) {
        if (followTail || autoFollowSeconds <= 0) return@LaunchedEffect
        delay(autoFollowSeconds * 1000L)
        if (!followTail && !listState.isScrollInProgress) {
            jumpToLatest()
        }
    }

    // Queue events can arrive out of order or be missed at turn boundaries. While anything is
    // visibly queued, reconcile with session/state so a sent item never lingers as "Queued".
    LaunchedEffect(controller.queueItems.size) {
        if (controller.queueItems.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(2_000)
            controller.refreshQueue()
        }
    }

    LaunchedEffect(session.id) { controller.loadCommands() }
    LaunchedEffect(session.id) {
        controller.loadSettingsAndCatalog()
        controller.recoverPendingImageModelRestoreIfNeeded()
    }
    LaunchedEffect(activeMention?.query, activeMention?.quoted, session.id) {
        controller.searchMentions(activeMention?.query)
    }

    LaunchedEffect(controller.question?.eventId, controller.question?.waitCallId, controller.question?.timed) {
        val q = controller.question ?: return@LaunchedEffect
        if (!q.timed || q.state != "open") return@LaunchedEffect
        while (controller.question?.eventId == q.eventId) {
            delay(1500)
            if (controller.pollTimedQuestionOnce(q)) break
        }
    }

    LaunchedEffect(controller.activeUserQuestions, controller.question) {
        controller.syncContinuedQuestion()
    }

    BackHandler { onBack() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            ChatTopBar(
                title = session.title,
                sending = controller.sending,
                elapsed = controller.elapsed,
                showChatMenu = controller.showChatMenu,
                onOpenDrawer = onOpenDrawer,
                onToggleMenu = { controller.showChatMenu = it },
                onOpenInfo = {
                    controller.showChatMenu = false
                    controller.openSessionInfo()
                },
                onShareMarkdown = { shareChatExport() },
                onShareJson = { shareChatExport(json = true) },
                onShareSessionLog = { shareSessionLog() },
                onViewSessionLog = {
                    controller.showChatMenu = false
                    showSessionLogViewer = true
                },
                onOpenWorkspace = {
                    controller.showChatMenu = false
                    showWorkspaceBrowser = true
                },
                onOpenComputerView = {
                    controller.showChatMenu = false
                    showComputerView = true
                },
                onStartLive = { startLive() },
            onToggleDuplexVoice = { toggleDuplexVoice() },
            duplexVoiceActive = duplex.isActive,
            onOpenSearch = {
                controller.showChatMenu = false
                controller.showChatSearch = true
            },
            onOpenRename = {
                controller.showChatMenu = false
                controller.sessionActionError = null
                controller.showRename = true
            },
            onOpenArchive = {
                controller.showChatMenu = false
                controller.sessionActionError = null
                controller.showArchive = true
            },
        )
        HorizontalDivider(color = DshPalette.Divider)
        ConnectionPill(
            status = connection,
            onRetry = onRetry,
            onReauth = onReauth,
            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 4.dp),
        )
        if (controller.lines.isNotEmpty() && (controller.loading || connection.phase != MuxPhase.OPEN)) {
            Text(
                "Showing saved conversation · reconnect to refresh",
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 4.dp),
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                controller.loading && controller.lines.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (controller.hasMoreHistory) {
                        item(key = "load-older") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (controller.loadingOlder) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    TextButton(onClick = { loadOlder() }) { Text("Load earlier messages", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                    itemsIndexed(feedItems, key = { _, item -> feedItemKey(item) }) { _, item ->
                        if (item.size == 1) {
                            val line = item[0]
                            when (line.role) {
                                "reasoning" -> ReasoningRow(line, startExpanded = controller.detailsMode == "verbose")
                                "tool_call" -> ToolCallRow(line, startExpanded = controller.detailsMode == "verbose")
                                else -> {
                                    val editable = !controller.sending && !controller.branching && line.role == "user" &&
                                        line.text.isNotBlank() && line.images.isEmpty() && line.files.isEmpty() &&
                                        line.seq > 0
                                    MessageBubble(
                                        line, client, session.id,
                                        onEdit = if (editable) {
                                            ({ controller.branchError = null; controller.editTarget = line })
                                        } else null,
                                        artifactHosts = artifactProbeHosts,
                                    )
                                }
                            }
                        } else {
                            ProcessGroupRow(item, controller.detailsMode)
                        }
                    }
                    if (controller.liveReasoning.isNotBlank()) {
                        item(key = "live-reasoning") {
                            ReasoningRow(ChatLine("reasoning", controller.liveReasoning), live = true)
                        }
                    }
                    if (controller.liveText.isNotBlank()) {
                        item(key = "live-text") {
                            MessageBubble(
                                ChatLine("assistant", controller.liveText), client, session.id, streaming = true,
                                artifactHosts = artifactProbeHosts,
                            )
                        }
                    }
                    if (controller.sending) {
                        item(key = "running-status") {
                            Row(
                                Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    Modifier.size(12.dp), strokeWidth = 1.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    if (controller.liveText.isBlank() && controller.liveReasoning.isBlank()) {
                                        "thinking… ${controller.elapsed}s"
                                    } else {
                                        "working… ${controller.elapsed}s"
                                    },
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            if (!controller.loading && !followTail) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 10.dp)
                        .clip(RoundedCornerShape(50)).clickable { jumpToLatest() },
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (controller.sending || controller.liveText.isNotBlank()) "New output" else "Jump to latest",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
        controller.outbox?.let { pending ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp),
            ) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(
                            "Message not sent · saved for retry",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val attachmentCount = pending.images.size + pending.files.size
                        Text(
                            if (attachmentCount > 0) {
                                pending.text.take(70) + "  ·  $attachmentCount attachment${if (attachmentCount == 1) "" else "s"}"
                            } else {
                                pending.text.take(80)
                            },
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    TextButton(
                        onClick = { controller.retryOutbox() },
                        enabled = !controller.sending,
                    ) { Text(if (controller.sending) "Sending…" else "Retry") }
                    TextButton(
                        onClick = { controller.discardOutbox() },
                        enabled = !controller.sending,
                    ) { Text("Edit") }
                }
            }
        }
        controller.error?.let {
            Text(it, Modifier.padding(horizontal = 16.dp), color = DshPalette.Danger, fontSize = 12.sp)
        }
        controller.commandNotice?.let { notice ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp),
            ) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        notice,
                        Modifier.weight(1f).padding(vertical = 6.dp),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(onClick = { controller.commandNotice = null }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Dismiss command result",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (controller.queueItems.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Queued · ${controller.queueItems.size}",
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                )
                controller.queueItems.forEach { item ->
                    QueuePanel(
                        item,
                        onEdit = { controller.editingQueueItem = item },
                        onSteer = { controller.queueAction(item, buildJsonObject { put("kind", "steer") }) },
                        onRemove = { controller.queueAction(item, buildJsonObject { put("kind", "remove") }) },
                    )
                }
            }
        }
        if (controller.continuationSeq != null && !controller.sending) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "The last turn ended early.",
                    Modifier.weight(1f).padding(start = 4.dp),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { controller.continueGenerating() }) { Text("Retry failed step", fontSize = 12.sp) }
            }
        }
        val barModelChoice = controller.currentModelChoice
        val barAvailableEfforts = barModelChoice?.efforts.orEmpty()
        ChatDuplexVoiceBar(
            duplex = duplex,
            onClose = {
                liveModeActive = false
                duplex.stop()
            },
            reasoningEffort = controller.effectiveEffort,
            availableReasoningEfforts = barAvailableEfforts,
            onSelectReasoningEffort = if (barModelChoice != null && barAvailableEfforts.isNotEmpty()) {
                { effort ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    controller.applyModel(barModelChoice, effort)
                }
            } else null,
        )
        val slashQuery = controller.slashCommandQuery
        if (slashQuery != null) {
            SlashCommandSuggestions(
                query = slashQuery,
                slashCatalog = controller.slashCatalog,
                commandsEmpty = controller.commands.isEmpty(),
                commandsLoading = controller.commandsLoading,
                commandsError = controller.commandsError,
                onSelect = { cmd -> controller.updateInput("/${cmd.name} ") },
            )
        } else if (activeMention != null) {
            FileMentionSuggestions(
                mentionLoading = controller.mentionLoading,
                mentionError = controller.mentionError,
                mentionResults = controller.mentionResults,
                onSelect = { candidate -> controller.selectMention(candidate) },
            )
        }
        GatekeeperNoticeBanner(
            heldVoiceTranscript = heldVoiceTranscript,
            gatekeeperNotice = gatekeeperNotice,
            localReplyOriginalTranscript = localReplyOriginalTranscript,
            onSendAnyway = { held ->
                heldVoiceTranscript = null
                gatekeeperNotice = null
                localReplyOriginalTranscript = null
                if (liveModeActive && shouldOpenComputerViewForVoice(held)) {
                    showComputerView = true
                }
                controller.steerWithVoice(formatVoiceTurnPrompt(held))
            },
            onAskDeepSeek = ::escalateLocalReplyToDeepSeek,
            onDismissHeld = {
                heldVoiceTranscript = null
                gatekeeperNotice = null
                localReplyOriginalTranscript = null
            },
            onDismissNotice = {
                gatekeeperNotice = null
                localReplyOriginalTranscript = null
            },
            modifier = Modifier.padding(horizontal = 10.dp).padding(bottom = 4.dp),
        )
        val ctxPct = controller.ctxPct
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = DshPalette.Surface,
            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
                if (controller.attaching || controller.uploadingFile ||
                    controller.pendingImages.isNotEmpty() || controller.pendingFiles.isNotEmpty()) {
                    PendingAttachmentsSection(
                        pendingImages = controller.pendingImages,
                        pendingFiles = controller.pendingFiles,
                        attaching = controller.attaching,
                        uploadingFile = controller.uploadingFile,
                        uploadProgress = controller.uploadProgress,
                        onRemoveImage = { controller.removePendingImage(it) },
                        onRemoveFile = { controller.removePendingFile(it) },
                    )
                }
                BasicTextField(
                    value = controller.input,
                    onValueChange = { controller.updateInput(it) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 6.dp, bottom = 2.dp),
                    textStyle = DshType.Body.copy(color = DshPalette.Text),
                    cursorBrush = SolidColor(DshPalette.Amber),
                    maxLines = 5,
                    decorationBox = { innerTextField ->
                        Box(Modifier.fillMaxWidth()) {
                            if (controller.input.isEmpty()) {
                                Text("Message Aera…", style = DshType.Body.copy(color = DshPalette.TextMuted))
                            }
                            innerTextField()
                        }
                    },
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DockIconButton(
                        icon = Icons.Filled.Add,
                        description = "Add attachment",
                        onClick = { controller.showAttachmentMenu = true },
                        enabled = !controller.attaching && !controller.uploadingFile,
                        tint = DshPalette.Amber,
                    )
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(50.dp))
                            .clickable { controller.openModelPicker() }
                            .padding(horizontal = 4.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = DshPalette.Amber,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            shortModelName(controller.modelName.ifBlank { "model" }) +
                                (controller.effectiveEffort?.let { " · $it" } ?: ""),
                            style = DshType.Caption.copy(color = DshPalette.TextSecondary),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = DshPalette.TextMuted,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    if (ctxPct != null) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50.dp))
                                .clickable { controller.openSessionInfo(1) }
                                .padding(horizontal = 5.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                progress = { ctxPct / 100f },
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = DshPalette.Amber,
                                trackColor = DshPalette.Outline.copy(alpha = 0.5f),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("$ctxPct%", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                    }
                    DockIconButton(
                        icon = Icons.Filled.Shield,
                        description = "Permission: ${permissionLabel(controller.permissionCurrent)}",
                        onClick = { controller.openPermissionPicker() },
                    )
                    DockIconButton(
                        icon = Icons.Filled.Mic,
                        description = "Voice input",
                        onClick = {
                            try {
                                speechLauncher.launch(
                                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(
                                            RecognizerIntent.EXTRA_LANGUAGE,
                                            appPrefs.voiceLocale.ifBlank { Locale.getDefault().toLanguageTag() },
                                        )
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message")
                                    },
                                )
                            } catch (t: Throwable) {
                                controller.error = "Voice input unavailable: ${t.message ?: t.javaClass.simpleName}"
                            }
                        },
                    )
                    val canSend = controller.canSend && !delegatingImageSend
                    if (controller.sending && !canSend) {
                        DockIconButton(Icons.Filled.Stop, "Stop", { controller.stop() }, filled = true)
                    } else {
                        if (controller.sending) DockIconButton(Icons.Filled.Stop, "Stop", { controller.stop() })
                        DockIconButton(
                            icon = Icons.AutoMirrored.Filled.Send,
                            description = if (controller.sending) "Queue message" else "Send message",
                            onClick = { sendComposerMessage() },
                            enabled = canSend,
                            filled = true,
                        )
                    }
                }
            }
        }
        }
        if (showComputerView) {
            val computerViewActivityLabel = computeComputerViewActivityLabel(
                sending = controller.sending,
                lines = controller.lines,
                liveText = controller.liveText,
            )
            val computerViewActivityDetail = computeComputerViewActivityDetail(
                sending = controller.sending,
                lines = controller.lines,
                liveText = controller.liveText,
                liveReasoning = controller.liveReasoning,
            )
            val computerViewLiveCaption = computeComputerViewLiveCaption(
                sending = controller.sending,
                liveText = controller.liveText,
                turnStartAssistantKey = turnStartAssistantKey,
                lastAssistantKey = lastAssistantKey,
                lastAssistantText = lastAssistantText,
                settledCaption = settledComputerViewCaption,
            )
            val currentChoice = controller.currentModelChoice
            val availableEfforts = currentChoice?.efforts.orEmpty()
            ComputerViewDialog(
                client = client,
                sessionId = session.id,
                connected = connection.phase == MuxPhase.OPEN,
                liveActive = liveModeActive && duplex.isActive,
                computerUseActive = isActiveComputerUseTool(controller.lines, controller.sending),
                refreshPreset = appPrefs.computerViewRefreshPreset,
                reasoningEffort = controller.effectiveEffort,
                availableReasoningEfforts = availableEfforts,
                onSelectReasoningEffort = if (currentChoice != null && availableEfforts.isNotEmpty()) {
                    { effort ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        controller.applyModel(currentChoice, effort)
                    }
                } else null,
                activityLabel = computerViewActivityLabel,
                activityDetail = computerViewActivityDetail,
                liveCaption = computerViewLiveCaption,
                noticeBanner = if (heldVoiceTranscript != null || gatekeeperNotice != null) {
                    {
                        GatekeeperNoticeBanner(
                            heldVoiceTranscript = heldVoiceTranscript,
                            gatekeeperNotice = gatekeeperNotice,
                            localReplyOriginalTranscript = localReplyOriginalTranscript,
                            onSendAnyway = { held ->
                                heldVoiceTranscript = null
                                localReplyOriginalTranscript = null
                                gatekeeperNotice = "Heard: $held"
                                controller.steerWithVoice(formatVoiceTurnPrompt(held))
                            },
                            onAskDeepSeek = ::escalateLocalReplyToDeepSeek,
                            onDismissHeld = {
                                heldVoiceTranscript = null
                                gatekeeperNotice = null
                                localReplyOriginalTranscript = null
                            },
                            onDismissNotice = {
                                gatekeeperNotice = null
                                localReplyOriginalTranscript = null
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                } else null,
                voiceOverlay = if (duplex.isActive || !duplex.statusError.isNullOrBlank()) {
                    {
                        ComputerViewVoiceOverlay(
                            duplex = duplex,
                            onClose = {
                                liveModeActive = false
                                duplex.stop()
                            },
                        )
                    }
                } else null,
                onActiveAppChanged = { appName ->
                    computerViewActiveApp = appName
                },
                onStreamError = { err ->
                    if (duplex.isActive && err.contains("not found", ignoreCase = true)) {
                        duplex.speakCallout("Computer view isn't connected right now.")
                    }
                },
                onDismiss = {
                    showComputerView = false
                },
            )
        }
    }
    if (controller.showPicker) {
        ModelPickerDialog(
            groups = controller.catalog,
            loading = controller.catalogLoading,
            error = controller.catalogError,
            currentModel = controller.modelName,
            currentProvider = controller.modelProvider,
            currentEffort = controller.effectiveEffort,
            applying = controller.modelApplying,
            onDismiss = { if (!controller.modelApplying) controller.showPicker = false },
            onPick = { choice, effort ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                controller.applyModel(choice, effort)
            },
        )
    }
    controller.question?.let { request ->
        QuestionDialog(request = request, remainingMs = controller.questionRemainingMs, onAnswer = { answers ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            controller.answerQuestion(answers)
        })
    }
    controller.approvalRequest?.let { request ->
        ApprovalDialog(
            request = request,
            busy = controller.approvalBusy,
            error = controller.approvalError,
            onDecide = { outcome ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                controller.answerApproval(outcome)
            },
        )
    }
    if (controller.showPermissionPicker) {
        PermissionPickerDialog(
            options = controller.permissionOptions,
            current = controller.permissionCurrent,
            error = controller.permissionError,
            busy = controller.permissionBusy,
            onDismiss = { if (!controller.permissionBusy) controller.showPermissionPicker = false },
            onPick = { option ->
                if (option.value.contains("full", ignoreCase = true) || option.value == "auto") {
                    controller.permissionConfirm = option
                } else {
                    controller.applyPermission(option)
                }
            },
        )
    }
    controller.permissionConfirm?.let { option ->
        PermissionConfirmDialog(
            option = option,
            busy = controller.permissionBusy,
            error = controller.permissionError,
            onCancel = { if (!controller.permissionBusy) controller.permissionConfirm = null },
            onConfirm = { controller.applyPermission(option) },
        )
    }
    controller.editingQueueItem?.let { item ->
        QueueEditDialog(
            item = item,
            onDismiss = { controller.editingQueueItem = null },
            onSave = { newText ->
                controller.editingQueueItem = null
                controller.queueAction(item, buildJsonObject {
                    put("kind", "edit")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text")
                            put("text", newText)
                        }
                    }
                })
            },
        )
    }
    if (controller.showAttachmentMenu) {
        AttachmentMenuDialog(
            onDismiss = { controller.showAttachmentMenu = false },
            onImage = {
                controller.showAttachmentMenu = false
                imagePicker.launch("image/*")
            },
            onFile = {
                controller.showAttachmentMenu = false
                filePicker.launch(arrayOf("*/*"))
            },
        )
    }
    if (controller.exportingChat) {
        ExportProgressDialog(controller.exportProgress)
    }
    if (showWorkspaceBrowser) {
        WorkspaceBrowserDialog(
            client = client,
            sessionId = session.id,
            initialPath = session.cwd?.takeIf { it.isNotBlank() } ?: ".",
            onDismiss = { showWorkspaceBrowser = false },
        )
    }
    if (showSessionLogViewer) {
        SessionLogDialog(
            client = client,
            sessionId = session.id,
            title = session.title,
            onDismiss = { showSessionLogViewer = false },
        )
    }
    if (controller.showChatSearch) {
        ChatSearchDialog(
            lines = controller.lines,
            onDismiss = { controller.showChatSearch = false },
            onJump = { seq ->
                controller.showChatSearch = false
                jumpToTurn(seq)
            },
        )
    }
    if (controller.showInfo) {
        SessionInfoSheet(
            session = session,
            modelName = controller.modelName,
            modelEffort = controller.effectiveEffort,
            agentPreset = controller.agentPreset,
            workingDirectory = controller.workingDirectory,
            permission = controller.permissionCurrent,
            turns = controller.turns,
            steps = controller.steps,
            totalTokens = controller.totalTokens,
            ctxUsed = controller.ctxUsed,
            ctxWindow = controller.ctxWindow,
            outline = controller.turnOutline,
            trajectoryLines = controller.lines,
            trajectoryHasMore = controller.hasMoreHistory,
            trajectoryLoading = controller.loadingOlder,
            onLoadMoreTrajectory = { loadOlder() },
            answeredQuestions = controller.settledUserQuestions,
            snapshot = controller.sessionState,
            onDismiss = { controller.showInfo = false },
            onJumpToTurn = { seq -> jumpToTurn(seq) },
            onOpenSubagent = { id, title ->
                controller.showInfo = false
                onOpenSession(SessionRow(id, title, false, session.cwd))
            },
            initialTab = controller.infoInitialTab,
        )
    }
    controller.editTarget?.let { target ->
        EditMessageDialog(
            initialText = target.text,
            busy = controller.branching,
            error = controller.branchError,
            onDismiss = {
                if (!controller.branching) {
                    controller.editTarget = null
                    controller.branchError = null
                }
            },
            onConfirm = { newText -> controller.branchFromMessage(target, newText) },
        )
    }
    if (controller.showRename) {
        RenameSessionDialog(
            initialTitle = session.title,
            busy = controller.sessionActionBusy,
            error = controller.sessionActionError,
            onDismiss = { if (!controller.sessionActionBusy) controller.showRename = false },
            onConfirm = { newTitle -> controller.renameSession(newTitle) },
        )
    }
    if (controller.showArchive) {
        ArchiveSessionDialog(
            title = session.title,
            running = session.running || controller.sending,
            busy = controller.sessionActionBusy,
            error = controller.sessionActionError,
            onDismiss = { if (!controller.sessionActionBusy) controller.showArchive = false },
            onConfirm = { controller.archiveSession() },
        )
    }
}
