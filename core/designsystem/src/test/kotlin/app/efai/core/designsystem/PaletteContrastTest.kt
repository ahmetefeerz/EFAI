package app.efai.core.designsystem

import androidx.compose.ui.graphics.Color
import app.efai.domain.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** WCAG 2.x contrast for every theme (and night variant). Translucent surfaces are checked as solid. */
class PaletteContrastTest {
    private fun channel(c: Float) = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color) = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = lum(a).let { la -> lum(b).let { lb -> if (la > lb) la to lb else lb to la } }
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun check(p: EfAiPalette, what: String, fg: Color, bg: Color, min: Double) {
        val r = ratio(fg, bg)
        assertTrue("${p.theme}${if (p.light) "" else "/dark"} $what = ${"%.2f".format(r)} < $min", r >= min)
    }

    @Test
    fun everyPaletteMeetsContrast() {
        for (p in EfAiPalettes.all) {
            check(p, "text on surface", p.text, p.surfaceSolid, 7.0)
            check(p, "secondary text on surface", p.textSecondary, p.surfaceSolid, 7.0)
            check(p, "secondary text on raised", p.textSecondary, p.surfaceRaised, 4.5)
            check(p, "muted text on surface", p.textMuted, p.surfaceSolid, 4.5)
            check(p, "muted text on raised", p.textMuted, p.surfaceRaised, 4.5)
            check(p, "text on raised", p.text, p.surfaceRaised, 7.0)
            check(p, "on-accent on accent", p.onAccent, p.accent, 4.5)
            check(p, "accent ink on surface", p.accentInk, p.surfaceSolid, 4.5)
            check(p, "on-container on container", p.onAccentContainer, p.accentContainer, 4.5)
            check(p, "danger on surface", p.danger, p.surfaceSolid, 4.5)
            check(p, "success on surface", p.success, p.surfaceSolid, 4.5)
            check(p, "on-scene text on space", p.onScene, Color(0xFF05060C), 7.0)
        }
    }

    @Test
    fun everyThemeHasAPalette() {
        assertEquals(AppTheme.entries.size + 4, EfAiPalettes.all.size)
        AppTheme.entries.forEach { t -> assertEquals(t, EfAiPalettes.of(t).theme); assertEquals(t.light, EfAiPalettes.of(t).light) }
        // Night variants are dark and keep their theme.
        AppTheme.entries.filter { it.light }.forEach { t -> assertTrue(!EfAiPalettes.of(t, night = true).light) }
    }

    @Test
    fun lerpEndsAtTheTargets() {
        val a = EfAiPalettes.EVENT_HORIZON; val b = EfAiPalettes.SNOWFALL
        assertEquals(a, lerpPalette(a, b, 0f))
        assertEquals(b, lerpPalette(a, b, 1f))
        assertTrue(lerpPalette(a, b, 0.5f).text != a.text)
    }
}
