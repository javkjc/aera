package com.zeren.aera.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration

class MarkdownTest {
    @Test
    fun fencedCodeKeepsLanguage() {
        val blocks = parseMarkdown("Before\n```kotlin\nval x = 1\n```\nAfter")
        val code = blocks.filterIsInstance<MdBlock.Code>().single()
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1", code.text)
    }

    @Test
    fun imageSyntaxBecomesImageLabelLink() {
        val text = inline("![Diagram](https://example.com/d.png)", DshPalette.Amber).text
        assertEquals("Image · Diagram", text)
        assertFalse(text.startsWith("!"))
    }

    @Test
    fun imageAltIsUsedWhenPresent() {
        val text = inline("![fridge contents](https://example.com/fridge.png)", DshPalette.Amber).text
        assertTrue(text.contains("fridge contents"))
        assertFalse(text.contains("!"))
    }

    @Test
    fun tableParsesHeadersAndRows() {
        val blocks = parseMarkdown(
            "| Name | Value |\n| --- | ---: |\n| Alpha | **1** |\n| Beta | 2 |\nAfter",
        )
        val table = blocks.filterIsInstance<MdBlock.Table>().single()
        assertEquals(listOf("Name", "Value"), table.headers)
        assertEquals(listOf(listOf("Alpha", "**1**"), listOf("Beta", "2")), table.rows)
        assertEquals("After", blocks.last().let { (it as MdBlock.Paragraph).text })
    }

    @Test
    fun orderedAndNestedListsTrackDepth() {
        val blocks = parseMarkdown("- one\n  - two\n    1. deep\n2. ordered")
        val lists = blocks.filter { it is MdBlock.Bullet || it is MdBlock.Ordered }
        assertEquals(
            listOf(
                MdBlock.Bullet("one", 0),
                MdBlock.Bullet("two", 1),
                MdBlock.Ordered(1, "deep", 2),
                MdBlock.Ordered(2, "ordered", 0),
            ),
            lists,
        )
    }

    @Test
    fun blockquoteAndHorizontalRuleParse() {
        val blocks = parseMarkdown("> quoted text\n> second line\n---\nafter")
        assertEquals(MdBlock.Quote("quoted text\nsecond line"), blocks[0])
        assertEquals(MdBlock.HorizontalRule, blocks[1])
        assertEquals(MdBlock.Paragraph("after"), blocks[2])
    }

