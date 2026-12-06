package app.efai.feature.avatar

import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.SectionTitle
import app.efai.domain.model.AmbientTheme
import app.efai.domain.model.AppSettings
import app.efai.domain.model.AvatarAccessory
import app.efai.domain.model.AvatarConfig
import app.efai.domain.model.AvatarExpression
import app.efai.domain.model.AvatarFamily
import app.efai.domain.model.AvatarMaterial
import app.efai.domain.model.AvatarMotion
import app.efai.domain.model.DiskPalette
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AvatarViewModel(private val services: EfAiServices) : ViewModel() {
    val settings = services.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun update(t: (AppSettings) -> AppSettings) { viewModelScope.launch { services.settings.update(t) } }
    fun avatar(t: (AvatarConfig) -> AvatarConfig) = update { it.copy(avatar = t(it.avatar)) }
    fun finishOnboarding() = update { it.copy(onboardingDone = true) }

    /** State of the "describe your character" conversation. */
    data class DesignState(
        val busy: Boolean = false,
        val summary: String? = null,
        val error: Int? = null,
        val previous: AvatarConfig? = null,
        val turns: List<app.efai.core.data.repo.CharacterDesigner.Turn> = emptyList(),
    )
    val design = kotlinx.coroutines.flow.MutableStateFlow(DesignState())
    private var job: kotlinx.coroutines.Job? = null

    fun describe(prompt: String) {
        val current = settings.value?.avatar ?: return
        if (prompt.isBlank() || design.value.busy) return
        design.value = design.value.copy(busy = true, error = null)
        job = viewModelScope.launch {
            try {
                val spec = services.designer.design(prompt, current, design.value.turns)
                val json = app.efai.protocol.EfAiJson.encodeToString(app.efai.protocol.AvatarSpec.serializer(), spec)
                avatar { app.efai.domain.model.AvatarSpecs.toConfig(spec, it) }
                design.value = design.value.copy(
                    busy = false, summary = spec.summary.ifBlank { spec.name },
                    previous = design.value.previous ?: current,
                    turns = design.value.turns + app.efai.core.data.repo.CharacterDesigner.Turn(prompt.trim(), json),
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                design.value = design.value.copy(busy = false); throw e
            } catch (e: app.efai.core.data.net.ChatException) {
                design.value = design.value.copy(busy = false, error = when (e.kind) {
                    app.efai.core.data.net.ChatErrorKind.OFFLINE -> R.string.design_err_offline
                    app.efai.core.data.net.ChatErrorKind.QUOTA_EXHAUSTED, app.efai.core.data.net.ChatErrorKind.RATE_LIMITED -> R.string.design_err_quota
                    app.efai.core.data.net.ChatErrorKind.INVALID_RESPONSE -> R.string.design_err_invalid
                    else -> R.string.design_err_generic
                })
            }
        }
    }

    fun cancelDesign() { job?.cancel() }

    /** Restores the character from before this design session. */
    fun undoDesign() {
        design.value.previous?.let { prev -> avatar { prev } }
        design.value = DesignState()
    }
}

/** Curated hues (degrees) instead of a rainbow slider: restrained, all readable on the dark scene. */
private val SWATCHES = listOf(0.60f, 0.55f, 0.50f, 0.42f, 0.12f, 0.08f, 0.02f, 0.78f, 0.70f)

private fun familyLabel(f: AvatarFamily) = when (f) {
    AvatarFamily.PUFF -> R.string.av_family_puff; AvatarFamily.PRISM -> R.string.av_family_prism
    AvatarFamily.COG -> R.string.av_family_cog; AvatarFamily.SPROUT -> R.string.av_family_sprout
}
private fun materialLabel(m: AvatarMaterial) = when (m) {
    AvatarMaterial.MATTE -> R.string.av_mat_matte; AvatarMaterial.GLOSSY -> R.string.av_mat_glossy
    AvatarMaterial.METAL -> R.string.av_mat_metal; AvatarMaterial.GLOW -> R.string.av_mat_glow
}
private fun expressionLabel(e: AvatarExpression) = when (e) {
    AvatarExpression.CHEERFUL -> R.string.av_exp_cheerful; AvatarExpression.CURIOUS -> R.string.av_exp_curious
    AvatarExpression.SERENE -> R.string.av_exp_serene; AvatarExpression.SLEEPY -> R.string.av_exp_sleepy
}
private fun accessoryLabel(a: AvatarAccessory) = when (a) {
    AvatarAccessory.NONE -> R.string.av_acc_none; AvatarAccessory.HALO -> R.string.av_acc_halo
    AvatarAccessory.MOONS -> R.string.av_acc_moons; AvatarAccessory.VISOR -> R.string.av_acc_visor
}
private fun motionLabel(m: AvatarMotion) = when (m) {
    AvatarMotion.FLOAT -> R.string.av_motion_float; AvatarMotion.BOUNCE -> R.string.av_motion_bounce; AvatarMotion.ORBIT -> R.string.av_motion_orbit
}
fun paletteLabel(p: DiskPalette) = when (p) {
    DiskPalette.GOLDEN_HORIZON -> R.string.pal_golden; DiskPalette.COLD_NEBULA -> R.string.pal_cold
    DiskPalette.RED_GIANT -> R.string.pal_red; DiskPalette.AURORA -> R.string.pal_aurora
}
fun ambientLabel(a: AmbientTheme) = when (a) {
    AmbientTheme.DEEP_SPACE -> R.string.amb_deep; AmbientTheme.VIOLET_MIST -> R.string.amb_violet; AmbientTheme.GLACIER -> R.string.amb_glacier
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <E> ChipGroup(values: List<E>, selected: E, label: @Composable (E) -> String, onSelect: (E) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { v -> FilterChip(selected = v == selected, onClick = { onSelect(v) }, label = { Text(label(v)) }) }
    }
}

/** Live avatar + world editor: every change is applied to the running scene immediately. */
@Composable
fun AvatarEditorScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit, openStudio: (() -> Unit)? = null) {
    val vm: AvatarViewModel = viewModel { AvatarViewModel(services) }
    val s by vm.settings.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.AVATAR_EDITOR) }
    val settings = s ?: return
    Column(Modifier.fillMaxSize()) {
        SceneTopBar(stringResource(R.string.av_title), onBack = back)
        // Upper area intentionally transparent: the scene renders the avatar there.
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.30f))
        GlassPanel(Modifier.fillMaxSize().padding(horizontal = 8.dp), corner = 18.dp, color = EfAiColors.panelSolid.copy(alpha = 0.94f)) {
            if (openStudio != null) {
                val chars by services.characters.characters.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { services.characters.load() }
                val active = settings.avatar.characterId?.let { id -> chars.firstOrNull { it.id == id } }
                StudioEntry(openStudio, active?.name?.ifBlank { "EfAi" }) { vm.avatar { it.copy(characterId = null) } }
            }
            EditorControls(settings, vm)
        }
    }
}

