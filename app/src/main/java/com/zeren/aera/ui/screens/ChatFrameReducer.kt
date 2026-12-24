package com.zeren.aera

import com.zeren.aera.data.ApprovalRequest
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.QuestionRequest
import com.zeren.aera.data.parseApprovalRequest
import com.zeren.aera.data.parseQuestionRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * A follow-opening snapshot can replace the live stream after a reconnect. Its records carry the
 * durable turn boundary, so reconcile the working spinner from the latest one. Null means the
 * window contains no boundary (leave the event-driven state alone).
 */
internal fun runningFromFollowSnapshot(records: List<JsonObject>): Boolean? {
    var running: Boolean? = null
    for (record in records) {
        val event = record["event"] as? JsonObject ?: continue
        when (event["type"]?.jsonPrimitive?.contentOrNull) {
            "turn/start" -> running = true
            "turn/end" -> running = false
        }
    }
    return running
}

internal fun mergeHistoryPage(olderLines: List<ChatLine>, currentLines: List<ChatLine>): List<ChatLine> =
    (olderLines + currentLines).distinct()

internal fun appendEventLines(
    currentLines: List<ChatLine>,
    added: List<ChatLine>,
    eventType: String?,
    foldToolResults: (List<ChatLine>) -> List<ChatLine>,
): List<ChatLine> {
    if (added.isEmpty() || currentLines.any { it.seq == added.first().seq }) {
        return currentLines
    }
    return if (eventType == "tool/result") {
        foldToolResults(currentLines + added)
    } else {
        currentLines + added
    }
}

internal data class ChatStreamState(
    val lines: List<ChatLine> = emptyList(),
    val hasMoreHistory: Boolean = false,
    val loading: Boolean = true,
    val sending: Boolean = false,
    val liveText: String = "",
    val liveReasoning: String = "",
    val eventClientId: String? = null,
    val question: QuestionRequest? = null,
    val approvalRequest: ApprovalRequest? = null,
    val approvalError: String? = null,
)

internal data class ChatFrameEffects(
    val refreshQueue: Boolean = false,
    val refreshContinuation: Boolean = false,
    val refreshUserQuestionProjection: Boolean = false,
    val triggerHaptic: Boolean = false,
    val turnCompleted: Boolean = false,
    val needsInputReason: String? = null,
    val projectionValues: JsonObject? = null,
)

internal data class ChatFrameTransition(
    val state: ChatStreamState,
    val effects: ChatFrameEffects = ChatFrameEffects(),
)

