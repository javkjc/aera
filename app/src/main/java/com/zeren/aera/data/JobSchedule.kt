package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private fun jsStr(obj: JsonObject?, key: String): String? =
    (obj?.get(key) as? JsonPrimitive)?.contentOrNull

private fun jsBool(obj: JsonObject?, key: String): Boolean? =
    (obj?.get(key) as? JsonPrimitive)?.booleanOrNull

private fun jsLong(obj: JsonObject?, key: String): Long? =
    jsStr(obj, key)?.toLongOrNull()

private fun jsInt(obj: JsonObject?, key: String): Int? =
    jsStr(obj, key)?.toIntOrNull()

private fun jsStrings(value: JsonElement?): List<String> =
    (value as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

private fun jsInts(value: JsonElement?): List<Int> =
    (value as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() } ?: emptyList()

data class JobViewData(
    val id: String,
    val kind: String,
    val label: String,
    val owner: String?,
    val status: String,
    val progress: String?,
    val detail: String?,
    val exitCode: Int?,
    val startedAt: Long,
    val finishedAt: Long?,
    val outputTotal: Long,
    val outputEarliest: Long,
    val spillPaths: List<String>,
) {
    val isActive: Boolean get() = status == "running" || status == "stopping"
}

data class JobChunkData(val at: Long, val text: String, val channel: String?, val gapBefore: Boolean)

sealed interface JobFollowData {
    data class Opened(val job: JobViewData, val from: Long) : JobFollowData
    data class Output(val chunks: List<JobChunkData>, val next: Long, val lossy: Boolean) : JobFollowData
    data class Status(val job: JobViewData) : JobFollowData
}

internal fun parseJobView(element: JsonElement?): JobViewData? {
    val obj = element as? JsonObject ?: return null
    val id = jsStr(obj, "id") ?: return null
    val output = obj["output"] as? JsonObject
    return JobViewData(
        id = id,
        kind = jsStr(obj, "kind").orEmpty(),
        label = jsStr(obj, "label").orEmpty(),
        owner = jsStr(obj, "owner"),
        status = jsStr(obj, "status") ?: "unknown",
        progress = jsStr(obj, "progress"),
        detail = jsStr(obj, "detail"),
        exitCode = jsInt(obj, "exitCode"),
        startedAt = jsLong(obj, "startedAt") ?: 0L,
        finishedAt = jsLong(obj, "finishedAt"),
        outputTotal = jsLong(output, "total") ?: 0L,
        outputEarliest = jsLong(output, "earliest") ?: 0L,
        spillPaths = jsStrings(output?.get("spillPaths")),
    )
}

internal fun parseJobListFrame(value: JsonObject): List<JobViewData>? {
    if (jsStr(value, "type") != "rows") return null
    return (value["jobs"] as? JsonArray)?.mapNotNull { parseJobView(it) } ?: emptyList()
}

internal fun parseJobFollowFrame(value: JsonObject): JobFollowData? = when (jsStr(value, "type")) {
    "opened" -> parseJobView(value["job"])?.let {
        JobFollowData.Opened(it, jsLong(value, "from") ?: 0L)
    }
    "output" -> JobFollowData.Output(
        chunks = (value["chunks"] as? JsonArray)?.mapNotNull { element ->
            val chunk = element as? JsonObject ?: return@mapNotNull null
            val text = jsStr(chunk, "text") ?: return@mapNotNull null
            JobChunkData(
                at = jsLong(chunk, "at") ?: 0L,
                text = text,
                channel = jsStr(chunk, "channel"),
                gapBefore = jsBool(chunk, "gapBefore") == true,
            )
        } ?: emptyList(),
        next = jsLong(value, "next") ?: 0L,
        lossy = jsBool(value, "lossy") == true,
    )
    "status" -> parseJobView(value["job"])?.let { JobFollowData.Status(it) }
    else -> null
}

fun jobListArgs(sessionId: String): JsonObject = buildJsonObject {
    putJsonObject("request") { put("sessionId", sessionId) }
}

fun jobFollowArgs(jobId: String, sessionId: String? = null, from: Long? = null): JsonObject =
    buildJsonObject {
        putJsonObject("request") {
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
            put("jobId", jobId)
            if (from != null) put("from", from)
        }
    }

fun jobKillArgs(sessionId: String, jobId: String): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("sessionId", sessionId)
        put("jobId", jobId)
    }
}

