package app.efai.feature.universe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.EmptyState
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.domain.model.ConversationPlanet
import app.efai.domain.model.PlanetAppearance
import app.efai.domain.model.PlanetSizeMode
import app.efai.domain.model.PlanetSizing
import app.efai.domain.model.PlanetStyle
import app.efai.domain.model.PlanetSurface
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Loading / gone / loaded, so the editor never shows defaults for a planet it has not read yet. */
sealed interface PlanetEditorState {
    data object Loading : PlanetEditorState
    data object Missing : PlanetEditorState
    data class Ready(val planet: ConversationPlanet) : PlanetEditorState
}

class PlanetEditorViewModel(private val services: EfAiServices, private val conversationId: String) : ViewModel() {
    private val stored = MutableStateFlow<PlanetEditorState>(PlanetEditorState.Loading)
    val state: StateFlow<PlanetEditorState> = stored

    /**
     * Edits the database has not reflected yet (a slider being dragged, or a save still in flight). The UI
     * builds every edit on top of this, so two quick taps never overwrite each other with a stale value.
     */
    val draft = MutableStateFlow<PlanetAppearance?>(null)

    /** Saves run one at a time, in the order the user made them. */
    private val writes = Mutex()

    init {
        viewModelScope.launch {
            services.planets.observePlanet(conversationId).collect { p ->
                stored.value = if (p == null) PlanetEditorState.Missing else PlanetEditorState.Ready(p)
                // The newest edit has landed: show the stored value again.
                if (p != null && draft.value?.sanitized() == p.appearance) draft.value = null
            }
        }
    }

    /** Live preview only (slider drag). */
    fun preview(a: PlanetAppearance) { draft.value = a }

    /** Saves [a]; the home scene picks it up through the planet flow. */
    fun save(a: PlanetAppearance) {
        draft.value = a
        viewModelScope.launch { writes.withLock { services.planets.setAppearance(conversationId, a) } }
    }

    fun reset() {
        draft.value = null
        viewModelScope.launch { writes.withLock { services.planets.reset(conversationId) } }
    }
}

/**
 * Planet editor: size (automatic from the conversation, or the user's own, never overridden),
 * colour, surface, atmosphere, light, rings, style and name. Every change is saved on the device and
 * shows on the home scene's planet right away.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlanetEditorScreen(services: EfAiServices, scene: BlackHoleSceneController, conversationId: String, back: () -> Unit) {
    val vm: PlanetEditorViewModel = viewModel(key = "planet-$conversationId") { PlanetEditorViewModel(services, conversationId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }

    Column(Modifier.fillMaxSize().background(Color(0xB3030510))) {
        SceneTopBar(stringResource(R.string.planet_editor_title), onBack = back)
        when (val st = state) {
            PlanetEditorState.Loading -> Unit
            PlanetEditorState.Missing -> EmptyState(stringResource(R.string.planet_not_found), "", Modifier.fillMaxSize())
            is PlanetEditorState.Ready -> {
                val planet = st.planet
                val look = draft ?: planet.appearance
                val shown = planet.copy(appearance = look)
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlanetPreview(shown, Modifier.size(170.dp))
                    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        NameField(look.name.orEmpty()) { vm.save(look.copy(name = it)) }
                        SizeSection(planet, look, vm)
                        ColorSection(planet, look, vm)
                        GlassPanel(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.planet_surface), style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(look.surface == null, { vm.save(look.copy(surface = null)) }, { Text(stringResource(R.string.planet_surface_auto)) })
                                PlanetSurface.entries.forEach { s ->
                                    FilterChip(look.surface == s, { vm.save(look.copy(surface = s)) }, { Text(surfaceLabel(s)) })
                                }
                            }
                        }
                        GlassPanel(Modifier.fillMaxWidth()) {
                            LabeledSlider(stringResource(R.string.planet_atmosphere), look.atmosphere, { vm.preview(look.copy(atmosphere = it)) }) { vm.save(vm.draft.value ?: look) }
                            LabeledSlider(stringResource(R.string.planet_glow), look.glow, { vm.preview(look.copy(glow = it)) }) { vm.save(vm.draft.value ?: look) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.planet_rings), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Switch(look.rings, { vm.save(look.copy(rings = it)) })
                            }
                        }
                        GlassPanel(Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.planet_style), style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PlanetStyle.entries.forEach { s ->
                                    FilterChip(look.style == s, { vm.save(look.copy(style = s)) }, { Text(styleLabel(s)) })
                                }
                            }
                        }
                        Text(stringResource(R.string.planet_saved_hint), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
                        OutlinedButton(onClick = vm::reset, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(stringResource(R.string.planet_reset))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit) {
    // Local text so typing never waits for the database round trip.
    var text by remember { mutableStateOf(name) }
    GlassPanel(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = { v -> text = v.take(PlanetAppearance.MAX_NAME); onChange(text) },
            label = { Text(stringResource(R.string.planet_name)) },
            placeholder = { Text(stringResource(R.string.planet_name_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SizeSection(planet: ConversationPlanet, look: PlanetAppearance, vm: PlanetEditorViewModel) {
    GlassPanel(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.planet_size), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = look.sizeMode == PlanetSizeMode.AUTO,
                onClick = { vm.save(look.withAutoSize()) },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text(stringResource(R.string.planet_size_auto)) }
            SegmentedButton(
                selected = look.sizeMode == PlanetSizeMode.MANUAL,
                onClick = { vm.save(look.withManualSize(look.manualSize)) },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text(stringResource(R.string.planet_size_manual)) }
        }
        if (look.sizeMode == PlanetSizeMode.AUTO) {
            Text(
                stringResource(R.string.planet_size_auto_info, PlanetSizing.level(planet.stats) + 1, PlanetSizing.LEVELS),
                style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted, modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            LabeledSlider(stringResource(R.string.planet_size), look.manualSize, { vm.preview(look.withManualSize(it)) }) { vm.save(vm.draft.value ?: look) }
        }
    }
}

@Composable
private fun ColorSection(planet: ConversationPlanet, look: PlanetAppearance, vm: PlanetEditorViewModel) {
    GlassPanel(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.planet_color), style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.planet_color_auto), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(look.hue == null, { auto -> vm.save(look.copy(hue = if (auto) null else planet.contentHue)) })
        }
        val hue = look.hue
        if (hue != null) {
            Box(
                Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 8.dp)
                    .background(Brush.horizontalGradient((0..6).map { previewColor(it / 6f, look.style) })),
            )
            LabeledSlider(stringResource(R.string.planet_color), hue, { vm.preview(look.copy(hue = it)) }) { vm.save(vm.draft.value ?: look) }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val pct = remember(value) { java.text.NumberFormat.getPercentInstance().format(value.toDouble()) }
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(pct, style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
        }
        Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = pct },
        )
    }
}

@Composable
private fun surfaceLabel(s: PlanetSurface): String = stringResource(
    when (s) {
        PlanetSurface.BANDED -> R.string.planet_surface_banded
        PlanetSurface.ROCKY -> R.string.planet_surface_rocky
        PlanetSurface.ICE -> R.string.planet_surface_ice
        PlanetSurface.OCEAN -> R.string.planet_surface_ocean
        PlanetSurface.LAVA -> R.string.planet_surface_lava
    },
)

@Composable
private fun styleLabel(s: PlanetStyle): String = stringResource(
    when (s) {
        PlanetStyle.NATURAL -> R.string.planet_style_natural
        PlanetStyle.PASTEL -> R.string.planet_style_pastel
        PlanetStyle.DEEP -> R.string.planet_style_deep
    },
)

/** The same saturation / value per style as the renderer uses. */
fun previewColor(hue: Float, style: PlanetStyle): Color {
    val (s, v) = when (style) { PlanetStyle.PASTEL -> 0.28f to 0.95f; PlanetStyle.DEEP -> 0.78f to 0.62f; PlanetStyle.NATURAL -> 0.5f to 0.85f }
    return Color.hsv((((hue % 1f) + 1f) % 1f) * 360f, s, v)
}

