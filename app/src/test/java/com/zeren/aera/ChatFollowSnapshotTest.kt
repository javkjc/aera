package com.zeren.aera

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatFollowSnapshotTest {
    private fun records(vararg types: String): List<JsonObject> = types.mapIndexed { index, type ->
        buildJsonObject {
            put("event", buildJsonObject {
                put("type", type)
                put("seq", index + 1)
            })
        }
    }

    @Test
    fun snapshotAfterReconnectClearsStaleSendingState() {
        val snapshotRecords = records("turn/start", "assistant/message", "turn/end")
        assertEquals(false, runningFromFollowSnapshot(snapshotRecords))
    }

    @Test
    fun snapshotDuringAnOpenTurnKeepsSendingState() {
        val snapshotRecords = records("turn/start", "assistant/message")
        assertEquals(true, runningFromFollowSnapshot(snapshotRecords))
    }

    @Test
    fun snapshotWithoutATurnBoundaryLeavesStateUnset() {
        assertNull(runningFromFollowSnapshot(records("assistant/message")))
    }

    @Test
    fun latestTurnBoundaryWins() {
        assertEquals(true, runningFromFollowSnapshot(records("turn/end", "turn/start")))
        assertEquals(false, runningFromFollowSnapshot(records("turn/start", "turn/end")))
    }
}
