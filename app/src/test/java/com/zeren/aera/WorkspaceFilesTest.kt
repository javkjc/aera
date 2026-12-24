package com.zeren.aera

import com.zeren.aera.data.parseWorkspaceListing
import com.zeren.aera.data.parseWorkspaceSearchResult
import com.zeren.aera.data.parseWorkspaceTextPage
import com.zeren.aera.data.workspaceChildPath
import com.zeren.aera.data.workspaceParentPath
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceFilesTest {
    @Test
    fun parsesWorkspaceDirectoryAndTextPage() {
        val listing = parseWorkspaceListing(Json.parseToJsonElement(
            """{"path":"C:/work","entries":[{"name":"src","type":"directory"},{"name":"main.kt","type":"file","size":12}],"truncated":true}""",
        ))
        assertEquals("C:/work", listing.path)
        assertEquals("src", listing.entries[0].name)
        assertEquals("directory", listing.entries[0].type)
        assertEquals(12L, listing.entries[1].size)
        assertTrue(listing.truncated)

        val page = parseWorkspaceTextPage(Json.parseToJsonElement(
            """{"absolutePath":"C:/work/main.kt","text":"fun main() {}","offset":20,"lines":1,"eof":false}""",
        ))
        assertEquals("fun main() {}", page.text)
        assertEquals(20, page.offset)
        assertEquals(1, page.lines)
        assertEquals(false, page.eof)
    }

    @Test
    fun joinsAndWalksUnixAndWindowsHostPaths() {
        assertEquals("C:\\work\\src", workspaceChildPath("C:\\work", "src"))
        assertEquals("/work/src", workspaceChildPath("/work", "src"))
        assertEquals("C:\\work", workspaceParentPath("C:\\work\\src"))
        assertEquals("/", workspaceParentPath("/work"))
        assertEquals("C:\\", workspaceParentPath("C:\\work"))
        assertNull(workspaceParentPath("C:\\"))
    }

    @Test
    fun parsesWorkspaceSearchResults() {
        val result = parseWorkspaceSearchResult(Json.parseToJsonElement(
            """{"matches":[{"path":"src/main.kt","type":"file"},{"path":"docs","type":"directory"}],"truncated":true,"incomplete":false}""",
        ))
        assertEquals(listOf("src/main.kt", "docs"), result.matches.map { it.path })
        assertEquals("file", result.matches[0].type)
        assertTrue(result.truncated)
        assertEquals(false, result.incomplete)
    }

    @Test
    fun buildsBinaryHexPreviewWithAsciiAndTruncation() {
        val bytes = byteArrayOf(0x41, 0x42, 0x00, 0x7F, 0x43)
        val preview = binaryHexPreview(bytes)
        assertTrue(preview.startsWith("0000  41 42 00 7F 43"))
        assertTrue(preview.endsWith("AB..C"))
        assertTrue(binaryHexPreview(ByteArray(32), maxBytes = 4).contains("28 more bytes"))
    }
}
