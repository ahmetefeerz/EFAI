package app.efai.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * EfAi colour tokens. Deep space blacks/navies with a restrained champagne accent taken from the
 * inner disk; saturated colours are reserved for status, never decoration.
 * Text colours are chosen for >= 7:1 contrast on [EfAiColors.panel] (WCAG AAA for body text).
 */
object EfAiColors {
    val space = Color(0xFF03040B)
    val night = Color(0xFF080C1C)
    val panel = Color(0xE60B1022)          // translucent, but dark enough for AAA contrast
    val panelSolid = Color(0xFF0B1022)
    val panelRaised = Color(0xF2141A33)
    val outline = Color(0x26D8DEF0)
    val text = Color(0xFFF3F1EC)
    val textMuted = Color(0xFFB9BFD3)
    val gold = Color(0xFFE7D5B1)          // champagne accent (kept name for call sites)
    val amber = Color(0xFFD9A877)
    val coral = Color(0xFFD98F84)
    val violet = Color(0xFFA9A2D8)
    val teal = Color(0xFF8FC7C9)
    val danger = Color(0xFFFF8A8A)
    val success = Color(0xFF8BE3B0)
    val userBubble = Color(0xFF1E2438)
    val assistantBubble = Color(0xF0101629)
}

@Immutable
/** [ambientMotion]: continuous decorative motion (planet orbit); off in UI tests so Compose can idle. */
data class EfAiExtras(val reducedMotion: Boolean = false, val ambientMotion: Boolean = true)

val LocalEfAiExtras = staticCompositionLocalOf { EfAiExtras() }

private val scheme = darkColorScheme(
    primary = EfAiColors.gold,
    onPrimary = Color(0xFF221500),
    primaryContainer = Color(0xFF3B2A10),
    onPrimaryContainer = EfAiColors.gold,
    secondary = EfAiColors.teal,
    onSecondary = Color(0xFF00201F),
    tertiary = EfAiColors.violet,
    onTertiary = Color(0xFF1C0B3A),
    background = EfAiColors.space,
    onBackground = EfAiColors.text,
    surface = EfAiColors.panelSolid,
    onSurface = EfAiColors.text,
    surfaceVariant = Color(0xFF161C36),
    onSurfaceVariant = EfAiColors.textMuted,
    surfaceContainer = Color(0xFF10162B),
    surfaceContainerHigh = Color(0xFF151C35),
    surfaceContainerHighest = Color(0xFF1B2340),
    surfaceContainerLow = Color(0xFF0D1226),
    outline = Color(0xFF59618A),
    outlineVariant = Color(0xFF2A3156),
    error = EfAiColors.danger,
    onError = Color(0xFF3A0000),
    scrim = Color(0xCC000000),
)

private val base = Typography()
private val typography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Light, letterSpacing = 0.sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    bodyMedium = base.bodyMedium.copy(lineHeight = 21.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
)

private val shapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
)

@Composable
fun EfAiTheme(reducedMotion: Boolean = false, ambientMotion: Boolean = true, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalEfAiExtras provides EfAiExtras(reducedMotion, ambientMotion)) {
        MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes) {
            // Most panels are drawn over the scene without a Surface; without this the default
            // content color would be black and headings would vanish on dark glass.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides EfAiColors.text,
                content = content,
            )
        }
    }
}
