package com.zeren.aera

import com.zeren.aera.data.ApprovalRequest
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.CommandDescriptor
import com.zeren.aera.data.CommandOutcome
import com.zeren.aera.data.FileReferenceCandidate
import com.zeren.aera.data.HistoryPage
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.PermissionOption
import com.zeren.aera.data.PromptImage
import com.zeren.aera.data.QuestionRequest
import com.zeren.aera.data.QueueItem
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.SettingsSnapshot
import com.zeren.aera.data.UploadedFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRefactorTest {
    private open class FakeChatRpcGateway : ChatRpcGateway {
        val prompts = mutableListOf<Triple<String, String, List<String>>>()
        val promptRequestIds = mutableListOf<String>()
        var promptError: Throwable? = null
        var queueItems: List<QueueItem> = emptyList()
        var updateQueueError: Throwable? = null
        var continuationSeqValue: Long? = null
        var catalogGroups: List<ModelGroup> = emptyList()
        var permissions: List<PermissionOption> = emptyList()
        var commandOutcome: CommandOutcome = CommandOutcome(ok = true, text = "ok")
        var historyPages: MutableMap<Long, HistoryPage> = mutableMapOf()

        override fun listSessions(): List<SessionRow> = emptyList()
        override fun renameSession(sessionId: String, title: String): String = title
        override fun forkSession(sessionId: String, atSeq: Long): String = "fork-$sessionId"
        override fun archiveSession(sessionId: String, stopActivity: Boolean) {}
        override fun isRunning(sessionId: String): Boolean = false
        override fun parseEvent(event: JsonObject): List<ChatLine> = emptyList()
        override fun foldToolResults(lines: List<ChatLine>): List<ChatLine> = lines
        override fun historyPage(sessionId: String, beforeSeq: Long): HistoryPage =
            historyPages[beforeSeq] ?: HistoryPage(emptyList(), false)
        override fun sessionProjections(sessionId: String): JsonObject? = null
        override fun answerUserQuestion(clientId: String, eventId: String, answers: JsonArray) {}
        override fun answerEventValue(clientId: String, eventId: String, value: JsonElement) {}
        override fun answerContinuedQuestion(sessionId: String, callId: String, answers: JsonArray): Boolean = true
        override fun prompt(
            sessionId: String,
            text: String,
            images: List<PromptImage>,
            fileReceipts: List<String>,
            requestId: String,
        ) {
            promptRequestIds.add(requestId)
            promptError?.let { throw it }
            prompts.add(Triple(sessionId, text, fileReceipts))
        }
        override fun modelCatalog(): List<ModelGroup> = catalogGroups
        override fun selectModel(sessionId: String, choice: ModelChoice, effort: String?): String = choice.model
        override fun cancel(sessionId: String) {}
        override fun uploadFile(
            sessionId: String,
            name: String,
            dataBase64: String,
            onProgress: (Long, Long) -> Unit,
        ): UploadedFile = UploadedFile("rcpt-1", name, 12L)
        override fun getQueue(sessionId: String): List<QueueItem> = queueItems
        override fun continuationSeq(sessionId: String): Long? = continuationSeqValue
        override fun updateQueue(sessionId: String, itemId: String, action: JsonObject) {
            updateQueueError?.let { throw it }
        }
        override fun commands(sessionId: String): List<CommandDescriptor> = emptyList()
        override fun executeCommand(
            sessionId: String,
            line: String,
            images: List<PromptImage>,
            fileReceipts: List<String>,
        ): CommandOutcome = commandOutcome
        override fun fileReferences(sessionId: String, query: String): List<FileReferenceCandidate> = emptyList()
        override fun permissionCatalog(): List<PermissionOption> = permissions
        override fun setPermission(sessionId: String, preset: String): String = preset
        override fun settingsDescribe(): SettingsSnapshot = SettingsSnapshot(writable = true, namespaces = emptyList())
    }

    private fun itemFrame(value: JsonObject): JsonObject = buildJsonObject {
        put("type", "item")
        put("value", value)
    }

    private fun stubParseEvent(event: JsonObject): List<ChatLine> {
        val type = event["type"]?.jsonPrimitive?.contentOrNull ?: return emptyList()
        val seq = event["seq"]?.jsonPrimitive?.longOrNull ?: 0L
        return when (type) {
            "user/message" -> listOf(ChatLine("user", event["text"]?.jsonPrimitive?.contentOrNull.orEmpty(), seq = seq))
            "assistant/message" -> listOf(ChatLine("assistant", event["text"]?.jsonPrimitive?.contentOrNull.orEmpty(), seq = seq))
            "tool/result" -> listOf(ChatLine("tool_result", event["text"]?.jsonPrimitive?.contentOrNull.orEmpty(), seq = seq))
            else -> emptyList()
        }
    }

    @Test
    fun mergeHistoryPagePrependsOlderLinesAndDeduplicates() {
        val older = listOf(
            ChatLine("user", "first", seq = 1),
            ChatLine("assistant", "second", seq = 2),
        )
        val current = listOf(
            ChatLine("assistant", "second", seq = 2),
            ChatLine("user", "third", seq = 3),
        )
        val merged = mergeHistoryPage(older, current)
        assertEquals(listOf(1L, 2L, 3L), merged.map { it.seq })
    }

    @Test
    fun appendEventLinesDeduplicatesBySeqAndFoldsOnlyToolResults() {
        val existing = listOf(ChatLine("user", "hi", seq = 1))
        var foldCount = 0
        val fold: (List<ChatLine>) -> List<ChatLine> = { lines ->
            foldCount += 1
            lines.filterNot { it.role == "tool_result" }
        }

        val duplicate = appendEventLines(existing, listOf(ChatLine("user", "hi", seq = 1)), "user/message", fold)
        assertEquals(existing, duplicate)
        assertEquals(0, foldCount)

        val appended = appendEventLines(existing, listOf(ChatLine("assistant", "yo", seq = 2)), "assistant/message", fold)
        assertEquals(2, appended.size)
        assertEquals(0, foldCount)

        val folded = appendEventLines(appended, listOf(ChatLine("tool_result", "ok", seq = 3)), "tool/result", fold)
        assertEquals(2, folded.size)
        assertEquals(1, foldCount)
    }

    @Test
    fun reduceSnapshotReconcilesLinesSendingAndProjections() {
        val frame = itemFrame(
            buildJsonObject {
                put("type", "snapshot")
                put("hasMore", true)
                putJsonArray("records") {
                    addJsonObject {
                        putJsonObject("event") {
                            put("type", "turn/start")
                            put("seq", 1)
                        }
                    }
                    addJsonObject {
                        putJsonObject("event") {
                            put("type", "assistant/message")
                            put("seq", 2)
                            put("text", "done")
                        }
                    }
                    addJsonObject {
                        putJsonObject("event") {
                            put("type", "turn/end")
                            put("seq", 3)
                        }
                    }
                }
                putJsonObject("projections") {
                    putJsonObject("values") {
                        put("title", "My Chat")
                    }
                }
            },
        )
        val initial = ChatStreamState(
            loading = true,
            sending = true,
            liveText = "stale",
            liveReasoning = "stale-think",
        )
        val transition = reduceChatFrame(initial, frame, "s1", ::stubParseEvent) { it }
        assertFalse(transition.state.loading)
        assertTrue(transition.state.hasMoreHistory)
        assertFalse(transition.state.sending)
        assertEquals("", transition.state.liveText)
        assertEquals("", transition.state.liveReasoning)
        assertEquals(listOf("done"), transition.state.lines.map { it.text })
        assertTrue(transition.effects.refreshContinuation)
        assertTrue(transition.effects.refreshQueue)
        assertEquals("My Chat", transition.effects.projectionValues?.get("title")?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun reduceEventTurnEndTriggersHapticOnlyWhenPreviouslySending() {
        val turnEndFrame = itemFrame(
            buildJsonObject {
                put("type", "event")
                putJsonObject("event") {
                    put("type", "turn/end")
                    put("seq", 5)
                }
            },
        )
        val fromSending = reduceChatFrame(
            ChatStreamState(sending = true, liveText = "abc", liveReasoning = "xyz"),
            turnEndFrame,
            "s1",
            ::stubParseEvent,
        ) { it }
        assertFalse(fromSending.state.sending)
        assertEquals("", fromSending.state.liveText)
        assertEquals("", fromSending.state.liveReasoning)
        assertTrue(fromSending.effects.triggerHaptic)
        assertTrue(fromSending.effects.refreshQueue)
        assertTrue(fromSending.effects.refreshContinuation)
        assertTrue(fromSending.effects.refreshUserQuestionProjection)

        val fromIdle = reduceChatFrame(
            ChatStreamState(sending = false),
            turnEndFrame,
            "s1",
            ::stubParseEvent,
        ) { it }
        assertFalse(fromIdle.effects.triggerHaptic)
    }

    @Test
    fun reduceAssistantStreamAccumulatesDeltasAndResetsOnStart() {
        var state = ChatStreamState(liveText = "old", liveReasoning = "old-r")
        state = reduceChatFrame(
            state,
            itemFrame(
                buildJsonObject {
                    put("type", "assistant-stream")
                    putJsonObject("frame") { put("type", "start") }
                },
            ),
            "s1",
            ::stubParseEvent,
        ) { it }.state
        assertEquals("", state.liveText)
        assertEquals("", state.liveReasoning)

        state = reduceChatFrame(
            state,
            itemFrame(
                buildJsonObject {
                    put("type", "assistant-stream")
                    putJsonObject("frame") {
                        put("type", "chunk")
                        putJsonObject("chunk") {
                            put("type", "reasoning-delta")
                            put("text", "step 1")
                        }
                    }
                },
            ),
            "s1",
            ::stubParseEvent,
        ) { it }.state

        state = reduceChatFrame(
            state,
            itemFrame(
                buildJsonObject {
                    put("type", "assistant-stream")
                    putJsonObject("frame") {
                        put("type", "chunk")
                        putJsonObject("chunk") {
                            put("type", "text-delta")
                            put("text", "hello")
                        }
                    }
                },
            ),
            "s1",
            ::stubParseEvent,
        ) { it }.state

        assertEquals("step 1", state.liveReasoning)
        assertEquals("hello", state.liveText)
    }

    @Test
    fun reduceWaterfallAndCancelHandleMatchingSessionAndEventId() {
        val approvalFrame = itemFrame(
            buildJsonObject {
                put("type", "waterfall")
                put("event", "approval/request")
                put("eventId", "ev-1")
                put("agentId", "s1")
                putJsonObject("request") {
                    put("toolName", "bash")
                    put("reason", "Run tests")
                }
            },
        )
        val wrongSession = reduceChatFrame(ChatStreamState(), approvalFrame, "s2", ::stubParseEvent) { it }
        assertNull(wrongSession.state.approvalRequest)
        assertFalse(wrongSession.effects.triggerHaptic)

        val matched = reduceChatFrame(
            ChatStreamState(approvalError = "previous error"),
            approvalFrame,
            "s1",
            ::stubParseEvent,
        ) { it }
        assertNotNull(matched.state.approvalRequest)
        assertEquals("ev-1", matched.state.approvalRequest?.eventId)
        assertNull(matched.state.approvalError)
        assertTrue(matched.effects.triggerHaptic)

        val cancelApproval = reduceChatFrame(
            matched.state,
            itemFrame(
                buildJsonObject {
                    put("type", "cancel")
                    put("eventId", "ev-1")
                },
            ),
            "s1",
            ::stubParseEvent,
        ) { it }
        assertNull(cancelApproval.state.approvalRequest)
        assertFalse(cancelApproval.effects.refreshUserQuestionProjection)

        val withQuestion = ChatStreamState(
            question = QuestionRequest("q-1", emptyList()),
            approvalRequest = ApprovalRequest("a-1", "bash", null, null),
        )
        val cancelQuestion = reduceChatFrame(
            withQuestion,
            itemFrame(
                buildJsonObject {
                    put("type", "cancel")
                    put("eventId", "q-1")
                },
            ),
            "s1",
            ::stubParseEvent,
        ) { it }
        assertNull(cancelQuestion.state.question)
        assertNotNull(cancelQuestion.state.approvalRequest)
        assertTrue(cancelQuestion.effects.refreshUserQuestionProjection)
    }

    @Test
    fun reduceReadyAndNonItemFrames() {
        val ignored = reduceChatFrame(
            ChatStreamState(eventClientId = "c0"),
            buildJsonObject { put("type", "ping") },
            "s1",
            ::stubParseEvent,
        ) { it }
        assertEquals("c0", ignored.state.eventClientId)

        val ready = reduceChatFrame(
            ChatStreamState(),
            itemFrame(
                buildJsonObject {
                    put("type", "ready")
                    put("clientId", "c42")
                },
            ),
            "s1",
            ::stubParseEvent,
        ) { it }
        assertEquals("c42", ready.state.eventClientId)
    }

    @Test
    fun controllerDraftPersistenceVoiceAndMentionFormatting() = runBlocking(Dispatchers.Unconfined) {
        val savedDrafts = mutableListOf<Pair<String, String>>()
        val controller = ChatController(
            gateway = FakeChatRpcGateway(),
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            initialDraft = "hello",
            onSaveDraft = { sid, text -> savedDrafts.add(sid to text) },
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertEquals("hello", controller.input)

        controller.onVoiceResult("world", autoSend = true)
        assertEquals("hello world", controller.input)
        assertTrue(controller.autoSendPending)
        assertEquals("s1" to "hello world", savedDrafts.last())

        controller.updateInput("open @src/ma")
        controller.selectMention(FileReferenceCandidate("src/main.kt", "file"))
        assertEquals("open @src/main.kt ", controller.input)

        controller.updateInput("check @src/")
        controller.selectMention(FileReferenceCandidate("src/ui", "directory"))
        assertEquals("check @src/ui/", controller.input)
    }

    private suspend fun CoroutineScope.drainJobs() {
        while (true) {
            val children = coroutineContext.job.children.toList()
            if (children.isEmpty()) break
            children.forEach { it.join() }
        }
    }

    @Test
    fun controllerSendCallsPromptAndRecoversOnFailure() = runBlocking {
        val gateway = FakeChatRpcGateway()
        var haptics = 0
        val savedDrafts = mutableListOf<Pair<String, String>>()
        val controller = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            initialDraft = "ship it",
            onSaveDraft = { sid, text -> savedDrafts.add(sid to text) },
            onHaptic = { haptics += 1 },
            ioDispatcher = Dispatchers.Unconfined,
        )
        controller.pendingFiles = listOf(UploadedFile("r1", "notes.txt", 10L))
        controller.send()
        drainJobs()

        assertEquals("", controller.input)
        assertEquals("s1" to "", savedDrafts.last())
        assertEquals(1, haptics)
        assertTrue(controller.sending)
        assertTrue(controller.pendingFiles.isEmpty())
        assertEquals(listOf(Triple("s1", "ship it", listOf("r1"))), gateway.prompts)

        controller.sending = false
        gateway.promptError = IllegalStateException("offline")
        controller.updateInput("retry me")
        controller.send()
        drainJobs()

        assertFalse(controller.sending)
        assertEquals("offline", controller.error)
    }

    @Test
    fun controllerRunCommandHandlesBuiltinsAndValidation() = runBlocking {
        val gateway = FakeChatRpcGateway().apply {
            catalogGroups = listOf(
                ModelGroup(
                    "p1",
                    "Provider",
                    listOf(ModelChoice("p1", "Provider", "m1", "M1", emptyList(), null)),
                ),
            )
            permissions = listOf(PermissionOption("default", "Default", "Ask"))
            commandOutcome = CommandOutcome(ok = true, text = "Compact complete")
        }
        val controller = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            ioDispatcher = Dispatchers.Unconfined,
        )
        controller.commands = listOf(CommandDescriptor("compact", "Compact history", acceptsAttachments = false))

        controller.updateInput("/model")
        controller.send()
        drainJobs()
        assertTrue(controller.showPicker)
        assertEquals("", controller.input)
        assertEquals(1, controller.catalog.size)

        controller.updateInput("/permission")
        controller.send()
        drainJobs()
        assertTrue(controller.showPermissionPicker)
        assertEquals(1, controller.permissionOptions.size)

        controller.updateInput("/missing")
        controller.send()
        drainJobs()
        assertEquals("Unknown command /missing", controller.error)

        controller.pendingFiles = listOf(UploadedFile("r1", "a.txt", 5L))
        controller.updateInput("/compact")
        controller.send()
        drainJobs()
        assertEquals("/compact does not accept attachments", controller.error)

        controller.pendingFiles = emptyList()
        controller.updateInput("/compact")
        controller.send()
        drainJobs()
        assertEquals("Compact complete", controller.commandNotice)
        assertEquals("", controller.input)
    }

    @Test
    fun controllerQueueActionClearsErrorWhenItemWasAlreadyConsumed() = runBlocking {
        val gateway = FakeChatRpcGateway().apply {
            updateQueueError = IllegalStateException("not found")
            queueItems = emptyList()
            continuationSeqValue = 42L
        }
        val controller = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val item = QueueItem("q1", "queued msg", "after")
        controller.queueAction(item, buildJsonObject { put("kind", "remove") })
        drainJobs()

        assertNull(controller.error)
        assertEquals(42L, controller.continuationSeq)
    }

    @Test
    fun controllerLoadHistoryForTurnPaginatesAndFindsTarget() = runBlocking(Dispatchers.Unconfined) {
        val gateway = FakeChatRpcGateway().apply {
            historyPages[10L] = HistoryPage(
                lines = listOf(
                    ChatLine("user", "older turn", seq = 5),
                    ChatLine("assistant", "older reply", seq = 6),
                ),
                hasMore = false,
            )
        }
        val controller = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            ioDispatcher = Dispatchers.Unconfined,
        )
        controller.lines = listOf(ChatLine("user", "latest", seq = 10))
        controller.hasMoreHistory = true

        val index = controller.loadHistoryForTurn(5L)
        assertEquals(0, index)
        assertFalse(controller.hasMoreHistory)
        assertEquals(listOf(5L, 6L, 10L), controller.lines.map { it.seq })

        val missing = controller.loadHistoryForTurn(99L)
        assertEquals(-1, missing)
        assertEquals("That turn is not in the loaded history.", controller.error)
    }

    @Test
    fun failedSendCreatesOutboxAndRetryReusesRequestId() = runBlocking {
        val gateway = FakeChatRpcGateway().apply { promptError = IllegalStateException("offline") }
        val saved = mutableListOf<com.zeren.aera.data.PendingSend?>()
        val controller = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            initialDraft = "retry me",
            onSaveOutbox = { saved.add(it) },
            ioDispatcher = Dispatchers.Unconfined,
        )
        controller.send()
        drainJobs()

        val pending = controller.outbox
        assertNotNull(pending)
        assertEquals("retry me", pending?.text)
        assertEquals("offline", controller.error)
        assertFalse(controller.sending)
        assertTrue(controller.pendingImages.isEmpty())
        assertTrue(controller.pendingFiles.isEmpty())
        assertNotNull(saved.last())

        gateway.promptError = null
        controller.retryOutbox()
        drainJobs()
        assertNull(controller.outbox)
        assertNull(saved.last())
        assertEquals(2, gateway.promptRequestIds.size)
        assertEquals(gateway.promptRequestIds[0], gateway.promptRequestIds[1])
    }
}
