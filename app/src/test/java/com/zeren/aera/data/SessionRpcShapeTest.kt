package com.zeren.aera.data

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRpcShapeTest {
    @Test
    fun createWrapsRequestAndIncludesCwdAndPreset() {
        val args = sessionCreateArgs("C:\\work", "standard")
        assertEquals(1, args.size)
        val request = args["request"]!!.jsonObject
        assertEquals("C:\\work", request["cwd"]!!.jsonPrimitive.content)
        assertEquals("standard", request["agentPreset"]!!.jsonPrimitive.content)
    }

    @Test
    fun createOmitsBlankOptionalFields() {
        val request = sessionCreateArgs("  ", null)["request"]!!.jsonObject
        assertFalse(request.containsKey("cwd"))
        assertFalse(request.containsKey("agentPreset"))
    }

    @Test
    fun renameAndForkUseRequestWrappers() {
        val rename = sessionRenameArgs("session-1", "New title")["request"]!!.jsonObject
        assertEquals("session-1", rename["sessionId"]!!.jsonPrimitive.content)
        assertEquals("New title", rename["title"]!!.jsonPrimitive.content)

        val fork = sessionForkArgs("session-1", 41)["request"]!!.jsonObject
        assertEquals("session-1", fork["sessionId"]!!.jsonPrimitive.content)
        assertEquals(41L, fork["atSeq"]!!.jsonPrimitive.long)
    }

    @Test
    fun archiveUsesWorkspaceSoftDeleteEndpointShape() {
        val request = workspaceArchiveSessionArgs("session-1", true)["request"]!!.jsonObject
        assertEquals("session-1", request["sessionId"]!!.jsonPrimitive.content)
        assertTrue(request["stopActivity"]!!.jsonPrimitive.content.toBoolean())
    }

    @Test
    fun nullModelSelectionProjectionDoesNotThrow() {
        val values = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"modelSelection":{"lastUsed":null,"next":null},"contextPressure":null,
               "sessionStats":null,"tokenUsage":{"uncachedInputTokens":5,"outputTokens":3,
               "cacheReadTokens":2,"cacheWriteTokens":1},"permissions":{"currentValue":"workspace-write"},
               "conversationContinuation":null}""",
        ).jsonObject
        val snapshot = parseSessionProjectionValues(values)
        assertNull(snapshot.model)
        assertNull(snapshot.modelProvider)
        assertNull(snapshot.reasoningEffort)
        assertNull(snapshot.contextUsed)
        assertEquals("workspace-write", snapshot.permission)
        assertEquals(11L, snapshot.totalTokens)
        assertNull(snapshot.continuationSeq)
    }

    @Test
    fun normalProjectionStillParses() {
        val values = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"modelSelection":{"next":{"provider":"qwen-token-plan","model":"deepseek-v4.1-flash-1214","reasoningEffort":"high"}},
               "contextPressure":{"pressureTokens":51,"contextWindow":100},
               "sessionStats":{"turns":3,"steps":7},"permissions":{"currentValue":"read-only"},
               "conversationContinuation":42}""",
        ).jsonObject
        val snapshot = parseSessionProjectionValues(values)
        assertEquals("deepseek-v4.1-flash-1214", snapshot.model)
        assertEquals("qwen-token-plan", snapshot.modelProvider)
        assertEquals("high", snapshot.reasoningEffort)
        assertEquals(51, snapshot.contextUsed)
        assertEquals(100, snapshot.contextWindow)
        assertEquals(3, snapshot.turns)
        assertEquals(7, snapshot.steps)
        assertEquals("read-only", snapshot.permission)
        assertEquals(42L, snapshot.continuationSeq)
    }

    @Test
    fun turnOutlineParsesPromptResponseAndSeq() {
        val values = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"turnOutline":[{"turn":1,"seq":4,"prompt":"Hi","response":"Hello"},
               {"turn":2,"seq":50,"prompt":"","response":""}],"agentPreset":"standard",
               "workingDirectory":"C:\\work"}""",
        ).jsonObject
        val snapshot = parseSessionProjectionValues(values)
        assertEquals(2, snapshot.turnOutline.size)
        assertEquals(1, snapshot.turnOutline[0].turn)
        assertEquals(4L, snapshot.turnOutline[0].seq)
        assertEquals("Hi", snapshot.turnOutline[0].prompt)
        assertEquals("Hello", snapshot.turnOutline[0].response)
        assertEquals(50L, snapshot.turnOutline[1].seq)
        assertEquals("standard", snapshot.agentPreset)
        assertEquals("C:\\work", snapshot.workingDirectory)
    }

    @Test
    fun goalPlanSubagentsAndUsageProjectionParse() {
        val values = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"goal":{"roundsStarted":2,"goal":{"objective":"Ship v0.18","phase":"active","maxGoalRounds":5}},
               "plan":{"active":true,"pending":false},
               "subagentCatalog":[{"id":"child-1","createdAt":1234,"mode":"continuable",
                 "label":"Live view","name":"agent-1"}],
               "subagentTiming":{"settledMs":90000,"lastTurnCompleted":true,"lastTurnEndedAt":120,
                 "active":{"since":10,"through":20}},
               "tokenUsage":{"uncachedInputTokens":100,"outputTokens":20,
                 "cacheReadTokens":300,"cacheWriteTokens":4},
               "sessionStats":{"turns":1,"steps":2,"llmMs":1000,"toolMs":500,
                 "ttftMs":200,"decodeMs":100}}""",
        ).jsonObject
        val snapshot = parseSessionProjectionValues(values)
        assertEquals("Ship v0.18", snapshot.goal?.objective)
        assertEquals("active", snapshot.goal?.phase)
        assertEquals(2, snapshot.goal?.roundsStarted)
        assertEquals(5, snapshot.goal?.maxGoalRounds)
        assertTrue(snapshot.planActive)
        assertFalse(snapshot.planPending)
        assertEquals(1, snapshot.subagents.size)
        assertEquals("child-1", snapshot.subagents[0].id)
        assertEquals("continuable", snapshot.subagents[0].mode)
        assertEquals("Live view", snapshot.subagents[0].label)
        assertEquals("agent-1", snapshot.subagents[0].name)
        assertEquals(1234L, snapshot.subagents[0].createdAt)
        assertEquals(90000L, snapshot.subagentTiming?.settledMs)
        assertEquals(10L, snapshot.subagentTiming?.activeSince)
        assertEquals(20L, snapshot.subagentTiming?.activeThrough)
        assertEquals(true, snapshot.subagentTiming?.lastTurnCompleted)
        assertEquals(300L, snapshot.tokenUsage?.cacheRead)
        assertEquals(424L, snapshot.tokenUsage?.total)
        assertEquals(1000L, snapshot.llmMs)
        assertEquals(500L, snapshot.toolMs)
        assertEquals(200L, snapshot.ttftMs)
        assertEquals(100L, snapshot.decodeMs)
    }
}
