package com.zeren.aera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.ApprovalRequest
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.CommandDescriptor
import com.zeren.aera.data.CommandOutcome
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.FileReferenceCandidate
import com.zeren.aera.data.HistoryPage
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.PendingUserQuestionView
import com.zeren.aera.data.PermissionOption
import com.zeren.aera.data.PendingSend
import com.zeren.aera.data.PersistedModelRestore
import com.zeren.aera.data.PromptImage
import com.zeren.aera.data.QuestionRequest
import com.zeren.aera.data.QueueItem
import com.zeren.aera.data.SavedChatModel
import com.zeren.aera.data.SessionProjectionSnapshot
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.SettingsSnapshot
import com.zeren.aera.data.SettledUserQuestionView
import com.zeren.aera.data.TurnOutlineEntry
import com.zeren.aera.data.UploadedFile
import com.zeren.aera.data.VoiceReasoningTier
import com.zeren.aera.data.activeAtTokenEnd
import com.zeren.aera.data.findConfiguredImageModel
import com.zeren.aera.data.formatFileMention
import com.zeren.aera.data.isImageGenerationRequest
import com.zeren.aera.data.parseSessionProjectionValues
import com.zeren.aera.data.parseUserQuestionsProjection
import com.zeren.aera.data.resolveTargetEffortForTier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal interface ChatRpcGateway {
    fun listSessions(): List<SessionRow>
    fun renameSession(sessionId: String, title: String): String
    fun forkSession(sessionId: String, atSeq: Long): String
    fun archiveSession(sessionId: String, stopActivity: Boolean = true)
    fun isRunning(sessionId: String): Boolean
    fun parseEvent(event: JsonObject): List<ChatLine>
    fun foldToolResults(lines: List<ChatLine>): List<ChatLine>
    fun historyPage(sessionId: String, beforeSeq: Long): HistoryPage
    fun sessionProjections(sessionId: String): JsonObject?
    fun answerUserQuestion(clientId: String, eventId: String, answers: JsonArray)
    fun answerEventValue(clientId: String, eventId: String, value: JsonElement)
    fun answerContinuedQuestion(sessionId: String, callId: String, answers: JsonArray): Boolean
    fun prompt(
        sessionId: String,
        text: String,
        images: List<PromptImage> = emptyList(),
        fileReceipts: List<String> = emptyList(),
        requestId: String = java.util.UUID.randomUUID().toString(),
    )
    fun modelCatalog(): List<ModelGroup>
    fun selectModel(sessionId: String, choice: ModelChoice, effort: String?): String
    fun cancel(sessionId: String)
    fun uploadFile(
        sessionId: String,
        name: String,
        dataBase64: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): UploadedFile
    fun getQueue(sessionId: String): List<QueueItem>
    fun continuationSeq(sessionId: String): Long?
    fun updateQueue(sessionId: String, itemId: String, action: JsonObject)
    fun commands(sessionId: String): List<CommandDescriptor>
    fun executeCommand(
        sessionId: String,
        line: String,
        images: List<PromptImage> = emptyList(),
        fileReceipts: List<String> = emptyList(),
    ): CommandOutcome
    fun fileReferences(sessionId: String, query: String): List<FileReferenceCandidate>
    fun permissionCatalog(): List<PermissionOption>
    fun setPermission(sessionId: String, preset: String): String
    fun settingsDescribe(): SettingsSnapshot
}

internal class DshClientChatRpcGateway(private val client: DshClient) : ChatRpcGateway {
    override fun listSessions(): List<SessionRow> = client.listSessions()
    override fun renameSession(sessionId: String, title: String): String = client.renameSession(sessionId, title)
    override fun forkSession(sessionId: String, atSeq: Long): String = client.forkSession(sessionId, atSeq)
    override fun archiveSession(sessionId: String, stopActivity: Boolean) = client.archiveSession(sessionId, stopActivity)
    override fun isRunning(sessionId: String): Boolean = client.isRunning(sessionId)
    override fun parseEvent(event: JsonObject): List<ChatLine> = client.parseEvent(event)
    override fun foldToolResults(lines: List<ChatLine>): List<ChatLine> = client.foldToolResults(lines)
    override fun historyPage(sessionId: String, beforeSeq: Long): HistoryPage = client.historyPage(sessionId, beforeSeq)
    override fun sessionProjections(sessionId: String): JsonObject? = client.sessionProjections(sessionId)
    override fun answerUserQuestion(clientId: String, eventId: String, answers: JsonArray) =
        client.answerUserQuestion(clientId, eventId, answers)
    override fun answerEventValue(clientId: String, eventId: String, value: JsonElement) =
        client.answerEventValue(clientId, eventId, value)
    override fun answerContinuedQuestion(sessionId: String, callId: String, answers: JsonArray): Boolean =
        client.answerContinuedQuestion(sessionId, callId, answers)
    override fun prompt(
        sessionId: String,
        text: String,
        images: List<PromptImage>,
        fileReceipts: List<String>,
        requestId: String,
    ) = client.prompt(sessionId, text, images, fileReceipts, requestId)
    override fun modelCatalog(): List<ModelGroup> = client.modelCatalog()
    override fun selectModel(sessionId: String, choice: ModelChoice, effort: String?): String =
        client.selectModel(sessionId, choice, effort)
    override fun cancel(sessionId: String) = client.cancel(sessionId)
    override fun uploadFile(
        sessionId: String,
        name: String,
        dataBase64: String,
        onProgress: (Long, Long) -> Unit,
    ): UploadedFile = client.uploadFile(sessionId, name, dataBase64, onProgress)
    override fun getQueue(sessionId: String): List<QueueItem> = client.getQueue(sessionId)
    override fun continuationSeq(sessionId: String): Long? = client.continuationSeq(sessionId)
    override fun updateQueue(sessionId: String, itemId: String, action: JsonObject) =
        client.updateQueue(sessionId, itemId, action)
    override fun commands(sessionId: String): List<CommandDescriptor> = client.commands(sessionId)
    override fun executeCommand(
        sessionId: String,
        line: String,
        images: List<PromptImage>,
        fileReceipts: List<String>,
    ): CommandOutcome = client.executeCommand(sessionId, line, images, fileReceipts)
    override fun fileReferences(sessionId: String, query: String): List<FileReferenceCandidate> =
        client.fileReferences(sessionId, query)
    override fun permissionCatalog(): List<PermissionOption> = client.permissionCatalog()
    override fun setPermission(sessionId: String, preset: String): String = client.setPermission(sessionId, preset)
    override fun settingsDescribe(): SettingsSnapshot = client.settingsDescribe()
}

