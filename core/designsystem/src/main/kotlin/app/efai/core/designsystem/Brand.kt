package app.efai.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The EfAi mark (tilted black hole, docs/brand). Decorative: the wordmark next to it carries the name. */
@Composable
fun EfAiMark(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.efai_mark), contentDescription = null, modifier = modifier.size(size))
}

/** Mark + "EfAi" wordmark, optionally with a quiet second line (version, tagline). */
@Composable
fun EfAiBrand(modifier: Modifier = Modifier, markSize: Dp = 44.dp, subtitle: String? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        EfAiMark(markSize)
        Spacer(Modifier.width(10.dp))
        Column {
            Text("EfAi", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp))
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted) }
        }
    }
}
