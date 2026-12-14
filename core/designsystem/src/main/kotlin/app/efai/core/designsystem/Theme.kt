package app.efai.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.efai.domain.model.AppTheme

/**
 * The active theme's colours. Every getter reads [LocalEfAiPalette], so a subtree can be drawn in
 * another theme (the theme picker's previews do this) and a theme change animates everywhere.
 *
 * Names are roles, not hues: [gold] is kept as the historical name of the accent ink so older call
 * sites read naturally, but it is whatever the theme's accent is.
 */
object EfAiColors {
    val palette: EfAiPalette @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current

    /** Window background behind the scene. */
    val space: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.background
    val veil: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.veil
    val veilStrong: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.veilStrong
    val panel: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.surface
    val panelSolid: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.surfaceSolid
    val panelRaised: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.surfaceRaised
    val panelSunken: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.surfaceSunken
    val outline: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.hairline
    val text: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.text
    /** Supporting text (descriptions, secondary lines). */
    val textMuted: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.textSecondary
    /** Meta only: timestamps, counts, captions. */
    val textFaint: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.textMuted
    /** Accent as text, icon tint or thin line. */
    val gold: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.accentInk
    /** Accent as a fill (primary action), with [onAccent] on top. */
    val accent: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.accent
    val onAccent: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.onAccent
    val accentContainer: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.accentContainer
    val onAccentContainer: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.onAccentContainer
    /** A second, quieter signal (timers, hints): the accent ink, so a screen keeps one hue. */
    val teal: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.accentInk
    val danger: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.danger
    val success: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.success
    val warning: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.warning
    val userBubble: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.surfaceRaised
    val assistantBubble: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.surface
    /** Text drawn straight on the 3D scene, which is space in every theme. */
    val onScene: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.onScene
    val onSceneMuted: Color @Composable @ReadOnlyComposable get() = LocalEfAiPalette.current.onSceneMuted
}

/**
 * Fixed colours for illustrations (game art, planet colours, the avatar). They are part of the
 * picture, not of the interface, so they stay the same in every theme.
 */
object ArtColors {
    val gold = Color(0xFFE7D5B1)
    val amber = Color(0xFFD9A877)
    val coral = Color(0xFFD98F84)
    val violet = Color(0xFFA9A2D8)
    val teal = Color(0xFF8FC7C9)
    val ink = Color(0xFF15120C)
    val outline = Color(0x26D8DEF0)
    val text = Color(0xFFF3F1EC)
    val textMuted = Color(0xFFB9BFD3)
    val danger = Color(0xFFFF8A8A)
    val success = Color(0xFF8BE3B0)
}

val LocalEfAiPalette = compositionLocalOf { EfAiPalettes.EVENT_HORIZON }

@Immutable
/** [ambientMotion]: continuous decorative motion (planet orbit); off in UI tests so Compose can idle. */
data class EfAiExtras(val reducedMotion: Boolean = false, val ambientMotion: Boolean = true)

val LocalEfAiExtras = staticCompositionLocalOf { EfAiExtras() }

/** The one easing curve the interface uses (unslop motion pass). */
val EfAiEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Theme changes cross-fade every colour over this long; reduced motion switches at once. */
const val THEME_TRANSITION_MS = 360

fun colorSchemeOf(p: EfAiPalette): ColorScheme = if (p.light) {
    lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent,
        primaryContainer = p.accentContainer, onPrimaryContainer = p.onAccentContainer,
        secondary = p.accentInk, onSecondary = p.onAccent,
        secondaryContainer = p.accentContainer, onSecondaryContainer = p.onAccentContainer,
        tertiary = p.accentInk, onTertiary = p.onAccent,
        background = p.surfaceSolid, onBackground = p.text,
        surface = p.surfaceSolid, onSurface = p.text,
        surfaceVariant = p.surfaceRaised, onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.surfaceSolid, surfaceContainerLow = p.surfaceSolid,
        surfaceContainer = p.surfaceSolid, surfaceContainerHigh = p.surfaceRaised,
        surfaceContainerHighest = p.surfaceRaised,
        surfaceTint = Color.Transparent,
        inverseSurface = p.text, inverseOnSurface = p.surfaceSolid, inversePrimary = p.accentContainer,
        outline = p.textMuted, outlineVariant = p.hairline,
        error = p.danger, onError = Color.White,
        scrim = Color(0x99000000),
    )
} else {
    darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent,
        primaryContainer = p.accentContainer, onPrimaryContainer = p.onAccentContainer,
        secondary = p.accentInk, onSecondary = p.onAccent,
        secondaryContainer = p.accentContainer, onSecondaryContainer = p.onAccentContainer,
        tertiary = p.accentInk, onTertiary = p.onAccent,
        background = p.background, onBackground = p.text,
        surface = p.surfaceSolid, onSurface = p.text,
        surfaceVariant = p.surfaceRaised, onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.surfaceSunken, surfaceContainerLow = p.surfaceSolid,
        surfaceContainer = p.surfaceSolid, surfaceContainerHigh = p.surfaceRaised,
        surfaceContainerHighest = p.surfaceRaised,
        surfaceTint = Color.Transparent,
        inverseSurface = p.text, inverseOnSurface = p.surfaceSolid, inversePrimary = p.accentContainer,
        outline = p.textMuted, outlineVariant = p.hairline,
        error = p.danger, onError = Color(0xFF2A0505),
        scrim = Color(0xCC000000),
    )
}

