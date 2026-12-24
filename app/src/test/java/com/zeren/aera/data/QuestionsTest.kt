package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionsTest {
    @Test
    fun waterfallQuestionCarriesWaitAndIntent() {
        val frame = Json.parseToJsonElement(
            """{"type":"waterfall","event":"user-questions/request","eventId":"e1","agentId":"session-1",
               "request":{"questions":[{"id":"q1","question":"Pick","options":[{"label":"Approve"}],
               "intent":{"kind":"plan-review","approve":"Approve"}}],
               "wait":{"callId":"call-1","timed":true}}}""",
        ).jsonObject
        val parsed = parseQuestionRequest(frame)!!
        assertEquals("e1", parsed.eventId)
        assertEquals("call-1", parsed.waitCallId)
        assertTrue(parsed.timed)
        assertEquals("plan-review", parsed.questions[0].intent?.kind)
        assertEquals("Approve", parsed.questions[0].intent?.approve)
    }

    @Test
    fun approvalWaterfallParsesToolAndReason() {
        val frame = Json.parseToJsonElement(
            """{"type":"waterfall","event":"approval/request","eventId":"e2","agentId":"session-1",
               "request":{"toolName":"bash","callId":"call-2","reason":"run command"}}""",
        ).jsonObject
        val parsed = parseApprovalRequest(frame)!!
        assertEquals("e2", parsed.eventId)
        assertEquals("bash", parsed.toolName)
        assertEquals("call-2", parsed.callId)
        assertEquals("run command", parsed.reason)
        assertNull(parseApprovalRequest(Json.parseToJsonElement("""{"type":"waterfall","event":"other"}""").jsonObject))
    }

    @Test
    fun userQuestionsProjectionParsesActiveAndSettled() {
        val values = Json.parseToJsonElement(
            """{"userQuestions":{"active":[{"callId":"c1","state":"continued",
               "questions":[{"id":"q1","question":"Which?","options":[{"label":"A"}]}]}],
               "settled":[{"callId":"c0","answers":[{"id":"q0","selected":["B"],"custom":"note"}]}]}}""",
        ).jsonObject
        val parsed = parseUserQuestionsProjection(values)
        assertEquals(1, parsed.active.size)
        assertEquals("c1", parsed.active[0].callId)
        assertEquals("continued", parsed.active[0].state)
        assertEquals("Which?", parsed.active[0].questions[0].question)
        assertEquals(1, parsed.settled.size)
        assertEquals("c0", parsed.settled[0].callId)
        assertEquals(listOf("B"), parsed.settled[0].answers[0].selected)
        assertEquals("note", parsed.settled[0].answers[0].custom)
        assertTrue(parseUserQuestionsProjection(Json.parseToJsonElement("{}").jsonObject).active.isEmpty())
        assertNotNull(parseQuestionItem(Json.parseToJsonElement(
            """{"id":"q1","question":"Pick","multiSelect":true}""",
        ).jsonObject))
        assertFalse(parseQuestionItem(Json.parseToJsonElement("""{"id":"q1","question":"Pick"}""").jsonObject)!!.multiSelect)
    }
}
