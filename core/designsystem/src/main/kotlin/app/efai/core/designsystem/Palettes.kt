package app.efai.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.efai.domain.model.AppTheme

/**
 * Every colour the interface uses, for one theme. Components never hold their own colours: they
 * read these through [EfAiColors] (or MaterialTheme, which is built from the same palette).
 *
 * Rules (docs/DESIGN_SYSTEM.md, after unslop by Damir Sokolovsky, CC BY 4.0):
 *  - Surfaces, borders and text come from one neutral ramp, only lightly tinted toward the theme's
 *    world. The colour lives in the accent and in the scene, never in the chrome.
 *  - Three text roles: [text] (body), [textSecondary] (supporting text, >= 7:1 on [surfaceSolid]) and
 *    [textMuted] (meta only, >= 4.5:1).
 *  - One accent, used rarely: the primary action, the selection, a key figure. [onAccent] on [accent]
 *    and [accentInk] on [surfaceSolid] both reach >= 4.5:1.
 *  - Text placed directly on the 3D scene (not on a surface) uses [onScene]: the scene is always
 *    space, whatever the theme.
 */
@Immutable
data class EfAiPalette(
    val theme: AppTheme,
    val light: Boolean,
    /** Behind everything (window background before the scene draws). */
    val background: Color,
    /** Veil laid over the scene behind content screens (chat, settings, lists). */
    val veil: Color,
    /** Stronger veil for dense, text-heavy screens. */
    val veilStrong: Color,
    /** Translucent panel over the scene. */
    val surface: Color,
    val surfaceSolid: Color,
    /** Raised step: inputs, the user's message, active rows. */
    val surfaceRaised: Color,
    /** Sunken step: code blocks, wells. */
    val surfaceSunken: Color,
    val hairline: Color,
    val text: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    /** The accent as text or a thin line on [surfaceSolid] (links, selected labels). */
    val accentInk: Color,
    /** Selected chips and toggles: a quiet tint of the accent. */
    val accentContainer: Color,
    val onAccentContainer: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val onScene: Color = Color(0xFFF3F1EC),
    val onSceneMuted: Color = Color(0xFFC4C7D2),
    /** Headline family: the editorial themes set large titles in a serif. */
    val displaySerif: Boolean = false,
    /** Three colours that sum the theme up in the picker. */
    val swatch: List<Color> = emptyList(),
)

object EfAiPalettes {

    private fun hair(text: Color, light: Boolean) = text.copy(alpha = if (light) 0.12f else 0.10f)

    val EVENT_HORIZON = EfAiPalette(
        theme = AppTheme.EVENT_HORIZON, light = false,
        background = Color(0xFF03040B), veil = Color(0x99030510), veilStrong = Color(0xCC030510),
        surface = Color(0xE60B1022), surfaceSolid = Color(0xFF0B1022), surfaceRaised = Color(0xF2161C33),
        surfaceSunken = Color(0xFF060914), hairline = Color(0x26D8DEF0),
        text = Color(0xFFF3F1EC), textSecondary = Color(0xFFB9BFD3), textMuted = Color(0xFF8E95AB),
        accent = Color(0xFFE7D5B1), onAccent = Color(0xFF1C1408), accentInk = Color(0xFFE7D5B1),
        accentContainer = Color(0xFF2C2516), onAccentContainer = Color(0xFFF0E2C6),
        success = Color(0xFF8BE3B0), warning = Color(0xFFE8C27A), danger = Color(0xFFFF8A8A),
        swatch = listOf(Color(0xFF0B1022), Color(0xFFE7D5B1), Color(0xFFB9BFD3)),
    )

