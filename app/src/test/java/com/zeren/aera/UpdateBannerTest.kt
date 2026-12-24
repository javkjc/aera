package com.zeren.aera

import com.zeren.aera.data.UpdateInfo
import com.zeren.aera.data.isUpdateNewer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateBannerTest {
    private val newer = UpdateInfo(33, "0.22.2", "https://example.invalid/app.apk", "abc")

    @Test
    fun onlyNewerManifestVersionsShowTheBanner() {
        assertTrue(isUpdateNewer(32, newer))
        assertFalse(isUpdateNewer(33, newer))
        assertFalse(isUpdateNewer(34, newer))
        assertFalse(isUpdateNewer(32, null))
    }
}
