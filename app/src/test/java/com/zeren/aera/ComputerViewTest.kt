package com.zeren.aera

import com.zeren.aera.data.ComputerViewDefaults
import com.zeren.aera.data.ComputerViewEvent
import com.zeren.aera.data.DesktopInput
import com.zeren.aera.data.computeFitContentRect
import com.zeren.aera.data.encodeDesktopInput
import com.zeren.aera.data.formatDesktopFrameAge
import com.zeren.aera.data.mapTapToDesktopFraction
import com.zeren.aera.data.parseComputerViewLine
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ComputerViewTest {

    @Test
    fun parseFrameWithPointer() {
        val sampleBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val b64 = Base64.getEncoder().encodeToString(sampleBytes)
        val line = """{"kind":"frame","data":"$b64","mediaType":"image/jpeg","app":"The whole desktop","at":1700000000123,"pointer":{"fx":0.25,"fy":0.75}}"""

        val event = parseComputerViewLine(line, receivedAtMs = 1700000000500)
        assertTrue(event is ComputerViewEvent.Frame)
        val frame = (event as ComputerViewEvent.Frame).frame
        assertArrayEquals(sampleBytes, frame.jpegBytes)
        assertEquals("The whole desktop", frame.app)
        assertEquals(1700000000123L, frame.sentAtMs)
        assertEquals(1700000000500L, frame.receivedAtMs)
        assertEquals(0.25f, frame.pointerFx!!, 0.0001f)
        assertEquals(0.75f, frame.pointerFy!!, 0.0001f)
    }

    @Test
    fun parseFrameWithoutPointerAndMalformedLines() {
        val b64 = Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))
        val frame = (parseComputerViewLine("""{"kind":"frame","data":"$b64"}""", 42L) as ComputerViewEvent.Frame).frame
        assertNull(frame.pointerFx)
        assertNull(frame.pointerFy)
        assertEquals("The whole desktop", frame.app)

        assertNull(parseComputerViewLine("", 42L))
        assertNull(parseComputerViewLine("not json", 42L))
        assertNull(parseComputerViewLine("""{"kind":"frame","data":"!!!invalid!!!"}""", 42L))
        assertNull(parseComputerViewLine("""{"kind":"unknown"}""", 42L))
    }

    @Test
    fun parseErrorLine() {
        val nonFatal = parseComputerViewLine("""{"kind":"error","reason":"slow frame"}""", 1L) as ComputerViewEvent.Error
        assertEquals("slow frame", nonFatal.reason)
        assertFalse(nonFatal.fatal)

        val fatal = parseComputerViewLine("""{"kind":"error","reason":"boom","fatal":true}""", 1L) as ComputerViewEvent.Error
        assertEquals("boom", fatal.reason)
        assertTrue(fatal.fatal)
    }

    @Test
    fun fitContentRectAndTapMappingRejectsLetterbox() {
        // 16:9 image inside a tall 1000x1000 container -> drawn 1000x562.5 centered vertically
        val rect = computeFitContentRect(1000f, 1000f, 1920f, 1080f)
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(1000f, rect.width, 0.01f)
        assertEquals(562.5f, rect.height, 0.01f)
        assertEquals(218.75f, rect.top, 0.01f)

        // Tap inside top letterbox -> ignored
        assertNull(mapTapToDesktopFraction(500f, 100f, rect))
        // Tap inside bottom letterbox -> ignored
        assertNull(mapTapToDesktopFraction(500f, 900f, rect))
        // Center tap -> (0.5, 0.5)
        val center = mapTapToDesktopFraction(500f, 500f, rect)
        assertNotNull(center)
        assertEquals(0.5f, center!!.first, 0.001f)
        assertEquals(0.5f, center.second, 0.001f)
    }

    @Test
    fun encodeDesktopInputValidatesFields() {
        val tap = encodeDesktopInput(DesktopInput.Tap(0.42f, 1.5f))
        assertEquals("tap", tap["kind"]!!.jsonPrimitive.content)
        assertEquals(0.42, tap["fx"]!!.jsonPrimitive.double, 0.001)
        assertEquals(1.0, tap["fy"]!!.jsonPrimitive.double, 0.001)

        val text = encodeDesktopInput(DesktopInput.Text("hi"))
        assertEquals("text", text["kind"]!!.jsonPrimitive.content)
        assertEquals("hi", text["text"]!!.jsonPrimitive.content)

        val key = encodeDesktopInput(DesktopInput.Key("ENTER"))
        assertEquals("key", key["kind"]!!.jsonPrimitive.content)
        assertEquals("enter", key["key"]!!.jsonPrimitive.content)

        val bs = encodeDesktopInput(DesktopInput.Backspaces(3))
        assertEquals("backspaces", bs["kind"]!!.jsonPrimitive.content)
        assertEquals(3, bs["count"]!!.jsonPrimitive.int)
    }

    @Test(expected = IllegalArgumentException::class)
    fun encodeDesktopInputRejectsUnsupportedKey() {
        encodeDesktopInput(DesktopInput.Key("ctrl+alt+del"))
    }

    @Test
    fun formatAge() {
        assertEquals("—", formatDesktopFrameAge(null))
        assertEquals("0 ms", formatDesktopFrameAge(0))
        assertEquals("450 ms", formatDesktopFrameAge(450))
        assertEquals("1.4 s", formatDesktopFrameAge(1420))
        assertEquals("12 s", formatDesktopFrameAge(12400))
    }

    @Test
    fun zoomedAndPannedTapMapping() {
        // Container 1000x500 with 2:1 image -> fit rect fills 1000x500 exactly
        val (cx, cy) = com.zeren.aera.data.clampDesktopPan(999f, -999f, zoom = 2f, containerWidth = 1000f, containerHeight = 500f)
        assertEquals(500f, cx, 0.01f)
        assertEquals(-250f, cy, 0.01f)

        // At 1x zoom, pan resets to (0, 0)
        val (zx, zy) = com.zeren.aera.data.clampDesktopPan(100f, 50f, zoom = 1f, containerWidth = 1000f, containerHeight = 500f)
        assertEquals(0f, zx, 0.01f)
        assertEquals(0f, zy, 0.01f)

        // At 2x zoom centered (pan=0,0), tapping screen (750, 375) is +250,+125 from center -> unzoomed (625, 312.5) -> (0.625, 0.625)
        val zoomed = com.zeren.aera.data.mapZoomedTapToDesktopFraction(
            tapX = 750f,
            tapY = 375f,
            containerWidth = 1000f,
            containerHeight = 500f,
            imageWidth = 1000f,
            imageHeight = 500f,
            zoom = 2f,
            panX = 0f,
            panY = 0f,
        )
        assertNotNull(zoomed)
        assertEquals(0.625f, zoomed!!.first, 0.001f)
        assertEquals(0.625f, zoomed.second, 0.001f)

        // With panX = +200 (image shifted right by 200px), tapping screen (700, 250) hits center (0.5, 0.5)
        val panned = com.zeren.aera.data.mapZoomedTapToDesktopFraction(
            tapX = 700f,
            tapY = 250f,
            containerWidth = 1000f,
            containerHeight = 500f,
            imageWidth = 1000f,
            imageHeight = 500f,
            zoom = 2f,
            panX = 200f,
            panY = 0f,
        )
        assertNotNull(panned)
        assertEquals(0.5f, panned!!.first, 0.001f)
        assertEquals(0.5f, panned.second, 0.001f)
    }

    @Test
    fun selectFrameMsUsesFastCadenceForLiveAndComputerUse() {
        assertEquals(
            ComputerViewDefaults.CONTROL_FRAME_MS,
            com.zeren.aera.data.selectComputerViewFrameMs(
                takenOver = true,
                liveActive = false,
                computerUseActive = false,
            ),
        )
        assertEquals(
            ComputerViewDefaults.ACTIVE_WATCH_FRAME_MS,
            com.zeren.aera.data.selectComputerViewFrameMs(
                takenOver = false,
                liveActive = true,
                computerUseActive = false,
            ),
        )
        assertEquals(
            ComputerViewDefaults.ACTIVE_WATCH_FRAME_MS,
            com.zeren.aera.data.selectComputerViewFrameMs(
                takenOver = false,
                liveActive = false,
                computerUseActive = true,
            ),
        )
        assertEquals(
            ComputerViewDefaults.PREVIEW_FRAME_MS,
            com.zeren.aera.data.selectComputerViewFrameMs(
                takenOver = false,
                liveActive = false,
                computerUseActive = false,
            ),
        )
    }

    @Test
    fun streamReconnectBackoffAndFatalStatusCheck() {
        assertEquals(5, ComputerViewDefaults.MAX_STREAM_RECONNECT_ATTEMPTS)
        assertEquals(1_000L, com.zeren.aera.data.computeComputerViewReconnectDelayMs(1))
        assertEquals(2_000L, com.zeren.aera.data.computeComputerViewReconnectDelayMs(2))
        assertEquals(4_000L, com.zeren.aera.data.computeComputerViewReconnectDelayMs(3))
        assertEquals(5_000L, com.zeren.aera.data.computeComputerViewReconnectDelayMs(4))
        assertEquals(5_000L, com.zeren.aera.data.computeComputerViewReconnectDelayMs(5))

        assertTrue(com.zeren.aera.data.isFatalComputerViewHttpStatus(401))
        assertTrue(com.zeren.aera.data.isFatalComputerViewHttpStatus(404))
        assertFalse(com.zeren.aera.data.isFatalComputerViewHttpStatus(500))
        assertFalse(com.zeren.aera.data.isFatalComputerViewHttpStatus(502))
        assertFalse(com.zeren.aera.data.isFatalComputerViewHttpStatus(503))
    }

    @Test
    fun refreshRatePresetsAdjustFrameIntervals() {
        assertEquals(
            com.zeren.aera.data.CV_REFRESH_BALANCED,
            com.zeren.aera.data.normalizeComputerViewRefreshPreset(null),
        )
        assertEquals(
            com.zeren.aera.data.CV_REFRESH_BALANCED,
            com.zeren.aera.data.normalizeComputerViewRefreshPreset("bogus"),
        )
        assertEquals(
            com.zeren.aera.data.CV_REFRESH_SMOOTH,
            com.zeren.aera.data.normalizeComputerViewRefreshPreset(" SMOOTH "),
        )
        assertEquals(
            com.zeren.aera.data.CV_REFRESH_SAVER,
            com.zeren.aera.data.normalizeComputerViewRefreshPreset("Saver"),
        )

        // Smooth (~6 fps)
        assertEquals(160, com.zeren.aera.data.selectComputerViewFrameMs(true, false, false, "smooth"))
        assertEquals(180, com.zeren.aera.data.selectComputerViewFrameMs(false, true, false, "smooth"))
        assertEquals(180, com.zeren.aera.data.selectComputerViewFrameMs(false, false, true, "smooth"))
        assertEquals(600, com.zeren.aera.data.selectComputerViewFrameMs(false, false, false, "smooth"))

        // Balanced (~3 fps, matches defaults)
        assertEquals(320, com.zeren.aera.data.selectComputerViewFrameMs(true, false, false, "balanced"))
        assertEquals(360, com.zeren.aera.data.selectComputerViewFrameMs(false, true, false, "balanced"))
        assertEquals(850, com.zeren.aera.data.selectComputerViewFrameMs(false, false, false, "balanced"))

        // Data saver
        assertEquals(500, com.zeren.aera.data.selectComputerViewFrameMs(true, false, false, "saver"))
        assertEquals(850, com.zeren.aera.data.selectComputerViewFrameMs(false, true, false, "saver"))
        assertEquals(850, com.zeren.aera.data.selectComputerViewFrameMs(false, false, true, "saver"))
        assertEquals(1400, com.zeren.aera.data.selectComputerViewFrameMs(false, false, false, "saver"))
    }

    @Test
    fun computeComputerViewFpsHandlesRollingWindowAndShortWindows() {
        assertNull(com.zeren.aera.data.computeComputerViewFps(emptyList()))
        assertNull(com.zeren.aera.data.computeComputerViewFps(listOf(1_000L)))
        assertNull(com.zeren.aera.data.computeComputerViewFps(listOf(1_000L, 1_000L)))

        // 6 frames spanning 1_000 ms -> 5 intervals / 1.0s = 5.0 fps
        val fps = com.zeren.aera.data.computeComputerViewFps(
            listOf(1_000L, 1_200L, 1_400L, 1_600L, 1_800L, 2_000L),
        )
        assertNotNull(fps)
        assertEquals(5.0f, fps!!, 0.01f)
    }

    @Test
    fun computerViewActivityAndCaptionHelpersHandleIdleToolsLiveAndSettledText() {
        assertNull(computeComputerViewActivityLabel(sending = false, lines = emptyList(), liveText = "hi"))
        assertNull(computeComputerViewActivityDetail(sending = false, lines = emptyList(), liveText = "hi", liveReasoning = "r"))
        assertEquals(
            "Settled caption",
            computeComputerViewLiveCaption(
                sending = false,
                liveText = "",
                turnStartAssistantKey = "k1",
                lastAssistantKey = "k2",
                lastAssistantText = "ignored",
                settledCaption = "Settled caption",
            ),
        )

        val pendingTool = com.zeren.aera.data.ChatLine(
            role = "tool_call",
            text = "Bash",
            detail = "ls -la",
            result = null,
        )
        val completedTool = pendingTool.copy(result = "ok")

        // Active tool takes precedence over liveText / liveReasoning
        assertNotNull(computeComputerViewActivityLabel(sending = true, lines = listOf(pendingTool), liveText = "draft"))
        assertEquals(
            "Bash: ls -la",
            computeComputerViewActivityDetail(sending = true, lines = listOf(pendingTool), liveText = "draft", liveReasoning = "think"),
        )

        // Completed tool falls back to liveText / liveReasoning
        assertEquals(
            "Responding…",
            computeComputerViewActivityLabel(sending = true, lines = listOf(completedTool), liveText = "Hello"),
        )
        assertEquals(
            "Hello",
            computeComputerViewActivityDetail(sending = true, lines = listOf(completedTool), liveText = "Hello", liveReasoning = "think"),
        )
        assertEquals(
            "Thinking…",
            computeComputerViewActivityLabel(sending = true, lines = listOf(completedTool), liveText = "  "),
        )
        assertEquals(
            "reasoning trace",
            computeComputerViewActivityDetail(sending = true, lines = emptyList(), liveText = "", liveReasoning = " reasoning trace "),
        )

        // Live caption picks liveText or newly arrived assistant line and strips markdown
        assertEquals(
            "Running tests now.",
            computeComputerViewLiveCaption(
                sending = true,
                liveText = "Running **tests** now.",
                turnStartAssistantKey = "k1",
                lastAssistantKey = "k1",
                lastAssistantText = "old",
                settledCaption = null,
            ),
        )
        assertEquals(
            "Done checking.",
            computeComputerViewLiveCaption(
                sending = true,
                liveText = "",
                turnStartAssistantKey = "k1",
                lastAssistantKey = "k2",
                lastAssistantText = "Done **checking**.",
                settledCaption = null,
            ),
        )
        assertNull(
            computeComputerViewLiveCaption(
                sending = true,
                liveText = "",
                turnStartAssistantKey = "k1",
                lastAssistantKey = "k1",
                lastAssistantText = "Same key",
                settledCaption = null,
            ),
        )
    }
}
