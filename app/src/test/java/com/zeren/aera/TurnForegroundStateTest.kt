package com.zeren.aera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnForegroundStateTest {

    @Test
    fun overlappingTurnsRefCountAndStopServiceOnlyWhenLastTurnEnds() {
        val state = TurnForegroundState()

        assertEquals(TurnForegroundEffect.START_TURN, state.onTurnStart("Session 1"))
        assertEquals(1, state.activeTurnCount)
        assertEquals("Session 1", state.currentTurnTitle)

        assertEquals(TurnForegroundEffect.START_TURN, state.onTurnStart("Session 2"))
        assertEquals(2, state.activeTurnCount)
        assertEquals("Session 2", state.currentTurnTitle)

        assertEquals(TurnForegroundEffect.NO_OP, state.onTurnStop())
        assertEquals(1, state.activeTurnCount)

        assertEquals(TurnForegroundEffect.STOP_SERVICE, state.onTurnStop())
        assertEquals(0, state.activeTurnCount)
    }

    @Test
    fun startKeepAliveWhileIdleStartsKeepAliveButWhileTurnActiveDoesNotOverwriteTurn() {
        val idleState = TurnForegroundState()
        assertEquals(TurnForegroundEffect.START_KEEP_ALIVE, idleState.onKeepAliveStart("Connected to DSH"))
        assertTrue(idleState.keepAliveActive)
        assertEquals("Connected to DSH", idleState.currentKeepAliveLabel)

        val busyState = TurnForegroundState()
        assertEquals(TurnForegroundEffect.START_TURN, busyState.onTurnStart("Trading Desk"))
        assertEquals(TurnForegroundEffect.NO_OP, busyState.onKeepAliveStart("Connected to DSH"))
        assertTrue(busyState.keepAliveActive)
        assertEquals(1, busyState.activeTurnCount)
        assertEquals("Trading Desk", busyState.currentTurnTitle)
    }

    @Test
    fun stoppingTurnWhileKeepAliveActiveFallsBackToKeepAliveInsteadOfStoppingService() {
        val state = TurnForegroundState()

        assertEquals(TurnForegroundEffect.START_TURN, state.onTurnStart("Chat A"))
        assertEquals(TurnForegroundEffect.NO_OP, state.onKeepAliveStart("Connected in BG"))

        assertEquals(TurnForegroundEffect.START_KEEP_ALIVE, state.onTurnStop())
        assertEquals(0, state.activeTurnCount)
        assertTrue(state.keepAliveActive)
        assertEquals("Connected in BG", state.currentKeepAliveLabel)
    }

    @Test
    fun stoppingKeepAliveWhileTurnActiveKeepsServiceRunningVsIdleStopsService() {
        val busyState = TurnForegroundState()
        busyState.onKeepAliveStart("Connected to DSH")
        busyState.onTurnStart("Active Chat")
        assertEquals(TurnForegroundEffect.NO_OP, busyState.onKeepAliveStop())
        assertFalse(busyState.keepAliveActive)
        assertEquals(1, busyState.activeTurnCount)
        assertEquals(TurnForegroundEffect.STOP_SERVICE, busyState.onTurnStop())

        val idleState = TurnForegroundState()
        assertEquals(TurnForegroundEffect.START_KEEP_ALIVE, idleState.onKeepAliveStart("Connected to DSH"))
        assertEquals(TurnForegroundEffect.STOP_SERVICE, idleState.onKeepAliveStop())
        assertFalse(idleState.keepAliveActive)
    }

    @Test
    fun duplicateStopKeepAliveAndStopTurnAreIdempotent() {
        val state = TurnForegroundState()

        assertEquals(TurnForegroundEffect.NO_OP, state.onKeepAliveStop())
        assertEquals(TurnForegroundEffect.NO_OP, state.onTurnStop())

        assertEquals(TurnForegroundEffect.START_KEEP_ALIVE, state.onKeepAliveStart("Connected"))
        assertEquals(TurnForegroundEffect.STOP_SERVICE, state.onKeepAliveStop())
        assertEquals(TurnForegroundEffect.NO_OP, state.onKeepAliveStop())

        assertEquals(TurnForegroundEffect.START_TURN, state.onTurnStart("Chat"))
        assertEquals(TurnForegroundEffect.STOP_SERVICE, state.onTurnStop())
        assertEquals(TurnForegroundEffect.NO_OP, state.onTurnStop())
        assertEquals(0, state.activeTurnCount)

        // Even while keep-alive is active, a spurious onTurnStop when no turn is active is a no-op.
        assertEquals(TurnForegroundEffect.START_KEEP_ALIVE, state.onKeepAliveStart("Connected"))
        assertEquals(TurnForegroundEffect.NO_OP, state.onTurnStop())
    }

    @Test
    fun blankTitlesAndLabelsFallbackToDefaultsAndResetClearsState() {
        val state = TurnForegroundState()
        assertEquals(TurnForegroundEffect.START_TURN, state.onTurnStart("   "))
        assertEquals(TurnForegroundState.DEFAULT_TURN_TITLE, state.currentTurnTitle)
        assertEquals(TurnForegroundEffect.NO_OP, state.onKeepAliveStart("  "))
        assertEquals(TurnForegroundState.DEFAULT_KEEP_ALIVE_LABEL, state.currentKeepAliveLabel)

        state.reset()
        assertEquals(0, state.activeTurnCount)
        assertFalse(state.keepAliveActive)
    }
}
