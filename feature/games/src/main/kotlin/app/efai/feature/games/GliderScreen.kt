package app.efai.feature.games

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ArtColors
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.domain.games.arcade.GameId
import app.efai.domain.games.arcade.GliderGame
import app.efai.domain.games.arcade.RunResult
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** "Foton Kanadı" screen: one-tap flight through plasma gates. */
@Composable
fun GliderScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val (blips, haptic) = rememberFeedback(settings)
    val reduced = LocalEfAiExtras.current.reducedMotion
    var assist by rememberSaveable { mutableStateOf(false) }
    var seed by rememberSaveable { mutableLongStateOf(System.nanoTime()) }
    var paused by remember { mutableStateOf(false) }
    var outcome by remember(seed) { mutableStateOf<ArcadeOutcome?>(null) }
    var submitted by remember(seed) { mutableStateOf(false) }
    var frame by remember { mutableIntStateOf(0) }
    val tapArea = stringResource(R.string.glider_tap_area)

    // The game covers the whole screen: stop the 3D scene so it doesn't compete for the GPU.
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.COVERED) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }
    PauseOnBackground { paused = true }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val aspect = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)).toDouble().coerceIn(0.35, 1.6)
        val game = remember(seed, assist, aspect) { GliderGame(seed, aspect, assist) }
        val trail = remember(game) { ArrayDeque<Float>() }
        var shownScore by remember(game) { mutableIntStateOf(0) }
        var shownStars by remember(game) { mutableIntStateOf(0) }
        var started by remember(game) { mutableStateOf(false) }

        fun finish() {
            if (submitted) return
            submitted = true
            vm.finish(RunResult(GameId.GLIDER, game.score, game.time.toInt(), mapOf("gates" to game.score, "stars" to game.stars))) { outcome = it }
        }

        FrameLoop(running = !paused && !(game.over && game.crashAge > 1.2), key = game) { dt ->
            game.update(dt)
            for (e in game.drainEvents()) when (e) {
                GliderGame.Event.FLAP -> { blips?.jump(); started = true }
                GliderGame.Event.PASS -> { haptic(HapticFeedbackConstants.CLOCK_TICK); shownScore = game.score }
                GliderGame.Event.STAR -> { blips?.pickup(); shownStars = game.stars }
                GliderGame.Event.CRASH -> {
                    blips?.crash()
                    haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
                }
            }
            trail.addFirst(game.renderY.toFloat()); if (trail.size > 26) trail.removeLast()
            if (game.over && game.crashAge > 1.0) finish()
            frame++
        }

        ArcadeFrame(
            title = stringResource(R.string.game_glider),
            onBack = back,
            onPause = if (outcome == null) ({ paused = true }) else null,
            hud = {
                HudText(stringResource(R.string.arcade_score, shownScore))
                HudText(stringResource(R.string.glider_stats, shownScore, shownStars), EfAiColors.textMuted)
                HudText(stringResource(R.string.arcade_best, progress.bestOf(GameId.GLIDER)), EfAiColors.gold)
            },
            bottom = {
                Text(
                    stringResource(R.string.glider_help),
                    style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding(),
                )
            },
        ) {
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(game, paused) { detectTapGestures(onPress = { if (!paused) game.flap() }) }
                    .semantics { role = Role.Button; contentDescription = tapArea; onClick { if (!paused) game.flap(); true } },
            ) {
                @Suppress("UNUSED_EXPRESSION") frame
                drawGlider(game, trail, Color(progress.trail.color), reduced)
            }
            if (!started && !paused) {
                androidx.compose.foundation.layout.Column(Modifier.align(Alignment.BottomCenter).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.arcade_tap_to_start), style = MaterialTheme.typography.titleMedium)
                    FilterChip(selected = assist, onClick = { assist = !assist; seed = System.nanoTime() }, label = { Text(stringResource(R.string.game_assist)) })
                }
            }
            if (paused) PauseOverlay(onResume = { paused = false }, onRestart = { paused = false; seed = System.nanoTime() }, onQuit = back)
            if (outcome != null && game.over) {
                EndOverlay(
                    title = stringResource(R.string.arcade_game_over),
                    lines = listOf(stringResource(R.string.glider_stats, game.score, game.stars)),
                    outcome = outcome,
                    primary = stringResource(R.string.game_again),
                    onPrimary = { seed = System.nanoTime() },
                    onQuit = back,
                )
            }
        }
    }
}

