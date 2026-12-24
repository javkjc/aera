package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

data class QuestionOption(val label: String, val description: String? = null)

data class QuestionIntent(
    val kind: String,
    val approve: String? = null,
    val reject: String? = null,
)

data class QuestionItem(
    val id: String,
    val question: String,
    val detail: String? = null,
    val header: String? = null,
    val options: List<QuestionOption> = emptyList(),
    val multiSelect: Boolean = false,
    val intent: QuestionIntent? = null,
)

data class QuestionRequest(
    val eventId: String,
    val questions: List<QuestionItem>,
    val waitCallId: String? = null,
    val timed: Boolean = false,
    val state: String = "open",
)

data class ApprovalRequest(
    val eventId: String,
    val toolName: String,
    val callId: String? = null,
    val reason: String? = null,
)

data class PendingUserQuestionView(
    val callId: String,
    val questions: List<QuestionItem>,
    val state: String,
)

data class UserAnswerItem(val id: String, val selected: List<String>, val custom: String? = null)

data class SettledUserQuestionView(val callId: String, val answers: List<UserAnswerItem>)

data class UserQuestionsProjectionView(
    val active: List<PendingUserQuestionView> = emptyList(),
    val settled: List<SettledUserQuestionView> = emptyList(),
)

private fun str(obj: JsonObject?, key: String): String? =
    (obj?.get(key) as? JsonPrimitive)?.contentOrNull

private fun parseIntent(raw: JsonElement?): QuestionIntent? {
    val obj = raw as? JsonObject ?: return null
    val kind = str(obj, "kind") ?: return null
    return QuestionIntent(kind, approve = str(obj, "approve"), reject = str(obj, "reject"))
}

fun parseQuestionItem(q: JsonObject): QuestionItem? {
    val id = str(q, "id") ?: return null
    val text = str(q, "question") ?: return null
    val options = (q["options"] as? JsonArray)?.mapNotNull { optionElement ->
        val option = optionElement as? JsonObject ?: return@mapNotNull null
        val label = str(option, "label") ?: return@mapNotNull null
        QuestionOption(label, str(option, "description"))
    } ?: emptyList()
    return QuestionItem(
        id = id,
        question = text,
        detail = str(q, "detail"),
        header = str(q, "header"),
        options = options,
        multiSelect = (q["multiSelect"] as? JsonPrimitive)?.booleanOrNull == true,
        intent = parseIntent(q["intent"]),
    )
}

private fun parseQuestionItems(raw: JsonElement?): List<QuestionItem> =
    (raw as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseQuestionItem) } ?: emptyList()

/**
 * Decode a hosted `user-questions/request` waterfall frame from the $events stream.
 * Shape: {type:"waterfall", event, eventId, agentId, request:{questions:[...], wait?:{callId,timed?}}}.
 */
fun parseQuestionRequest(frame: JsonObject): QuestionRequest? {
    if (str(frame, "type") != "waterfall") return null
    if (str(frame, "event") != "user-questions/request") return null
    val eventId = str(frame, "eventId") ?: return null
    val request = frame["request"] as? JsonObject ?: return null
    val questions = parseQuestionItems(request["questions"])
    if (questions.isEmpty()) return null
    val wait = request["wait"] as? JsonObject
    return QuestionRequest(
        eventId = eventId,
        questions = questions,
        waitCallId = str(wait, "callId"),
        timed = (wait?.get("timed") as? JsonPrimitive)?.booleanOrNull == true,
    )
}

/** Decode an `approval/request` waterfall (one-shot tool permission question). */
fun parseApprovalRequest(frame: JsonObject): ApprovalRequest? {
    if (str(frame, "type") != "waterfall") return null
    if (str(frame, "event") != "approval/request") return null
    val eventId = str(frame, "eventId") ?: return null
    val request = frame["request"] as? JsonObject ?: return null
    val display = request["displayReason"] as? JsonObject
    return ApprovalRequest(
        eventId = eventId,
        toolName = str(request, "toolName") ?: "tool",
        callId = str(request, "callId"),
        reason = str(request, "reason") ?: str(display, "en"),
    )
}

/** Parse the durable timed-question projection (`userQuestions`). */
fun parseUserQuestionsProjection(values: JsonObject): UserQuestionsProjectionView {
    val uq = values["userQuestions"] as? JsonObject ?: return UserQuestionsProjectionView()
    val active = (uq["active"] as? JsonArray)?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val callId = str(obj, "callId") ?: return@mapNotNull null
        PendingUserQuestionView(
            callId = callId,
            questions = parseQuestionItems(obj["questions"]),
            state = str(obj, "state") ?: "open",
        )
    } ?: emptyList()
    val settled = (uq["settled"] as? JsonArray)?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val callId = str(obj, "callId") ?: return@mapNotNull null
        val answers = (obj["answers"] as? JsonArray)?.mapNotNull { answerElement ->
            val answer = answerElement as? JsonObject ?: return@mapNotNull null
            val id = str(answer, "id") ?: return@mapNotNull null
            val selected = (answer["selected"] as? JsonArray)?.mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull
            } ?: emptyList()
            UserAnswerItem(id, selected, str(answer, "custom"))
        } ?: emptyList()
        SettledUserQuestionView(callId, answers)
    } ?: emptyList()
    return UserQuestionsProjectionView(active, settled)
}

/** Decode a `userQuestions/attachWait` stream value: `{remainingMs}` in `value` or at top level. */
fun parseAttachWaitFrame(frame: JsonObject): Long? {
    val value = frame["value"] as? JsonObject ?: frame
    return (value["remainingMs"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()?.coerceAtLeast(0L)
}

/** Display the remaining timed-question wait as a compact local countdown. */
fun formatQuestionWait(remainingMs: Long): String {
    val seconds = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
    return if (seconds >= 60L) {
        "${seconds / 60L}m ${(seconds % 60L).toString().padStart(2, '0')}s remaining"
    } else {
        "${seconds}s remaining"
    }
}
