package com.zeren.aera

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatDisplaySettingsTest {
    @Test
    fun missingOrUnknownTranscriptViewUsesDetailedDefault() {
        assertEquals("detailed", transcriptViewMode(null))
        assertEquals("detailed", transcriptViewMode(""))
        assertEquals("detailed", transcriptViewMode("{}"))
        assertEquals("detailed", transcriptViewMode("""{"transcriptView":"not-a-mode"}"""))
    }

    @Test
    fun acceptedModesAndLegacyAliasesParse() {
        assertEquals("compact", transcriptViewMode("""{"transcriptView":"compact"}"""))
        assertEquals("standard", transcriptViewMode("""{"transcriptView":"standard"}"""))
        assertEquals("detailed", transcriptViewMode("""{"transcriptView":"detailed"}"""))
        assertEquals("verbose", transcriptViewMode("""{"transcriptView":"verbose"}"""))
        assertEquals("detailed", transcriptViewMode("""{"transcriptView":"normal"}"""))
        assertEquals("detailed", transcriptViewMode("""{"transcriptView":"expanded"}"""))
    }
}