data class ScheduleDeliveryView(
    val scheduledAt: String?,
    val deliveredAt: String?,
    val messageId: String?,
    val targetSessionId: String?,
    val prompt: String?,
)

data class ScheduleInfo(
    val id: String,
    val kind: String,
    val title: String,
    val prompt: String,
    val status: String,
    val scheduledAt: String?,
    val afterSeconds: Long?,
    val everySeconds: Long?,
    val time: String?,
    val timeZone: String?,
    val weekdays: List<Int>,
    val cronExpression: String?,
    val rrule: String?,
    val targetKind: String?,
    val targetSessionId: String?,
    val targetCwd: String?,
    val targetAgentPreset: String?,
    val executionActive: Boolean,
    val createdAt: String?,
    val updatedAt: String?,
    val lastDelivery: ScheduleDeliveryView?,
)

data class ScheduleListPage(
    val items: List<ScheduleInfo>,
    val shown: Int,
    val total: Int,
    val limit: Int,
    val offset: Int,
)

data class ScheduleHistoryView(
    val records: List<ScheduleDeliveryView>,
    val earlierRecordsUnavailable: Boolean,
    val earlierRecordsPruned: Boolean,
    val nextBefore: String?,
    val missCode: String?,
    val retentionDays: Int?,
    val retentionRecords: Int?,
)

sealed interface ScheduleRunOutcome {
    data class Updated(val schedule: ScheduleInfo) : ScheduleRunOutcome
    data class Refused(val code: String, val id: String) : ScheduleRunOutcome
}

private fun parseDelivery(element: JsonElement?): ScheduleDeliveryView? {
    val obj = element as? JsonObject ?: return null
    return ScheduleDeliveryView(
        scheduledAt = jsStr(obj, "scheduledAt"),
        deliveredAt = jsStr(obj, "deliveredAt"),
        messageId = jsStr(obj, "messageId"),
        targetSessionId = jsStr(obj, "targetSessionId"),
        prompt = jsStr(obj, "prompt"),
    )
}

internal fun parseScheduleInfo(element: JsonElement?): ScheduleInfo? {
    val obj = element as? JsonObject ?: return null
    if (jsStr(obj, "code") != null) return null
    val id = jsStr(obj, "id") ?: return null
    val title = jsStr(obj, "title") ?: return null
    val target = obj["target"] as? JsonObject
    val create = target?.get("create") as? JsonObject
    return ScheduleInfo(
        id = id,
        kind = jsStr(obj, "kind").orEmpty(),
        title = title,
        prompt = jsStr(obj, "prompt").orEmpty(),
        status = jsStr(obj, "status").orEmpty(),
        scheduledAt = jsStr(obj, "scheduledAt"),
        afterSeconds = jsLong(obj, "afterSeconds"),
        everySeconds = jsLong(obj, "everySeconds"),
        time = jsStr(obj, "time"),
        timeZone = jsStr(obj, "timeZone"),
        weekdays = jsInts(obj["weekdays"]),
        cronExpression = jsStr(obj, "expression"),
        rrule = jsStr(obj, "rrule"),
        targetKind = jsStr(target, "kind"),
        targetSessionId = jsStr(target, "sessionId"),
        targetCwd = jsStr(create, "cwd"),
        targetAgentPreset = jsStr(create, "agentPreset"),
        executionActive = jsBool(obj, "executionActive") == true,
        createdAt = jsStr(obj, "createdAt"),
        updatedAt = jsStr(obj, "updatedAt"),
        lastDelivery = parseDelivery(obj["lastDelivery"]),
    )
}

