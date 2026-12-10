package app.efai.feature.games

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.domain.games.arcade.Achievement
import app.efai.domain.games.arcade.Cosmetic
import app.efai.domain.games.arcade.Mission
import app.efai.domain.games.arcade.MissionKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** What the game centre answered after a run. */
data class ArcadeOutcome(val record: Boolean, val unlocked: List<Achievement>)

/**
 * Drives [onFrame] with the real seconds since the previous frame while [running]. The games feed
 * that into their fixed-step simulations, so speed is the same at 60, 90 or 120 Hz.
 */
@Composable
fun FrameLoop(running: Boolean, key: Any?, onFrame: (Double) -> Unit) {
    val frame by rememberUpdatedState(onFrame)
    LaunchedEffect(running, key) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            frame((now - last) / 1e9)
            last = now
        }
    }
}

/** Calls [onPause] when the app goes to the background (games pause instead of running on). */
@Composable
fun PauseOnBackground(onPause: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val cb by rememberUpdatedState(onPause)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) cb() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** Common game layout: top bar with pause, a HUD row, the play field, and overlay slot. */
@Composable
fun ArcadeFrame(
    title: String,
    onBack: () -> Unit,
    onPause: (() -> Unit)?,
    hud: @Composable RowScope.() -> Unit,
    bottom: @Composable ColumnScope.() -> Unit = {},
    field: @Composable BoxScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Color(0xFF02030A))) {
        SceneTopBar(title, onBack = onBack) {
            if (onPause != null) IconButton(onClick = onPause) { Icon(Icons.Filled.Pause, stringResource(R.string.arcade_pause)) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = hud,
        )
        Box(Modifier.weight(1f).fillMaxWidth(), content = field)
        bottom()
    }
}

@Composable
fun HudText(text: String, color: Color = EfAiColors.text) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = color)
}

/** Centred dim overlay card used by pause and end screens. */
@Composable
fun BoxScope.ArcadeOverlay(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.matchParentSize().background(Color(0xB3020309)), contentAlignment = Alignment.Center) {
        GlassPanel(Modifier.widthIn(max = 360.dp).padding(24.dp), padding = 20.dp) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@Composable
fun BoxScope.PauseOverlay(onResume: () -> Unit, onRestart: () -> Unit, onQuit: () -> Unit) = ArcadeOverlay {
    Text(stringResource(R.string.arcade_paused), style = MaterialTheme.typography.headlineSmall)
    Button(onClick = onResume, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.arcade_resume)) }
    OutlinedButton(onClick = onRestart, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.arcade_restart)) }
    TextButton(onClick = onQuit) { Text(stringResource(R.string.arcade_quit)) }
}

/** End-of-run card: title, stat lines, record and unlocked achievements, then actions. */
@Composable
fun BoxScope.EndOverlay(
    title: String,
    lines: List<String>,
    outcome: ArcadeOutcome?,
    primary: String,
    onPrimary: () -> Unit,
    onQuit: () -> Unit,
    stars: Int = 0,
    secondary: Pair<String, () -> Unit>? = null,
) = ArcadeOverlay {
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    if (stars > 0) {
        val desc = stringResource(R.string.plat_stars, stars)
        Row(Modifier.semantics(mergeDescendants = true) { contentDescription = desc }) {
            repeat(3) { i ->
                Icon(if (i < stars) Icons.Filled.Star else Icons.Filled.StarBorder, null, tint = EfAiColors.gold, modifier = Modifier.size(36.dp))
            }
        }
    }
    lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
    if (outcome?.record == true) Text(stringResource(R.string.games_new_record), color = EfAiColors.gold, style = MaterialTheme.typography.titleMedium)
    outcome?.unlocked?.forEach { a ->
        Text(stringResource(R.string.arcade_unlocked, achievementTitle(a.id)), color = EfAiColors.teal, textAlign = TextAlign.Center)
    }
    Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth()) { Text(primary) }
    secondary?.let { (label, action) -> OutlinedButton(onClick = action, modifier = Modifier.fillMaxWidth()) { Text(label) } }
    TextButton(onClick = onQuit) { Text(stringResource(R.string.arcade_quit)) }
}

/**
 * A button that reports press and release (for "hold to run"). TalkBack users get a single
 * activation that presses briefly, so every control is still reachable without a held gesture.
 */
@Composable
fun HoldButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, tapHoldMs: Long = 220, onChange: (Boolean) -> Unit) {
    val cb by rememberUpdatedState(onChange)
    var pressed by remember { mutableStateOf(false) }
    var a11yTap by remember { mutableStateOf(0) }
    LaunchedEffect(a11yTap) { if (a11yTap > 0) { cb(true); delay(tapHoldMs); cb(false) } }
    Box(
        modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(if (pressed) Color(0x55E7D5B1) else Color(0x2EFFFFFF))
            .border(1.dp, Color(0x40FFFFFF), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true; cb(true)
                    waitForUpOrCancellation()
                    pressed = false; cb(false)
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { a11yTap++; true }
            },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
}

@Composable
fun achievementTitle(id: String): String = stringResource(
    when (id) {
        "first_flight" -> R.string.ach_first_flight
        "gate_keeper" -> R.string.ach_gate_keeper
        "glider_25" -> R.string.ach_glider_25
        "runner_1k" -> R.string.ach_runner_1k
        "runner_cells" -> R.string.ach_runner_cells
        "marathon" -> R.string.ach_marathon
        "level_3" -> R.string.ach_level_3
        "all_levels" -> R.string.ach_all_levels
        "three_stars" -> R.string.ach_three_stars
        "sling_master" -> R.string.ach_sling_master
        else -> R.string.ach_explorer
    },
)

@Composable
fun missionLabel(m: Mission): String = stringResource(
    when (m.kind) {
        MissionKind.GLIDER_GATES -> R.string.mission_glider_gates
        MissionKind.GLIDER_STARS -> R.string.mission_glider_stars
        MissionKind.RUNNER_METERS -> R.string.mission_runner_meters
        MissionKind.RUNNER_CELLS -> R.string.mission_runner_cells
        MissionKind.RUNNER_SLIDES -> R.string.mission_runner_slides
        MissionKind.PLATFORM_SHARDS -> R.string.mission_platform_shards
        MissionKind.PLATFORM_LEVELS -> R.string.mission_platform_levels
        MissionKind.REFLEX_HITS -> R.string.mission_reflex_hits
        MissionKind.PUZZLE_SOLVED -> R.string.mission_puzzle_solved
    },
    m.target,
)

@Composable
fun cosmeticName(c: Cosmetic): String = stringResource(
    when (c) {
        Cosmetic.TRAIL_GOLD -> R.string.cos_trail_gold
        Cosmetic.TRAIL_TEAL -> R.string.cos_trail_teal
        Cosmetic.TRAIL_VIOLET -> R.string.cos_trail_violet
        Cosmetic.TRAIL_CORAL -> R.string.cos_trail_coral
        Cosmetic.SUIT_WHITE -> R.string.cos_suit_white
        Cosmetic.SUIT_AMBER -> R.string.cos_suit_amber
        Cosmetic.SUIT_TEAL -> R.string.cos_suit_teal
        Cosmetic.SUIT_VIOLET -> R.string.cos_suit_violet
    },
)

/** Deterministic star field (x, y in 0..1, size, brightness) shared by the arcade backdrops. */
internal val STARS: List<FloatArray> = run {
    val r = app.efai.domain.scene.SplitMix64(42)
    List(90) { floatArrayOf(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 1.8f, 0.25f + r.nextFloat() * 0.75f) }
}
