package app.efai.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.efai.domain.model.AppTheme

fun themeName(t: AppTheme): Int = when (t) {
    AppTheme.EVENT_HORIZON -> R.string.theme_event_horizon
    AppTheme.MIDNIGHT -> R.string.theme_midnight
    AppTheme.GOLDEN_HOUR -> R.string.theme_golden_hour
    AppTheme.CHERRY_RED -> R.string.theme_cherry_red
    AppTheme.SNOWFALL -> R.string.theme_snowfall
    AppTheme.ESPRESSO -> R.string.theme_espresso
    AppTheme.OCEAN_DEPTH -> R.string.theme_ocean_depth
    AppTheme.LAVENDER_HAZE -> R.string.theme_lavender_haze
    AppTheme.FOREST -> R.string.theme_forest
}

/**
 * A small, real chat screen drawn in [palette]: the scene behind a veil, a top bar, the user's
 * message, an answer panel with the accent on its label, and the composer with its send button.
 * It uses the same components and roles as the full screens, so what you see is what you get.
 * Decorative for screen readers: the card around it carries the theme's name.
 */
@Composable
fun ThemePreview(palette: EfAiPalette, modifier: Modifier = Modifier) {
    EfAiPaletteScope(palette) {
        val tiny = TextStyle(fontSize = 10.sp, lineHeight = 13.sp)
        Box(modifier.clip(RoundedCornerShape(12.dp)).clearAndSetSemantics { }) {
            SceneBackdrop(Modifier.fillMaxSize())
            Column(
                Modifier.fillMaxSize().background(palette.veilStrong).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("EfAi", style = tiny.copy(fontSize = 11.sp), color = palette.text, maxLines = 1)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    Text(
                        stringResource(R.string.theme_q),
                        style = tiny, color = palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 110.dp).clip(RoundedCornerShape(8.dp))
                            .background(palette.surfaceRaised).padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                GlassPanel(Modifier.fillMaxWidth(), corner = 8.dp, padding = 6.dp) {
                    Text("EfAi", style = tiny.copy(fontSize = 9.sp), color = palette.accentInk)
                    Text(stringResource(R.string.theme_a), style = tiny, color = palette.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(11.dp))
                            .background(palette.surface).border(1.dp, palette.hairline, RoundedCornerShape(11.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text(stringResource(R.string.theme_composer), style = tiny.copy(fontSize = 9.sp), color = palette.textMuted, maxLines = 1) }
                    Spacer(Modifier.size(4.dp))
                    Box(Modifier.size(22.dp).clip(CircleShape).background(palette.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = palette.onAccent, modifier = Modifier.size(12.dp))
                    }
                }
            }
        }
    }
}

/** A flat little black hole: the world every theme sits in. */
@Composable
private fun SceneBackdrop(modifier: Modifier) {
    Canvas(modifier.background(Color(0xFF05060C))) {
        val c = Offset(size.width * 0.5f, size.height * 0.38f)
        val r = size.minDimension * 0.2f
        drawOval(
            Brush.horizontalGradient(listOf(ArtColors.amber, ArtColors.gold, ArtColors.coral)),
            topLeft = Offset(c.x - r * 2.2f, c.y - r * 0.45f), size = Size(r * 4.4f, r * 0.9f),
            style = Stroke(width = r * 0.35f),
        )
        drawCircle(Color.Black, r, c)
        drawCircle(ArtColors.gold.copy(alpha = 0.8f), r * 1.06f, c, style = Stroke(width = r * 0.08f))
    }
}
