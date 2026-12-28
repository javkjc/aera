package com.zeren.aera

import com.zeren.aera.data.GATEKEEPER_AUTO
import com.zeren.aera.data.GATEKEEPER_RULES
import com.zeren.aera.data.GatekeeperContext
import com.zeren.aera.data.GatekeeperDecision
import com.zeren.aera.data.ModelGatekeeperLabel
import com.zeren.aera.data.RulesGatekeeper
import com.zeren.aera.data.VoiceReasoningTier
import com.zeren.aera.data.buildGatekeeperClassificationPrompt
import com.zeren.aera.data.buildSpeechSummaryPrompt
import com.zeren.aera.data.evaluateVoiceWithModel
import com.zeren.aera.data.normalizeSpokenSummary
import com.zeren.aera.data.parseGatekeeperModelLabel
import com.zeren.aera.data.parseGatekeeperModelResult
import com.zeren.aera.data.shouldTryGatekeeperModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceModelRuntimeTest {

    @Test
    fun parseGatekeeperModelLabelHandlesExactLowercaseWhitespacePunctuationAndDrop() {
        assertEquals(ModelGatekeeperLabel.SEND, parseGatekeeperModelLabel("SEND"))
        assertEquals(ModelGatekeeperLabel.SEND, parseGatekeeperModelLabel("  send \n"))
        assertEquals(ModelGatekeeperLabel.SEND, parseGatekeeperModelLabel("Send."))

        assertEquals(ModelGatekeeperLabel.DROP_NOISE, parseGatekeeperModelLabel("DROP_NOISE"))
        assertEquals(ModelGatekeeperLabel.DROP_NOISE, parseGatekeeperModelLabel("  drop_noise!  "))
        assertEquals(ModelGatekeeperLabel.DROP_NOISE, parseGatekeeperModelLabel("DROP"))
        assertEquals(ModelGatekeeperLabel.DROP_NOISE, parseGatekeeperModelLabel("\n  drop,\nsecond line"))

        assertEquals(ModelGatekeeperLabel.CLARIFY, parseGatekeeperModelLabel("CLARIFY"))
        assertEquals(ModelGatekeeperLabel.CLARIFY, parseGatekeeperModelLabel("clarify:"))
    }

    @Test
    fun parseGatekeeperModelLabelFailsOpenOnBlankOrUnrecognizedOutput() {
        assertNull(parseGatekeeperModelLabel(null))
        assertNull(parseGatekeeperModelLabel(""))
        assertNull(parseGatekeeperModelLabel("   \n\t  "))
        assertNull(parseGatekeeperModelLabel("MAYBE"))
        assertNull(parseGatekeeperModelLabel("I think you should SEND"))
        assertNull(parseGatekeeperModelLabel("..."))
    }

    @Test
    fun buildGatekeeperClassificationPromptIncludesStrictLabelsAndTranscript() {
        val prompt = buildGatekeeperClassificationPrompt("  check the test status  ")
        assertTrue(prompt.contains("SEND"))
        assertTrue(prompt.contains("DROP_NOISE"))
        assertTrue(prompt.contains("CLARIFY"))
        assertTrue(prompt.contains("check the test status"))
        assertFalse(prompt.contains("Active desktop app:"))

        val longUtterance = "x".repeat(1_500) + "SHOULD_NOT_APPEAR"
        val clippedPrompt = buildGatekeeperClassificationPrompt(longUtterance)
        assertFalse(clippedPrompt.contains("SHOULD_NOT_APPEAR"))
    }

    @Test
    fun buildSpeechSummaryPromptTruncatesInputAt3000Chars() {
        val body = "a".repeat(3_000) + "TRUNCATED_TAIL"
        val prompt = buildSpeechSummaryPrompt(body)
        assertFalse(prompt.contains("TRUNCATED_TAIL"))
        assertTrue(prompt.contains("1 to 2 short spoken sentences"))
        assertTrue(prompt.contains("180 characters"))
        assertTrue(prompt.contains("numbers, prices, and names"))
        assertTrue(prompt.contains("no filler preamble"))
        assertTrue(prompt.contains("a".repeat(3_000)))
    }

    @Test
    fun normalizeSpokenSummaryHandlesBlankMarkdownSuffixDeduplicationAndLengthLimit() {
        assertNull(normalizeSpokenSummary(null))
        assertNull(normalizeSpokenSummary(""))
        assertNull(normalizeSpokenSummary("   \n "))

        assertEquals(
            "Updated App.kt and all tests passed. Full details are on screen.",
            normalizeSpokenSummary("  Updated **App.kt** and all tests passed.  "),
        )

        assertEquals(
            "Updated the config. Full details are on screen.",
            normalizeSpokenSummary("Updated the config. Full details are on screen."),
        )

        assertEquals(
            "Build finished, check logs on screen.",
            normalizeSpokenSummary("Build finished, check logs on screen."),
        )

        val exactLimit = "a".repeat(360)
        assertEquals("$exactLimit Full details are on screen.", normalizeSpokenSummary(exactLimit))

        val tooLong = "a".repeat(361)
        assertNull(normalizeSpokenSummary(tooLong))
    }

    @Test
    fun parseGatekeeperModelResultExtractsCorrectedTranscriptForAsrMishears() {
        val result = com.zeren.aera.data.parseGatekeeperModelResult("SEND: close paint")
        assertEquals(ModelGatekeeperLabel.SEND, result?.label)
        assertEquals("close paint", result?.correctedText)

        val quoted = com.zeren.aera.data.parseGatekeeperModelResult("send: \"open Obsidian\"")
        assertEquals(ModelGatekeeperLabel.SEND, quoted?.label)
        assertEquals("open Obsidian", quoted?.correctedText)

        val drop = com.zeren.aera.data.parseGatekeeperModelResult("DROP_NOISE")
        assertEquals(ModelGatekeeperLabel.DROP_NOISE, drop?.label)
        assertNull(drop?.correctedText)

        val prompt = buildGatekeeperClassificationPrompt("clothespin", activeAppHint = "Paint")
        assertTrue(prompt.contains("Active desktop app: Paint"))
        assertTrue(prompt.contains("close paint"))
    }

    @Test
    fun evaluateVoiceRunsModelWhenComputerViewOpenAndIncludesActiveAppHint() = runBlocking {
        val ctx = GatekeeperContext(
            isVoice = true,
            connected = true,
            turnInProgress = false,
            computerViewOpen = true,
            hasAttachments = false,
        )
        val rulesDecision = RulesGatekeeper.evaluateSync("clothespin", ctx)
        assertTrue(shouldTryGatekeeperModel(GATEKEEPER_AUTO, rulesDecision, ctx, "clothespin"))
        assertFalse(shouldTryGatekeeperModel(GATEKEEPER_RULES, rulesDecision, ctx, "clothespin"))
        assertFalse(
            shouldTryGatekeeperModel(
                GATEKEEPER_AUTO,
                rulesDecision,
                ctx.copy(turnInProgress = true),
                "clothespin",
            ),
        )
        assertFalse(
            shouldTryGatekeeperModel(
                GATEKEEPER_AUTO,
                rulesDecision,
                ctx.copy(hasAttachments = true),
                "clothespin",
            ),
        )

        var capturedPrompt: String? = null
        val decision = evaluateVoiceWithModel(
            heard = "clothespin",
            context = ctx,
            mode = GATEKEEPER_AUTO,
            activeAppHint = "Paint",
        ) { prompt, _ ->
            capturedPrompt = prompt
            "SEND: close paint"
        }
        assertTrue(capturedPrompt?.contains("Active desktop app: Paint") == true)
        assertEquals(GatekeeperDecision.CleanAndSend("close paint", "clothespin"), decision)
    }

    @Test
    fun localModelDownloadRejectsPublicCleartextHttpAndEnforcesSizeCap() {
        assertEquals(2L * 1024L * 1024L * 1024L, com.zeren.aera.data.LocalModelStore.MAX_MODEL_DOWNLOAD_BYTES)
        val dir = java.nio.file.Files.createTempDirectory("model-dl-test").toFile()
        try {
            val target = java.io.File(dir, "local-gatekeeper.litertlm")
            val publicHttpError = runCatching {
                com.zeren.aera.data.LocalModelStore.downloadToFile(
                    target = target,
                    url = "http://models.example.com/gemma.litertlm",
                )
            }.exceptionOrNull()
            assertTrue(publicHttpError is java.io.IOException)
            assertTrue(publicHttpError?.message?.contains("https://") == true)

            val badSchemeError = runCatching {
                com.zeren.aera.data.LocalModelStore.downloadToFile(
                    target = target,
                    url = "ftp://models.example.com/gemma.litertlm",
                )
            }.exceptionOrNull()
            assertTrue(badSchemeError is java.io.IOException)

            // Verify Content-Length cap and streaming cap against a local loopback HTTP server
            java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
                val thread = Thread {
                    // Request 1: oversized Content-Length header
                    runCatching {
                        server.accept().use { sock ->
                            val reader = sock.getInputStream().bufferedReader()
                            while (reader.readLine()?.isNotEmpty() == true) { }
                            val headers = "HTTP/1.1 200 OK\r\nContent-Length: 4096\r\nConnection: close\r\n\r\n"
                            sock.getOutputStream().write(headers.toByteArray())
                            sock.getOutputStream().write(ByteArray(4096))
                            sock.getOutputStream().flush()
                        }
                    }
                    // Request 2: no Content-Length, streaming exceeds cap
                    runCatching {
                        server.accept().use { sock ->
                            val reader = sock.getInputStream().bufferedReader()
                            while (reader.readLine()?.isNotEmpty() == true) { }
                            val headers = "HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n"
                            sock.getOutputStream().write(headers.toByteArray())
                            sock.getOutputStream().write(ByteArray(2048))
                            sock.getOutputStream().flush()
                        }
                    }
                }.apply { isDaemon = true; start() }

                val url = "http://127.0.0.1:${server.localPort}/model.litertlm"
                val headerCapErr = runCatching {
                    com.zeren.aera.data.LocalModelStore.downloadToFile(target, url, maxBytes = 1500L)
                }.exceptionOrNull()
                assertTrue(headerCapErr is java.io.IOException)
                assertTrue(headerCapErr?.message?.contains("exceeds maximum allowed size") == true)
                assertFalse(java.io.File(dir, "local-gatekeeper.litertlm.tmp").exists())

                val streamCapErr = runCatching {
                    com.zeren.aera.data.LocalModelStore.downloadToFile(target, url, maxBytes = 1500L)
                }.exceptionOrNull()
                assertTrue(streamCapErr is java.io.IOException)
                assertTrue(streamCapErr?.message?.contains("exceeds maximum allowed size") == true)
                assertFalse(java.io.File(dir, "local-gatekeeper.litertlm.tmp").exists())

                thread.join(2_000)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun parseGatekeeperModelResultHandlesThreeTierLabelsAndReplyLimits() {
        val reply = parseGatekeeperModelResult("REPLY: \"Spin Doctors **sang** Two Princes.\"")
        assertEquals(ModelGatekeeperLabel.REPLY, reply?.label)
        assertEquals("Spin Doctors sang Two Princes.", reply?.localReply)
        assertNull(reply?.correctedText)

        assertNull(parseGatekeeperModelResult("REPLY:   "))
        assertNull(parseGatekeeperModelResult("REPLY"))
        assertNull(parseGatekeeperModelResult("REPLY: ${"a".repeat(221)}"))

        val fast = parseGatekeeperModelResult("SEND_FAST: close paint")
        assertEquals(ModelGatekeeperLabel.SEND_FAST, fast?.label)
        assertEquals("close paint", fast?.correctedText)

        val deep = parseGatekeeperModelResult("SEND_DEEP: \"design the new auth architecture\"")
        assertEquals(ModelGatekeeperLabel.SEND_DEEP, deep?.label)
        assertEquals("design the new auth architecture", deep?.correctedText)

        val legacy = parseGatekeeperModelResult("SEND: open Chrome")
        assertEquals(ModelGatekeeperLabel.SEND, legacy?.label)
        assertEquals("open Chrome", legacy?.correctedText)

        assertEquals(ModelGatekeeperLabel.SEND_FAST, parseGatekeeperModelLabel("SEND_FAST"))
        assertEquals(ModelGatekeeperLabel.SEND_DEEP, parseGatekeeperModelLabel("send_deep:"))
        assertEquals(ModelGatekeeperLabel.REPLY, parseGatekeeperModelLabel("reply: hi"))
    }

    @Test
    fun evaluateVoiceWithModelAllowsGuardedLocalReplyAndRefusesUnsafeReply() = runBlocking {
        val idleCtx = GatekeeperContext(
            isVoice = true,
            connected = true,
            turnInProgress = false,
            computerViewOpen = false,
            hasAttachments = false,
        )

        var promptWhenAllowed: String? = null
        val localDecision = evaluateVoiceWithModel(
            heard = "who sang Two Princes?",
            context = idleCtx,
            mode = GATEKEEPER_AUTO,
        ) { prompt, _ ->
            promptWhenAllowed = prompt
            "REPLY: Spin Doctors released Two Princes in 1991."
        }
        assertTrue(promptWhenAllowed?.contains("REPLY:") == true)
        assertEquals(
            GatekeeperDecision.ReplyLocally(
                spokenReply = "Spin Doctors released Two Princes in 1991.",
                feedback = "Answered locally (Nano)",
                originalTranscript = "who sang Two Princes?",
            ),
            localDecision,
        )

        // Computer View open -> REPLY not offered and model REPLY output is refused
        var promptWhenCvOpen: String? = null
        val cvDecision = evaluateVoiceWithModel(
            heard = "who sang Two Princes?",
            context = idleCtx.copy(computerViewOpen = true),
            mode = GATEKEEPER_AUTO,
        ) { prompt, _ ->
            promptWhenCvOpen = prompt
            "REPLY: Spin Doctors."
        }
        assertFalse(promptWhenCvOpen?.contains("REPLY:") == true)
        assertEquals(GatekeeperDecision.PassThrough("who sang Two Princes?", VoiceReasoningTier.DEFAULT), cvDecision)

        // Live-data / PC utterance -> REPLY refused even if model outputs REPLY:
        val weatherDecision = evaluateVoiceWithModel(
            heard = "what is the weather in Singapore",
            context = idleCtx,
            mode = GATEKEEPER_AUTO,
        ) { _, _ -> "REPLY: Probably sunny." }
        assertEquals(
            GatekeeperDecision.PassThrough("what is the weather in Singapore", VoiceReasoningTier.DEFAULT),
            weatherDecision,
        )

        val chromeDecision = evaluateVoiceWithModel(
            heard = "open Chrome",
            context = idleCtx,
            mode = GATEKEEPER_AUTO,
        ) { _, _ -> "REPLY: Opening Chrome." }
        assertEquals(
            GatekeeperDecision.PassThrough("open Chrome", VoiceReasoningTier.DEFAULT),
            chromeDecision,
        )
    }

    @Test
    fun evaluateVoiceWithModelRoutesFastAndDeepTiersWithAndWithoutCorrection() = runBlocking {
        val ctx = GatekeeperContext(
            isVoice = true,
            connected = true,
            turnInProgress = false,
            computerViewOpen = false,
            hasAttachments = false,
        )

        val fastCorrected = evaluateVoiceWithModel(
            heard = "clothespin",
            context = ctx,
            mode = GATEKEEPER_AUTO,
        ) { _, _ -> "SEND_FAST: close paint" }
        assertEquals(
            GatekeeperDecision.CleanAndSend("close paint", "clothespin", VoiceReasoningTier.FAST),
            fastCorrected,
        )

        val deepText = "design a zero-downtime migration for the postgres ledger"
        val deepPass = evaluateVoiceWithModel(
            heard = deepText,
            context = ctx,
            mode = GATEKEEPER_AUTO,
        ) { _, _ -> "SEND_DEEP: $deepText" }
        assertEquals(
            GatekeeperDecision.PassThrough(deepText, VoiceReasoningTier.DEEP),
            deepPass,
        )
    }
}
