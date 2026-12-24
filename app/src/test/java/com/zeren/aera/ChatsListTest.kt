package com.zeren.aera

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class ChatsListTest {
    private val now = Instant.parse("2026-12-23T12:00:00Z").toEpochMilli()

    private fun labelAt(iso: String): String =
        sessionSectionLabel(Instant.parse(iso).toEpochMilli(), now, ZoneOffset.UTC)

    @Test
    fun sessionSectionsCoverAllRelativeDateBuckets() {
        assertEquals("Today", labelAt("2026-12-23T01:00:00Z"))
        assertEquals("Yesterday", labelAt("2026-12-22T23:59:00Z"))
        assertEquals("This week", labelAt("2026-12-17T08:00:00Z"))
        assertEquals("Earlier", labelAt("2026-12-16T08:00:00Z"))
    }
}