internal fun parseScheduleListPage(value: JsonObject): ScheduleListPage =
    ScheduleListPage(
        items = (value["items"] as? JsonArray)?.mapNotNull { parseScheduleInfo(it) } ?: emptyList(),
        shown = jsInt(value, "shown") ?: 0,
        total = jsInt(value, "total") ?: 0,
        limit = jsInt(value, "limit") ?: 0,
        offset = jsInt(value, "offset") ?: 0,
    )

internal fun parseScheduleCatalog(value: JsonElement?): List<ScheduleInfo> =
    (value as? JsonArray)?.mapNotNull { parseScheduleInfo(it) } ?: emptyList()

internal fun parseScheduleHistory(value: JsonObject): ScheduleHistoryView {
    val retention = value["retention"] as? JsonObject
    return ScheduleHistoryView(
        records = (value["records"] as? JsonArray)?.mapNotNull { parseDelivery(it) } ?: emptyList(),
        earlierRecordsUnavailable = jsBool(value, "earlierRecordsUnavailable") == true,
        earlierRecordsPruned = jsBool(value, "earlierRecordsPruned") == true,
        nextBefore = jsStr(value, "nextBefore"),
        missCode = jsStr(value, "code"),
        retentionDays = jsInt(retention, "days"),
        retentionRecords = jsInt(retention, "records"),
    )
}

internal fun parseScheduleRunOutcome(value: JsonElement?): ScheduleRunOutcome {
    val obj = value as? JsonObject ?: throw DshException("schedule/run: malformed response")
    val code = jsStr(obj, "code")
    if (code != null) return ScheduleRunOutcome.Refused(code, jsStr(obj, "id").orEmpty())
    val schedule = parseScheduleInfo(obj) ?: throw DshException("schedule/run: malformed response")
    return ScheduleRunOutcome.Updated(schedule)
}

fun scheduleListArgs(limit: Int = 100, offset: Int = 0, active: Boolean? = null): JsonObject =
    buildJsonObject {
        putJsonObject("request") {
            if (active != null) put("active", active)
            put("limit", limit)
            put("offset", offset)
        }
    }

fun scheduleViewArgs(id: String): JsonObject = buildJsonObject {
    putJsonObject("request") { put("id", id) }
}

fun scheduleHistoryArgs(id: String, limit: Int = 50, before: String? = null): JsonObject =
    buildJsonObject {
        putJsonObject("request") {
            put("id", id)
            put("limit", limit)
            if (!before.isNullOrBlank()) put("before", before)
        }
    }

fun scheduleRunArgs(id: String): JsonObject = buildJsonObject {
    putJsonObject("request") { put("id", id) }
}

internal fun DshClient.killJob(sessionId: String, jobId: String): String {
    val value = rpc("job/kill", jobKillArgs(sessionId, jobId)) as? JsonObject
    return jsStr(value, "outcome") ?: "requested"
}

internal fun DshClient.scheduleList(limit: Int = 100, offset: Int = 0, active: Boolean? = null): ScheduleListPage {
    val value = rpc("schedule/list", scheduleListArgs(limit, offset, active)) as? JsonObject
        ?: throw DshException("schedule/list: malformed response")
    return parseScheduleListPage(value)
}

internal fun DshClient.scheduleView(id: String): ScheduleInfo? {
    val value = rpc("schedule/view", scheduleViewArgs(id)) as? JsonObject ?: return null
    if (jsStr(value, "code") != null) return null
    return parseScheduleInfo(value)
}

internal fun DshClient.scheduleHistory(id: String, limit: Int = 50, before: String? = null): ScheduleHistoryView {
    val value = rpc("schedule/history", scheduleHistoryArgs(id, limit, before)) as? JsonObject
        ?: throw DshException("schedule/history: malformed response")
    return parseScheduleHistory(value)
}

