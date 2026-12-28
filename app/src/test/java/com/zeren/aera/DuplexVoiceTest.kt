package com.zeren.aera

import com.zeren.aera.data.DuplexPhase
import com.zeren.aera.data.SentenceSpeechChunker
import com.zeren.aera.data.duplexPhaseLabel
import com.zeren.aera.data.sanitizeForSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplexVoiceTest {

    @Test
    fun sanitizeStripsMarkdownAndCodeBlocks() {
        val raw = "### Summary\nUse [Aera](https://example.com) with `flag`.\n```kotlin\nval x = 1\n```\n**Done!**"
        val spoken = sanitizeForSpeech(raw)
        assertEquals("Summary Use Aera with flag. code block omitted. Done!", spoken)
    }

    @Test
    fun chunkerEmitsCompletedSentencesIncrementally() {
        val chunker = SentenceSpeechChunker()
        assertTrue(chunker.consume("Hello wor").isEmpty())
        val first = chunker.consume("Hello world. Second ")
        assertEquals(listOf("Hello world."), first)

        // Feeding same text does not repeat
        assertTrue(chunker.consume("Hello world. Second ").isEmpty())

        // Flush emits trailing fragment on turn end
        val tail = chunker.flush()
        assertEquals(listOf("Second"), tail)
        assertTrue(chunker.flush().isEmpty())
    }

    @Test
    fun chunkerIgnoresAbbreviationsAndWaitsForClosedFence() {
        val chunker = SentenceSpeechChunker()
        assertTrue(chunker.consume("See Dr. Smith for ").isEmpty())
        val out = chunker.consume("See Dr. Smith for details! Next")
        assertEquals(listOf("See Dr. Smith for details!"), out)

        chunker.reset()
        // Inside fenced code block, periods/newlines do not split mid-block
        assertTrue(chunker.consume("```sh\necho hi.\n").isEmpty())
        val afterFence = chunker.consume("```sh\necho hi.\n```\nAll done.")
        assertEquals(listOf("code block omitted."), afterFence)
        assertEquals(listOf("All done."), chunker.flush())
    }

    @Test
    fun phaseLabels() {
        assertEquals("Off", duplexPhaseLabel(DuplexPhase.OFF))
        assertEquals("Listening…", duplexPhaseLabel(DuplexPhase.LISTENING))
        assertEquals("Thinking…", duplexPhaseLabel(DuplexPhase.THINKING))
        assertEquals("Speaking…", duplexPhaseLabel(DuplexPhase.SPEAKING))
        assertEquals("Paused", duplexPhaseLabel(DuplexPhase.PAUSED))
    }

    @Test
    fun bargeInDetectorRespectsCooldownSpikesAndHeadsetThreshold() {
        assertEquals(0.0, com.zeren.aera.data.computePcmRms(ShortArray(10)), 0.0001)
        val loud = ShortArray(10) { 16384 }
        assertTrue(com.zeren.aera.data.computePcmRms(loud) > 0.49)

        val detector = com.zeren.aera.data.BargeInDetector(
            speakerThreshold = 0.09,
            headsetThreshold = 0.04,
            requiredFrames = 3,
            cooldownMs = 300L,
        )
        detector.arm(nowMs = 1_000L)

        // Ignored during cooldown even if loud
        assertFalse(detector.onFrame(0.2, nowMs = 1_100L, headsetConnected = false))
        assertFalse(detector.onFrame(0.2, nowMs = 1_200L, headsetConnected = false))

        // Mid energy ignored on speaker, triggers on headset after 3 sustained frames
        assertFalse(detector.onFrame(0.05, nowMs = 1_400L, headsetConnected = false))
        assertFalse(detector.onFrame(0.05, nowMs = 1_420L, headsetConnected = true))
        assertFalse(detector.onFrame(0.05, nowMs = 1_440L, headsetConnected = true))
        assertTrue(detector.onFrame(0.05, nowMs = 1_460L, headsetConnected = true))

        // Brief spike does not trigger
        detector.arm(nowMs = 2_000L)
        assertFalse(detector.onFrame(0.2, nowMs = 2_400L, headsetConnected = false))
        assertFalse(detector.onFrame(0.0, nowMs = 2_420L, headsetConnected = false))
        assertFalse(detector.onFrame(0.0, nowMs = 2_440L, headsetConnected = false))

        // Silent THINKING mode triggers at normal speech RMS without a headset
        val silentDetector = com.zeren.aera.data.BargeInDetector(
            speakerThreshold = 0.22,
            headsetThreshold = 0.08,
            requiredFrames = 18,
            cooldownMs = 300L,
            silentThreshold = 0.045,
            silentRequiredFrames = 4,
        )
        silentDetector.arm(nowMs = 3_000L)
        assertFalse(silentDetector.onFrame(0.055, nowMs = 3_400L, headsetConnected = false, silentMode = true))
        assertFalse(silentDetector.onFrame(0.055, nowMs = 3_420L, headsetConnected = false, silentMode = true))
        assertFalse(silentDetector.onFrame(0.055, nowMs = 3_440L, headsetConnected = false, silentMode = true))
        assertTrue(silentDetector.onFrame(0.055, nowMs = 3_460L, headsetConnected = false, silentMode = true))
    }

    @Test
    fun bargeInDetectorTunedDefaultsTriggerAt9FramesAnd500MsCooldown() {
        val detector = com.zeren.aera.data.BargeInDetector()
        detector.arm(nowMs = 1_000L)

        // Within 500ms cooldown -> ignored
        assertFalse(detector.onFrame(0.15, nowMs = 1_499L, headsetConnected = false))

        // Below 0.11 speaker threshold -> ignored
        assertFalse(detector.onFrame(0.09, nowMs = 1_500L, headsetConnected = false))

        // At 0.11 speaker threshold -> triggers on 9th frame
        for (i in 0 until 8) {
            assertFalse(detector.onFrame(0.11, nowMs = 1_520L + i * 20L, headsetConnected = false))
        }
        assertTrue(detector.onFrame(0.11, nowMs = 1_680L, headsetConnected = false))

        // Silent mode remains 0.045 / 8 frames
        detector.arm(nowMs = 2_000L)
        for (i in 0 until 7) {
            assertFalse(detector.onFrame(0.045, nowMs = 2_500L + i * 20L, headsetConnected = false, silentMode = true))
        }
        assertTrue(detector.onFrame(0.045, nowMs = 2_640L, headsetConnected = false, silentMode = true))

        // Standby mode wakes in 5 frames (100 ms) after 250 ms standby cooldown
        detector.arm(nowMs = 3_000L)
        assertFalse(detector.onFrame(0.06, nowMs = 3_249L, headsetConnected = false, standbyMode = true))
        for (i in 0 until 4) {
            assertFalse(
                detector.onFrame(
                    0.045,
                    nowMs = 3_250L + i * 20L,
                    headsetConnected = false,
                    silentMode = true,
                    standbyMode = true,
                ),
            )
        }
        assertTrue(
            detector.onFrame(
                0.045,
                nowMs = 3_330L,
                headsetConnected = false,
                silentMode = true,
                standbyMode = true,
            ),
        )
    }

    @Test
    fun sanitizeShortensPathsDropsUrlsReplacesDashesAndFormatsVoicePrompt() {
        val raw = "Opened https://example.com/very/long/path and updated C:\\Users\\jyeja\\Harness-Workspace\\index.js plus /home/user/project/App.kt"
        assertEquals("Opened link and updated index.js plus App.kt", sanitizeForSpeech(raw))

        assertEquals("Checking, done.", sanitizeForSpeech("Checking — done."))
        assertEquals("Wait, almost ready.", sanitizeForSpeech("Wait—almost ready."))
        assertEquals("Steps 1, 3 are complete.", sanitizeForSpeech("Steps 1–3 are complete."))

        val hinted = com.zeren.aera.data.formatVoiceTurnPrompt("  open chrome  ")
        assertTrue(hinted.startsWith("open chrome\n"))
        assertTrue(hinted.contains(com.zeren.aera.data.VOICE_STYLE_HINT))
        assertTrue(com.zeren.aera.data.VOICE_STYLE_HINT.contains("never narrate every click"))
        assertEquals("open chrome", com.zeren.aera.data.stripVoiceStyleHint(hinted))
        assertEquals("normal text", com.zeren.aera.data.stripVoiceStyleHint("normal text"))
        assertEquals("open chrome", com.zeren.aera.data.formatVoiceTurnPrompt("open chrome", conciseReplies = false))
        assertEquals("", com.zeren.aera.data.formatVoiceTurnPrompt("   "))
    }

    @Test
    fun needsConciseSpeechSummaryAndSentenceLimiting() {
        assertFalse(com.zeren.aera.data.needsConciseSpeechSummary("Opened Chrome and loaded the page."))
        assertTrue(com.zeren.aera.data.needsConciseSpeechSummary("x".repeat(221)))
        assertTrue(com.zeren.aera.data.needsConciseSpeechSummary("Done.\n```sh\necho ok\n```"))
        assertTrue(com.zeren.aera.data.needsConciseSpeechSummary("Options:\n- First\n- Second"))
        assertTrue(com.zeren.aera.data.needsConciseSpeechSummary("Steps:\n1. Build\n2. Test"))
        assertTrue(com.zeren.aera.data.needsConciseSpeechSummary("| Col |\n|---|\n| Val |"))

        assertEquals(
            "First sentence. Second sentence.",
            com.zeren.aera.data.limitSpeechSentences("First sentence. Second sentence. Third sentence."),
        )
    }

    @Test
    fun desktopIntentOpensComputerViewOnlyWhenNeeded() {
        assertFalse(com.zeren.aera.data.shouldOpenComputerViewForVoice("how is the weather today"))
        assertFalse(com.zeren.aera.data.shouldOpenComputerViewForVoice("explain how git rebase works"))
        assertFalse(com.zeren.aera.data.shouldOpenComputerViewForVoice("tell me a joke"))

        assertTrue(com.zeren.aera.data.shouldOpenComputerViewForVoice("open Chrome in the pc"))
        assertTrue(com.zeren.aera.data.shouldOpenComputerViewForVoice("can you open Google Chrome"))
        assertTrue(com.zeren.aera.data.shouldOpenComputerViewForVoice("show my desktop"))
        assertTrue(com.zeren.aera.data.shouldOpenComputerViewForVoice("click the search button"))

        val cuaLine = listOf(com.zeren.aera.data.ChatLine(role = "tool_call", text = "cua_run_code", callId = "c1"))
        assertTrue(com.zeren.aera.data.isActiveComputerUseTool(cuaLine, sending = true))
        assertFalse(com.zeren.aera.data.isActiveComputerUseTool(cuaLine, sending = false))
        val doneLine = listOf(com.zeren.aera.data.ChatLine(role = "tool_call", text = "cua_run_code", callId = "c1", result = "ok"))
        assertFalse(com.zeren.aera.data.isActiveComputerUseTool(doneLine, sending = true))
        val shellLine = listOf(com.zeren.aera.data.ChatLine(role = "tool_call", text = "shell", callId = "s1"))
        assertFalse(com.zeren.aera.data.isActiveComputerUseTool(shellLine, sending = true))
    }

    @Test
    fun stopCommandCalloutsAndVoiceClamping() {
        assertTrue(com.zeren.aera.data.isVoiceStopCommand("Stop!"))
        assertTrue(com.zeren.aera.data.isVoiceStopCommand("  cancel that  "))
        assertTrue(com.zeren.aera.data.isVoiceStopCommand("never mind"))
        assertFalse(com.zeren.aera.data.isVoiceStopCommand("stop scrolling and click the second link"))
        assertFalse(com.zeren.aera.data.isVoiceStopCommand("search for wireless earbuds instead"))

        assertEquals(
            "Quick check — I need your approval to continue.",
            com.zeren.aera.data.formatNeedsInputCallout("Approval needed"),
        )
        assertEquals(
            "Quick question for you on screen.",
            com.zeren.aera.data.formatNeedsInputCallout("Question waiting"),
        )

        assertEquals(0.75f, com.zeren.aera.data.normalizeVoiceSpeechRate(0.2f), 0.001f)
        assertEquals(1.50f, com.zeren.aera.data.normalizeVoiceSpeechRate(2.5f), 0.001f)
        assertEquals(1.06f, com.zeren.aera.data.normalizeVoiceSpeechRate(Float.NaN), 0.001f)
        assertEquals(0.75f, com.zeren.aera.data.normalizeVoicePitch(0.1f), 0.001f)
        assertEquals(1.25f, com.zeren.aera.data.normalizeVoicePitch(2.0f), 0.001f)
    }

    @Test
    fun wakePhraseFilterIgnoresSideConversations() {
        assertEquals(
            com.zeren.aera.data.BARGE_IN_HANDS_FREE,
            com.zeren.aera.data.normalizeBargeInMode("unknown"),
        )
        assertEquals(
            com.zeren.aera.data.BARGE_IN_WAKE,
            com.zeren.aera.data.normalizeBargeInMode("WAKE"),
        )
        assertEquals(
            com.zeren.aera.data.BARGE_IN_TAP_ONLY,
            com.zeren.aera.data.normalizeBargeInMode("tap"),
        )

        // Side conversation ignored in wake mode
        assertEquals(
            null,
            com.zeren.aera.data.extractAddressedVoiceCommand("did you grab the groceries", "wake"),
        )
        // Wake-word-only utterance ignored
        assertEquals(
            null,
            com.zeren.aera.data.extractAddressedVoiceCommand("Hey Aera!", "wake"),
        )
        // Addressed command stripped cleanly
        assertEquals(
            "click the second link",
            com.zeren.aera.data.extractAddressedVoiceCommand("Hey Aera, click the second link", "wake"),
        )
        // Common STT variant tolerated
        assertEquals(
            "open Chrome",
            com.zeren.aera.data.extractAddressedVoiceCommand("Aria open Chrome", "wake"),
        )
        // Explicit stop phrase always passes in wake mode
        assertEquals(
            "stop",
            com.zeren.aera.data.extractAddressedVoiceCommand("stop", "wake"),
        )
        // Hands-free passes everything through
        assertEquals(
            "click the second link",
            com.zeren.aera.data.extractAddressedVoiceCommand("click the second link", "hands_free"),
        )
    }

    @Test
    fun selfEchoFilterCatchesTtsEchoWhilePreservingStopAndUserCommands() {
        val recent = "I opened Google Chrome and navigated to the settings page for you."
        // Substring echo (>= 6 normalized chars)
        assertTrue(com.zeren.aera.data.isLikelySelfEcho("Google Chrome and navigated", recent))
        // High word overlap with punctuation/case differences
        assertTrue(com.zeren.aera.data.isLikelySelfEcho("Opened Google Chrome, navigated settings!", recent))
        // Explicit stop / cancel commands are NEVER suppressed even if words appeared in TTS
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("stop", "Please say stop if you want me to halt."))
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("cancel", "You can cancel that action anytime."))
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("stop it", "Stop it if needed."))
        // Short single-word replies like "yes" / "next" are allowed
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("yes", "Yes, I finished updating the file."))
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("next", "Next step is to run the build."))
        // Genuine user steering command passes through
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("open terminal and run tests", recent))
        // Blank inputs do not match
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("", recent))
        assertFalse(com.zeren.aera.data.isLikelySelfEcho("hello world", ""))
    }

    @Test
    fun turnEndSpeechPlanHandlesMultiStepTurnsAndNeverRepeatsStaleReplies() {
        // 1. Live text still present at turn/end -> speaks liveText directly.
        val fromLive = com.zeren.aera.data.resolveTurnEndSpeechPlan(
            liveText = "Trailing sentence.",
            finalAssistantText = "Trailing sentence.",
            finalAssistantKey = "2:1",
            lastSpokenFinalKey = "0:9",
            lastStreamedLiveText = "Trailing sentence.",
            spokeInCurrentTurn = false,
        )
        assertEquals("Trailing sentence.", fromLive.effectiveText)
        assertFalse(fromLive.shouldMarkFinalKeySpoken)
        assertTrue(fromLive.allowConciseSummary)

        // 2. Multi-step turn: opener streamed and reset spokeInCurrentTurn=false; final message arrives without streaming.
        val afterReset = com.zeren.aera.data.resolveTurnEndSpeechPlan(
            liveText = "",
            finalAssistantText = "It is 31°C and partly cloudy.",
            finalAssistantKey = "4:200",
            lastSpokenFinalKey = "2:100",
            lastStreamedLiveText = "On it — pulling up Google.",
            spokeInCurrentTurn = false,
        )
        assertEquals("It is 31°C and partly cloudy.", afterReset.effectiveText)
        assertTrue(afterReset.shouldMarkFinalKeySpoken)
        assertTrue(afterReset.allowConciseSummary)

        // 3. Multi-step turn where opener set spokeInCurrentTurn=true and final message arrived in same frame.
        val afterOpenerSameFrame = com.zeren.aera.data.resolveTurnEndSpeechPlan(
            liveText = "",
            finalAssistantText = "It is 31°C and partly cloudy.",
            finalAssistantKey = "4:200",
            lastSpokenFinalKey = "0:50",
            lastStreamedLiveText = "On it — pulling up Google.",
            spokeInCurrentTurn = true,
        )
        assertEquals("It is 31°C and partly cloudy.", afterOpenerSameFrame.effectiveText)
        assertTrue(afterOpenerSameFrame.shouldMarkFinalKeySpoken)
        assertTrue(afterOpenerSameFrame.allowConciseSummary)

        // 4. Single-step turn already streamed and matches lastStreamedLiveText -> do not repeat.
        val alreadyStreamed = com.zeren.aera.data.resolveTurnEndSpeechPlan(
            liveText = "",
            finalAssistantText = "All done.",
            finalAssistantKey = "2:300",
            lastSpokenFinalKey = "0:50",
            lastStreamedLiveText = "All done.",
            spokeInCurrentTurn = true,
        )
        assertEquals("", alreadyStreamed.effectiveText)
        assertFalse(alreadyStreamed.shouldMarkFinalKeySpoken)

        // 5. Silent/tool-only turn with previous turn's assistant key -> never re-speak stale reply.
        val staleKey = com.zeren.aera.data.resolveTurnEndSpeechPlan(
            liveText = "",
            finalAssistantText = "Previous turn answer.",
            finalAssistantKey = "0:50",
            lastSpokenFinalKey = "0:50",
            lastStreamedLiveText = "",
            spokeInCurrentTurn = false,
        )
        assertEquals("", staleKey.effectiveText)
        assertFalse(staleKey.shouldMarkFinalKeySpoken)
    }

    @Test
    fun emptyListenAndTransientSpeechBackoffsStayCapped() {
        assertEquals(400L, com.zeren.aera.data.computeEmptyListenRetryDelayMs(1))
        assertEquals(800L, com.zeren.aera.data.computeEmptyListenRetryDelayMs(2))
        assertEquals(1_600L, com.zeren.aera.data.computeEmptyListenRetryDelayMs(3))
        assertEquals(2_500L, com.zeren.aera.data.computeEmptyListenRetryDelayMs(4))
        assertEquals(2_500L, com.zeren.aera.data.computeEmptyListenRetryDelayMs(25))

        assertEquals(6, com.zeren.aera.data.MAX_TRANSIENT_SPEECH_ERRORS)
        assertEquals(800L, com.zeren.aera.data.computeTransientSpeechErrorRetryDelayMs(1))
        assertEquals(1_500L, com.zeren.aera.data.computeTransientSpeechErrorRetryDelayMs(2))
        assertEquals(2_500L, com.zeren.aera.data.computeTransientSpeechErrorRetryDelayMs(3))
        assertEquals(3_000L, com.zeren.aera.data.computeTransientSpeechErrorRetryDelayMs(4))
        assertEquals(3_000L, com.zeren.aera.data.computeTransientSpeechErrorRetryDelayMs(6))
    }

    @Test
    fun bargeInDetectorAdaptsToSpeakerFloorAndRespectsSensitivity() {
        assertEquals(
            com.zeren.aera.data.BARGE_IN_SENSITIVITY_MEDIUM,
            com.zeren.aera.data.normalizeBargeInSensitivity(null),
        )
        assertEquals(
            com.zeren.aera.data.BARGE_IN_SENSITIVITY_HIGH,
            com.zeren.aera.data.normalizeBargeInSensitivity(" HIGH "),
        )
        assertEquals(
            com.zeren.aera.data.BARGE_IN_SENSITIVITY_LOW,
            com.zeren.aera.data.normalizeBargeInSensitivity("low"),
        )

        // Sensitivity without warm-up baseline scales base threshold cleanly
        val highDetector = com.zeren.aera.data.BargeInDetector(
            speakerThreshold = 0.11,
            requiredFrames = 3,
            cooldownMs = 300L,
        )
        highDetector.arm(nowMs = 1_000L)
        // 0.09 >= 0.11 * 0.78 (0.0858) triggers on high, ignored on medium/low
        assertFalse(highDetector.onFrame(0.09, nowMs = 1_400L, headsetConnected = false, sensitivity = "medium"))
        assertFalse(highDetector.onFrame(0.09, nowMs = 1_420L, headsetConnected = false, sensitivity = "high"))
        assertFalse(highDetector.onFrame(0.09, nowMs = 1_440L, headsetConnected = false, sensitivity = "high"))
        assertTrue(highDetector.onFrame(0.09, nowMs = 1_460L, headsetConnected = false, sensitivity = "high"))

        val lowDetector = com.zeren.aera.data.BargeInDetector(
            speakerThreshold = 0.11,
            requiredFrames = 3,
            cooldownMs = 300L,
        )
        lowDetector.arm(nowMs = 1_000L)
        // 0.12 < 0.11 * 1.30 (0.143) does not trigger on low
        repeat(4) { i ->
            assertFalse(lowDetector.onFrame(0.12, nowMs = 1_400L + i * 20L, headsetConnected = false, sensitivity = "low"))
        }
        // 0.15 >= 0.143 triggers on low
        assertFalse(lowDetector.onFrame(0.15, nowMs = 1_500L, headsetConnected = false, sensitivity = "low"))
        assertFalse(lowDetector.onFrame(0.15, nowMs = 1_520L, headsetConnected = false, sensitivity = "low"))
        assertTrue(lowDetector.onFrame(0.15, nowMs = 1_540L, headsetConnected = false, sensitivity = "low"))

        // Adaptive speaker floor learned during cooldown raises threshold above echo
        val adaptive = com.zeren.aera.data.BargeInDetector(
            speakerThreshold = 0.11,
            requiredFrames = 3,
            cooldownMs = 300L,
        )
        adaptive.arm(nowMs = 2_000L)
        // Feed 5 speaker echo frames at 0.08 during cooldown -> baseline ~0.08 -> medium floor 0.08 * 1.85 = 0.148
        repeat(5) { i ->
            assertFalse(adaptive.onFrame(0.08, nowMs = 2_020L + i * 20L, headsetConnected = false))
        }
        // 0.12 would normally trigger medium (0.11), but is below adaptive floor 0.148
        repeat(4) { i ->
            assertFalse(adaptive.onFrame(0.12, nowMs = 2_400L + i * 20L, headsetConnected = false, sensitivity = "medium"))
        }
        // 0.16 exceeds adaptive floor 0.148 -> triggers
        assertFalse(adaptive.onFrame(0.16, nowMs = 2_500L, headsetConnected = false, sensitivity = "medium"))
        assertFalse(adaptive.onFrame(0.16, nowMs = 2_520L, headsetConnected = false, sensitivity = "medium"))
        assertTrue(adaptive.onFrame(0.16, nowMs = 2_540L, headsetConnected = false, sensitivity = "medium"))

        // Re-arming resets the adaptive baseline
        adaptive.arm(nowMs = 3_000L)
        assertFalse(adaptive.onFrame(0.11, nowMs = 3_400L, headsetConnected = false, sensitivity = "medium"))
        assertFalse(adaptive.onFrame(0.11, nowMs = 3_420L, headsetConnected = false, sensitivity = "medium"))
        assertTrue(adaptive.onFrame(0.11, nowMs = 3_440L, headsetConnected = false, sensitivity = "medium"))
    }
}
