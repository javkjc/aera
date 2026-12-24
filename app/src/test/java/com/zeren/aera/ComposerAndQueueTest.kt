package com.zeren.aera

import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerAndQueueTest {
    @Test
    fun autoFollowSecondsAreClampedAndDefaultTo30() {
        assertEquals(30, AUTO_FOLLOW_DEFAULT_SECONDS)
        assertTrue(AUTO_FOLLOW_CHOICES.any { it.first == 30 })
        assertTrue(AUTO_FOLLOW_CHOICES.any { it.first == 0 && it.second == "Off" })
        assertEquals(30, effectiveAutoFollowSeconds(-1))
        assertEquals(0, effectiveAutoFollowSeconds(0))
        assertEquals(90, effectiveAutoFollowSeconds(90))
        assertEquals(3600, effectiveAutoFollowSeconds(99999))
    }

    @Test
    fun sentImagesUseCompactGridColumns() {
        assertEquals(1, sentImageGridColumns(0))
        assertEquals(1, sentImageGridColumns(1))
        assertEquals(2, sentImageGridColumns(2))
        assertEquals(3, sentImageGridColumns(3))
        assertEquals(3, sentImageGridColumns(7))
    }

    @Test
    fun chatDisplayModesHaveDistinctHumanPreviewCopy() {
        val summaries = listOf("compact", "standard", "detailed", "verbose").associateWith(::transcriptModeSummary)
        assertEquals(4, summaries.values.distinct().size)
        assertTrue(summaries.getValue("compact").contains("hidden"))
        assertTrue(summaries.getValue("standard").contains("summary"))
        assertTrue(summaries.getValue("detailed").contains("opens by default"))
        assertTrue(summaries.getValue("verbose").contains("starts expanded"))
    }

    @Test
    fun historyAnchorMapsBackBelowTheLoadOlderHeader() {
        val old = ChatLine(role = "user", text = "older", seq = 1L)
        val current = ChatLine(role = "user", text = "current", seq = 2L)
        val feed = listOf(listOf(old), listOf(current))
        val key = feedItemKey(listOf(current))
        assertEquals(1, anchoredFeedTopIndex(feed, key, hasMoreHistory = false))
        assertEquals(2, anchoredFeedTopIndex(feed, key, hasMoreHistory = true))
        assertEquals(-1, anchoredFeedTopIndex(feed, "not-present", hasMoreHistory = true))
    }

    @Test
    fun queueItemDisappearsBeforeShowingASteerError() {
        val queued = listOf(QueueItem("q1", "queued", "message"))
        assertTrue(queueItemStillPending(queued, "q1"))
        assertTrue(!queueItemStillPending(emptyList(), "q1"))
    }
}
