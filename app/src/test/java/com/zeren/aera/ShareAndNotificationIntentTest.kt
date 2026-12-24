package com.zeren.aera

import com.zeren.aera.data.SessionRow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareAndNotificationIntentTest {
    @Test
    fun extractSharedTextReturnsNullWhenBothBlank() {
        assertNull(extractSharedText(null, null))
        assertNull(extractSharedText("   ", "\n\t "))
    }

    @Test
    fun extractSharedTextReturnsTextWhenOnlyTextPresent() {
        assertEquals("https://example.com", extractSharedText(null, "  https://example.com  "))
        assertEquals("hello", extractSharedText("  ", "hello"))
    }

    @Test
    fun extractSharedTextReturnsSubjectWhenOnlySubjectPresent() {
        assertEquals("Bug report", extractSharedText("  Bug report ", null))
        assertEquals("Bug report", extractSharedText("Bug report", "   "))
    }

    @Test
    fun extractSharedTextCombinesSubjectAndText() {
        assertEquals(
            "Article title\n\nhttps://example.com/post",
            extractSharedText("Article title", "https://example.com/post"),
        )
    }

    @Test
    fun extractSharedTextDoesNotDuplicateSubjectWhenTextStartsWithIt() {
        assertEquals(
            "Article title — details",
            extractSharedText("Article title", "Article title — details"),
        )
    }

    @Test
    fun extractSharedMultipleTextReturnsNullWhenAllEmptyOrBlank() {
        assertNull(extractSharedMultipleText(null, null, null))
        assertNull(extractSharedMultipleText("  ", listOf("", "   "), listOf("  ")))
    }

    @Test
    fun extractSharedMultipleTextCombinesSubjectTextsAndUris() {
        assertEquals(
            "Crash logs\n\nFirst snippet\n\nSecond snippet\n\nShared file: content://media/1\nShared file: content://media/2",
            extractSharedMultipleText(
                subject = "  Crash logs ",
                texts = listOf(" First snippet ", "  ", "Second snippet"),
                streamUris = listOf("content://media/1", " ", "content://media/2"),
            ),
        )
    }

    @Test
    fun extractSharedMultipleTextFormatsStreamsOnly() {
        assertEquals(
            "Shared file: content://images/42",
            extractSharedMultipleText(null, null, listOf("content://images/42")),
        )
    }

    @Test
    fun extractAttentionSessionIdFromValueReadsArrayAndBooleanFlags() {
        val withArray = buildJsonObject {
            put("value", buildJsonObject {
                put("attentionSessionIds", JsonArray(listOf(JsonPrimitive(" s-attn "))))
            })
        }
        assertEquals("s-attn", extractAttentionSessionIdFromValue(withArray))

        val withFlag = buildJsonObject {
            put("sessionId", JsonPrimitive("s-flag"))
            put("pendingQuestion", JsonPrimitive(true))
        }
        assertEquals("s-flag", extractAttentionSessionIdFromValue(withFlag))

        val withApproval = buildJsonObject {
            put("value", buildJsonObject {
                put("id", JsonPrimitive("s-approve"))
                put("approval", JsonPrimitive(true))
            })
        }
        assertEquals("s-approve", extractAttentionSessionIdFromValue(withApproval))

        val withoutAttention = buildJsonObject {
            put("sessionId", JsonPrimitive("s-quiet"))
            put("pendingQuestion", JsonPrimitive(false))
        }
        assertNull(extractAttentionSessionIdFromValue(withoutAttention))
    }

    @Test
    fun mergeDraftWithSharedTextHandlesEmptyAndExistingDrafts() {
        assertEquals("shared snippet", mergeDraftWithSharedText("", "  shared snippet  "))
        assertEquals("existing", mergeDraftWithSharedText("existing", "   "))
        assertEquals(
            "existing line\n\nshared snippet",
            mergeDraftWithSharedText("existing line  ", "shared snippet"),
        )
    }

    @Test
    fun normalizeSessionIdTrimsAndRejectsBlank() {
        assertNull(normalizeSessionId(null))
        assertNull(normalizeSessionId("   "))
        assertEquals("abc-123", normalizeSessionId("  abc-123  "))
    }

    @Test
    fun resolveNotificationSessionMatchesByTrimmedId() {
        val sessions = listOf(
            SessionRow(id = "s1", title = "First", running = false, cwd = null),
            SessionRow(id = "s2", title = "Second", running = true, cwd = "/repo"),
        )
        assertNull(resolveNotificationSession(sessions, null))
        assertNull(resolveNotificationSession(sessions, "   "))
        assertNull(resolveNotificationSession(sessions, "missing"))
        assertEquals("s2", resolveNotificationSession(sessions, " s2 ")?.id)
    }

    @Test
    fun activeTurnChannelConstantIsDistinctFromAlertChannels() {
        assertNotEquals(CHANNEL_ACTIVE_TURN, CHANNEL_TURN_DONE)
        assertNotEquals(CHANNEL_ACTIVE_TURN, CHANNEL_NEEDS_INPUT)
    }
}
