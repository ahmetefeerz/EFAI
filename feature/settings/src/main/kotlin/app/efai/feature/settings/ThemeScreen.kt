package app.efai.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.EfAiPalettes
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.ThemePreview
import app.efai.core.designsystem.themeName
import app.efai.domain.model.AppTheme
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus

/**
 * Theme picker. Each card is a live miniature of the chat screen in that theme; picking one
 * switches the whole app (and the sky) at once, with a short colour cross-fade.
 */
@Composable
fun ThemeScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: SettingsViewModel = viewModel { SettingsViewModel(services) }
    val s by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    val settings = s ?: return
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()

    Column(Modifier.fillMaxSize().background(EfAiColors.veilStrong)) {
        SceneTopBar(stringResource(R.string.theme_title), onBack = back)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(152.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.navigationBarsPadding(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.theme_desc) + " " + stringResource(R.string.theme_scene),
                    style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted,
                )
            }
            items(AppTheme.entries, key = { it.name }) { t ->
                val selected = t == settings.theme
                val palette = EfAiPalettes.of(t, settings.themeFollowsSystemDark && systemDark)
                val name = stringResource(themeName(t))
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected = selected, role = Role.RadioButton) { vm.update { it.copy(theme = t) } }
                        .padding(2.dp),
                ) {
                    ThemePreview(
                        palette,
                        Modifier.fillMaxWidth().aspectRatio(0.78f)
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) EfAiColors.gold else EfAiColors.outline,
                                RoundedCornerShape(12.dp),
                            ),
                    )
                    Row(Modifier.padding(top = 8.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(if (palette.light) R.string.theme_light else R.string.theme_dark),
                                style = MaterialTheme.typography.bodySmall, color = EfAiColors.textFaint,
                            )
                        }
                        if (selected) Icon(Icons.Filled.CheckCircle, stringResource(R.string.theme_sel), tint = EfAiColors.gold, modifier = Modifier.size(20.dp))
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable { vm.update { it.copy(themeFollowsSystemDark = !it.themeFollowsSystemDark) } }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.theme_night), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.theme_night_desc), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
                        }
                        Switch(checked = settings.themeFollowsSystemDark, onCheckedChange = { v -> vm.update { it.copy(themeFollowsSystemDark = v) } })
                    }
                    OutlinedButton(
                        onClick = { vm.update { it.copy(theme = AppTheme.DEFAULT, themeFollowsSystemDark = false) } },
                        enabled = settings.theme != AppTheme.DEFAULT || settings.themeFollowsSystemDark,
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text(stringResource(R.string.theme_restore)) }
                }
            }
        }
    }
}
