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
}
