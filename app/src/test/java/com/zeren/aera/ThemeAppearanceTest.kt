package com.zeren.aera

import com.zeren.aera.ui.DshAppearance
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeAppearanceTest {
    @Test
    fun themeModeResolvesSystemDarkAndExplicitOverrides() {
        try {
            DshAppearance.setMode("system")
            DshAppearance.setSystemDark(true)
            assertTrue(DshAppearance.useDark)
            DshAppearance.setSystemDark(false)
            assertFalse(DshAppearance.useDark)
            DshAppearance.setMode("dark")
            assertTrue(DshAppearance.useDark)
            DshAppearance.setMode("light")
            assertFalse(DshAppearance.useDark)
        } finally {
            DshAppearance.setMode("system")
            DshAppearance.setSystemDark(true)
        }
    }
}
