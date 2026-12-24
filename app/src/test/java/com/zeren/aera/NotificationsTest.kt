package com.zeren.aera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsTest {
    @Test
    fun shouldPostOnlyWhenEnabledAndInBackground() {
        assertTrue(shouldPostNotification(enabled = true, appInForeground = false))
        assertFalse(shouldPostNotification(enabled = true, appInForeground = true))
        assertFalse(shouldPostNotification(enabled = false, appInForeground = false))
        assertFalse(shouldPostNotification(enabled = false, appInForeground = true))
    }

    @Test
    fun formatsAndTruncatesNotificationPreview() {
        assertEquals("Finished working.", formatNotificationPreview(null, "Finished working."))
        assertEquals("Finished working.", formatNotificationPreview("   \n\t  ", "Finished working."))
        assertEquals("All tests pass.", formatNotificationPreview("All\n  tests   pass.", "fallback"))
        val long = "a".repeat(200)
        val trimmed = formatNotificationPreview(long, "fallback", maxChars = 40)
        assertEquals(40, trimmed.length)
        assertTrue(trimmed.endsWith("…"))
    }
}