internal fun reduceChatFrame(
    state: ChatStreamState,
    frame: JsonObject,
    sessionId: String,
    parseEvent: (JsonObject) -> List<ChatLine>,
    foldToolResults: (List<ChatLine>) -> List<ChatLine>,
): ChatFrameTransition {
    if (frame["type"]?.jsonPrimitive?.contentOrNull != "item") return ChatFrameTransition(state)
    val value = frame["value"] as? JsonObject ?: return ChatFrameTransition(state)
    return when (value["type"]?.jsonPrimitive?.contentOrNull) {
        "snapshot" -> {
            val records = value["records"]?.jsonArray
            val parsed = mutableListOf<ChatLine>()
            records?.forEach { record ->
                val event = (record as? JsonObject)?.get("event") as? JsonObject
                if (event != null) parsed.addAll(parseEvent(event))
            }
            val nextLines = foldToolResults(parsed).distinct()
            val nextHasMore = value["hasMore"]?.jsonPrimitive?.contentOrNull == "true"
            val snapshotRunning = runningFromFollowSnapshot(
                records?.mapNotNull { it as? JsonObject } ?: emptyList(),
            )
            var nextSending = state.sending
            var nextLiveText = state.liveText
            var nextLiveReasoning = state.liveReasoning
            var refreshContinuation = false
            if (snapshotRunning != null) {
                nextSending = snapshotRunning
                if (!snapshotRunning) {
                    nextLiveText = ""
                    nextLiveReasoning = ""
                    refreshContinuation = true
                }
            }
            val vals = (value["projections"] as? JsonObject)?.get("values") as? JsonObject
            ChatFrameTransition(
                state = state.copy(
                    lines = nextLines,
                    hasMoreHistory = nextHasMore,
                    loading = false,
                    sending = nextSending,
                    liveText = nextLiveText,
                    liveReasoning = nextLiveReasoning,
                ),
                effects = ChatFrameEffects(
                    refreshQueue = vals != null,
                    refreshContinuation = refreshContinuation,
                    projectionValues = vals,
                ),
            )
        }
        "event" -> {
            val event = value["event"] as? JsonObject ?: return ChatFrameTransition(state)
            val type = event["type"]?.jsonPrimitive?.contentOrNull
            var nextSending = state.sending
            var nextLiveText = state.liveText
            var nextLiveReasoning = state.liveReasoning
            var refreshQueue = false
            var refreshContinuation = false
            var refreshUserQuestionProjection = false
            var triggerHaptic = false
            var turnCompleted = false
            when (type) {
                "turn/start" -> {
                    nextSending = true
                    refreshQueue = true
                }
                "turn/end" -> {
                    val wasSending = state.sending
                    nextSending = false
                    if (wasSending) {
                        triggerHaptic = true
                        turnCompleted = true
                    }
                    nextLiveText = ""
                    nextLiveReasoning = ""
                    refreshQueue = true
                    refreshContinuation = true
                    refreshUserQuestionProjection = true
                }
                "agent/inbox/spliced" -> refreshQueue = true
            }
            val added = parseEvent(event)
            val nextLines = appendEventLines(state.lines, added, type, foldToolResults)
            if (type == "assistant/message") {
                nextLiveText = ""
                nextLiveReasoning = ""
            }
            ChatFrameTransition(
                state = state.copy(
                    lines = nextLines,
                    sending = nextSending,
                    liveText = nextLiveText,
                    liveReasoning = nextLiveReasoning,
                ),
                effects = ChatFrameEffects(
                    refreshQueue = refreshQueue,
                    refreshContinuation = refreshContinuation,
                    refreshUserQuestionProjection = refreshUserQuestionProjection,
                    triggerHaptic = triggerHaptic,
                    turnCompleted = turnCompleted,
                ),
            )
        }
        "assistant-stream" -> {
            val stream = value["frame"] as? JsonObject ?: return ChatFrameTransition(state)
            when (stream["type"]?.jsonPrimitive?.contentOrNull) {
                "start" -> ChatFrameTransition(state.copy(liveText = "", liveReasoning = ""))
                "chunk" -> {
                    val chunk = stream["chunk"] as? JsonObject ?: return ChatFrameTransition(state)
                    when (chunk["type"]?.jsonPrimitive?.contentOrNull) {
                        "text-delta" -> ChatFrameTransition(
                            state.copy(liveText = state.liveText + chunk["text"]?.jsonPrimitive?.contentOrNull.orEmpty()),
                        )
                        "reasoning-delta" -> ChatFrameTransition(
                            state.copy(liveReasoning = state.liveReasoning + chunk["text"]?.jsonPrimitive?.contentOrNull.orEmpty()),
                        )
                        else -> ChatFrameTransition(state)
                    }
                }
                else -> ChatFrameTransition(state)
            }
        }
        "ready" -> ChatFrameTransition(
            state.copy(eventClientId = value["clientId"]?.jsonPrimitive?.contentOrNull),
        )
        "waterfall" -> {
            if (value["agentId"]?.jsonPrimitive?.contentOrNull == sessionId) {
                val qRequest = parseQuestionRequest(value)
                if (qRequest != null) {
                    ChatFrameTransition(
                        state = state.copy(question = qRequest),
                        effects = ChatFrameEffects(
                            triggerHaptic = true,
                            needsInputReason = "Question waiting for your answer.",
                        ),
                    )
                } else {
                    val aRequest = parseApprovalRequest(value)
                    if (aRequest != null) {
                        ChatFrameTransition(
                            state = state.copy(approvalError = null, approvalRequest = aRequest),
                            effects = ChatFrameEffects(
                                triggerHaptic = true,
                                needsInputReason = "Approval waiting for your decision.",
                            ),
                        )
                    } else {
                        ChatFrameTransition(state)
                    }
                }
            } else {
                ChatFrameTransition(state)
            }
        }
        "cancel" -> {
            val eventId = value["eventId"]?.jsonPrimitive?.contentOrNull ?: return ChatFrameTransition(state)
            var nextQuestion = state.question
            var refreshQuestions = false
            var nextApproval = state.approvalRequest
            var nextApprovalError = state.approvalError
            if (nextQuestion?.eventId == eventId) {
                nextQuestion = null
                refreshQuestions = true
            }
            if (nextApproval?.eventId == eventId) {
                nextApproval = null
                nextApprovalError = null
            }
            ChatFrameTransition(
                state = state.copy(
                    question = nextQuestion,
                    approvalRequest = nextApproval,
                    approvalError = nextApprovalError,
                ),
                effects = ChatFrameEffects(refreshUserQuestionProjection = refreshQuestions),
            )
        }
        else -> ChatFrameTransition(state)
    }
}