/** Colour-by-colour blend of two palettes (used while a theme change animates). */
fun lerpPalette(a: EfAiPalette, b: EfAiPalette, t: Float): EfAiPalette {
    if (t <= 0f) return a
    if (t >= 1f) return b
    fun c(x: Color, y: Color) = lerp(x, y, t)
    return b.copy(
        background = c(a.background, b.background), veil = c(a.veil, b.veil), veilStrong = c(a.veilStrong, b.veilStrong),
        surface = c(a.surface, b.surface), surfaceSolid = c(a.surfaceSolid, b.surfaceSolid),
        surfaceRaised = c(a.surfaceRaised, b.surfaceRaised), surfaceSunken = c(a.surfaceSunken, b.surfaceSunken),
        hairline = c(a.hairline, b.hairline), text = c(a.text, b.text),
        textSecondary = c(a.textSecondary, b.textSecondary), textMuted = c(a.textMuted, b.textMuted),
        accent = c(a.accent, b.accent), onAccent = c(a.onAccent, b.onAccent), accentInk = c(a.accentInk, b.accentInk),
        accentContainer = c(a.accentContainer, b.accentContainer), onAccentContainer = c(a.onAccentContainer, b.onAccentContainer),
        success = c(a.success, b.success), warning = c(a.warning, b.warning), danger = c(a.danger, b.danger),
        light = if (t < 0.5f) a.light else b.light,
        displaySerif = if (t < 0.5f) a.displaySerif else b.displaySerif,
    )
}

/**
 * Type: weights 400 and 500, 600 only for the wordmark; hierarchy from size and colour.
 * Editorial themes set display and headline sizes in a serif.
 */
fun typographyOf(serifDisplay: Boolean): Typography {
    val base = Typography()
    val display = if (serifDisplay) FontFamily.Serif else FontFamily.Default
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = display, fontWeight = FontWeight.Normal),
        displayMedium = base.displayMedium.copy(fontFamily = display, fontWeight = FontWeight.Normal),
        displaySmall = base.displaySmall.copy(fontFamily = display, fontWeight = FontWeight.Normal, letterSpacing = 0.sp),
        headlineLarge = base.headlineLarge.copy(fontFamily = display, fontWeight = FontWeight.Normal),
        headlineMedium = base.headlineMedium.copy(fontFamily = display, fontWeight = FontWeight.Normal),
        headlineSmall = base.headlineSmall.copy(fontFamily = display, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
        labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Medium),
        bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.1.sp),
        bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp),
        bodySmall = base.bodySmall.copy(lineHeight = 18.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
    )
}

/** Nested radii: controls 8 to 10, cards 12 to 16, panels up to 20. */
private val shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

/** Draws [content] in [palette] without animation (previews, fixed-theme surfaces). */
@Composable
fun EfAiPaletteScope(palette: EfAiPalette, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalEfAiPalette provides palette) {
        MaterialTheme(colorScheme = colorSchemeOf(palette), typography = typographyOf(palette.displaySerif), shapes = shapes) {
            CompositionLocalProvider(LocalContentColor provides palette.text, content = content)
        }
    }
}

@Composable
fun EfAiTheme(
    /** Null while settings load: the default palette shows and the first real theme snaps in. */
    theme: AppTheme? = AppTheme.DEFAULT,
    night: Boolean = false,
    reducedMotion: Boolean = false,
    ambientMotion: Boolean = true,
    content: @Composable () -> Unit,
) {
    val target = EfAiPalettes.of(theme ?: AppTheme.DEFAULT, night)
    // Cross-fade from whatever is on screen now (even mid-transition) to the new palette.
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    var settled by remember { mutableStateOf(theme != null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target, theme != null) {
        if (target == to) { if (theme != null) settled = true; return@LaunchedEffect }
        from = lerpPalette(from, to, progress.value)
        to = target
        val first = !settled && theme != null
        if (theme != null) settled = true
        if (reducedMotion || first) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(THEME_TRANSITION_MS, easing = EfAiEasing))
        }
    }
    val shown = lerpPalette(from, to, progress.value)
    CompositionLocalProvider(LocalEfAiExtras provides EfAiExtras(reducedMotion, ambientMotion)) {
        EfAiPaletteScope(shown, content)
    }
}
