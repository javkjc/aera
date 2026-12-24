package com.zeren.aera

import com.zeren.aera.data.DshLink
import com.zeren.aera.data.decodeHostProfiles
import com.zeren.aera.data.encodeHostProfiles
import com.zeren.aera.data.hostDisplayLabel
import com.zeren.aera.data.removeHostProfile
import com.zeren.aera.data.upsertHostProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostProfilesTest {
    @Test
    fun upsertsDeduplicatesRoundTripsAndRemovesProfiles() {
        val home = DshLink.parse("http://100.64.0.10:8080/?token=aaa")!!
        val work = DshLink.parse("https://work.example.com/dsh/?token=bbb")!!
        val homeUpdated = DshLink.parse("http://100.64.0.10:8080/?token=ccc")!!

        assertEquals("100.64.0.10", hostDisplayLabel(home))
        assertEquals("work.example.com/dsh", hostDisplayLabel(work))

        var profiles = upsertHostProfile(emptyList(), home, home.launchLinkText(), "Home PC")
        profiles = upsertHostProfile(profiles, work, work.launchLinkText())
        assertEquals(2, profiles.size)
        assertEquals("work.example.com/dsh", profiles[0].name)

        // Updating existing baseUrl refreshes token & preserves custom label, moving it to front
        profiles = upsertHostProfile(profiles, homeUpdated, homeUpdated.launchLinkText())
        assertEquals(2, profiles.size)
        assertEquals("Home PC", profiles[0].name)
        assertTrue(profiles[0].launchLink.contains("token=ccc"))

        val roundTripped = decodeHostProfiles(encodeHostProfiles(profiles))
        assertEquals(profiles, roundTripped)

        val afterRemove = removeHostProfile(roundTripped, profiles[1].id)
        assertEquals(1, afterRemove.size)
        assertEquals("Home PC", afterRemove[0].name)

        assertTrue(decodeHostProfiles("not json").isEmpty())
    }

    @Test
    fun decodeSkipsEntriesWithoutLaunchLink() {
        val legacyJson = """[
            {"id":"old","name":"Legacy DSH","baseUrl":"http://old:8080","launchLink":"http://old:8080/?token=abc"},
            {"id":"bad","name":"DSH No Link","baseUrl":"http://bad:8080"},
            {"id":"empty","name":"Empty Link","baseUrl":"http://empty:8080","launchLink":""}
        ]"""
        val decoded = decodeHostProfiles(legacyJson)
        assertEquals(1, decoded.size)
        assertEquals("Legacy DSH", decoded[0].name)
    }
}
