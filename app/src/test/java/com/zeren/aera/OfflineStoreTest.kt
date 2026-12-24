package com.zeren.aera

import com.zeren.aera.data.ChatFile
import com.zeren.aera.data.ChatImage
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.OfflineHistorySnapshot
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.decodeOfflineHistory
import com.zeren.aera.data.decodeOfflineSessionList
import com.zeren.aera.data.encodeOfflineHistory
import com.zeren.aera.data.encodeOfflineSessionList
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineStoreTest {
    @Test
    fun sessionAndHistorySnapshotsRoundTrip() {
        val sessions = listOf(
            SessionRow("s1", "Release notes", false, "/work/demo", updatedAt = 120L, lastPromptAt = 119L),
            SessionRow("s2", "Blank", true, blank = true),
        )
        assertEquals(sessions, decodeOfflineSessionList(encodeOfflineSessionList(sessions)))

        val line = ChatLine(
            role = "user",
            text = "hello",
            seq = 7L,
            timeMs = 99L,
            detail = "{\"arg\":1}",
            images = listOf(ChatImage("sha256:abc", "image/jpeg", 640, 480, "shot.jpg", "{\"attachmentId\":\"sha256:abc\"}")),
            files = listOf(ChatFile("sha256:file", "notes.txt", 12L)),
            callId = "call-1",
            result = "done",
            resultIsError = true,
        )
        val snapshot = OfflineHistorySnapshot("s1", 123L, listOf(line), true)
        assertEquals(snapshot, decodeOfflineHistory(encodeOfflineHistory(snapshot)))
    }
}
