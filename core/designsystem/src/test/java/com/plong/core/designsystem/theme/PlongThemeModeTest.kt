package com.plong.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlongThemeModeTest {

    @Test
    fun fromPreferenceValue_parsesValidAndFallsBackToSystem() {
        assertEquals(PlongThemeMode.SYSTEM, PlongThemeMode.fromPreferenceValue("SYSTEM"))
        assertEquals(PlongThemeMode.LIGHT, PlongThemeMode.fromPreferenceValue("light"))
        assertEquals(PlongThemeMode.DARK, PlongThemeMode.fromPreferenceValue("  Dark "))
        assertEquals(PlongThemeMode.SYSTEM, PlongThemeMode.fromPreferenceValue(null))
        assertEquals(PlongThemeMode.SYSTEM, PlongThemeMode.fromPreferenceValue("AUTO"))
    }

    @Test
    fun resolveIsDarkTheme_matchesModeSelection() {
        assertTrue(PlongThemeMode.SYSTEM.resolveIsDarkTheme(systemInDarkTheme = true))
        assertFalse(PlongThemeMode.SYSTEM.resolveIsDarkTheme(systemInDarkTheme = false))
        assertFalse(PlongThemeMode.LIGHT.resolveIsDarkTheme(systemInDarkTheme = true))
        assertFalse(PlongThemeMode.LIGHT.resolveIsDarkTheme(systemInDarkTheme = false))
        assertTrue(PlongThemeMode.DARK.resolveIsDarkTheme(systemInDarkTheme = true))
        assertTrue(PlongThemeMode.DARK.resolveIsDarkTheme(systemInDarkTheme = false))
    }
}
