package com.zeren.aera

import com.zeren.aera.data.SessionRow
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
