package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobScheduleProtocolTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun jobRequestsMatchTheRemoteShapes() {
        assertEquals(obj("""{"request":{"sessionId":"s-1"}}"""), jobListArgs("s-1"))
        assertEquals(
            obj("""{"request":{"sessionId":"s-1","jobId":"pwsh-1"}}"""),
            jobFollowArgs("pwsh-1", "s-1"),
        )
        assertEquals(obj("""{"request":{"jobId":"pwsh-1"}}"""), jobFollowArgs("pwsh-1"))
        assertEquals(
            obj("""{"request":{"jobId":"pwsh-1","from":128}}"""),
            jobFollowArgs("pwsh-1", from = 128),
        )
        assertEquals(
            obj("""{"request":{"sessionId":"s-1","jobId":"pwsh-1"}}"""),
            jobKillArgs("s-1", "pwsh-1"),
        )
    }

    @Test
    fun scheduleRequestsMatchTheRemoteShapes() {
        assertEquals(
            obj("""{"request":{"limit":100,"offset":0}}"""),
            scheduleListArgs(),
        )
        assertEquals(
            obj("""{"request":{"active":false,"limit":25,"offset":50}}"""),
            scheduleListArgs(limit = 25, offset = 50, active = false),
        )
        assertEquals(obj("""{"request":{"id":"sch-1"}}"""), scheduleViewArgs("sch-1"))
        assertEquals(obj("""{"request":{"id":"sch-1"}}"""), scheduleRunArgs("sch-1"))
        assertEquals(
            obj("""{"request":{"id":"sch-1","limit":20}}"""),
            scheduleHistoryArgs("sch-1", limit = 20),
        )
        assertEquals(
            obj("""{"request":{"id":"sch-1","limit":20,"before":"m-2"}}"""),
            scheduleHistoryArgs("sch-1", limit = 20, before = "m-2"),
        )
    }

    @Test
    fun jobListAndFollowFramesParse() {
        val rows = parseJobListFrame(
            obj(
                """{"type":"rows","jobs":[{"id":"pwsh-1","kind":"pwsh","label":"build",
                   "owner":"s-1","status":"completed","progress":"2/5","detail":"exit code: 0",
                   "exitCode":0,"startedAt":100,"finishedAt":250,
                   "output":{"total":123,"earliest":4,"spillPaths":["C:\\spill.log"]}}]}""",
            ),
        )!!
        assertEquals(1, rows.size)
        val job = rows.single()
        assertEquals("build", job.label)
        assertEquals("completed", job.status)
        assertEquals(0, job.exitCode)
        assertEquals(123L, job.outputTotal)
        assertEquals(listOf("C:\\spill.log"), job.spillPaths)
        assertTrue(!job.isActive)

        val opened = parseJobFollowFrame(
            obj("""{"type":"opened","job":{"id":"pwsh-1","kind":"pwsh","label":"build",
                   "status":"running","startedAt":100,"output":{"total":0,"earliest":0}},"from":7}"""),
        ) as JobFollowData.Opened
        assertEquals(7L, opened.from)
        assertEquals("running", opened.job.status)

        val output = parseJobFollowFrame(
            obj(
                """{"type":"output","chunks":[{"at":7,"text":"hello\n","channel":"stdout"},
                   {"at":14,"text":"oops","channel":"stderr","gapBefore":true}],
                   "next":18,"lossy":true}""",
            ),
        ) as JobFollowData.Output
        assertEquals(2, output.chunks.size)
        assertEquals("stdout", output.chunks[0].channel)
        assertTrue(output.chunks[1].gapBefore)
        assertEquals(18L, output.next)
        assertTrue(output.lossy)

        val status = parseJobFollowFrame(
            obj("""{"type":"status","job":{"id":"pwsh-1","kind":"pwsh","label":"build",
                   "status":"killed","detail":"killed before exit","startedAt":100,"finishedAt":200,
                   "output":{"total":18,"earliest":0}}}"""),
        ) as JobFollowData.Status
        assertEquals("killed", status.job.status)
        assertNull(parseJobFollowFrame(obj("""{"type":"unexpected"}""")))
    }

    @Test
    fun scheduleListParsesTimingTargetAndLastDelivery() {
        val page = parseScheduleListPage(
            obj(
                """{"items":[{"id":"sch-1","kind":"every","title":"Daily pulse","prompt":"Report",
                   "everySeconds":3600,"scheduledAt":"2026-12-23T04:00:00Z","status":"active",
                   "target":{"kind":"session","sessionId":"s-1"},"executionActive":true,
                   "createdAt":"2026-12-22T00:00:00Z","updatedAt":"2026-12-22T01:00:00Z",
                   "lastDelivery":{"scheduledAt":"2026-12-22T03:00:00Z",
                     "deliveredAt":"2026-12-22T03:00:02Z","messageId":"m-1",
                     "targetSessionId":"s-1"}}],
                   "shown":1,"total":3,"limit":1,"offset":0}""",
            ),
        )
        assertEquals(3, page.total)
        val schedule = page.items.single()
        assertEquals("every", schedule.kind)
        assertEquals(3600L, schedule.everySeconds)
        assertEquals("session", schedule.targetKind)
        assertEquals("s-1", schedule.targetSessionId)
        assertTrue(schedule.executionActive)
        assertEquals("m-1", schedule.lastDelivery?.messageId)
        assertNull(parseScheduleInfo(obj("""{"id":"sch-1","code":"schedule_not_found"}""")))
    }

    @Test
    fun scheduleHistoryAndRunOutcomeParse() {
        val history = parseScheduleHistory(
            obj(
                """{"id":"sch-1","records":[{"scheduledAt":"2026-12-22T03:00:00Z",
                   "deliveredAt":"2026-12-22T03:00:02Z","messageId":"m-1",
                   "targetSessionId":"s-1","prompt":"Report"}],
                   "earlierRecordsUnavailable":true,"earlierRecordsPruned":false,
                   "retention":{"days":30,"records":100},"nextBefore":"m-0"}""",
            ),
        )
        assertEquals(1, history.records.size)
        assertEquals("Report", history.records.single().prompt)
        assertTrue(history.earlierRecordsUnavailable)
        assertEquals(30, history.retentionDays)
        assertEquals("m-0", history.nextBefore)

        val refused = parseScheduleRunOutcome(
            obj("""{"id":"sch-1","code":"schedule_execution_pending"}"""),
        ) as ScheduleRunOutcome.Refused
        assertEquals("schedule_execution_pending", refused.code)
        val updated = parseScheduleRunOutcome(
            obj("""{"id":"sch-1","kind":"after","title":"Ping","prompt":"Check",
                   "status":"active","afterSeconds":300,"scheduledAt":"2026-12-23T00:00:00Z",
                   "target":{"kind":"new"},"executionActive":true}"""),
        ) as ScheduleRunOutcome.Updated
        assertEquals("Ping", updated.schedule.title)
        assertTrue(updated.schedule.executionActive)
    }

    @Test
    fun scheduleDraftValidationAndArgsBuild() {
        assertEquals("Title is required.", validateScheduleDraft(ScheduleDraft(title = "", prompt = "hi", kind = "every", everySeconds = 60)))
        assertEquals("Prompt is required.", validateScheduleDraft(ScheduleDraft(title = "T", prompt = " ", kind = "every", everySeconds = 60)))
        assertEquals("Interval must be greater than 0 seconds.", validateScheduleDraft(ScheduleDraft(title = "T", prompt = "P", kind = "every", everySeconds = 0)))
        assertEquals("Select at least one weekday (1-7).", validateScheduleDraft(ScheduleDraft(title = "T", prompt = "P", kind = "weekly", time = "09:00")))
        assertEquals("Time zone is required.", validateScheduleDraft(ScheduleDraft(title = "T", prompt = "P", kind = "daily", time = "09:00")))
        assertEquals("Choose a target session.", validateScheduleDraft(ScheduleDraft(title = "T", prompt = "P", kind = "daily", time = "09:00", timeZone = "UTC", targetKind = "session")))

        val draft = ScheduleDraft(
            title = "  Daily digest  ",
            prompt = "Summarize updates",
            kind = "weekly",
            time = "08:30",
            timeZone = "Asia/Singapore",
            weekdays = listOf(5, 1, 3, 1),
            targetKind = "session",
            targetSessionId = "s-42",
        )
        assertNull(validateScheduleDraft(draft))
        val createReq = scheduleCreateArgs(draft)["request"]!!.jsonObject
        assertEquals("Daily digest", createReq["title"]!!.jsonPrimitive.content)
        val timing = createReq["timing"]!!.jsonObject
        assertEquals("weekly", timing["kind"]!!.jsonPrimitive.content)
        val weekly = timing["weekly"]!!.jsonObject
        assertEquals("08:30:00", weekly["time"]!!.jsonPrimitive.content)
        assertEquals("Asia/Singapore", weekly["time_zone"]!!.jsonPrimitive.content)
        assertEquals(listOf(1, 3, 5), weekly["weekdays"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() })
        assertEquals("session", createReq["target"]!!.jsonObject["kind"]!!.jsonPrimitive.content)
        assertEquals("s-42", createReq["target"]!!.jsonObject["sessionId"]!!.jsonPrimitive.content)
        assertNull(createReq["kind"])
        assertNull(createReq["time"])

        val updateReq = scheduleUpdateArgs("sch-9", draft)["request"]!!.jsonObject
        assertEquals("sch-9", updateReq["id"]!!.jsonPrimitive.content)
        assertEquals("update", updateReq["action"]!!.jsonPrimitive.content)
        val patch = updateReq["patch"]!!.jsonObject
        assertEquals("weekly", patch["timing"]!!.jsonObject["kind"]!!.jsonPrimitive.content)
        assertEquals("s-42", patch["target"]!!.jsonObject["sessionId"]!!.jsonPrimitive.content)
        val deleteReq = scheduleDeleteArgs("sch-9", "2026-12-23T01:00:00Z")["request"]!!.jsonObject
        assertEquals("sch-9", deleteReq["id"]!!.jsonPrimitive.content)
        assertEquals("delete", deleteReq["action"]!!.jsonPrimitive.content)
        assertEquals("2026-12-23T01:00:00Z", deleteReq["expectedUpdatedAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun draftFromSchedulePreservesFields() {
        val schedule = parseScheduleInfo(
            obj(
                """{"id":"sch-2","kind":"cron","title":"Nightly","prompt":"Audit",
                   "status":"active","expression":"0 2 * * *","timeZone":"UTC",
                   "target":{"kind":"new","create":{"cwd":"/repo","agentPreset":"planner"}}}""",
            ),
        )!!
        val draft = draftFromSchedule(schedule)
        assertEquals("cron", draft.kind)
        assertEquals("0 2 * * *", draft.cronExpression)
        assertEquals("UTC", draft.timeZone)
        assertEquals("new", draft.targetKind)
        assertEquals("/repo", draft.targetCwd)
        assertEquals("planner", draft.targetAgentPreset)
        assertNull(validateScheduleDraft(draft))
    }
}
