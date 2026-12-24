package app.unstream.android.data

import app.unstream.android.core.AppSettings
import app.unstream.android.core.ThemePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePaletteTest {
    @Test
    fun defaultPaletteIsMidnightGold() {
        assertEquals(ThemePalette.MIDNIGHT_GOLD, AppSettings().palette)
    }

    @Test
    fun allPalettesPresent() {
        assertEquals(6, ThemePalette.entries.size)
        assertTrue(ThemePalette.entries.contains(ThemePalette.LIGHT_IVORY))
        assertTrue(ThemePalette.entries.contains(ThemePalette.EMERALD))
    }
}
