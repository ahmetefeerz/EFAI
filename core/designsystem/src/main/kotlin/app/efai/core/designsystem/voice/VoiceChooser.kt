package app.efai.core.designsystem.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.R
import app.efai.protocol.VoiceCatalog
import app.efai.protocol.VoiceOption
import kotlinx.coroutines.flow.StateFlow

/** Prefix the speaker uses in its speaking id while a voice sample plays (Speaker.PREVIEW_PREFIX). */
private const val PREVIEW = "preview:"

/**
 * Natural-voice picker, grouped into female and male voices. Tapping a voice selects it and plays a
 * short sample; the play button replays or stops it. Works the same in onboarding and settings.
 *
 * [speaking] is the speaker's speaking id; [preview] plays (key, sample text, language, onUnavailable).
 */
@Composable
fun VoiceChooser(
    selected: String,
    onSelect: (String) -> Unit,
    speaking: StateFlow<String?>,
    preview: (key: String, text: String, language: String, onUnavailable: () -> Unit) -> Unit,
    stop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by speaking.collectAsStateWithLifecycle()
    val playing = now?.takeIf { it.startsWith(PREVIEW) }?.removePrefix(PREVIEW)
    var female by rememberSaveable { mutableStateOf(VoiceCatalog.find(selected)?.female ?: true) }
    var unavailable by remember { mutableStateOf(false) }
    val sample = stringResource(R.string.voice_preview_sample)
    val lang = stringResource(R.string.voice_preview_lang)
    fun play(key: String) { unavailable = false; preview(key, sample, lang) { unavailable = true } }
    DisposableEffect(Unit) { onDispose { if (speaking.value?.startsWith(PREVIEW) == true) stop() } }

    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in listOf(true, false)) {
                FilterChip(
                    selected = female == f,
                    onClick = { female = f },
                    label = { Text(stringResource(if (f) R.string.voice_gender_female else R.string.voice_gender_male)) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = EfAiColors.panelRaised,
                        labelColor = EfAiColors.textMuted,
                        selectedContainerColor = EfAiColors.gold,
                        selectedLabelColor = EfAiColors.space,
                    ),
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 4.dp).selectableGroup()) {
            for (v in VoiceCatalog.ALL.filter { it.female == female }) {
                VoiceRow(
                    v,
                    chosen = v.key == selected,
                    isPlaying = v.key == playing,
                    onChoose = { onSelect(v.key); play(v.key) },
                    onPlay = { if (v.key == playing) stop() else play(v.key) },
                )
            }
        }
        if (unavailable) {
            Text(
                stringResource(R.string.voice_preview_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = EfAiColors.danger,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun VoiceRow(v: VoiceOption, chosen: Boolean, isPlaying: Boolean, onChoose: () -> Unit, onPlay: () -> Unit) {
    val name = if (v.azureName == null) stringResource(R.string.voice_standard) else v.label.removeSuffix(" HD")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = chosen, onClick = onChoose, role = Role.RadioButton)
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = chosen, onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = EfAiColors.gold, unselectedColor = EfAiColors.textMuted),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                if (v.hd) {
                    Text(
                        "HD",
                        style = MaterialTheme.typography.labelSmall,
                        color = EfAiColors.space,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(4.dp))
                            .background(EfAiColors.teal).padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                stringResource(
                    when {
                        v.azureName == null -> R.string.voice_desc_standard
                        v.hd -> R.string.voice_desc_hd
                        else -> R.string.voice_desc_multi
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = EfAiColors.textMuted,
            )
        }
        IconButton(onClick = onPlay) {
            Icon(
                if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (isPlaying) R.string.voice_preview_stop else R.string.voice_preview_play, name),
                tint = if (isPlaying) EfAiColors.gold else EfAiColors.text,
            )
        }
    }
}
