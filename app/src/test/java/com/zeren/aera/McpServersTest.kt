package com.zeren.aera

import com.zeren.aera.data.mcpStateLabel
import com.zeren.aera.data.parseMcpProbeResult
import com.zeren.aera.data.parseMcpRestartResult
import com.zeren.aera.data.parseMcpServerList
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpServersTest {
    @Test
    fun parsesManagedMcpServerViewsWithNestedStatus() {
        val servers = parseMcpServerList(Json.parseToJsonElement(
            """[{"name":"fs","configured":true,"status":{"state":"connected","toolCount":2,"connectedAt":1}}]""",
        ))
        assertEquals(1, servers.size)
        assertEquals("fs", servers[0].id)
        assertEquals("fs", servers[0].name)
        assertTrue(servers[0].isHealthy)
        assertEquals(2, servers[0].toolCount)

        val failed = parseMcpServerList(Json.parseToJsonElement(
            """{"servers":[{"name":"gh","configured":true,"status":{"state":"failed","reason":"gave-up","lastError":"auth failed"}}]}""",
        ))
        assertEquals(1, failed.size)
        assertFalse(failed[0].isHealthy)
        assertEquals("auth failed", failed[0].error)

        val removed = parseMcpServerList(Json.parseToJsonElement(
            """[{"name":"gone","configured":false,"status":{"state":"closed","result":{"closed":true}}}]""",
        ))
        assertFalse(removed[0].restartable)
        assertEquals("closed", removed[0].state)

        assertTrue(parseMcpServerList(Json.parseToJsonElement("""{}""")).isEmpty())
    }

    @Test
    fun parsesProbeResultsAndLabels() {
        val probeOk = parseMcpProbeResult(Json.parseToJsonElement(
            """{"ok":true,"serverInfo":{"name":"fs","version":"1"},"toolNames":["read","write"],"truncated":false,"durationMs":42}""",
        ))
        assertTrue(probeOk.ok)
        assertEquals(42L, probeOk.latencyMs)
        assertEquals(2, probeOk.toolCount)
        assertEquals("connected", probeOk.state)

        val probeErr = parseMcpProbeResult(Json.parseToJsonElement(
            """{"ok":false,"stage":"connect","message":"connection refused","durationMs":5}""",
        ))
        assertFalse(probeErr.ok)
        assertEquals("connection refused", probeErr.message)
        assertEquals("failed", probeErr.state)

        val restart = parseMcpRestartResult(Json.parseToJsonElement("""{"restarted":true}"""))
        assertTrue(restart.ok)

        assertEquals("Waiting for credentials", mcpStateLabel("waiting-credentials"))
        assertEquals("Waiting for authorization", mcpStateLabel("waiting-authorization"))
        assertEquals("Reconnecting", mcpStateLabel("reconnecting"))
        assertEquals("Connected", mcpStateLabel("connected"))
    }
}
