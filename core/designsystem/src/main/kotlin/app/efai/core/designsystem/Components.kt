package app.efai.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Readable translucent surface used for every content card over the 3D scene. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    color: Color = EfAiColors.panel,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    // Panels carry their own text colour: they may sit on the scene, where the ambient content
    // colour is the light on-scene one even in a light theme.
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides EfAiColors.text) {
        Column(
            modifier
                .clip(shape)
                .background(color)
                .border(1.dp, EfAiColors.outline, shape)
                .padding(padding),
            content = content,
        )
    }
}

/**
 * For screens drawn straight on the 3D scene (home, onboarding, the avatar editor, games): the
 * scene is space in every theme, so loose text and icons use the light on-scene colour.
 */
@Composable
fun OnScene(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides EfAiColors.onScene, content = content)
}

/** Simple top bar that sits on the scene: back button, title, trailing actions. */
@Composable
fun SceneTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
        } else {
            Box(Modifier.size(12.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp), content = actions)
    }
}

@Composable
fun ActionChip(label: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) } },
        modifier = modifier,
        colors = AssistChipDefaults.assistChipColors(
            containerColor = EfAiColors.panelRaised,
            labelColor = EfAiColors.text,
            leadingIconContentColor = EfAiColors.gold,
        ),
        border = AssistChipDefaults.assistChipBorder(enabled = enabled, borderColor = EfAiColors.outline),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    // Sentence case at normal tracking; hierarchy from size and colour, not capitals.
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = EfAiColors.textMuted,
        modifier = modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
    )
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(color))
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    GlassPanel(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted, modifier = Modifier.padding(top = 4.dp))
        if (action != null) Box(Modifier.padding(top = 12.dp)) { action() }
    }
}