internal fun DshClient.scheduleRun(id: String): ScheduleRunOutcome =
    parseScheduleRunOutcome(rpc("schedule/run", scheduleRunArgs(id)))

internal fun DshClient.scheduleCatalog(): List<ScheduleInfo> =
    parseScheduleCatalog(rpc("schedule/catalog", buildJsonObject { }))

data class ScheduleDraft(
    val title: String = "",
    val prompt: String = "",
    val kind: String = "daily",
    val everySeconds: Long? = null,
    val afterSeconds: Long? = null,
    val time: String? = "09:00",
    val timeZone: String? = null,
    val weekdays: List<Int> = emptyList(),
    val cronExpression: String? = null,
    val rrule: String? = null,
    val scheduledAt: String? = null,
    val targetKind: String = "new",
    val targetSessionId: String? = null,
    val targetCwd: String? = null,
    val targetAgentPreset: String? = null,
    val expectedUpdatedAt: String? = null,
)

fun draftFromSchedule(schedule: ScheduleInfo): ScheduleDraft = ScheduleDraft(
    title = schedule.title,
    prompt = schedule.prompt,
    kind = schedule.kind.ifBlank { "daily" },
    everySeconds = schedule.everySeconds,
    afterSeconds = schedule.afterSeconds,
    time = schedule.time,
    timeZone = schedule.timeZone,
    weekdays = schedule.weekdays,
    cronExpression = schedule.cronExpression,
    rrule = schedule.rrule,
    scheduledAt = schedule.scheduledAt,
    targetKind = schedule.targetKind?.takeIf { it.isNotBlank() } ?: "new",
    targetSessionId = schedule.targetSessionId,
    targetCwd = schedule.targetCwd,
    targetAgentPreset = schedule.targetAgentPreset,
    expectedUpdatedAt = schedule.updatedAt,
)

fun validateScheduleDraft(draft: ScheduleDraft): String? {
    if (draft.title.trim().isEmpty()) return "Title is required."
    if (draft.prompt.trim().isEmpty()) return "Prompt is required."
    when (draft.kind) {
        "every" -> if ((draft.everySeconds ?: 0L) <= 0L) return "Interval must be greater than 0 seconds."
        "after" -> if ((draft.afterSeconds ?: 0L) <= 0L) return "Delay must be greater than 0 seconds."
        "daily" -> {
            if (draft.time.isNullOrBlank()) return "Time (HH:mm) is required."
            if (draft.timeZone.isNullOrBlank()) return "Time zone is required."
        }
        "weekly" -> {
            if (draft.weekdays.isEmpty()) return "Select at least one weekday (1-7)."
            if (draft.time.isNullOrBlank()) return "Time (HH:mm) is required."
            if (draft.timeZone.isNullOrBlank()) return "Time zone is required."
        }
        "cron" -> {
            if (draft.cronExpression.isNullOrBlank()) return "Cron expression is required."
            if (draft.timeZone.isNullOrBlank()) return "Time zone is required."
        }
        "rrule" -> if (draft.rrule.isNullOrBlank()) return "RRULE text is required."
        "at" -> if (draft.scheduledAt.isNullOrBlank()) return "Timestamp is required."
    }
    if (draft.targetKind == "session" && draft.targetSessionId.isNullOrBlank()) {
        return "Choose a target session."
    }
    return null
}

private fun scheduleClockTime(value: String?): String {
    val time = value?.trim().orEmpty()
    if (Regex("^\\d{1,2}:\\d{2}$").matches(time)) {
        val parts = time.split(":")
        return "${parts[0].padStart(2, '0')}:${parts[1]}:00"
    }
    return time
}

