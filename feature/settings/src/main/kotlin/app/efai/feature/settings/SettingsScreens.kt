package app.efai.feature.settings

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ConnectionChip
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.SectionTitle
import app.efai.core.designsystem.connectionLabel
import app.efai.domain.model.AppSettings
import app.efai.domain.model.CinematicMode
import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.model.QualityTier
import app.efai.domain.model.ReducedMotionPref
import app.efai.domain.model.ResponseLanguage
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import app.efai.protocol.Tier
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val services: EfAiServices) : ViewModel() {
    val settings = services.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val connection = services.connection.state
    val buildDefaultUrl = services.buildDefaultBackendUrl
    fun update(t: (AppSettings) -> AppSettings) { viewModelScope.launch { services.settings.update(t) } }
    fun refresh() = services.connection.refresh()

    fun export(onReady: (String) -> Unit) { viewModelScope.launch { onReady(services.dataControls.exportAll()) } }
    fun deleteAll(done: () -> Unit) { viewModelScope.launch { services.dataControls.deleteAllContent(); done() } }
    fun resetSettings(done: () -> Unit) { viewModelScope.launch { services.dataControls.resetSettings(); done() } }
    fun setBackendUrl(url: String) {
        viewModelScope.launch { services.settings.update { it.copy(backendUrl = url.trim()) }; services.connection.refresh() }
    }
}

data class SettingsActions(
    val back: () -> Unit,
    val openConnection: () -> Unit,
    val openPrivacy: () -> Unit,
    val openLicenses: () -> Unit,
    val openAvatar: () -> Unit,
    val openTheme: () -> Unit = {},
    val shareExport: (String) -> Unit,
    val replayOnboarding: () -> Unit,
    val versionName: String = "",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <E> Choice(title: Int, values: List<E>, selected: E, label: (E) -> Int, onSelect: (E) -> Unit, desc: Int? = null) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        desc?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { v -> FilterChip(selected = v == selected, onClick = { onSelect(v) }, label = { Text(stringResource(label(v))) }) }
        }
    }
}

@Composable
private fun Toggle(title: Int, checked: Boolean, desc: Int? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            desc?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Link(title: Int, onClick: () -> Unit) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.bodyLarge,
        color = EfAiColors.gold,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
    )
}

