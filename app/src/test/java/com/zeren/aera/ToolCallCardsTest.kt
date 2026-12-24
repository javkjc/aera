package com.zeren.aera

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallCardsTest {
    @Test
    fun applyPatchArgumentsBecomeFileDiffs() {
        val patch = """
            *** Begin Patch
            *** Update File: mobile/A.kt
            @@
            fun a() {
            - val x = 1
            + val x = 2
             }
            *** Add File: notes.txt
            +hello
            +world
            *** End Patch
        """.trimIndent()
        val detail = buildJsonObject { put("input", patch) }.toString()
        val files = patchDiffForTool("apply_patch", detail)!!
        assertEquals(2, files.size)
        assertEquals("mobile/A.kt", files[0].path)
        assertEquals(DiffLineKind.HUNK, files[0].lines[0].kind)
        assertTrue(files[0].lines.any { it.kind == DiffLineKind.REMOVED && it.text.contains("val x = 1") })
        assertTrue(files[0].lines.any { it.kind == DiffLineKind.ADDED && it.text.contains("val x = 2") })
        assertEquals("notes.txt", files[1].path)
        assertEquals(2, files[1].lines.count { it.kind == DiffLineKind.ADDED })
        assertNull(patchDiffForTool("read", detail))
    }

    @Test
    fun plainUnifiedDiffIsAlsoRecognized() {
        val diff = "--- a/file.txt\n+++ b/file.txt\n@@ -1 +1 @@\n-old\n+new\n"
        val files = parseUnifiedDiffText(diff)!!
        assertEquals("file.txt", files.single().path)
        assertEquals(listOf(DiffLineKind.HUNK, DiffLineKind.REMOVED, DiffLineKind.ADDED), files.single().lines.map { it.kind })
    }

    @Test
    fun shellResultStripsAnsiAndPullsOutExitCode() {
        val raw = "\u001B[31mfailed\u001B[0m\r\nmore detail\n[exit code: 2]"
        val result = parseShellResult(raw, isError = false)
        assertEquals("failed\nmore detail", result.output)
        assertEquals(2, result.exitCode)
        assertFalse(result.output.contains("\u001B"))
        val plain = parseShellResult("done\n", isError = false)
        assertNull(plain.exitCode)
        assertEquals("done", plain.output)
    }

    @Test
    fun shellToolsAndArgumentsAreDetected() {
        assertTrue(isShellToolName("pwsh"))
        assertTrue(isShellToolName("bash"))
        assertFalse(isShellToolName("apply_patch"))
        assertFalse(isShellToolName("read"))
        val args = buildJsonObject {
            put("description", "List files")
            put("command", "Get-ChildItem")
        }.toString()
        assertEquals("Get-ChildItem", shellCommandFromArgs(args))
        assertNotNull(parseApplyPatchText("*** Begin Patch\n*** Delete File: old.txt\n*** End Patch"))
    }
}
