package com.zeren.aera.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MentionGrammarTest {
    @Test
    fun plainMentionTriggersAtStartOrAfterWhitespace() {
        val start = activeAtTokenEnd("@mobile/ma")
        assertNotNull(start)
        assertEquals(0, start!!.start)
        assertEquals("mobile/ma", start.query)
        assertFalse(start.quoted)

        val afterSpace = activeAtTokenEnd("open @mobile/README.md")!!
        assertEquals(5, afterSpace.start)
        assertEquals("mobile/README.md", afterSpace.query)

        assertNull(activeAtTokenEnd("mail me at foo@bar.com"))
        assertNull(activeAtTokenEnd("hello"))
        assertNull(activeAtTokenEnd("@path hello"))
    }

    @Test
    fun quotedMentionKeepsSpaces() {
        val token = activeAtTokenEnd("see @\"my fi")!!
        assertTrue(token.quoted)
        assertEquals("my fi", token.query)
        assertEquals(4, token.start)
    }

    @Test
    fun fileMentionFormattingMatchesDsh() {
        assertEquals("@a/b.kt", formatFileMention(FileReferenceCandidate("a/b.kt", "file"), false))
        assertEquals("@\"a b.kt\"", formatFileMention(FileReferenceCandidate("a b.kt", "file"), false))
        assertEquals("@\"my dir/", formatFileMention(FileReferenceCandidate("my dir", "directory"), false))
        assertEquals("@my/dir/", formatFileMention(FileReferenceCandidate("my/dir", "directory"), false))
        assertEquals("@\"a/b.kt\"", formatFileMention(FileReferenceCandidate("a/b.kt", "file"), true))
        assertNull(formatFileMention(FileReferenceCandidate("bad\"path", "file"), false))
    }
}
