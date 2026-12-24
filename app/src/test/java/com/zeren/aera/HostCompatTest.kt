package com.zeren.aera

import com.zeren.aera.data.checkHostCompatibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostCompatTest {
    @Test
    fun `null or blank version returns null`() {
        assertNull(checkHostCompatibility(null))
        assertNull(checkHostCompatibility(""))
        assertNull(checkHostCompatibility("   "))
    }

    @Test
    fun `old 0_1 version returns warning`() {
        assertEquals(
            "Host reports DSH 0.1.9 — Aera 1.0 expects DSH 0.2+.",
            checkHostCompatibility("0.1.9"),
        )
        assertEquals(
            "Host reports DSH v0.1.2 — Aera 1.0 expects DSH 0.2+.",
            checkHostCompatibility("v0.1.2"),
        )
    }

    @Test
    fun `supported versions return null`() {
        assertNull(checkHostCompatibility("0.2.0"))
        assertNull(checkHostCompatibility("0.3.0-rc.2"))
        assertNull(checkHostCompatibility("1.0.0"))
    }

    @Test
    fun `non-semver version returns null`() {
        assertNull(checkHostCompatibility("custom"))
    }
}