private fun scheduleTimingJson(draft: ScheduleDraft): JsonObject = buildJsonObject {
    when (draft.kind) {
        "every" -> {
            put("kind", "every")
            put("every_seconds", draft.everySeconds ?: 0L)
        }
        "after" -> {
            put("kind", "after")
            put("after_seconds", draft.afterSeconds ?: 0L)
        }
        "daily" -> {
            put("kind", "daily")
            putJsonObject("daily") {
                put("time", scheduleClockTime(draft.time))
                draft.timeZone?.trim()?.takeIf { it.isNotEmpty() }?.let { put("time_zone", it) }
            }
        }
        "weekly" -> {
            put("kind", "weekly")
            putJsonObject("weekly") {
                put("time", scheduleClockTime(draft.time))
                draft.timeZone?.trim()?.takeIf { it.isNotEmpty() }?.let { put("time_zone", it) }
                put("weekdays", JsonArray(draft.weekdays.distinct().sorted().map { JsonPrimitive(it) }))
            }
        }
        "cron" -> {
            put("kind", "cron")
            putJsonObject("cron") {
                put("expression", draft.cronExpression?.trim().orEmpty())
                draft.timeZone?.trim()?.takeIf { it.isNotEmpty() }?.let { put("time_zone", it) }
            }
        }
        "rrule" -> {
            put("kind", "rrule")
            put("rrule", draft.rrule?.trim().orEmpty())
        }
        "at" -> {
            put("kind", "at")
            put("at", draft.scheduledAt?.trim().orEmpty())
        }
    }
}

private fun scheduleTargetJson(draft: ScheduleDraft): JsonObject = buildJsonObject {
    if (draft.targetKind == "session" && !draft.targetSessionId.isNullOrBlank()) {
        put("kind", "session")
        put("sessionId", draft.targetSessionId)
    } else {
        put("kind", if (draft.targetKind == "new_once") "new_once" else "new")
        if (!draft.targetCwd.isNullOrBlank() || !draft.targetAgentPreset.isNullOrBlank()) {
            putJsonObject("create") {
                draft.targetCwd?.trim()?.takeIf { it.isNotEmpty() }?.let { put("cwd", it) }
                draft.targetAgentPreset?.trim()?.takeIf { it.isNotEmpty() }?.let { put("agentPreset", it) }
            }
        }
    }
}

fun scheduleCreateArgs(draft: ScheduleDraft): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("title", draft.title.trim())
        put("prompt", draft.prompt.trim())
        put("timing", scheduleTimingJson(draft))
        put("target", scheduleTargetJson(draft))
    }
}

fun scheduleUpdateArgs(id: String, draft: ScheduleDraft): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("id", id)
        put("action", "update")
        putJsonObject("patch") {
            put("title", draft.title.trim())
            put("prompt", draft.prompt.trim())
            put("timing", scheduleTimingJson(draft))
            put("target", scheduleTargetJson(draft))
        }
        draft.expectedUpdatedAt?.takeIf { it.isNotBlank() }?.let { put("expectedUpdatedAt", it) }
    }
}

fun scheduleDeleteArgs(id: String, expectedUpdatedAt: String? = null): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("id", id)
        put("action", "delete")
        expectedUpdatedAt?.takeIf { it.isNotBlank() }?.let { put("expectedUpdatedAt", it) }
    }
}

private fun parseScheduleMutation(method: String, value: JsonElement?): ScheduleInfo {
    val obj = value as? JsonObject ?: throw DshException("$method: malformed response")
    val nested = obj["schedule"] as? JsonObject
    return parseScheduleInfo(nested ?: obj) ?: throw DshException("$method: malformed response")
}

internal fun DshClient.scheduleCreate(draft: ScheduleDraft): ScheduleInfo =
    parseScheduleMutation("schedule/create", rpc("schedule/create", scheduleCreateArgs(draft)))

internal fun DshClient.scheduleUpdate(id: String, draft: ScheduleDraft): ScheduleInfo =
    parseScheduleMutation("schedule/edit", rpc("schedule/edit", scheduleUpdateArgs(id, draft)))

internal fun DshClient.scheduleDelete(id: String, expectedUpdatedAt: String? = null) {
    rpc("schedule/edit", scheduleDeleteArgs(id, expectedUpdatedAt))
}
