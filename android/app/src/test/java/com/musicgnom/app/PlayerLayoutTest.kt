package com.musicgnom.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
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

    @Test fun layoutsHaveIndependentGlassDefaultsAndShareCoverMode() {
        val options = JSONObject()
        assertFalse(options.playerGlass)
        options.put(options.appearanceKey, "glass").put("coverColors", true)
        assertTrue(options.playerGlass)
        options.put("playerLayout", "classic")
        assertTrue(options.playerGlass)
        options.put(options.appearanceKey, "plain")
        assertFalse(options.playerGlass)
        options.put("playerLayout", "studio")
        assertTrue(options.playerGlass)
        assertTrue(options.followCover)
    }

    @Test fun picksTheMainHueIgnoringBordersTransparencyAndNoise() {
        val cover = IntArray(1600) { when {
            it < 1100 -> 0xff000000.toInt()
            it < 1200 -> 0x00ff0000
            it < 1550 -> 0xff2870ed.toInt()
            else -> 0xffff2510.toInt()
        } }
        val accent = Color(coverAccent(cover)!!)
        assertTrue(accent.blue > accent.green && accent.green > accent.red)
        assertNull(coverAccent(IntArray(10)))
        val gray = Color(coverAccent(IntArray(10) { 0xffdddddd.toInt() })!!)
        assertTrue(kotlin.math.abs(gray.blue-gray.red) < .05f)
    }

    @Test fun coverAccentsKeepButtonsAndTextReadable() {
        for (color in listOf(0xffff0000,0xff0000ff,0xff00ff00,0xff323232,0xffffee88)) {
            val accent = Color(coverAccent(intArrayOf(color.toInt()))!!)
            for (classic in listOf(true,false)) for (glass in listOf(true,false)) {
                val palette = playerPalette(classic, "green", glass).tinted(accent)
                assertEquals(accent,palette.accent)
                assertTrue((accent.luminance()+.05f)/(palette.surface.luminance()+.05f) >= 4.5f)
                assertTrue((accent.luminance()+.05f)/(palette.pillDark.luminance()+.05f) >= 4.5f)
            }
        }
    }

    @Test fun widgetMatchesBothPlayersWithAndWithoutCover() {
        for (classic in listOf(true, false)) for (glass in listOf(true, false)) for (theme in themeIds) {
            val base = playerPalette(classic, theme, glass)
            for (tint in listOf(null, 0xff92abff.toInt())) {
                val expected = if (tint == null) base else base.tinted(Color(tint))
                val colors = widgetColors(classic, theme, glass, tint)
                assertEquals(expected.accent.toArgb(), colors.accent)
                assertEquals(expected.surface.copy(alpha = 1f).toArgb(), colors.background)
                assertEquals(expected.glass, colors.glass)
            }
        }
    }

    @Test fun darkAndLightNeutralArtHaveDifferentGrayBackgrounds() {
        val base = playerPalette(false, "green", false)
        val levels = listOf(0, 60, 127, 196, 255).map { gray ->
            val seed = coverAccent(IntArray(10) { 0xff000000.toInt() or (gray * 0x010101) })!!
            val p = base.withCover(seed, CoverBackground.AUTO)
            assertEquals(p.bgApp.red, p.bgApp.green, .001f)
            assertEquals(p.bgApp.red, p.bgApp.blue, .001f)
            assertTrue((p.accent.luminance() + .05f) / (p.surface.luminance() + .05f) >= 4.5f)
            p.bgApp.red
        }
        assertEquals(0f, levels.first(), .001f)
        assertTrue(levels.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun coverReplacesEveryRecordColorRegardlessOfManualPalette() {
        val blue = 0xff8caaff.toInt()
        val red = 0xffff8c8c.toInt()
        val reference = playerPalette(false, "green", false).tinted(Color(blue)).vinyl
        for (classic in listOf(true, false)) for (glass in listOf(true, false)) for (theme in themeIds) {
            val base = playerPalette(classic, theme, glass)
            assertEquals(base, base.withCover(null, CoverBackground.AUTO))
            for (choice in CoverBackground.entries) {
                val p = base.withCover(blue, choice)
                assertEquals(reference, p.vinyl)
                assertEquals(Color(blue), p.accent)
                assertEquals(p.accent, p.vinyl.labelStroke)
                if (choice.level != null) assertEquals(Color(choice.level, choice.level, choice.level), p.bgApp)
                val widget = widgetColors(classic, theme, glass, blue, choice)
                assertEquals(p.surface.copy(alpha = 1f).toArgb(), widget.background)
                assertEquals(p.backdropTint.toArgb(), widget.glow)
                val next = base.withCover(red, choice)
                val mid = p.blendTo(next, .5f)
                assertNotEquals(p.vinyl.discFill, mid.vinyl.discFill)
                assertNotEquals(next.vinyl.discFill, mid.vinyl.discFill)
                assertEquals(mid.accent, mid.vinyl.labelStroke)
            }
        }
    }

    @Test fun manualBackgroundOnlyAppliesWhileCoverColorsAreEnabled() {
        val options = JSONObject().put("coverBackground", "graphite")
        assertEquals(CoverBackground.AUTO, options.coverBackground)
        options.put("coverColors", true)
        assertEquals(CoverBackground.GRAPHITE, JSONObject(options.toString()).coverBackground)
        assertEquals(CoverBackground.AUTO, options.put("coverBackground", "unknown").coverBackground)
    }

    @Test fun originalPalettesRemainAvailable() {
        for (id in themeIds) for (glass in listOf(true, false)) {
            assertEquals(paletteFor(id, glass), playerPalette(true, id, glass))
        }
    }

    @Test fun studioPalettesKeepReadableControls() {
        fun contrast(light: Color, dark: Color) =
            (light.luminance() + .05f) / (dark.luminance() + .05f)
        for (id in themeIds) for (glass in listOf(false, true)) {
            val p = playerPalette(false, id, glass)
            assertEquals(glass, p.glass)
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
