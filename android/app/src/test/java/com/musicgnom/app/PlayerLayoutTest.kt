package com.musicgnom.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlayerLayoutTest {
    @Test fun switchingLayoutsPreservesOriginalColorsAndAppearance() {
        val options = JSONObject().put("theme", "sand").put("appearance", "glass")
        assertFalse(options.classicPlayer)
        assertEquals("green", options.playerTheme)
        options.put(options.playerThemeKey, "lavender")
        options.put("playerLayout", "classic")
        assertTrue(options.classicPlayer)
        assertEquals("sand", options.playerTheme)
        assertEquals("glass", options.getString("appearance"))
        options.put(options.playerThemeKey, "taupe")
        options.put("playerLayout", "studio")
        val restored = JSONObject(options.toString())
        assertEquals("lavender", restored.playerTheme)
        assertEquals("taupe", restored.getString("theme"))
    }

    @Test fun originalPalettesRemainAvailable() {
        for (id in themeIds) for (glass in listOf(true, false)) {
            assertEquals(paletteFor(id, glass), playerPalette(true, id, glass))
        }
    }

    @Test fun studioPalettesKeepReadableControls() {
        fun contrast(light: Color, dark: Color) =
            (light.luminance() + .05f) / (dark.luminance() + .05f)
        for (id in themeIds) {
            val p = playerPalette(false, id, true)
            assertFalse(p.glass)
            assertTrue(id, contrast(p.accent, p.pillDark) >= 4.5f)
            assertTrue(id, contrast(p.textMuted, p.surface) >= 4.5f)
            assertTrue(id, contrast(p.accent, p.surface) >= 4.5f)
        }
    }

    @Test fun coverSliderClearsBothButtonsAtEveryCardHeight() {
        for (density in listOf(1f, 2.625f, 3.5f)) {
            val button = kotlin.math.round(48 * density).toInt()
            for (height in 100..900) for (grid in listOf(true, false)) {
                val h = (height * density).toInt()
                val controls = coverControls(h, button, grid, density)
                val bottom = if (grid && !controls.gridOnTop) h - button else h
                assertTrue(controls.speedY >= button + 13 * density)
                assertTrue(controls.speedY + controls.speedHeight <= bottom - 13 * density)
                assertTrue(controls.speedHeight <= 216 * density + 1)
                if (height >= 220) assertTrue(controls.speedHeight >= 119 * density)
            }
        }
    }

    @Test fun shortCoversMoveGridBesideExpandAndTallOnesKeepItAtBottom() {
        assertTrue(coverControls(210, 48, true, 1f).gridOnTop)
        assertFalse(coverControls(320, 48, true, 1f).gridOnTop)
        assertFalse(coverControls(210, 48, false, 1f).gridOnTop)
    }
}
