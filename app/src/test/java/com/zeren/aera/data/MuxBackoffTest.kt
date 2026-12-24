package com.zeren.aera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuxBackoffTest {
    @Test
    fun backoffDoublesFromOneSecondAndCapsAtThirtySeconds() {
        assertEquals(1_000L, muxBackoffDelayMs(1, 0.5))
        assertEquals(2_000L, muxBackoffDelayMs(2, 0.5))
        assertEquals(4_000L, muxBackoffDelayMs(3, 0.5))
        assertEquals(16_000L, muxBackoffDelayMs(5, 0.5))
        assertEquals(30_000L, muxBackoffDelayMs(6, 0.5))
        assertEquals(30_000L, muxBackoffDelayMs(30, 0.5))
    }

    @Test
    fun jitterStaysWithinTwentyPercent() {
        assertEquals(800L, muxBackoffDelayMs(1, 0.0))
        assertEquals(1_200L, muxBackoffDelayMs(1, 1.0))
        val delay = muxBackoffDelayMs(4, 0.37)
        assertTrue("delay=$delay", delay in 6_400L..9_600L)
    }

    @Test
    fun nonPositiveAttemptFallsBackToFirstStep() {
        assertEquals(1_000L, muxBackoffDelayMs(0, 0.5))
        assertEquals(1_000L, muxBackoffDelayMs(-3, 0.5))
    }

    @Test
    fun authFailureCodesStopReconnectButTransientErrorsDoNot() {
        assertTrue(isAuthFailureStatus(401))
        assertTrue(isAuthFailureStatus(403))
        assertFalse(isAuthFailureStatus(500))
        assertFalse(isAuthFailureStatus(429))
        assertFalse(isAuthFailureStatus(null))
    }
}