    @Test
    fun inlineItalicAndStrikethroughSpans() {
        val styled = inline("This is *italic* and _also_ and ~~gone~~.", DshPalette.Amber)
        assertEquals("This is italic and also and gone.", styled.text)
        assertTrue(styled.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(styled.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
        assertEquals("snake_case_name", inline("snake_case_name", DshPalette.Amber).text)
    }

    @Test
    fun punctuationAfterInlineCodeStaysWithTheCodePiece() {
        val pieces = inlinePieces("check `7E307AE0`. then continue")
        assertEquals(
            listOf(
                InlinePiece("check ", false),
                InlinePiece("7E307AE0", true, "."),
                InlinePiece(" then continue", false),
            ),
            pieces,
        )
        assertFalse(pieces.any { !it.code && it.text.trim() == "." })
    }

    @Test
    fun orderedNumberingScopesPerDepthAndResetsAfterAParagraph() {
        val ordered = parseMarkdown(
            "1. one\n1. two\n  1. deep\n  1. deep again\n1. three\n\n" +
                "A paragraph resets the list.\n\n7. start seven\n1. next\n" +
                "- a top-level bullet\n1. fresh after bullet",
        ).filterIsInstance<MdBlock.Ordered>()
        assertEquals(listOf(1, 2, 1, 2, 3, 7, 8, 1), ordered.map { it.number })
        assertEquals(listOf(0, 0, 1, 1, 0, 0, 0, 0), ordered.map { it.depth })
    }

    @Test
    fun apkProbeOnlyAllowedHostsAndCachesResult() {
        val allowed = setOf("dsh.example")
        var calls = 0
        val url = "https://dsh.example/releases/dsh-mobile.apk"
        assertEquals(123L, probeArtifactSize(url, allowed) { calls++; 123L })
        assertEquals(123L, probeArtifactSize(url, allowed) { calls++; 999L })
        assertEquals(1, calls)
        assertNull(probeArtifactSize("https://evil.example/dsh-mobile.apk", allowed) { calls++; 456L })
        assertEquals(1, calls)
        assertEquals(
            456L,
            probeArtifactSize("https://updates.example/dsh-mobile.apk", allowed + "updates.example") {
                calls++
                456L
            },
        )
        assertEquals(2, calls)
        assertNull(probeArtifactSize("https://dsh.example/notes.txt", allowed) { calls++; 1L })
        assertEquals(2, calls)
    }

    @Test
    fun parseMarkdownEmitsImageBlockForStandaloneImagesAndKeepsSurroundingProse() {
        val sampleDataUrl = "data:image/png;base64,iVBORw0KGgo="
        val blocks = parseMarkdown(
            "Intro prose.\n" +
                "![Aera image-choice question sample](https://example.com/sample.png)\n" +
                "Middle prose.\n\n" +
                "![chart]($sampleDataUrl)\n" +
                "Trailing prose.",
        )
        assertEquals(
            listOf(
                MdBlock.Paragraph("Intro prose."),
                MdBlock.Image("Aera image-choice question sample", "https://example.com/sample.png"),
                MdBlock.Paragraph("Middle prose."),
                MdBlock.Image("chart", sampleDataUrl),
                MdBlock.Paragraph("Trailing prose."),
            ),
            blocks,
        )
    }

    @Test
    fun parseMarkdownUsesFallbackAltWhenBlank() {
        val blocks = parseMarkdown("  ![](https://example.com/a.png)  ")
        assertEquals(listOf(MdBlock.Image("image", "https://example.com/a.png")), blocks)
    }

    @Test
    fun renderableMarkdownImageUrlPolicyChecksSchemeAndHost() {
        assertTrue(isRenderableMarkdownImageUrl("https://example.com/sample.png"))
        assertTrue(isRenderableMarkdownImageUrl("http://127.0.0.1:3080/chart.png"))
        assertTrue(isRenderableMarkdownImageUrl("http://localhost:8080/chart.png"))
        assertTrue(isRenderableMarkdownImageUrl("http://100.64.1.2:3080/chart.png"))
        assertTrue(isRenderableMarkdownImageUrl("http://devbox.tail1234.ts.net/chart.png"))
        assertTrue(isRenderableMarkdownImageUrl("data:image/png;base64,iVBORw0KGgo="))
        assertTrue(isRenderableMarkdownImageUrl("DATA:IMAGE/JPEG;BASE64,/9j/4AAQ"))

        assertFalse(isRenderableMarkdownImageUrl(""))
        assertFalse(isRenderableMarkdownImageUrl("   "))
        assertFalse(isRenderableMarkdownImageUrl("http://example.com/sample.png"))
        assertFalse(isRenderableMarkdownImageUrl("file:///sdcard/sample.png"))
        assertFalse(isRenderableMarkdownImageUrl("javascript:alert(1)"))
        assertFalse(isRenderableMarkdownImageUrl("C:\\Users\\alice\\sample.png"))
        assertFalse(isRenderableMarkdownImageUrl("data:text/plain;base64,aGVsbG8="))
        assertFalse(isRenderableMarkdownImageUrl("data:image/png,not-base64"))
    }

    @Test
    fun decodeDataImageBase64DecodesValidAndRejectsMalformedOrOversized() {
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val encoded = java.util.Base64.getEncoder().encodeToString(payload)
        val decoded = decodeDataImageBase64("data:image/png;base64,$encoded")
        assertTrue(payload.contentEquals(decoded))

        val uppercase = decodeDataImageBase64("DATA:IMAGE/PNG;BASE64,$encoded")
        assertTrue(payload.contentEquals(uppercase))

        assertNull(decodeDataImageBase64("data:text/plain;base64,$encoded"))
        assertNull(decodeDataImageBase64("data:image/png;base64,"))
        assertNull(decodeDataImageBase64("data:image/;base64,$encoded"))
        assertNull(decodeDataImageBase64("data:image/png;base64,!!!not-base64!!!"))
        assertNull(decodeDataImageBase64("https://example.com/sample.png"))
        assertNull(decodeDataImageBase64("data:image/png;base64,$encoded", maxBytes = 4))
    }
}