internal class ChatController(
    private val gateway: ChatRpcGateway,
    initialSession: SessionRow,
    private val scope: CoroutineScope,
    initialDraft: String = "",
    private val onSaveDraft: (String, String) -> Unit = { _, _ -> },
    var onOpenSession: (SessionRow) -> Unit = {},
    var onRenamed: (SessionRow) -> Unit = {},
    var onArchived: (String) -> Unit = {},
    var onHaptic: () -> Unit = {},
    var onCompletionHaptic: () -> Unit = {},
    var onTurnCompleted: (String?) -> Unit = {},
    var onNeedsInput: (String) -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    initialOutbox: PendingSend? = null,
    private val onSaveOutbox: (PendingSend?) -> Unit = {},
    private val onSavePendingModelRestore: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
    private val onLoadPendingModelRestore: (String) -> PersistedModelRestore? = { null },
    private val onClearPendingModelRestore: (String) -> Unit = {},
) {
    constructor(
        client: DshClient,
        initialSession: SessionRow,
        scope: CoroutineScope,
        initialDraft: String = "",
        onSaveDraft: (String, String) -> Unit = { _, _ -> },
        onOpenSession: (SessionRow) -> Unit = {},
        onRenamed: (SessionRow) -> Unit = {},
        onArchived: (String) -> Unit = {},
        onHaptic: () -> Unit = {},
        onCompletionHaptic: () -> Unit = {},
        onTurnCompleted: (String?) -> Unit = {},
        onNeedsInput: (String) -> Unit = {},
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        initialOutbox: PendingSend? = null,
        onSaveOutbox: (PendingSend?) -> Unit = {},
        onSavePendingModelRestore: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
        onLoadPendingModelRestore: (String) -> PersistedModelRestore? = { null },
        onClearPendingModelRestore: (String) -> Unit = {},
    ) : this(
        gateway = DshClientChatRpcGateway(client),
        initialSession = initialSession,
        scope = scope,
        initialDraft = initialDraft,
        onSaveDraft = onSaveDraft,
        onOpenSession = onOpenSession,
        onRenamed = onRenamed,
        onArchived = onArchived,
        onHaptic = onHaptic,
        onCompletionHaptic = onCompletionHaptic,
        onTurnCompleted = onTurnCompleted,
        onNeedsInput = onNeedsInput,
        ioDispatcher = ioDispatcher,
        initialOutbox = initialOutbox,
        onSaveOutbox = onSaveOutbox,
        onSavePendingModelRestore = onSavePendingModelRestore,
        onLoadPendingModelRestore = onLoadPendingModelRestore,
        onClearPendingModelRestore = onClearPendingModelRestore,
    )

    var session: SessionRow = initialSession

    var lines by mutableStateOf<List<ChatLine>>(emptyList())
    var loading by mutableStateOf(true)
    var hasMoreHistory by mutableStateOf(false)
    var loadingOlder by mutableStateOf(false)
    var input by mutableStateOf(initialDraft)
        private set
    var outbox by mutableStateOf<PendingSend?>(initialOutbox)
        private set
    var autoSendPending by mutableStateOf(false)
    var sending by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var liveText by mutableStateOf("")
    var liveReasoning by mutableStateOf("")
    var modelName by mutableStateOf("")
    var modelProvider by mutableStateOf("")
    var modelEffort by mutableStateOf<String?>(null)
    var detailsMode by mutableStateOf("detailed")
    var sessionState by mutableStateOf(SessionProjectionSnapshot())
    var ctxUsed by mutableStateOf<Int?>(null)
    var ctxWindow by mutableStateOf<Int?>(null)
    var showPicker by mutableStateOf(false)
    var infoInitialTab by mutableStateOf(0)
    var catalog by mutableStateOf<List<ModelGroup>>(emptyList())
    var catalogLoading by mutableStateOf(false)
    var catalogError by mutableStateOf<String?>(null)
    var modelApplying by mutableStateOf(false)
    var manualEffortLocked by mutableStateOf(false)
    private var pendingRestoreModel: SavedChatModel? = null
    var eventClientId by mutableStateOf<String?>(null)
    var question by mutableStateOf<QuestionRequest?>(null)
    var questionRemainingMs by mutableStateOf<Long?>(null)
    var approvalRequest by mutableStateOf<ApprovalRequest?>(null)
    var approvalBusy by mutableStateOf(false)
    var approvalError by mutableStateOf<String?>(null)
    var activeUserQuestions by mutableStateOf<List<PendingUserQuestionView>>(emptyList())
    var settledUserQuestions by mutableStateOf<List<SettledUserQuestionView>>(emptyList())
    var elapsed by mutableStateOf(0)
    var turns by mutableStateOf<Int?>(null)
    var steps by mutableStateOf<Int?>(null)
    var totalTokens by mutableStateOf<Long?>(null)
    var permissionCurrent by mutableStateOf("")
    var showPermissionPicker by mutableStateOf(false)
    var permissionOptions by mutableStateOf<List<PermissionOption>>(emptyList())
    var permissionError by mutableStateOf<String?>(null)
    var permissionBusy by mutableStateOf(false)
    var permissionConfirm by mutableStateOf<PermissionOption?>(null)
    var pendingImages by mutableStateOf<List<PromptImage>>(emptyList())
    var pendingFiles by mutableStateOf<List<UploadedFile>>(emptyList())
    var uploadingFile by mutableStateOf(false)
    var uploadProgress by mutableStateOf<Float?>(null)
    var showAttachmentMenu by mutableStateOf(false)
    var continuationSeq by mutableStateOf<Long?>(null)
    var attaching by mutableStateOf(false)
    var queueItems by mutableStateOf<List<QueueItem>>(emptyList())
    var editingQueueItem by mutableStateOf<QueueItem?>(null)
    var editTarget by mutableStateOf<ChatLine?>(null)
    var branchError by mutableStateOf<String?>(null)
    var branching by mutableStateOf(false)
    var showRename by mutableStateOf(false)
    var showArchive by mutableStateOf(false)
    var showChatMenu by mutableStateOf(false)
    var sessionActionBusy by mutableStateOf(false)
    var sessionActionError by mutableStateOf<String?>(null)
    var showInfo by mutableStateOf(false)
    var showChatSearch by mutableStateOf(false)
    var exportingChat by mutableStateOf(false)
    var exportProgress by mutableStateOf("")
    var turnOutline by mutableStateOf<List<TurnOutlineEntry>>(emptyList())
    var agentPreset by mutableStateOf("")
    var workingDirectory by mutableStateOf(initialSession.cwd.orEmpty())
    var commands by mutableStateOf<List<CommandDescriptor>>(emptyList())
    var commandsLoading by mutableStateOf(false)
    var commandsError by mutableStateOf<String?>(null)
    var mentionResults by mutableStateOf<List<FileReferenceCandidate>>(emptyList())
    var mentionLoading by mutableStateOf(false)
    var mentionError by mutableStateOf<String?>(null)
    var commandNotice by mutableStateOf<String?>(null)
    var historyAnchor by mutableStateOf<Pair<String, Int>?>(null)

    val clientSlashCommands: List<CommandDescriptor> = listOf(
        CommandDescriptor("model", "Choose the model and reasoning effort"),
        CommandDescriptor("permission", "Switch the session permission preset"),
    )

    val slashCatalog: List<CommandDescriptor>
        get() = clientSlashCommands + commands

    val slashCommandQuery: String?
        get() = if (input.startsWith("/") && input.drop(1).none { it.isWhitespace() }) {
            input.drop(1)
        } else null

    internal val currentModelChoice: ModelChoice?
        get() {
            val allModelChoices = catalog.flatMap { it.models }
            return allModelChoices.firstOrNull {
                it.model == modelName && (modelProvider.isBlank() || it.provider == modelProvider)
            } ?: allModelChoices.firstOrNull { it.model == modelName }
        }

    val effectiveEffort: String?
        get() = modelEffort?.takeIf { it.isNotBlank() } ?: currentModelChoice?.defaultEffort

    val ctxPct: Int?
        get() {
            val used = ctxUsed
            val window = ctxWindow
            return if (used != null && window != null && window > 0) {
                (used * 100.0 / window).toInt().coerceIn(0, 100)
            } else null
        }

    val canSend: Boolean
        get() = outbox == null && (input.isNotBlank() || pendingImages.isNotEmpty() || pendingFiles.isNotEmpty())

    fun updateInput(value: String) {
        if (input != value) {
            input = value
            onSaveDraft(session.id, value)
        }
    }

    fun onVoiceResult(heard: String, autoSend: Boolean) {
        if (heard.isBlank()) return
        updateInput(if (input.isBlank()) heard else "$input $heard")
        if (autoSend) autoSendPending = true
    }

    /**
     * Send a spoken Live/Duplex instruction: starts a normal turn when idle, or queues and
     * immediately steers the running turn when [sending] is already true.
     */
    fun steerWithVoice(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!sending) {
            onVoiceResult(trimmed, autoSend = true)
            return
        }
        onHaptic()
        error = null
        val requestId = java.util.UUID.randomUUID().toString()
        scope.launch {
            try {
                withContext(ioDispatcher) {
                    gateway.prompt(session.id, trimmed, emptyList(), emptyList(), requestId)
                }
                val fresh = withContext(ioDispatcher) {
                    runCatching { gateway.getQueue(session.id) }.getOrNull()
                }
                if (fresh != null) {
                    queueItems = fresh
                    val target = fresh.lastOrNull { it.text.trim() == trimmed } ?: fresh.lastOrNull()
                    if (target != null) {
                        withContext(ioDispatcher) {
                            runCatching {
                                gateway.updateQueue(
                                    session.id,
                                    target.id,
                                    buildJsonObject { put("kind", "steer") },
                                )
                            }
                        }
                        refreshQueue()
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun removePendingImage(image: PromptImage) {
        pendingImages = pendingImages.filterNot { it === image }
    }

    fun removePendingFile(file: UploadedFile) {
        pendingFiles = pendingFiles.filterNot { it === file }
    }

    fun uploadPickedFile(readFile: () -> PreparedFile) {
        uploadingFile = true
        uploadProgress = null
        error = null
        scope.launch {
            try {
                val (name, data) = withContext(ioDispatcher) { readFile() }
                uploadProgress = 0f
                val uploaded = withContext(ioDispatcher) {
                    gateway.uploadFile(session.id, name, data) { written, total ->
                        if (total > 0L) {
                            val fraction = (written.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            scope.launch { uploadProgress = fraction }
                        }
                    }
                }
                pendingFiles = pendingFiles + uploaded
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = "Could not upload file: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                uploadingFile = false
                uploadProgress = null
            }
        }
    }

    fun attachPreparedImages(prepare: () -> List<PromptImage>) {
        attaching = true
        error = null
        scope.launch {
            try {
                val prepared = withContext(ioDispatcher) { prepare() }
                pendingImages = pendingImages + prepared
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = "Could not attach image: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                attaching = false
            }
        }
    }

    fun refreshQueue() {
        scope.launch {
            try {
                val fresh = withContext(ioDispatcher) { gateway.getQueue(session.id) }
                queueItems = fresh
                if (fresh.isEmpty() && error?.startsWith("session/updateQueue") == true) error = null
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // transient queue refresh failures should not clobber the chat
            }
        }
    }

    fun refreshContinuation() {
        scope.launch {
            try {
                continuationSeq = withContext(ioDispatcher) { gateway.continuationSeq(session.id) }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // a transient projection read failure should not clobber the chat
            }
        }
    }

    fun loadOlder(anchor: Pair<String, Int>?) {
        if (loadingOlder || !hasMoreHistory) return
        val oldest = lines.minOfOrNull { it.seq } ?: return
        loadingOlder = true
        scope.launch {
            try {
                val page = withContext(ioDispatcher) { gateway.historyPage(session.id, oldest) }
                if (page.lines.isNotEmpty()) {
                    lines = mergeHistoryPage(page.lines, lines)
                    hasMoreHistory = page.hasMore
                    // Restore the message the user was reading after the prepend. Without this,
                    // LazyColumn stays at index 0 and the top trigger immediately loads another page.
                    historyAnchor = anchor
                } else {
                    hasMoreHistory = page.hasMore
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            } finally {
                loadingOlder = false
            }
        }
    }

    fun applyProjectionValues(vals: JsonObject) {
        val p = parseSessionProjectionValues(vals)
        sessionState = p
        p.title?.takeIf { it != session.title }?.let { onRenamed(session.copy(title = it)) }
        p.model?.let { modelName = it }
        modelProvider = p.modelProvider.orEmpty()
        modelEffort = p.reasoningEffort
        ctxUsed = p.contextUsed
        ctxWindow = p.contextWindow
        permissionCurrent = p.permission
        turns = p.turns
        steps = p.steps
        totalTokens = p.totalTokens
        continuationSeq = p.continuationSeq
        agentPreset = p.agentPreset.orEmpty()
        workingDirectory = p.workingDirectory ?: session.cwd.orEmpty()
        turnOutline = p.turnOutline
        activeUserQuestions = p.userQuestions.active
        settledUserQuestions = p.userQuestions.settled
    }

    fun refreshUserQuestionProjection() {
        scope.launch {
            try {
                val vals = withContext(ioDispatcher) { gateway.sessionProjections(session.id) }
                if (vals != null) applyProjectionValues(vals)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // best-effort refresh; keep the last known question state
            }
        }
    }

    fun handleFrame(frame: JsonObject) {
        val current = ChatStreamState(
            lines = lines,
            hasMoreHistory = hasMoreHistory,
            loading = loading,
            sending = sending,
            liveText = liveText,
            liveReasoning = liveReasoning,
            eventClientId = eventClientId,
            question = question,
            approvalRequest = approvalRequest,
            approvalError = approvalError,
        )
        val transition = reduceChatFrame(
            state = current,
            frame = frame,
            sessionId = session.id,
            parseEvent = gateway::parseEvent,
            foldToolResults = gateway::foldToolResults,
        )
        val next = transition.state
        lines = next.lines
        hasMoreHistory = next.hasMoreHistory
        loading = next.loading
        sending = next.sending
        liveText = next.liveText
        liveReasoning = next.liveReasoning
        eventClientId = next.eventClientId
        question = next.question
        approvalRequest = next.approvalRequest
        approvalError = next.approvalError
        val effects = transition.effects
        if (effects.triggerHaptic) {
            onCompletionHaptic()
        }
        if (effects.turnCompleted) {
            val preview = next.lines.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text
            onTurnCompleted(preview)
        }
        effects.needsInputReason?.let { reason ->
            onNeedsInput(reason)
        }
        effects.projectionValues?.let { vals ->
            applyProjectionValues(vals)
            if (sessionState.model == null || sessionState.title == null) {
                refreshUserQuestionProjection()
            }
        }
        if (effects.refreshQueue) refreshQueue()
        if (effects.refreshContinuation) refreshContinuation()
        if (effects.refreshUserQuestionProjection) refreshUserQuestionProjection()
        if (current.sending && !next.sending) {
            restoreModelAfterDelegationIfNeeded()
        }
    }

    suspend fun checkInitialRunning() {
        try {
            val running = withContext(ioDispatcher) { gateway.isRunning(session.id) }
            if (running) sending = true
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            // best-effort: the live turn/start event still drives sending state
        }
    }

    suspend fun loadCommands() {
        commandsLoading = true
        commandsError = null
        try {
            commands = withContext(ioDispatcher) { gateway.commands(session.id) }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            commandsError = t.message ?: t.javaClass.simpleName
        } finally {
            commandsLoading = false
        }
    }

    suspend fun loadSettingsAndCatalog() {
        try {
            val namespaces = withContext(ioDispatcher) { gateway.settingsDescribe().namespaces }
            detailsMode = transcriptViewMode(namespaces.firstOrNull { it.ns == "ui-chat" }?.value)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            // Keep the DSH default mode if settings are unavailable.
        }
        if (catalog.isEmpty()) {
            catalogLoading = true
            catalogError = null
            try {
                catalog = withContext(ioDispatcher) { gateway.modelCatalog() }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                catalogError = t.message ?: t.javaClass.simpleName
            } finally {
                catalogLoading = false
            }
        }
    }

    suspend fun searchMentions(query: String?) {
        if (query == null) {
            mentionResults = emptyList()
            mentionLoading = false
            mentionError = null
            return
        }
        mentionLoading = true
        mentionError = null
        delay(220)
        try {
            mentionResults = withContext(ioDispatcher) {
                gateway.fileReferences(session.id, query)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            mentionError = t.message ?: t.javaClass.simpleName
            mentionResults = emptyList()
        } finally {
            mentionLoading = false
        }
    }

    suspend fun pollTimedQuestionOnce(q: QuestionRequest): Boolean {
        try {
            val vals = withContext(ioDispatcher) { gateway.sessionProjections(session.id) }
            if (vals != null) {
                applyProjectionValues(vals)
                val pending = parseUserQuestionsProjection(vals).active.firstOrNull { it.callId == q.waitCallId }
                if (pending == null || pending.state == "continued") {
                    question = null
                    return true
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            // try again on the next tick
        }
        return false
    }

    fun syncContinuedQuestion() {
        if (question == null) {
            val continued = activeUserQuestions.firstOrNull { it.state == "continued" && it.questions.isNotEmpty() }
            if (continued != null) {
                question = QuestionRequest(
                    eventId = "",
                    questions = continued.questions,
                    waitCallId = continued.callId,
                    timed = true,
                    state = "continued",
                )
            }
        }
    }

    fun runCommand(line: String, images: List<PromptImage>, files: List<UploadedFile>) {
        val name = line.removePrefix("/").substringBefore(' ').trim()
        if (name == "model") {
            updateInput("")
            openModelPicker()
            return
        }
        if (name == "permission") {
            updateInput("")
            openPermissionPicker()
            return
        }
        val command = commands.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (command == null) {
            error = if (commandsLoading) "Command catalog is still loading — try again." else "Unknown command /$name"
            return
        }
        if ((images.isNotEmpty() || files.isNotEmpty()) && !command.acceptsAttachments) {
            error = "/${command.name} does not accept attachments"
            return
        }
        error = null
        scope.launch {
            try {
                val outcome = withContext(ioDispatcher) {
                    gateway.executeCommand(session.id, line, images, files.map { it.receiptId })
                }
                if (outcome.ok) {
                    updateInput("")
                    pendingImages = emptyList()
                    pendingFiles = emptyList()
                }
                val msg = outcome.text?.trim().orEmpty()
                commandNotice = if (outcome.ok) msg.ifEmpty { "Command executed." }
                else "Command failed: ${msg.ifEmpty { "unknown error" }}"
                val vals = withContext(ioDispatcher) { gateway.sessionProjections(session.id) }
                if (vals != null) applyProjectionValues(vals)
                refreshQueue()
                refreshContinuation()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = "/${command.name} failed: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    fun selectMention(candidate: FileReferenceCandidate) {
        val active = activeAtTokenEnd(input) ?: return
        val formatted = formatFileMention(candidate, active.quoted) ?: return
        val next = input.substring(0, active.start) + formatted +
            if (candidate.kind == "directory") "" else " "
        updateInput(next)
    }

    fun send() {
        if (outbox != null) return
        val text = input.trim()
        val images = pendingImages
        val files = pendingFiles
        if (text.isEmpty() && images.isEmpty() && files.isEmpty()) return
        onHaptic()
        if (text.startsWith("/")) {
            runCommand(text, images, files)
            return
        }
        val wasSending = sending
        updateInput("")
        error = null
        sending = true
        continuationSeq = null
        val requestId = java.util.UUID.randomUUID().toString()
        scope.launch {
            try {
                withContext(ioDispatcher) {
                    gateway.prompt(session.id, text, images, files.map { it.receiptId }, requestId)
                }
                pendingImages = emptyList()
                pendingFiles = emptyList()
                refreshQueue()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val pending = PendingSend(requestId, session.id, text, images, files)
                outbox = pending
                withContext(ioDispatcher) { runCatching { onSaveOutbox(pending) } }
                pendingImages = emptyList()
                pendingFiles = emptyList()
                error = t.message ?: t.javaClass.simpleName
                if (!wasSending) {
                    sending = false
                    restoreModelAfterDelegationIfNeeded()
                }
            }
        }
    }

    fun retryOutbox() {
        val pending = outbox ?: return
        if (sending) return
        error = null
        sending = true
        continuationSeq = null
        scope.launch {
            try {
                withContext(ioDispatcher) {
                    gateway.prompt(
                        session.id,
                        pending.text,
                        pending.images,
                        pending.files.map { it.receiptId },
                        pending.requestId,
                    )
                }
                outbox = null
                withContext(ioDispatcher) { runCatching { onSaveOutbox(null) } }
                pendingImages = emptyList()
                pendingFiles = emptyList()
                refreshQueue()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
                sending = false
            }
        }
    }

    fun discardOutbox() {
        val pending = outbox ?: return
        outbox = null
        runCatching { onSaveOutbox(null) }
        pendingImages = pending.images
        pendingFiles = pending.files
        updateInput(pending.text)
        error = null
    }

    fun continueGenerating() {
        if (sending) return
        error = null
        sending = true
        continuationSeq = null
        scope.launch {
            try {
                withContext(ioDispatcher) { gateway.prompt(session.id, "") }
                refreshQueue()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
                sending = false
                refreshContinuation()
            }
        }
    }

    fun stop() {
        onHaptic()
        scope.launch {
            try {
                withContext(ioDispatcher) { gateway.cancel(session.id) }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun branchFromMessage(line: ChatLine, newText: String) {
        if (branching || sending) return
        branching = true
        branchError = null
        scope.launch {
            try {
                val child = withContext(ioDispatcher) {
                    val childId = gateway.forkSession(session.id, line.seq - 1)
                    val row = try {
                        gateway.listSessions().firstOrNull { it.id == childId }
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        null
                    } ?: SessionRow(childId, session.title, false, session.cwd)
                    gateway.prompt(childId, newText)
                    row
                }
                editTarget = null
                onOpenSession(child)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                branchError = "Edit & branch failed: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                branching = false
            }
        }
    }

    suspend fun loadAllHistoryForExport(): List<ChatLine> {
        var all = lines
        var more = hasMoreHistory
        var pages = 0
        while (more && all.isNotEmpty() && pages < 100) {
            val oldest = all.minOf { it.seq }
            val page = withContext(ioDispatcher) { gateway.historyPage(session.id, oldest) }
            if (page.lines.isEmpty()) break
            val merged = mergeHistoryPage(page.lines, all)
            if (merged.size == all.size) break
            all = merged
            more = page.hasMore
            pages += 1
            exportProgress = "Loaded ${all.size} messages…"
        }
        return all
    }

    fun openSessionInfo(initialTab: Int = 0) {
        infoInitialTab = initialTab
        showInfo = true
        scope.launch {
            try {
                val vals = withContext(ioDispatcher) { gateway.sessionProjections(session.id) }
                if (vals != null) applyProjectionValues(vals)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                // keep the last known projections; the info panel still opens
            }
        }
    }

    suspend fun loadHistoryForTurn(targetSeq: Long): Int {
        var current = lines
        while ((current.minOfOrNull { it.seq } ?: Long.MAX_VALUE) > targetSeq && hasMoreHistory) {
            val oldest = current.minOfOrNull { it.seq } ?: break
            val page = withContext(ioDispatcher) { gateway.historyPage(session.id, oldest) }
            if (page.lines.isEmpty()) {
                hasMoreHistory = page.hasMore
                break
            }
            current = mergeHistoryPage(page.lines, current)
            lines = current
            hasMoreHistory = page.hasMore
        }
        val index = buildFeedItems(current, detailsMode).indexOfFirst { item -> item.any { it.seq >= targetSeq } }
        if (index < 0) {
            error = "That turn is not in the loaded history."
        }
        return index
    }

    fun queueAction(item: QueueItem, action: JsonObject) {
        scope.launch {
            try {
                withContext(ioDispatcher) { gateway.updateQueue(session.id, item.id, action) }
                error = null
                refreshQueue()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val message = t.message ?: t.javaClass.simpleName
                // The turn may have consumed this item just before the action arrived. Refresh
                // before showing an error: if it is gone, the host already sent it.
                val fresh = try {
                    withContext(ioDispatcher) { gateway.getQueue(session.id) }
                } catch (refreshError: Throwable) {
                    if (refreshError is CancellationException) throw refreshError
                    null
                }
                if (fresh != null) {
                    queueItems = fresh
                    val stillQueued = queueItemStillPending(fresh, item.id)
                    error = if (stillQueued) message else null
                    if (!stillQueued) refreshContinuation()
                } else {
                    error = message
                }
            }
        }
    }

    fun openModelPicker() {
        showPicker = true
        if (catalog.isNotEmpty()) return
        catalogLoading = true
        catalogError = null
        scope.launch {
            try {
                catalog = withContext(ioDispatcher) { gateway.modelCatalog() }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                catalogError = t.message ?: t.javaClass.simpleName
            } finally {
                catalogLoading = false
            }
        }
    }

    fun applyModel(choice: ModelChoice, effort: String?) {
        if (modelApplying) return
        catalogError = null
        val hasExplicitEffort = !effort.isNullOrBlank()
        val chosenEffort = effort?.takeIf { it.isNotBlank() } ?: choice.defaultEffort
        modelApplying = true
        scope.launch {
            try {
                val resolved = withContext(ioDispatcher) { gateway.selectModel(session.id, choice, chosenEffort) }
                modelName = resolved
                modelProvider = choice.provider
                modelEffort = chosenEffort
                if (hasExplicitEffort) {
                    manualEffortLocked = true
                }
                showPicker = false
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                catalogError = t.message ?: t.javaClass.simpleName
            } finally {
                modelApplying = false
            }
        }
    }

    suspend fun ensureVoiceReasoningTier(tier: VoiceReasoningTier): Boolean {
        if (tier == VoiceReasoningTier.DEFAULT || manualEffortLocked || sending || modelApplying) {
            return false
        }
        val choice = currentModelChoice ?: return false
        val target = resolveTargetEffortForTier(tier, choice.efforts) ?: return false
        if (effectiveEffort.equals(target, ignoreCase = true)) {
            return false
        }
        modelApplying = true
        return try {
            val resolved = withTimeoutOrNull(1_500L) {
                withContext(ioDispatcher) {
                    gateway.selectModel(session.id, choice, target)
                }
            }
            if (resolved != null) {
                modelName = resolved
                modelEffort = target
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        } finally {
            modelApplying = false
        }
    }

    fun openPermissionPicker() {
        showPermissionPicker = true
        permissionError = null
        if (permissionOptions.isNotEmpty()) return
        scope.launch {
            try {
                permissionOptions = withContext(ioDispatcher) { gateway.permissionCatalog() }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                permissionError = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun applyPermission(option: PermissionOption) {
        if (permissionBusy) return
        permissionBusy = true
        permissionError = null
        scope.launch {
            try {
                val confirmed = withContext(ioDispatcher) { gateway.setPermission(session.id, option.value) }
                permissionCurrent = confirmed
                permissionConfirm = null
                showPermissionPicker = false
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                permissionError = t.message ?: t.javaClass.simpleName
            } finally {
                permissionBusy = false
            }
        }
    }

    fun answerQuestion(answers: List<Pair<String, List<String>>>) {
        val request = question ?: return
        val json = buildJsonArray {
            answers.forEach { (id, labels) ->
                addJsonObject {
                    put("id", id)
                    putJsonArray("selected") { labels.forEach { add(JsonPrimitive(it)) } }
                }
            }
        }
        if (request.state == "continued") {
            val callId = request.waitCallId
            if (callId.isNullOrBlank()) {
                error = "This question has no call id."
                return
            }
            scope.launch {
                try {
                    val ok = withContext(ioDispatcher) {
                        gateway.answerContinuedQuestion(session.id, callId, json)
                    }
                    if (!ok) {
                        error = "The answer was not accepted."
                    } else {
                        question = null
                        activeUserQuestions = activeUserQuestions.filterNot { it.callId == callId }
                        refreshUserQuestionProjection()
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    error = t.message ?: t.javaClass.simpleName
                }
            }
            return
        }
        val clientId = eventClientId
        if (clientId == null) {
            error = "Question channel is not ready — reopen the chat and try again."
            return
        }
        scope.launch {
            try {
                withContext(ioDispatcher) { gateway.answerUserQuestion(clientId, request.eventId, json) }
                question = null
                request.waitCallId?.let { callId ->
                    activeUserQuestions = activeUserQuestions.filterNot { it.callId == callId }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun answerApproval(outcome: String) {
        val request = approvalRequest ?: return
        val clientId = eventClientId
        if (clientId == null) {
            approvalError = "Approval channel is not ready — reopen the chat and try again."
            return
        }
        if (approvalBusy) return
        approvalBusy = true
        approvalError = null
        scope.launch {
            try {
                withContext(ioDispatcher) {
                    gateway.answerEventValue(clientId, request.eventId, JsonPrimitive(outcome))
                }
                approvalRequest = null
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                approvalError = t.message ?: t.javaClass.simpleName
            } finally {
                approvalBusy = false
            }
        }
    }

    fun renameSession(newTitle: String) {
        sessionActionBusy = true
        sessionActionError = null
        scope.launch {
            try {
                val normalized = withContext(ioDispatcher) { gateway.renameSession(session.id, newTitle.trim()) }
                showRename = false
                onRenamed(session.copy(title = normalized))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                sessionActionError = t.message ?: t.javaClass.simpleName
            } finally {
                sessionActionBusy = false
            }
        }
    }

    fun archiveSession() {
        sessionActionBusy = true
        sessionActionError = null
        scope.launch {
            try {
                withContext(ioDispatcher) { gateway.archiveSession(session.id, stopActivity = true) }
                showArchive = false
                onArchived(session.id)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                sessionActionError = t.message ?: t.javaClass.simpleName
            } finally {
                sessionActionBusy = false
            }
        }
    }

    suspend fun maybeDelegateToImageModel(
        prompt: String,
        imageProvider: String,
        imageModelId: String,
    ): Boolean {
        if (imageProvider.isBlank() || imageModelId.isBlank() || sending || modelApplying) {
            return false
        }
        if (!isImageGenerationRequest(prompt)) {
            return false
        }
        if (catalog.isEmpty()) {
            val fetched = try {
                withTimeoutOrNull(2_000L) {
                    withContext(ioDispatcher) { gateway.modelCatalog() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (!fetched.isNullOrEmpty()) {
                catalog = fetched
            }
        }
        val target = findConfiguredImageModel(catalog, imageProvider, imageModelId) ?: return false
        val currentChoice = currentModelChoice ?: return false
        if (currentChoice.provider.equals(target.provider, ignoreCase = true) &&
            currentChoice.model == target.model
        ) {
            return false
        }
        val savedModel = pendingRestoreModel ?: SavedChatModel(
            choice = currentChoice,
            effort = effectiveEffort,
            manualEffortLocked = manualEffortLocked,
        )
        pendingRestoreModel = savedModel
        modelApplying = true
        return try {
            val resolved = withTimeoutOrNull(2_000L) {
                withContext(ioDispatcher) {
                    gateway.selectModel(session.id, target, target.defaultEffort)
                }
            }
            if (resolved != null) {
                modelName = resolved
                modelProvider = target.provider
                modelEffort = target.defaultEffort
                runCatching {
                    onSavePendingModelRestore(
                        session.id,
                        savedModel.choice.provider,
                        savedModel.choice.model,
                        savedModel.effort,
                    )
                }
                true
            } else {
                pendingRestoreModel = null
                false
            }
        } catch (e: CancellationException) {
            pendingRestoreModel = null
            throw e
        } catch (_: Throwable) {
            pendingRestoreModel = null
            false
        } finally {
            modelApplying = false
        }
    }

    fun restoreModelAfterDelegationIfNeeded() {
        val saved = pendingRestoreModel ?: return
        pendingRestoreModel = null
        scope.launch {
            var completed = false
            try {
                val resolved = withContext(ioDispatcher) {
                    gateway.selectModel(session.id, saved.choice, saved.effort)
                }
                modelName = resolved
                modelProvider = saved.choice.provider
                modelEffort = saved.effort
                manualEffortLocked = saved.manualEffortLocked
                completed = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort restore; clear persisted entry so a failed restore isn't retried forever.
                completed = true
            } finally {
                if (completed) {
                    runCatching { onClearPendingModelRestore(session.id) }
                }
            }
        }
    }

    suspend fun recoverPendingImageModelRestoreIfNeeded() {
        val pending = onLoadPendingModelRestore(session.id) ?: return
        var completed = false
        try {
            if (catalog.isEmpty()) {
                val fetched = try {
                    withTimeoutOrNull(2_000L) {
                        withContext(ioDispatcher) { gateway.modelCatalog() }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                if (!fetched.isNullOrEmpty()) {
                    catalog = fetched
                }
            }
            val savedChoice = findConfiguredImageModel(catalog, pending.provider, pending.model)
            if (savedChoice != null) {
                val resolved = withTimeoutOrNull(2_000L) {
                    withContext(ioDispatcher) {
                        gateway.selectModel(session.id, savedChoice, pending.effort)
                    }
                }
                if (resolved != null) {
                    modelName = resolved
                    modelProvider = savedChoice.provider
                    modelEffort = pending.effort
                }
            }
            completed = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            completed = true
        } finally {
            if (completed) {
                runCatching { onClearPendingModelRestore(session.id) }
            }
        }
    }
}