@Composable
fun SettingsScreen(services: EfAiServices, scene: BlackHoleSceneController, actions: SettingsActions) {
    val vm: SettingsViewModel = viewModel { SettingsViewModel(services) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val sceneStatus by scene.status.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    val settings = s ?: return

    Column(Modifier.fillMaxSize().background(EfAiColors.veilStrong)) {
        SceneTopBar(stringResource(R.string.home_settings), onBack = actions.back)
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.theme_appearance))
                    Row(
                        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .clickable(onClick = actions.openTheme).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        app.efai.core.designsystem.ThemePreview(
                            app.efai.core.designsystem.EfAiPalettes.of(settings.theme),
                            Modifier.size(width = 56.dp, height = 72.dp),
                        )
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(stringResource(R.string.theme_title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(app.efai.core.designsystem.themeName(settings.theme)),
                                style = MaterialTheme.typography.bodyMedium, color = EfAiColors.gold,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = EfAiColors.textFaint)
                    }
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.set_graphics))
                    Choice(
                        R.string.set_profile, GraphicsProfile.entries, settings.graphicsProfile,
                        { when (it) { GraphicsProfile.AUTO -> R.string.gp_auto; GraphicsProfile.ULTRA -> R.string.gp_ultra; GraphicsProfile.HIGH -> R.string.gp_high; GraphicsProfile.MEDIUM -> R.string.gp_medium; GraphicsProfile.LOW -> R.string.gp_low } },
                        { v -> vm.update { it.copy(graphicsProfile = v) } }, R.string.set_profile_desc,
                    )
                    Text(
                        stringResource(
                            R.string.set_scene_status,
                            stringResource(when (sceneStatus.effectiveTier) { QualityTier.ULTRA -> R.string.gp_ultra; QualityTier.HIGH -> R.string.gp_high; QualityTier.MEDIUM -> R.string.gp_medium; QualityTier.LOW -> R.string.gp_low }),
                            sceneStatus.averageFps.toInt(),
                        ) + if (sceneStatus.fallback) " · " + stringResource(R.string.set_scene_fallback) else "",
                        style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted,
                    )
                    Toggle(R.string.set_auto_adjust, settings.autoQualityAdjust, R.string.set_auto_adjust_desc) { v -> vm.update { it.copy(autoQualityAdjust = v) } }
                    Choice(
                        R.string.set_power, PowerMode.entries, settings.powerMode,
                        { when (it) { PowerMode.BALANCED -> R.string.pm_auto; PowerMode.HIGH_QUALITY -> R.string.pm_quality; PowerMode.BATTERY_SAVER -> R.string.pm_battery } },
                        { v -> vm.update { it.copy(powerMode = v) } },
                    )
                    Choice(
                        R.string.set_reduced_motion, ReducedMotionPref.entries, settings.reducedMotion,
                        { when (it) { ReducedMotionPref.SYSTEM -> R.string.rm_system; ReducedMotionPref.ON -> R.string.rm_on; ReducedMotionPref.OFF -> R.string.rm_off } },
                        { v -> vm.update { it.copy(reducedMotion = v) } }, R.string.set_reduced_motion_desc,
                    )
                    Choice(
                        R.string.set_cinematic, CinematicMode.entries, settings.cinematicMode,
                        { when (it) { CinematicMode.FULL -> R.string.cm_full; CinematicMode.SHORT -> R.string.cm_short; CinematicMode.OFF -> R.string.cm_off } },
                        { v -> vm.update { it.copy(cinematicMode = v) } }, R.string.set_cinematic_desc,
                    )
                    Text(stringResource(R.string.world_particles), style = MaterialTheme.typography.bodyLarge)
                    Slider(value = settings.particleDensity, onValueChange = { v -> vm.update { it.copy(particleDensity = v) } })
                    Toggle(R.string.set_seasons, settings.seasonalTheme, R.string.set_seasons_desc) { v -> vm.update { it.copy(seasonalTheme = v) } }
                    Link(R.string.set_open_avatar, actions.openAvatar)
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.set_ai))
                    Choice(R.string.set_default_tier, Tier.entries, settings.defaultTier, { if (it == Tier.DEEP) R.string.tier_deep else R.string.tier_fast }, { v -> vm.update { it.copy(defaultTier = v) } }, R.string.set_tier_desc)
                    Choice(
                        R.string.set_language, ResponseLanguage.entries, settings.responseLanguage,
                        { when (it) { ResponseLanguage.AUTO -> R.string.lang_auto; ResponseLanguage.TURKISH -> R.string.lang_tr; ResponseLanguage.ENGLISH -> R.string.lang_en; ResponseLanguage.GERMAN -> R.string.lang_de; ResponseLanguage.FRENCH -> R.string.lang_fr; ResponseLanguage.SPANISH -> R.string.lang_es; ResponseLanguage.ARABIC -> R.string.lang_ar } },
                        { v -> vm.update { it.copy(responseLanguage = v) } },
                    )
                    Choice(
                        R.string.set_voice_replies, app.efai.domain.voice.VoiceReplies.entries, settings.voiceReplies,
                        {
                            when (it) {
                                app.efai.domain.voice.VoiceReplies.OFF -> R.string.voice_replies_off
                                app.efai.domain.voice.VoiceReplies.VOICE_ONLY -> R.string.voice_replies_voice
                                app.efai.domain.voice.VoiceReplies.ALWAYS -> R.string.voice_replies_always
                            }
                        },
                        { v -> vm.update { it.copy(voiceReplies = v) } },
                        R.string.set_voice_replies_desc,
                    )
                    Choice(
                        R.string.set_voice_engine, app.efai.domain.voice.VoiceEngine.entries, settings.voiceEngine,
                        {
                            when (it) {
                                app.efai.domain.voice.VoiceEngine.NATURAL -> R.string.voice_engine_natural
                                app.efai.domain.voice.VoiceEngine.DEVICE -> R.string.voice_engine_device
                            }
                        },
                        { v -> vm.update { it.copy(voiceEngine = v) } },
                        R.string.set_voice_engine_desc,
                    )
                    if (settings.voiceEngine == app.efai.domain.voice.VoiceEngine.NATURAL) {
                        Text(stringResource(R.string.set_voice_gender), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
                        app.efai.core.designsystem.voice.VoiceChooser(
                            selected = settings.voice,
                            onSelect = { v -> vm.update { it.copy(voice = v) } },
                            speaking = services.speaker.speakingId,
                            preview = services.speaker::preview,
                            stop = services.speaker::stop,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(stringResource(R.string.set_connection), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        ConnectionChip(connection, onClick = actions.openConnection)
                    }
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.set_experience))
                    Toggle(R.string.world_reactions, settings.avatarReactions, R.string.set_reactions_desc) { v -> vm.update { it.copy(avatarReactions = v) } }
                    Toggle(R.string.set_motion_parallax, settings.motionParallax, R.string.set_motion_parallax_desc) { v -> vm.update { it.copy(motionParallax = v) } }
                    Toggle(R.string.set_sound, settings.soundEnabled) { v -> vm.update { it.copy(soundEnabled = v) } }
                    Toggle(R.string.set_haptics, settings.hapticsEnabled) { v -> vm.update { it.copy(hapticsEnabled = v) } }
                    Toggle(R.string.set_games, settings.gamesEnabled, R.string.set_games_desc) { v -> vm.update { it.copy(gamesEnabled = v) } }
                    Link(R.string.set_replay_onboarding, actions.replayOnboarding)
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.set_privacy))
                    Toggle(R.string.set_hide_titles, settings.hideTitlesInMap, R.string.set_hide_titles_desc) { v -> vm.update { it.copy(hideTitlesInMap = v) } }
                    Toggle(R.string.memory_title, settings.worldMemoryEnabled, R.string.memory_body) { v -> vm.update { it.copy(worldMemoryEnabled = v) } }
                    Link(R.string.set_privacy_map, actions.openPrivacy)
                    Link(R.string.set_export_all) { vm.export(actions.shareExport) }
                    Link(R.string.set_reset) { confirmReset = true }
                    Text(
                        stringResource(R.string.set_delete_all),
                        color = EfAiColors.danger,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable { confirmDelete = true }.padding(vertical = 12.dp),
                    )
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.set_about))
                    app.efai.core.designsystem.EfAiBrand(Modifier.padding(bottom = 10.dp), markSize = 56.dp, subtitle = stringResource(R.string.about_version, actions.versionName))
                    Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                    Link(R.string.set_licenses, actions.openLicenses)
                }
            }
            item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.set_delete_all)) },
        text = { Text(stringResource(R.string.set_delete_all_body)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteAll {} }) { Text(stringResource(R.string.action_delete), color = EfAiColors.danger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.set_reset)) },
        text = { Text(stringResource(R.string.set_reset_body)) },
        confirmButton = { TextButton(onClick = { confirmReset = false; vm.resetSettings {} }) { Text(stringResource(R.string.action_reset)) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Honest connection status + data-flow explanation + backend address. */
@Composable
fun ConnectionScreen(services: EfAiServices, back: () -> Unit) {
    val vm: SettingsViewModel = viewModel { SettingsViewModel(services) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var url by remember(s?.backendUrl) { mutableStateOf(s?.backendUrl.orEmpty()) }
    LaunchedEffect(Unit) { vm.refresh() }
    Column(Modifier.fillMaxSize().background(EfAiColors.veilStrong)) {
        SceneTopBar(stringResource(R.string.set_connection), onBack = back)
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text(connectionLabel(connection), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.conn_explain), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                    OutlinedButton(onClick = vm::refresh, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.action_retry)) }
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.conn_flow_title))
                    Text(stringResource(R.string.conn_flow_body), style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.conn_server_title))
                    Text(stringResource(R.string.conn_server_body), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
                    OutlinedTextField(
                        value = url, onValueChange = { url = it.take(200) }, singleLine = true,
                        placeholder = { Text(vm.buildDefaultUrl.ifBlank { "https://…" }) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { vm.setBackendUrl(url) }) { Text(stringResource(R.string.action_save)) }
                        TextButton(onClick = { url = ""; vm.setBackendUrl("") }) { Text(stringResource(R.string.conn_use_default)) }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}

@Composable
fun InfoScreen(title: Int, body: Int, back: () -> Unit) {
    Column(Modifier.fillMaxSize().background(EfAiColors.veilStrong)) {
        SceneTopBar(stringResource(title), onBack = back)
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item { Text(stringResource(body), style = MaterialTheme.typography.bodyMedium) }
            item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
        }
    }
}