private fun DrawScope.drawGlider(g: GliderGame, trail: ArrayDeque<Float>, trailColor: Color, reduced: Boolean) {
    val h = size.height
    val unit = h // 1 world unit = field height
    // Deep-space backdrop with a distant accretion glow and parallax stars.
    drawRect(Brush.verticalGradient(listOf(Color(0xFF060A1C), Color(0xFF02030A))))
    drawCircle(
        Brush.radialGradient(listOf(Color(0x33E7A86A), Color.Transparent), center = Offset(size.width * 0.82f, h * 0.22f), radius = h * 0.35f),
        radius = h * 0.35f, center = Offset(size.width * 0.82f, h * 0.22f),
    )
    val drift = (g.renderTime * 0.04).toFloat()
    for (s in STARS) {
        val depth = s[2] / 2.4f
        var x = (s[0] - drift * depth) % 1f; if (x < 0) x += 1f
        drawCircle(Color.White.copy(alpha = s[3] * 0.8f), s[2] * 0.9f, Offset(x * size.width, s[1] * h))
    }
    // Gates: plasma pylons with a hot core and a soft rim.
    val gw = (GliderGame.GATE_W * unit).toFloat()
    val shift = g.renderShift
    for (gate in g.gates) {
        val cx = ((gate.x + shift) * unit).toFloat()
        if (cx < -gw * 2 || cx > size.width + gw * 2) continue
        val c = g.renderGapY(gate)
        val top = ((c - gate.gap / 2) * unit).toFloat()
        val bottom = ((c + gate.gap / 2) * unit).toFloat()
        val plasma = Brush.horizontalGradient(listOf(Color(0xFF3A1C5C), Color(0xFFE79A6A), Color(0xFF3A1C5C)), startX = cx - gw / 2, endX = cx + gw / 2)
        drawRoundRect(plasma, Offset(cx - gw / 2, -20f), Size(gw, top + 20f), CornerRadius(gw / 2))
        drawRoundRect(plasma, Offset(cx - gw / 2, bottom), Size(gw, h - bottom + 20f), CornerRadius(gw / 2))
        drawRoundRect(Color(0x66FFE2C0), Offset(cx - gw * 0.12f, -20f), Size(gw * 0.24f, top + 20f), CornerRadius(gw))
        drawRoundRect(Color(0x66FFE2C0), Offset(cx - gw * 0.12f, bottom), Size(gw * 0.24f, h - bottom + 20f), CornerRadius(gw))
        if (gate.well) {
            val mid = Offset(cx, ((top + bottom) / 2))
            val pulse = if (reduced) 1f else (0.85f + 0.15f * sin(g.renderTime * 4).toFloat())
            drawCircle(Color(0x558FC7C9), radius = (bottom - top) * 0.32f * pulse, center = mid, style = Stroke(3f))
            drawCircle(Color(0x228FC7C9), radius = (bottom - top) * 0.22f, center = mid)
        }
        if (gate.star) {
            val sc = Offset(cx, ((top + bottom) / 2))
            drawStar(sc, h * 0.022f, ArtColors.gold, (g.renderTime * 2).toFloat())
        }
    }
    // Trail.
    val px = (g.probeX * unit).toFloat()
    val step = (g.speed * unit / 120.0 * 4).toFloat()
    trail.forEachIndexed { i, y ->
        val a = 1f - i / trail.size.toFloat()
        drawCircle(trailColor.copy(alpha = 0.35f * a), (GliderGame.R * unit).toFloat() * (0.4f + 0.6f * a), Offset(px - i * step, y * h))
    }
    // Probe: a small craft tilted by vertical speed.
    val py = (g.renderY * unit).toFloat()
    val r = (GliderGame.R * unit).toFloat()
    val tilt = (g.vy * 40).toFloat().coerceIn(-35f, 60f)
    rotate(tilt, Offset(px, py)) {
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFE9C4), Color.Transparent), center = Offset(px, py), radius = r * 3.2f), r * 3.2f, Offset(px, py))
        val body = Path().apply {
            moveTo(px + r * 1.6f, py)
            lineTo(px - r * 1.1f, py - r * 1.05f)
            lineTo(px - r * 0.6f, py)
            lineTo(px - r * 1.1f, py + r * 1.05f)
            close()
        }
        drawPath(body, Color(0xFFF3F1EC))
        drawCircle(Color(0xFF8FC7C9), r * 0.38f, Offset(px + r * 0.35f, py))
    }
    if (g.over) {
        val k = (g.crashAge * 2).toFloat().coerceIn(0f, 1f)
        drawCircle(Color(0xFFFFC080).copy(alpha = 0.6f * (1 - k)), r * (2 + 10 * k), Offset(px, py))
    }
}

internal fun DrawScope.drawStar(c: Offset, r: Float, color: Color, spin: Float) {
    val p = Path()
    for (i in 0 until 8) {
        val a = spin + i * PI.toFloat() / 4
        val rr = if (i % 2 == 0) r else r * 0.42f
        val x = c.x + cos(a) * rr; val y = c.y + sin(a) * rr
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawCircle(color.copy(alpha = 0.25f), r * 1.8f, c)
    drawPath(p, color)
}