@Composable
private fun EditorControls(settings: AppSettings, vm: AvatarViewModel, showDesigner: Boolean = true) {
    val a = settings.avatar
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        if (showDesigner) DesignSection(vm)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.av_visible), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.av_visible_desc), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
            }
            Switch(checked = a.visible, onCheckedChange = { v -> vm.avatar { it.copy(visible = v) } })
        }
        if (a.visible) {
            SectionTitle(stringResource(R.string.av_family))
            ChipGroup(AvatarFamily.entries, a.family, { stringResource(familyLabel(it)) }) { v -> vm.avatar { it.copy(family = v, characterId = null) } }
            SectionTitle(stringResource(R.string.av_color))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SWATCHES.forEachIndexed { i, h ->
                    val selected = kotlin.math.abs(a.hue - h) < 0.015f
                    val label = stringResource(R.string.av_swatch, i + 1)
                    Box(
                        Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Color.hsv(h * 360f, 0.38f, 0.82f))
                            .then(if (selected) Modifier.border(2.dp, EfAiColors.text, androidx.compose.foundation.shape.CircleShape) else Modifier)
                            .clickable { vm.avatar { it.copy(hue = h) } }
                            .semantics { contentDescription = label; this.selected = selected },
                    )
                }
            }
            SectionTitle(stringResource(R.string.av_material))
            ChipGroup(AvatarMaterial.entries, a.material, { stringResource(materialLabel(it)) }) { v -> vm.avatar { it.copy(material = v) } }
            SectionTitle(stringResource(R.string.av_expression))
            ChipGroup(AvatarExpression.entries, a.expression, { stringResource(expressionLabel(it)) }) { v -> vm.avatar { it.copy(expression = v) } }
            SectionTitle(stringResource(R.string.av_accessory))
            ChipGroup(AvatarAccessory.entries, a.accessory, { stringResource(accessoryLabel(it)) }) { v -> vm.avatar { it.copy(accessory = v) } }
            SectionTitle(stringResource(R.string.av_motion))
            ChipGroup(AvatarMotion.entries, a.motion, { stringResource(motionLabel(it)) }) { v -> vm.avatar { it.copy(motion = v) } }
        }
        SectionTitle(stringResource(R.string.world_palette))
        ChipGroup(DiskPalette.entries, settings.diskPalette, { stringResource(paletteLabel(it)) }) { v -> vm.update { it.copy(diskPalette = v) } }
        SectionTitle(stringResource(R.string.world_ambient))
        ChipGroup(AmbientTheme.entries, settings.ambientTheme, { stringResource(ambientLabel(it)) }) { v -> vm.update { it.copy(ambientTheme = v) } }
        SectionTitle(stringResource(R.string.world_particles))
        Slider(value = settings.particleDensity, onValueChange = { v -> vm.update { it.copy(particleDensity = v) } })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.world_reactions), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = settings.avatarReactions, onCheckedChange = { v -> vm.update { it.copy(avatarReactions = v) } })
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** "Describe your character to EfAi": natural language in, a validated 3D character out. */
@Composable
private fun DesignSection(vm: AvatarViewModel) {
    val state by vm.design.collectAsStateWithLifecycle()
    var prompt by rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    SectionTitle(stringResource(R.string.design_title))
    Text(stringResource(R.string.design_body), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
    Spacer(Modifier.height(8.dp))
    androidx.compose.material3.OutlinedTextField(
        value = prompt,
        onValueChange = { prompt = it.take(400) },
        placeholder = { Text(stringResource(if (state.turns.isEmpty()) R.string.design_hint else R.string.design_hint_more)) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
        enabled = !state.busy,
        shape = RoundedCornerShape(12.dp),
    )
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.busy) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = EfAiColors.gold)
            Text(stringResource(R.string.design_busy), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::cancelDesign) { Text(stringResource(R.string.action_cancel)) }
        } else {
            Button(
                onClick = { vm.describe(prompt); prompt = "" },
                enabled = prompt.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = EfAiColors.gold, contentColor = Color(0xFF15120C)),
            ) { Text(stringResource(if (state.turns.isEmpty()) R.string.design_create else R.string.design_refine)) }
            if (state.previous != null) TextButton(onClick = vm::undoDesign) { Text(stringResource(R.string.design_undo)) }
        }
    }
    state.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)) }
    state.error?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.danger, modifier = Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(8.dp))
}

