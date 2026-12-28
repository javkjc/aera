package com.zeren.aera

import com.zeren.aera.data.AudioFocusAction
import com.zeren.aera.data.AudioFocusEvent
import com.zeren.aera.data.DuplexPhase
import com.zeren.aera.data.IdleListenAction
import com.zeren.aera.data.MID_TURN_SPEECH_COOLDOWN_MS
import com.zeren.aera.data.MidTurnSpeechAction
import com.zeren.aera.data.TransientSpeechErrorAction
import com.zeren.aera.data.canAutoResume
import com.zeren.aera.data.resolveAudioFocusChange
import com.zeren.aera.data.resolveIdleListenAction
import com.zeren.aera.data.resolveMidTurnSpeechDecision
import com.zeren.aera.data.resolvePauseState
import com.zeren.aera.data.resolveTransientSpeechError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplexVoiceStateMachineTest {

    // -------------------------------------------------------------------------
    // 1. Pause / Auto-Resume / Audio-Focus policy
    // -------------------------------------------------------------------------

    @Test
    fun manualPauseSetsPausedByUserAndSubsequentAutomaticPauseNeverClearsIt() {
        val manual = resolvePauseState(
            currentPhase = DuplexPhase.LISTENING,
            pausedByUser = false,
            pausedForAudioFocus = false,
            automatic = false,
        )
        assertEquals(DuplexPhase.PAUSED, manual.phase)
        assertTrue(manual.pausedByUser)
        assertFalse(manual.pausedForAudioFocus)
        assertTrue(manual.shouldAbandonAudioFocus)
        assertTrue(manual.shouldStopRuntime)

        // Subsequent ON_STOP or reconnect automatic pause must NEVER clear pausedByUser
        val afterAutoPause = resolvePauseState(
            currentPhase = manual.phase,
            pausedByUser = manual.pausedByUser,
            pausedForAudioFocus = manual.pausedForAudioFocus,
            automatic = true,
        )
        assertEquals(DuplexPhase.PAUSED, afterAutoPause.phase)
        assertTrue(afterAutoPause.pausedByUser)
        assertFalse(afterAutoPause.pausedForAudioFocus)
        assertFalse(afterAutoPause.shouldStopRuntime)
        assertFalse(
            canAutoResume(
                phase = afterAutoPause.phase,
                pausedByUser = afterAutoPause.pausedByUser,
                pausedForAudioFocus = afterAutoPause.pausedForAudioFocus,
            ),
        )
    }

    @Test
    fun pauseWhileOffIsNoOp() {
        val off = resolvePauseState(
            currentPhase = DuplexPhase.OFF,
            pausedByUser = false,
            pausedForAudioFocus = false,
            automatic = false,
        )
        assertEquals(DuplexPhase.OFF, off.phase)
        assertFalse(off.pausedByUser)
        assertFalse(off.shouldStopRuntime)
        assertFalse(off.shouldAbandonAudioFocus)
    }

    @Test
    fun transientAudioFocusLossRetainsFocusAndResumesOnlyWhenNotPausedByUser() {
        val lossDecision = resolveAudioFocusChange(
            event = AudioFocusEvent.LOSS_TRANSIENT,
            phase = DuplexPhase.SPEAKING,
            pausedByUser = false,
            pausedForAudioFocus = false,
        )
        assertEquals(AudioFocusAction.PAUSE_TRANSIENT, lossDecision.action)
        assertTrue(lossDecision.pausedForAudioFocus)

        val paused = resolvePauseState(
            currentPhase = DuplexPhase.SPEAKING,
            pausedByUser = false,
            pausedForAudioFocus = lossDecision.pausedForAudioFocus,
            automatic = true,
        )
        assertEquals(DuplexPhase.PAUSED, paused.phase)
        assertFalse(paused.pausedByUser)
        assertTrue(paused.pausedForAudioFocus)
        // Must retain audio focus so AUDIOFOCUS_GAIN is still delivered
        assertFalse(paused.shouldAbandonAudioFocus)

        // ON_RESUME / DSH reconnect must NOT steal audio-focus pause prematurely
        assertFalse(
            canAutoResume(
                phase = paused.phase,
                pausedByUser = paused.pausedByUser,
                pausedForAudioFocus = paused.pausedForAudioFocus,
            ),
        )

        // AUDIOFOCUS_GAIN resumes when pausedForAudioFocus && !pausedByUser
        val gainDecision = resolveAudioFocusChange(
            event = AudioFocusEvent.GAIN,
            phase = paused.phase,
            pausedByUser = paused.pausedByUser,
            pausedForAudioFocus = paused.pausedForAudioFocus,
        )
        assertEquals(AudioFocusAction.RESUME, gainDecision.action)
        assertFalse(gainDecision.pausedForAudioFocus)
    }

    @Test
    fun permanentAudioFocusLossSetsPausedByUserAndNeverAutoResumesOnGain() {
        val lossDecision = resolveAudioFocusChange(
            event = AudioFocusEvent.LOSS,
            phase = DuplexPhase.SPEAKING,
            pausedByUser = false,
            pausedForAudioFocus = false,
        )
        assertEquals(AudioFocusAction.PAUSE_PERMANENT, lossDecision.action)
        assertFalse(lossDecision.pausedForAudioFocus)

        val paused = resolvePauseState(
            currentPhase = DuplexPhase.SPEAKING,
            pausedByUser = false,
            pausedForAudioFocus = lossDecision.pausedForAudioFocus,
            automatic = false,
        )
        assertEquals(DuplexPhase.PAUSED, paused.phase)
        assertTrue(paused.pausedByUser)
        assertFalse(paused.pausedForAudioFocus)
        assertTrue(paused.shouldAbandonAudioFocus)

        val gainAfterPermanentLoss = resolveAudioFocusChange(
            event = AudioFocusEvent.GAIN,
            phase = paused.phase,
            pausedByUser = paused.pausedByUser,
            pausedForAudioFocus = paused.pausedForAudioFocus,
        )
        assertEquals(AudioFocusAction.NONE, gainAfterPermanentLoss.action)

        // Even if pausedForAudioFocus were somehow true alongside pausedByUser, GAIN must not resume
        val gainWhenUserAlsoPaused = resolveAudioFocusChange(
            event = AudioFocusEvent.GAIN,
            phase = DuplexPhase.PAUSED,
            pausedByUser = true,
            pausedForAudioFocus = true,
        )
        assertEquals(AudioFocusAction.NONE, gainWhenUserAlsoPaused.action)
    }

    @Test
    fun transientAudioFocusLossIgnoredWhenAlreadyPausedOrOff() {
        val whilePaused = resolveAudioFocusChange(
            event = AudioFocusEvent.LOSS_TRANSIENT,
            phase = DuplexPhase.PAUSED,
            pausedByUser = true,
            pausedForAudioFocus = false,
        )
        assertEquals(AudioFocusAction.NONE, whilePaused.action)
        assertFalse(whilePaused.pausedForAudioFocus)

        val whileOff = resolveAudioFocusChange(
            event = AudioFocusEvent.LOSS_TRANSIENT,
            phase = DuplexPhase.OFF,
            pausedByUser = false,
            pausedForAudioFocus = false,
        )
        assertEquals(AudioFocusAction.NONE, whileOff.action)
    }

    @Test
    fun canAutoResumeOnlyWhenAutoPausedWithoutAudioFocusOrUserPause() {
        assertTrue(canAutoResume(DuplexPhase.PAUSED, pausedByUser = false, pausedForAudioFocus = false))

        assertFalse(canAutoResume(DuplexPhase.PAUSED, pausedByUser = true, pausedForAudioFocus = false))
        assertFalse(canAutoResume(DuplexPhase.PAUSED, pausedByUser = false, pausedForAudioFocus = true))
        assertFalse(canAutoResume(DuplexPhase.PAUSED, pausedByUser = true, pausedForAudioFocus = true))

        assertFalse(canAutoResume(DuplexPhase.OFF, pausedByUser = false, pausedForAudioFocus = false))
        assertFalse(canAutoResume(DuplexPhase.LISTENING, pausedByUser = false, pausedForAudioFocus = false))
        assertFalse(canAutoResume(DuplexPhase.THINKING, pausedByUser = false, pausedForAudioFocus = false))
        assertFalse(canAutoResume(DuplexPhase.SPEAKING, pausedByUser = false, pausedForAudioFocus = false))
    }

    // -------------------------------------------------------------------------
    // 2. Transient SpeechRecognizer error recovery decision
    // -------------------------------------------------------------------------

    @Test
    fun transientSpeechErrorCancelsOnFirstDestroysOnAttempts2To6AndPausesAfter6() {
        val first = resolveTransientSpeechError(1)
        assertEquals(TransientSpeechErrorAction.CANCEL_AND_RETRY, first.action)
        assertEquals(800L, first.delayMs)

        val expectedBackoffs = mapOf(
            2 to 1_500L,
            3 to 2_500L,
            4 to 3_000L,
            5 to 3_000L,
            6 to 3_000L,
        )
        for ((attempt, expectedDelay) in expectedBackoffs) {
            val decision = resolveTransientSpeechError(attempt)
            assertEquals("attempt $attempt", TransientSpeechErrorAction.DESTROY_AND_RETRY, decision.action)
            assertEquals("attempt $attempt", expectedDelay, decision.delayMs)
        }

        val seventh = resolveTransientSpeechError(7)
        assertEquals(TransientSpeechErrorAction.PAUSE_WITH_ERROR, seventh.action)
        assertEquals(0L, seventh.delayMs)

        val nonPositive = resolveTransientSpeechError(0)
        assertEquals(TransientSpeechErrorAction.CANCEL_AND_RETRY, nonPositive.action)
        assertEquals(800L, nonPositive.delayMs)
    }

    // -------------------------------------------------------------------------
    // 3. Mid-turn assistant message speech decision
    // -------------------------------------------------------------------------

    @Test
    fun midTurnSpeechSkipsBlankOrAlreadySpokenFinalKey() {
        val blank = resolveMidTurnSpeechDecision(
            finalAssistantText = "   ",
            finalAssistantKey = "1:0",
            lastSpokenFinalKey = "0:1",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 0L,
            nowMs = 10_000L,
        )
        assertEquals(MidTurnSpeechAction.SKIP, blank.action)
        assertFalse(blank.shouldMarkFinalKeySpoken)

        val alreadySpoken = resolveMidTurnSpeechDecision(
            finalAssistantText = "Previous message.",
            finalAssistantKey = "0:42",
            lastSpokenFinalKey = "0:42",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 0L,
            nowMs = 10_000L,
        )
        assertEquals(MidTurnSpeechAction.SKIP, alreadySpoken.action)
        assertFalse(alreadySpoken.shouldMarkFinalKeySpoken)
    }

    @Test
    fun midTurnSpeechFlushesChunkerTailWhenStreamedTextMatchesFinalText() {
        val flush = resolveMidTurnSpeechDecision(
            finalAssistantText = "  Checking your files now.  ",
            finalAssistantKey = "2:100",
            lastSpokenFinalKey = "0:50",
            lastStreamedLiveText = "Checking your files now.",
            spokeInCurrentTurn = true,
            hasNoPendingSpeech = false,
            lastMidTurnSpeechAtMs = 9_500L,
            nowMs = 10_000L,
        )
        assertEquals(MidTurnSpeechAction.FLUSH_CHUNKER_TAIL, flush.action)
        assertTrue(flush.shouldMarkFinalKeySpoken)

        // When streamed text does NOT match finalAssistantText, skip without marking key so turn/end handles it
        val mismatched = resolveMidTurnSpeechDecision(
            finalAssistantText = "Different final message.",
            finalAssistantKey = "2:101",
            lastSpokenFinalKey = "0:50",
            lastStreamedLiveText = "Opening terminal.",
            spokeInCurrentTurn = true,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 0L,
            nowMs = 10_000L,
        )
        assertEquals(MidTurnSpeechAction.SKIP, mismatched.action)
        assertFalse(mismatched.shouldMarkFinalKeySpoken)
    }

    @Test
    fun midTurnNonStreamedUpdateSpeaksCrispTextOnlyWhenNoPendingSpeechAndCooldownElapsed() {
        assertEquals(8_000L, MID_TURN_SPEECH_COOLDOWN_MS)

        // First mid-turn update (lastMidTurnSpeechAtMs == 0L) with idle TTS -> speaks crisp text
        val first = resolveMidTurnSpeechDecision(
            finalAssistantText = "First sentence. Second sentence. Third sentence.",
            finalAssistantKey = "1:10",
            lastSpokenFinalKey = null,
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 0L,
            nowMs = 10_000L,
        )
        assertEquals(MidTurnSpeechAction.SPEAK_CRISP, first.action)
        assertEquals("First sentence. Second sentence.", first.textToSpeak)
        assertTrue(first.shouldMarkFinalKeySpoken)

        // Within 8s cooldown -> skips speech to prevent pile-up, still marks key spoken
        val withinCooldown = resolveMidTurnSpeechDecision(
            finalAssistantText = "Another intermediate update.",
            finalAssistantKey = "2:20",
            lastSpokenFinalKey = "1:10",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 10_000L,
            nowMs = 17_999L,
        )
        assertEquals(MidTurnSpeechAction.SKIP, withinCooldown.action)
        assertTrue(withinCooldown.shouldMarkFinalKeySpoken)

        // Pending TTS speech -> skips speech even after cooldown, still marks key spoken
        val pendingSpeech = resolveMidTurnSpeechDecision(
            finalAssistantText = "Queued while speaking.",
            finalAssistantKey = "3:30",
            lastSpokenFinalKey = "2:20",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = false,
            lastMidTurnSpeechAtMs = 10_000L,
            nowMs = 20_000L,
        )
        assertEquals(MidTurnSpeechAction.SKIP, pendingSpeech.action)
        assertTrue(pendingSpeech.shouldMarkFinalKeySpoken)

        // At exact 8,000ms boundary with no pending speech -> speaks condensed text
        val afterCooldown = resolveMidTurnSpeechDecision(
            finalAssistantText = "Build passed. All unit tests are green.",
            finalAssistantKey = "4:40",
            lastSpokenFinalKey = "3:30",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 10_000L,
            nowMs = 18_000L,
        )
        assertEquals(MidTurnSpeechAction.SPEAK_CRISP, afterCooldown.action)
        assertEquals("Build passed. All unit tests are green.", afterCooldown.textToSpeak)
        assertTrue(afterCooldown.shouldMarkFinalKeySpoken)
    }

    @Test
    fun midTurnLongMarkdownUpdateUsesConcisePresenter() {
        val longMarkdown = """
            ### Investigation
            - Checked `DshMux.kt` reconnect logic
            - Checked `DuplexVoiceManager.kt` pause state
            ```kotlin
            val x = 1
            ```
        """.trimIndent() + " " + "details ".repeat(35)

        val decision = resolveMidTurnSpeechDecision(
            finalAssistantText = longMarkdown,
            finalAssistantKey = "5:50",
            lastSpokenFinalKey = "4:40",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
            hasNoPendingSpeech = true,
            lastMidTurnSpeechAtMs = 0L,
            nowMs = 30_000L,
        )
        assertEquals(MidTurnSpeechAction.SPEAK_CRISP, decision.action)
        assertTrue(decision.textToSpeak.isNotBlank())
        assertTrue(decision.textToSpeak.length <= 220)
        assertTrue(decision.shouldMarkFinalKeySpoken)
    }

    // -------------------------------------------------------------------------
    // 4. Smart Standby idle-timeout decision
    // -------------------------------------------------------------------------

    @Test
    fun idleListenReturnsToThinkingWhenTurnInProgress() {
        assertEquals(
            IdleListenAction.RETURN_TO_THINKING,
            resolveIdleListenAction(
                turnInProgress = true,
                consecutiveEmptyListens = 0,
                canUseStandby = true,
            ),
        )
        assertEquals(
            IdleListenAction.RETURN_TO_THINKING,
            resolveIdleListenAction(
                turnInProgress = true,
                consecutiveEmptyListens = 3,
                canUseStandby = false,
            ),
        )
    }

    @Test
    fun idleListenEntersSilentStandbyAfterFirstEmptyListenWhenStandbyAvailable() {
        assertEquals(
            IdleListenAction.ENTER_SILENT_STANDBY,
            resolveIdleListenAction(
                turnInProgress = false,
                consecutiveEmptyListens = 1,
                canUseStandby = true,
            ),
        )
        assertEquals(
            IdleListenAction.ENTER_SILENT_STANDBY,
            resolveIdleListenAction(
                turnInProgress = false,
                consecutiveEmptyListens = 4,
                canUseStandby = true,
            ),
        )
    }

    @Test
    fun idleListenRetriesRecognizerWhenStandbyUnavailableOrBeforeFirstEmptyListen() {
        assertEquals(
            IdleListenAction.RETRY_RECOGNIZER,
            resolveIdleListenAction(
                turnInProgress = false,
                consecutiveEmptyListens = 1,
                canUseStandby = false,
            ),
        )
        assertEquals(
            IdleListenAction.RETRY_RECOGNIZER,
            resolveIdleListenAction(
                turnInProgress = false,
                consecutiveEmptyListens = 0,
                canUseStandby = true,
            ),
        )
    }
}
