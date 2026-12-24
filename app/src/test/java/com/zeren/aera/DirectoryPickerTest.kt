package com.zeren.aera

import com.zeren.aera.data.parseDirectoryListing
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectoryPickerTest {
    @Test
    fun parsesHostDirectoryListing() {
        val value = Json.parseToJsonElement(
            """{"path":"/home/me","home":"/home/me","crumbs":[{"name":"Home","path":"/home/me","hidden":false}],"entries":[{"name":"project","path":"/home/me/project","hidden":false}],"truncated":false}""",
        )
        val listing = parseDirectoryListing(value)!!
        assertEquals("/home/me", listing.path)
        assertEquals("project", listing.entries.single().name)
        assertEquals("/home/me/project", listing.entries.single().path)
        assertEquals("Home", listing.crumbs.single().name)
    }

    @Test
    fun rejectsUnusableDirectoryPayload() {
        assertNull(parseDirectoryListing(Json.parseToJsonElement("{}")))
    }
}