    val MIDNIGHT = run {
        val text = Color(0xFFEDEDED)
        EfAiPalette(
            theme = AppTheme.MIDNIGHT, light = false,
            background = Color(0xFF000000), veil = Color(0xB3000000), veilStrong = Color(0xE0050505),
            surface = Color(0xEB141415), surfaceSolid = Color(0xFF141415), surfaceRaised = Color(0xFF232325),
            surfaceSunken = Color(0xFF0B0B0C), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFB4B4B9), textMuted = Color(0xFF8B8B91),
            accent = Color(0xFFE8E6E1), onAccent = Color(0xFF141415), accentInk = Color(0xFFF2F0EB),
            accentContainer = Color(0xFF2E2E31), onAccentContainer = Color(0xFFF2F0EB),
            success = Color(0xFF4CC38A), warning = Color(0xFFD6A64F), danger = Color(0xFFE5484D),
            swatch = listOf(Color(0xFF141415), Color(0xFF232325), Color(0xFFE8E6E1)),
        )
    }

    val GOLDEN_HOUR = run {
        val text = Color(0xFF1F1B16)
        EfAiPalette(
            theme = AppTheme.GOLDEN_HOUR, light = true,
            background = Color(0xFF161513), veil = Color(0xE0F7F3EA), veilStrong = Color(0xF5F7F3EA),
            surface = Color(0xF2FDFAF3), surfaceSolid = Color(0xFFFDFAF3), surfaceRaised = Color(0xFFEDE2CD),
            surfaceSunken = Color(0xFFEDE4D3), hairline = hair(text, true),
            text = text, textSecondary = Color(0xFF4A4136), textMuted = Color(0xFF6C6153),
            accent = Color(0xFF9C6114), onAccent = Color(0xFFFFFBF2), accentInk = Color(0xFF8A540F),
            accentContainer = Color(0xFFF3E1BF), onAccentContainer = Color(0xFF452B07),
            success = Color(0xFF2F7D4F), warning = Color(0xFF9A6A12), danger = Color(0xFFB4362F),
            displaySerif = true,
            swatch = listOf(Color(0xFFFDFAF3), Color(0xFFE9C98F), Color(0xFF9C6114)),
        )
    }

    val CHERRY_RED = run {
        val text = Color(0xFFF3EDE4)
        EfAiPalette(
            theme = AppTheme.CHERRY_RED, light = false,
            background = Color(0xFF0E0C0D), veil = Color(0xB30E0B0C), veilStrong = Color(0xE6120F10),
            surface = Color(0xEB1A1718), surfaceSolid = Color(0xFF1A1718), surfaceRaised = Color(0xFF282223),
            surfaceSunken = Color(0xFF120F10), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFC2B8AE), textMuted = Color(0xFF948A82),
            accent = Color(0xFFB3263A), onAccent = Color(0xFFFBF5EC), accentInk = Color(0xFFEA8C98),
            accentContainer = Color(0xFF3D1A21), onAccentContainer = Color(0xFFF4CCD2),
            success = Color(0xFF6CC08F), warning = Color(0xFFD9A55B), danger = Color(0xFFF07A6E),
            displaySerif = true,
            swatch = listOf(Color(0xFF1A1718), Color(0xFF5C1622), Color(0xFFB3263A)),
        )
    }

    val SNOWFALL = run {
        val text = Color(0xFF111827)
        EfAiPalette(
            theme = AppTheme.SNOWFALL, light = true,
            background = Color(0xFF0B0D14), veil = Color(0xE6F4F6F9), veilStrong = Color(0xF7F4F6F9),
            surface = Color(0xF5FFFFFF), surfaceSolid = Color(0xFFFFFFFF), surfaceRaised = Color(0xFFE2E7EE),
            surfaceSunken = Color(0xFFEEF1F5), hairline = hair(text, true),
            text = text, textSecondary = Color(0xFF3F4A5A), textMuted = Color(0xFF5D6679),
            accent = Color(0xFF345F8C), onAccent = Color(0xFFFFFFFF), accentInk = Color(0xFF2E5680),
            accentContainer = Color(0xFFDCE7F3), onAccentContainer = Color(0xFF14304D),
            success = Color(0xFF1E7A4C), warning = Color(0xFF8F6512), danger = Color(0xFFC0352B),
            swatch = listOf(Color(0xFFFFFFFF), Color(0xFFC9D6E4), Color(0xFF345F8C)),
        )
    }

    val ESPRESSO = run {
        val text = Color(0xFFEFE6D8)
        EfAiPalette(
            theme = AppTheme.ESPRESSO, light = false,
            background = Color(0xFF0F0C0A), veil = Color(0xB3120E0B), veilStrong = Color(0xE617120F),
            surface = Color(0xEB1C1713), surfaceSolid = Color(0xFF1C1713), surfaceRaised = Color(0xFF2A221C),
            surfaceSunken = Color(0xFF14100D), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFC0B2A0), textMuted = Color(0xFF988B7A),
            accent = Color(0xFFC09A68), onAccent = Color(0xFF1A130C), accentInk = Color(0xFFD2AE7E),
            accentContainer = Color(0xFF3A2C1E), onAccentContainer = Color(0xFFEBD6B6),
            success = Color(0xFF8DBE8A), warning = Color(0xFFD9A55B), danger = Color(0xFFE48A78),
            displaySerif = true,
            swatch = listOf(Color(0xFF1C1713), Color(0xFF4A3727), Color(0xFFC09A68)),
        )
    }

    val OCEAN_DEPTH = run {
        val text = Color(0xFFE8F0F2)
        EfAiPalette(
            theme = AppTheme.OCEAN_DEPTH, light = false,
            background = Color(0xFF040B12), veil = Color(0xB3050E16), veilStrong = Color(0xE6081420),
            surface = Color(0xEB0C1824), surfaceSolid = Color(0xFF0C1824), surfaceRaised = Color(0xFF142332),
            surfaceSunken = Color(0xFF08111A), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFA9BCC3), textMuted = Color(0xFF7A8F98),
            accent = Color(0xFF63B7B3), onAccent = Color(0xFF04201F), accentInk = Color(0xFF82CBC7),
            accentContainer = Color(0xFF12343A), onAccentContainer = Color(0xFFC2E8E5),
            success = Color(0xFF6CCB9A), warning = Color(0xFFE0B66A), danger = Color(0xFFF08A80),
            swatch = listOf(Color(0xFF0C1824), Color(0xFF1D4E63), Color(0xFF63B7B3)),
        )
    }

    val LAVENDER_HAZE = run {
        val text = Color(0xFF1D1A24)
        EfAiPalette(
            theme = AppTheme.LAVENDER_HAZE, light = true,
            background = Color(0xFF0D0B12), veil = Color(0xE0F5F3F8), veilStrong = Color(0xF5F5F3F8),
            surface = Color(0xF5FCFBFD), surfaceSolid = Color(0xFFFCFBFD), surfaceRaised = Color(0xFFE5DFEE),
            surfaceSunken = Color(0xFFEFECF4), hairline = hair(text, true),
            text = text, textSecondary = Color(0xFF4A4458), textMuted = Color(0xFF676074),
            accent = Color(0xFF6A5799), onAccent = Color(0xFFFFFFFF), accentInk = Color(0xFF5C4A8C),
            accentContainer = Color(0xFFE6DEF2), onAccentContainer = Color(0xFF2C2150),
            success = Color(0xFF2F7D57), warning = Color(0xFF8F6512), danger = Color(0xFFB83A44),
            swatch = listOf(Color(0xFFFCFBFD), Color(0xFFCFC3E3), Color(0xFF6A5799)),
        )
    }

    val FOREST = run {
        val text = Color(0xFF1B1F1A)
        EfAiPalette(
            theme = AppTheme.FOREST, light = true,
            background = Color(0xFF0C0F0C), veil = Color(0xE0F3F1EA), veilStrong = Color(0xF5F3F1EA),
            surface = Color(0xF5FBFAF5), surfaceSolid = Color(0xFFFBFAF5), surfaceRaised = Color(0xFFE4E0D2),
            surfaceSunken = Color(0xFFEDEAE0), hairline = hair(text, true),
            text = text, textSecondary = Color(0xFF444E3E), textMuted = Color(0xFF5B6357),
            accent = Color(0xFF2F5D46), onAccent = Color(0xFFFFFFFF), accentInk = Color(0xFF2B5641),
            accentContainer = Color(0xFFDAE5D6), onAccentContainer = Color(0xFF173226),
            success = Color(0xFF2F7D4F), warning = Color(0xFF8F6512), danger = Color(0xFFB4362F),
            swatch = listOf(Color(0xFFFBFAF5), Color(0xFFA9B99B), Color(0xFF2F5D46)),
        )
    }

    // Night variants of the light themes, used when the user lets light themes follow a dark system.

    val GOLDEN_HOUR_NIGHT = run {
        val text = Color(0xFFEFE9DE)
        GOLDEN_HOUR.copy(
            light = false,
            veil = Color(0xB3141210), veilStrong = Color(0xE6161513),
            surface = Color(0xEB1C1A18), surfaceSolid = Color(0xFF1C1A18), surfaceRaised = Color(0xFF292622),
            surfaceSunken = Color(0xFF141311), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFBDB4A6), textMuted = Color(0xFF958E83),
            accent = Color(0xFFE0A64F), onAccent = Color(0xFF1F1404), accentInk = Color(0xFFE9B566),
            accentContainer = Color(0xFF3A2C14), onAccentContainer = Color(0xFFF5DDB0),
            success = Color(0xFF7FCB98), warning = Color(0xFFE3B565), danger = Color(0xFFF08A7E),
        )
    }

    val SNOWFALL_NIGHT = run {
        val text = Color(0xFFEEF0F5)
        SNOWFALL.copy(
            light = false,
            veil = Color(0xB30A0C12), veilStrong = Color(0xE60B0D14),
            surface = Color(0xEB11141C), surfaceSolid = Color(0xFF11141C), surfaceRaised = Color(0xFF1C2029),
            surfaceSunken = Color(0xFF0A0C12), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFADB3C1), textMuted = Color(0xFF81899C),
            accent = Color(0xFF9CC3E6), onAccent = Color(0xFF0B1A2A), accentInk = Color(0xFFA9CCEC),
            accentContainer = Color(0xFF1B2D40), onAccentContainer = Color(0xFFD3E6F7),
            success = Color(0xFF6CCB9A), warning = Color(0xFFE0B66A), danger = Color(0xFFF08A80),
        )
    }

    val LAVENDER_HAZE_NIGHT = run {
        val text = Color(0xFFEEEAF4)
        LAVENDER_HAZE.copy(
            light = false,
            veil = Color(0xB30E0C13), veilStrong = Color(0xE60F0D14),
            surface = Color(0xEB17141D), surfaceSolid = Color(0xFF17141D), surfaceRaised = Color(0xFF231F2B),
            surfaceSunken = Color(0xFF100E15), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFB8B1C6), textMuted = Color(0xFF8E879D),
            accent = Color(0xFFB7A6E0), onAccent = Color(0xFF1E1533), accentInk = Color(0xFFC2B3EA),
            accentContainer = Color(0xFF2E2642), onAccentContainer = Color(0xFFE4DCF6),
            success = Color(0xFF7CCB9C), warning = Color(0xFFE0B66A), danger = Color(0xFFF08A8E),
        )
    }

    val FOREST_NIGHT = run {
        val text = Color(0xFFECEEE6)
        FOREST.copy(
            light = false,
            veil = Color(0xB30C0F0C), veilStrong = Color(0xE60D100D),
            surface = Color(0xEB151915), surfaceSolid = Color(0xFF151915), surfaceRaised = Color(0xFF20251F),
            surfaceSunken = Color(0xFF0E110E), hairline = hair(text, false),
            text = text, textSecondary = Color(0xFFB2B9A9), textMuted = Color(0xFF878F80),
            accent = Color(0xFF8DB596), onAccent = Color(0xFF0E2016), accentInk = Color(0xFF9CC2A4),
            accentContainer = Color(0xFF22352A), onAccentContainer = Color(0xFFD3E7D7),
            success = Color(0xFF7FCB98), warning = Color(0xFFE0B66A), danger = Color(0xFFF08A7E),
        )
    }

    /** The palette for [theme]; [night] picks the dark variant of a light theme when it has one. */
    fun of(theme: AppTheme, night: Boolean): EfAiPalette = if (!night) of(theme) else when (theme) {
        AppTheme.GOLDEN_HOUR -> GOLDEN_HOUR_NIGHT
        AppTheme.SNOWFALL -> SNOWFALL_NIGHT
        AppTheme.LAVENDER_HAZE -> LAVENDER_HAZE_NIGHT
        AppTheme.FOREST -> FOREST_NIGHT
        else -> of(theme)
    }

    val all: List<EfAiPalette> get() = AppTheme.entries.map { of(it) } +
        listOf(GOLDEN_HOUR_NIGHT, SNOWFALL_NIGHT, LAVENDER_HAZE_NIGHT, FOREST_NIGHT)

    fun of(theme: AppTheme): EfAiPalette = when (theme) {
        AppTheme.EVENT_HORIZON -> EVENT_HORIZON
        AppTheme.MIDNIGHT -> MIDNIGHT
        AppTheme.GOLDEN_HOUR -> GOLDEN_HOUR
        AppTheme.CHERRY_RED -> CHERRY_RED
        AppTheme.SNOWFALL -> SNOWFALL
        AppTheme.ESPRESSO -> ESPRESSO
        AppTheme.OCEAN_DEPTH -> OCEAN_DEPTH
        AppTheme.LAVENDER_HAZE -> LAVENDER_HAZE
        AppTheme.FOREST -> FOREST
    }
}