/** First-run: four short, skippable steps (welcome, character, voice, privacy). Never blocks using the app. */
@Composable
fun OnboardingScreen(services: EfAiServices, scene: BlackHoleSceneController, done: () -> Unit) {
    val vm: AvatarViewModel = viewModel { AvatarViewModel(services) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(step) { scene.setFocus(if (step == 1) SceneFocus.AVATAR_EDITOR else SceneFocus.HOME) }
    fun finish() { vm.finishOnboarding(); done() }
    Box(Modifier.fillMaxSize()) {
        TextButton(onClick = ::finish, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
            Text(stringResource(R.string.onb_skip))
        }
        GlassPanel(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().widthIn(max = 640.dp).navigationBarsPadding().padding(12.dp)
                .then(if (step == 1) Modifier.fillMaxHeight(0.62f) else if (step == 2) Modifier.fillMaxHeight(0.74f) else Modifier),
            corner = 18.dp,
        ) {
            when (step) {
                0 -> {
                    app.efai.core.designsystem.EfAiMark(72.dp, Modifier.align(Alignment.CenterHorizontally))
                    Text(stringResource(R.string.onb_welcome_title), style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.onb_welcome_body), style = MaterialTheme.typography.bodyLarge, color = EfAiColors.textMuted)
                }
                1 -> {
                    Text(stringResource(R.string.onb_avatar_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.onb_avatar_body), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                    s?.let { Box(Modifier.weight(1f)) { EditorControls(it, vm, showDesigner = false) } }
                }
                2 -> {
                    Text(stringResource(R.string.onb_voice_title), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.onb_voice_body), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                    s?.let { cur ->
                        app.efai.core.designsystem.voice.VoiceChooser(
                            selected = cur.voice,
                            onSelect = { v -> vm.update { it.copy(voice = v, voiceEngine = app.efai.domain.voice.VoiceEngine.NATURAL) } },
                            speaking = services.speaker.speakingId,
                            preview = services.speaker::preview,
                            stop = services.speaker::stop,
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                        )
                    }
                }
                else -> {
                    Text(stringResource(R.string.onb_privacy_title), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.onb_privacy_body), style = MaterialTheme.typography.bodyLarge, color = EfAiColors.textMuted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${step + 1} / $ONBOARDING_STEPS", color = EfAiColors.textMuted, textAlign = TextAlign.Start)
                Button(
                    onClick = { if (step < ONBOARDING_STEPS - 1) step++ else finish() },
                    colors = ButtonDefaults.buttonColors(containerColor = EfAiColors.gold, contentColor = Color(0xFF15120C)),
                ) { Text(stringResource(if (step < ONBOARDING_STEPS - 1) R.string.action_next else R.string.onb_start)) }
            }
        }
    }
}

private const val ONBOARDING_STEPS = 4

@Composable
private fun StudioEntry(open: () -> Unit, activeName: String?, useClassic: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(EfAiColors.gold.copy(alpha = 0.10f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = open)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.ViewInAr, null, tint = EfAiColors.gold)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stringResource(R.string.studio_title), style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
            if (activeName != null) {
                Text(stringResource(R.string.studio_entry_active, activeName), style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = EfAiColors.gold)
                androidx.compose.material3.TextButton(onClick = useClassic, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(stringResource(R.string.studio_use_classic))
                }
            } else {
                Text(stringResource(R.string.studio_entry_desc), style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
            }
        }
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = EfAiColors.textMuted)
    }
}