/** A flat, honest preview of the planet's colour, size, atmosphere, light and rings (the scene shows the lit 3D one). */
@Composable
private fun PlanetPreview(p: ConversationPlanet, modifier: Modifier) {
    val look = p.appearance
    val base = previewColor(p.hue, look.style)
    val desc = stringResource(R.string.planet_preview)
    Canvas(modifier.semantics { contentDescription = desc }) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val maxR = size.minDimension * 0.27f
        val r = maxR * (p.radius / PlanetSizing.MAX_RADIUS)
        // Atmosphere and glow halo.
        val halo = 0.15f + 0.5f * look.atmosphere + 0.4f * look.glow
        drawCircle(Brush.radialGradient(listOf(base.copy(alpha = 0.55f * halo), Color.Transparent), c, r * 1.9f), r * 1.9f, c)
        if (look.rings) rotate(-18f, c) {
            drawOval(base.copy(alpha = 0.35f), Offset(c.x - r * 2.1f, c.y - r * 0.6f), Size(r * 4.2f, r * 1.2f), style = Stroke(r * 0.28f))
        }
        val dark = when (p.surface) { PlanetSurface.LAVA -> 0.25f; PlanetSurface.OCEAN -> 0.55f; else -> 0.35f }
        drawCircle(
            Brush.radialGradient(listOf(lerp(base, Color.White, 0.25f), base, lerp(base, Color.Black, 1f - dark)), Offset(c.x - r * 0.35f, c.y - r * 0.35f), r * 1.6f),
            r, c,
        )
        if (p.surface == PlanetSurface.BANDED) for (k in -2..2) {
            drawLine(Color.Black.copy(alpha = 0.12f), Offset(c.x - r * 0.9f, c.y + k * r * 0.32f), Offset(c.x + r * 0.9f, c.y + k * r * 0.32f), r * 0.1f)
        }
        if (look.rings) rotate(-18f, c) {
            // Front half of the ring passes in front of the planet.
            drawArc(base.copy(alpha = 0.55f), 0f, 180f, false, Offset(c.x - r * 2.1f, c.y - r * 0.6f), Size(r * 4.2f, r * 1.2f), style = Stroke(r * 0.28f))
        }
    }
}

private fun lerp(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t,
)
