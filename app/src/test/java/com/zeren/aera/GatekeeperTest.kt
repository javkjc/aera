package com.zeren.aera

import com.zeren.aera.data.DEFAULT_GATEKEEPER_MODE
import com.zeren.aera.data.GATEKEEPER_AUTO
import com.zeren.aera.data.GATEKEEPER_OFF
import com.zeren.aera.data.GATEKEEPER_RULES
import com.zeren.aera.data.GatekeeperContext
import com.zeren.aera.data.GatekeeperDecision
import com.zeren.aera.data.LocalGatekeeperAction
import com.zeren.aera.data.RulesGatekeeper
import com.zeren.aera.data.RulesVoicePresenter
import com.zeren.aera.data.VoiceReasoningTier
import com.zeren.aera.data.canAllowLocalAiReply
import com.zeren.aera.data.cleanVoiceFiller
import com.zeren.aera.data.containsTechnicalContent
import com.zeren.aera.data.normalizeGatekeeperMode
import com.zeren.aera.data.resolveTargetEffortForTier
import com.zeren.aera.data.sanitizeForSpeech
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GatekeeperTest {

    private fun voiceContext(
        connected: Boolean = true,
        turnInProgress: Boolean = false,
        computerViewOpen: Boolean = false,
        hasAttachments: Boolean = false,
    ) = GatekeeperContext(
        isVoice = true,
        connected = connected,
        turnInProgress = turnInProgress,
        computerViewOpen = computerViewOpen,
        hasAttachments = hasAttachments,
    )

    private fun typedContext(
        turnInProgress: Boolean = false,
        computerViewOpen: Boolean = false,
        hasAttachments: Boolean = false,
    ) = GatekeeperContext(
        isVoice = false,
        connected = true,
        turnInProgress = turnInProgress,
        computerViewOpen = computerViewOpen,
        hasAttachments = hasAttachments,
    )

    @Test
    fun normalizeGatekeeperModeDefaultsToOffAndRecognizesValidModes() {
        assertEquals(GATEKEEPER_OFF, DEFAULT_GATEKEEPER_MODE)
        assertEquals(GATEKEEPER_OFF, normalizeGatekeeperMode(null))
        assertEquals(GATEKEEPER_OFF, normalizeGatekeeperMode(""))
        assertEquals(GATEKEEPER_OFF, normalizeGatekeeperMode("unknown"))
        assertEquals(GATEKEEPER_OFF, normalizeGatekeeperMode("  OFF "))
        assertEquals(GATEKEEPER_RULES, normalizeGatekeeperMode("rules"))
        assertEquals(GATEKEEPER_RULES, normalizeGatekeeperMode("  RULES "))
        assertEquals(GATEKEEPER_AUTO, normalizeGatekeeperMode("auto"))
        assertEquals(GATEKEEPER_AUTO, normalizeGatekeeperMode("  Auto "))
    }

    @Test
    fun localCommandsAreHandledWithoutSendingToDsh() = runBlocking {
        val stopDecision = RulesGatekeeper.evaluate("Stop!", voiceContext(turnInProgress = true))
        assertEquals(
            GatekeeperDecision.HandleLocal(LocalGatekeeperAction.STOP_TURN, "Stopped"),
            stopDecision,
        )

        val pauseDecision = RulesGatekeeper.evaluateSync("  Pause voice. ", voiceContext())
        assertEquals(
            GatekeeperDecision.HandleLocal(LocalGatekeeperAction.PAUSE_VOICE, "Live voice paused"),
            pauseDecision,
        )

        val muteDecision = RulesGatekeeper.evaluateSync("mute microphone", voiceContext())
        assertEquals(
            GatekeeperDecision.HandleLocal(LocalGatekeeperAction.PAUSE_VOICE, "Live voice paused"),
            muteDecision,
        )

        val openCv = RulesGatekeeper.evaluateSync("Show my screen", voiceContext(computerViewOpen = false))
        assertEquals(
            GatekeeperDecision.HandleLocal(LocalGatekeeperAction.OPEN_COMPUTER_VIEW, "Opened Computer View"),
            openCv,
        )

        val closeCv = RulesGatekeeper.evaluateSync("close computer view", voiceContext(computerViewOpen = true))
        assertEquals(
            GatekeeperDecision.HandleLocal(LocalGatekeeperAction.CLOSE_COMPUTER_VIEW, "Closed Computer View"),
            closeCv,
        )
    }

    @Test
    fun standaloneSocialAndWrapUpRemarksReplyLocallyWithoutSendingToDsh() {
        val forgot = RulesGatekeeper.evaluateSync("I forgot", voiceContext())
        assertTrue(forgot is GatekeeperDecision.ReplyLocally)
        assertEquals(
            "No worries at all, just let me know whenever it comes back to you.",
            (forgot as GatekeeperDecision.ReplyLocally).spokenReply,
        )

        val thanks = RulesGatekeeper.evaluateSync("thanks!", voiceContext())
        assertTrue(thanks is GatekeeperDecision.ReplyLocally)
        assertEquals(
            "Anytime! Let me know if you need anything else.",
            (thanks as GatekeeperDecision.ReplyLocally).spokenReply,
        )

        val allGood = RulesGatekeeper.evaluateSync("all good", voiceContext())
        assertTrue(allGood is GatekeeperDecision.ReplyLocally)
        assertEquals(
            "Sounds good, I'm here whenever you need me.",
            (allGood as GatekeeperDecision.ReplyLocally).spokenReply,
        )

        val thatIsAll = RulesGatekeeper.evaluateSync("That's all.", voiceContext())
        assertTrue(thatIsAll is GatekeeperDecision.ReplyLocally)
        assertEquals(
            "Sounds good, I'm here whenever you need me.",
            (thatIsAll as GatekeeperDecision.ReplyLocally).spokenReply,
        )

        val idleNeverMind = RulesGatekeeper.evaluateSync("never mind", voiceContext(turnInProgress = false))
        assertTrue(idleNeverMind is GatekeeperDecision.ReplyLocally)
        assertEquals(
            "No problem, standing by.",
            (idleNeverMind as GatekeeperDecision.ReplyLocally).spokenReply,
        )

        // Followed by an actual command must NOT trigger ReplyLocally
        assertEquals(
            GatekeeperDecision.PassThrough("thanks, now open Chrome"),
            RulesGatekeeper.evaluateSync("thanks, now open Chrome", voiceContext()),
        )

        // Mid-turn never mind must STILL map to STOP_TURN
        assertEquals(
            GatekeeperDecision.HandleLocal(LocalGatekeeperAction.STOP_TURN, "Stopped"),
            RulesGatekeeper.evaluateSync("never mind", voiceContext(turnInProgress = true)),
        )

        // Typed text and mid-turn social remarks pass through untouched
        assertEquals(
            GatekeeperDecision.PassThrough("thanks"),
            RulesGatekeeper.evaluateSync("thanks", typedContext()),
        )
        assertEquals(
            GatekeeperDecision.PassThrough("thanks"),
            RulesGatekeeper.evaluateSync("thanks", voiceContext(turnInProgress = true)),
        )
    }

    @Test
    fun pureNoiseAndEmptyVoiceInputsAreDropped() {
        assertTrue(RulesGatekeeper.evaluateSync("   ", voiceContext()) is GatekeeperDecision.DropNoise)
        assertTrue(RulesGatekeeper.evaluateSync("...", voiceContext()) is GatekeeperDecision.DropNoise)
        assertTrue(RulesGatekeeper.evaluateSync("a", voiceContext()) is GatekeeperDecision.DropNoise)
        assertTrue(RulesGatekeeper.evaluateSync("uh", voiceContext()) is GatekeeperDecision.DropNoise)
        assertTrue(RulesGatekeeper.evaluateSync("um, uhh... hmm?", voiceContext()) is GatekeeperDecision.DropNoise)
        assertTrue(RulesGatekeeper.evaluateSync("mhm", voiceContext()) is GatekeeperDecision.DropNoise)
    }

    @Test
    fun fillerAndStutterCleaningWorksOnNonTechnicalVoice() {
        assertEquals("check the logs", cleanVoiceFiller("um, check the logs"))
        assertEquals("open the browser", cleanVoiceFiller("like, open the browser"))
        assertEquals("check the logs", cleanVoiceFiller("check uh um the logs"))
        assertEquals("check the logs", cleanVoiceFiller("check the check the logs"))
        assertEquals("the logs", cleanVoiceFiller("the the logs"))

        val cleaned = RulesGatekeeper.evaluateSync("um, check the check the logs", voiceContext())
        assertEquals(
            GatekeeperDecision.CleanAndSend("check the logs", "um, check the check the logs"),
            cleaned,
        )

        val cleanPass = RulesGatekeeper.evaluateSync("check the logs", voiceContext())
        assertEquals(GatekeeperDecision.PassThrough("check the logs"), cleanPass)
    }

    @Test
    fun technicalContentPassesThroughUntouched() {
        assertTrue(containsTechnicalContent("check `Gatekeeper.kt`"))
        assertTrue(containsTechnicalContent("open https://example.com"))
        assertTrue(containsTechnicalContent("edit src/main/App.kt"))
        assertTrue(containsTechnicalContent("open C:\\Users\\me\\file"))
        assertTrue(containsTechnicalContent("check package.json"))
        assertTrue(containsTechnicalContent("run git status --short"))
        assertTrue(containsTechnicalContent("--help"))
        assertTrue(containsTechnicalContent("check line 42"))
        assertFalse(containsTechnicalContent("check the logs please"))

        val cases = listOf(
            "um check src/main/App.kt",
            "uh open https://example.com/test",
            "check `foo` uh please",
            "um run git log --oneline",
            "check port 8080 um",
            "edit config.yml um",
        )
        cases.forEach { raw ->
            assertEquals(
                "Expected PassThrough for $raw",
                GatekeeperDecision.PassThrough(raw),
                RulesGatekeeper.evaluateSync(raw, voiceContext()),
            )
        }
    }

    @Test
    fun attachmentsComputerViewMidTurnAndTypedTextPassThrough() {
        val fillerVoice = "um, check the check the logs"

        assertEquals(
            GatekeeperDecision.PassThrough(fillerVoice),
            RulesGatekeeper.evaluateSync(fillerVoice, voiceContext(hasAttachments = true)),
        )
        assertEquals(
            GatekeeperDecision.PassThrough(fillerVoice),
            RulesGatekeeper.evaluateSync(fillerVoice, voiceContext(computerViewOpen = true)),
        )
        assertEquals(
            GatekeeperDecision.PassThrough(fillerVoice),
            RulesGatekeeper.evaluateSync(fillerVoice, voiceContext(turnInProgress = true)),
        )
        assertEquals(
            GatekeeperDecision.PassThrough("uh"),
            RulesGatekeeper.evaluateSync("uh", voiceContext(turnInProgress = true)),
        )
        assertEquals(
            GatekeeperDecision.PassThrough("um, stop"),
            RulesGatekeeper.evaluateSync("um, stop", typedContext()),
        )
        assertEquals(
            GatekeeperDecision.PassThrough("uh"),
            RulesGatekeeper.evaluateSync("uh", typedContext()),
        )
    }

    @Test
    fun cutoffAndSelfAbortVoiceTurnsAreHeldForClarification() {
        val ellipsis = RulesGatekeeper.evaluateSync("check the logs...", voiceContext())
        assertTrue(ellipsis is GatekeeperDecision.HoldForClarify)

        val unicodeEllipsis = RulesGatekeeper.evaluateSync("open chrome…", voiceContext())
        assertTrue(unicodeEllipsis is GatekeeperDecision.HoldForClarify)

        val waitNo = RulesGatekeeper.evaluateSync("wait no", voiceContext())
        assertTrue(waitNo is GatekeeperDecision.HoldForClarify)

        val trailingScratch = RulesGatekeeper.evaluateSync("open chrome, scratch that", voiceContext())
        assertTrue(trailingScratch is GatekeeperDecision.HoldForClarify)

        val danglingOpen = RulesGatekeeper.evaluateSync("open the uh", voiceContext())
        assertTrue(danglingOpen is GatekeeperDecision.HoldForClarify)

        val danglingCheck = RulesGatekeeper.evaluateSync("check the um", voiceContext())
        assertTrue(danglingCheck is GatekeeperDecision.HoldForClarify)
    }

    @Test
    fun voicePresenterKeepsShortRepliesAndSummarizesLongOrCodeReplies() {
        val shortReply = "Tests **passed** in `App.kt`."
        assertEquals(sanitizeForSpeech(shortReply), RulesVoicePresenter.presentForSpeech(shortReply))

        val codeOnly = "```kotlin\nfun main() { println(\"hi\") }\n```"
        assertEquals("Done. Full details are on screen.", RulesVoicePresenter.presentForSpeech(codeOnly))

        val codeWithIntro = "Updated the config.\n```yaml\nmode: rules\n```"
        assertEquals(
            "Updated the config. Full details are on screen.",
            RulesVoicePresenter.presentForSpeech(codeWithIntro),
        )

        val longReply = buildString {
            append("First sentence finished cleanly. ")
            append("Second sentence explains the fix. ")
            append("Third sentence has much more detail that keeps going on and on. ".repeat(8))
        }
        val presented = RulesVoicePresenter.presentForSpeech(longReply)
        assertEquals(
            "First sentence finished cleanly. Second sentence explains the fix. Full details are on screen.",
            presented,
        )
        assertFalse(presented.contains(".."))
    }

    @Test
    fun voicePresenterFormatsToolProgressCallouts() {
        assertEquals("Running a command…", RulesVoicePresenter.formatToolProgressCallout("run_command"))
        assertEquals("Running a command…", RulesVoicePresenter.formatToolProgressCallout("bash"))
        assertEquals("Checking files…", RulesVoicePresenter.formatToolProgressCallout("grep_search"))
        assertEquals("Checking files…", RulesVoicePresenter.formatToolProgressCallout("view_file"))
        assertEquals("Updating files…", RulesVoicePresenter.formatToolProgressCallout("replace_file_content"))
        assertEquals("Working on the screen…", RulesVoicePresenter.formatToolProgressCallout("cua_run_code"))
        assertEquals("Working on the screen…", RulesVoicePresenter.formatToolProgressCallout("computer_click"))
        assertEquals("Working on the screen…", RulesVoicePresenter.formatToolProgressCallout("browser_open"))
        assertNull(RulesVoicePresenter.formatToolProgressCallout("unknown_tool"))
    }

    @Test
    fun voicePresenterFormatsContextualVoiceAcknowledgements() {
        assertEquals(
            "Okay, opening a new tab in obsidian now.",
            RulesVoicePresenter.formatVoiceAcknowledgement("open a new tab in obsidian"),
        )
        assertEquals(
            "Okay, checking the build logs now.",
            RulesVoicePresenter.formatVoiceAcknowledgement("Can you check the build logs?"),
        )
        assertEquals(
            "Okay, closing chrome now.",
            RulesVoicePresenter.formatVoiceAcknowledgement("Please close chrome!"),
        )
        assertEquals(
            "Got it, working on that.",
            RulesVoicePresenter.formatVoiceAcknowledgement("edit src/main/App.kt"),
        )
        assertEquals(
            "Got it, working on that.",
            RulesVoicePresenter.formatVoiceAcknowledgement("What is the weather?"),
        )
    }

    @Test
    fun resolveTargetEffortForTierMapsFastDeepAndDefaultCaseInsensitively() {
        assertNull(resolveTargetEffortForTier(VoiceReasoningTier.DEFAULT, listOf("off", "low", "medium", "high")))

        assertEquals(
            "low",
            resolveTargetEffortForTier(VoiceReasoningTier.FAST, listOf("off", "low", "medium", "high")),
        )
        assertEquals(
            "Off",
            resolveTargetEffortForTier(VoiceReasoningTier.FAST, listOf("Off", "Medium", "High")),
        )
        assertEquals(
            "none",
            resolveTargetEffortForTier(VoiceReasoningTier.FAST, listOf("none", "medium", "high")),
        )
        assertEquals(
            "minimal",
            resolveTargetEffortForTier(VoiceReasoningTier.FAST, listOf("minimal", "medium")),
        )
        assertNull(resolveTargetEffortForTier(VoiceReasoningTier.FAST, listOf("medium", "high")))

        assertEquals(
            "high",
            resolveTargetEffortForTier(VoiceReasoningTier.DEEP, listOf("low", "medium", "high")),
        )
        assertEquals(
            "Medium",
            resolveTargetEffortForTier(VoiceReasoningTier.DEEP, listOf("low", "Medium")),
        )
        assertNull(resolveTargetEffortForTier(VoiceReasoningTier.DEEP, listOf("low", "off")))
    }

    @Test
    fun canAllowLocalAiReplyEnforcesGuardrailsAndAllowsGeneralQa() {
        val idleVoice = voiceContext()

        assertTrue(canAllowLocalAiReply("who sang Two Princes?", idleVoice))
        assertTrue(canAllowLocalAiReply("what is fifteen percent of eighty", idleVoice))
        assertTrue(canAllowLocalAiReply("what is the capital of Japan?", idleVoice))

        assertFalse(canAllowLocalAiReply("who sang Two Princes?", voiceContext(computerViewOpen = true)))
        assertFalse(canAllowLocalAiReply("who sang Two Princes?", voiceContext(turnInProgress = true)))
        assertFalse(canAllowLocalAiReply("who sang Two Princes?", voiceContext(hasAttachments = true)))
        assertFalse(canAllowLocalAiReply("who sang Two Princes?", typedContext()))

        assertFalse(canAllowLocalAiReply("what is the weather today", idleVoice))
        assertFalse(canAllowLocalAiReply("what time is it", idleVoice))
        assertFalse(canAllowLocalAiReply("open chrome and check tabs", idleVoice))
        assertFalse(canAllowLocalAiReply("check the code in App.kt", idleVoice))
        assertFalse(canAllowLocalAiReply("push the git commit", idleVoice))
        assertFalse(canAllowLocalAiReply("what did we talk about earlier", idleVoice))
        assertFalse(canAllowLocalAiReply("explain that again", idleVoice))
        // Digits are treated as technical content by containsTechnicalContent(...)
        assertFalse(canAllowLocalAiReply("check line 42", idleVoice))
    }
}
