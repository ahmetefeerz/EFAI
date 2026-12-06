package app.efai.feature.games

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.domain.games.arcade.GameId
import app.efai.domain.games.arcade.RunResult
import app.efai.domain.games.arcade.RunnerGame
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlin.math.abs
import kotlin.math.sin

private val ZONE_NAMES = listOf(R.string.runner_zone_1, R.string.runner_zone_2, R.string.runner_zone_3, R.string.runner_zone_4, R.string.runner_zone_5)

private class ZoneLook(val skyTop: Color, val skyBottom: Color, val track: Color, val accent: Color)

private val ZONE_LOOKS = listOf(
    ZoneLook(Color(0xFF0B1430), Color(0xFF03050E), Color(0xFF1B2238), Color(0xFF8FC7C9)),  // station
    ZoneLook(Color(0xFF1E0C34), Color(0xFF07030F), Color(0xFF1D1430), Color(0xFFD98F84)),  // neon city
    ZoneLook(Color(0xFF1A120B), Color(0xFF060403), Color(0xFF2A221C), Color(0xFFD9A877)),  // asteroids
    ZoneLook(Color(0xFF04191C), Color(0xFF020809), Color(0xFF12292B), Color(0xFF6FE0D6)),  // quantum lab
    ZoneLook(Color(0xFF0D0A1A), Color(0xFF000000), Color(0xFF18132A), Color(0xFFF2C28A)),  // event horizon
)

/** "Ufuk Koşusu" screen. */
@Composable
fun RunnerScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val (blips, haptic) = rememberFeedback(settings)
    val reduced = LocalEfAiExtras.current.reducedMotion
    var seed by rememberSaveable { mutableLongStateOf(System.nanoTime()) }
    var buttons by rememberSaveable { mutableStateOf(false) }
    val game = remember(seed) { RunnerGame(seed) }
    var paused by remember { mutableStateOf(false) }
    var outcome by remember(game) { mutableStateOf<ArcadeOutcome?>(null) }
    var crashed by remember(game) { mutableStateOf(false) }
    var started by remember(game) { mutableStateOf(false) }
    var meters by remember(game) { mutableIntStateOf(0) }
    var cells by remember(game) { mutableIntStateOf(0) }
    var missionsDone by remember(game) { mutableIntStateOf(0) }
    var zoneBanner by remember(game) { mutableStateOf<Int?>(null) }
    var frame by remember { mutableIntStateOf(0) }
    val swipePx = with(LocalDensity.current) { 36.dp.toPx() }
    val area = stringResource(R.string.runner_area)

    // The game covers the whole screen: stop the 3D scene so it doesn't compete for the GPU.
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.COVERED) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }
    PauseOnBackground { paused = true }
    LaunchedEffect(zoneBanner) { if (zoneBanner != null) { kotlinx.coroutines.delay(2200); zoneBanner = null } }

    fun act(block: RunnerGame.() -> Unit) { if (!paused && !crashed) { game.block(); started = true } }

    FrameLoop(running = !paused && !crashed, key = game) { dt ->
        game.update(dt)
        for (e in game.drainEvents()) when (e) {
            RunnerGame.Event.JUMP -> blips?.jump()
            RunnerGame.Event.LANE, RunnerGame.Event.SLIDE -> haptic(HapticFeedbackConstants.CLOCK_TICK)
            RunnerGame.Event.CELL -> { blips?.pickup(); cells = game.cells }
            RunnerGame.Event.SHIELD, RunnerGame.Event.MAGNET -> blips?.win()
            RunnerGame.Event.SHIELD_BREAK -> { blips?.miss(); haptic(HapticFeedbackConstants.VIRTUAL_KEY) }
            RunnerGame.Event.MISSION -> { blips?.hit(); missionsDone = game.missionsDone }
            RunnerGame.Event.ZONE -> zoneBanner = game.zone.ordinal
            RunnerGame.Event.CRASH -> {
                blips?.crash(); crashed = true
                haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
                vm.finish(
                    RunResult(GameId.RUNNER, game.score, game.time.toInt(), mapOf("meters" to game.dist.toInt(), "cells" to game.cells, "slides" to game.slides)),
                ) { outcome = it }
            }
        }
        val m = game.dist.toInt(); if (m / 5 != meters / 5) meters = m
        frame++
    }

    ArcadeFrame(
        title = stringResource(R.string.game_runner),
        onBack = back,
        onPause = if (!crashed) ({ paused = true }) else null,
        hud = {
            HudText(stringResource(R.string.runner_meters, meters))
            HudText(stringResource(R.string.runner_cells, cells), EfAiColors.gold)
            HudText(stringResource(R.string.arcade_best, progress.bestOf(GameId.RUNNER)), EfAiColors.textMuted)
        },
        bottom = {
            if (buttons) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    HoldButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.plat_left)) { if (it) act { move(-1) } }
                    HoldButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.runner_up)) { if (it) act { jump() } }
                    HoldButton(Icons.Filled.KeyboardArrowDown, stringResource(R.string.runner_down)) { if (it) act { slide() } }
                    HoldButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.plat_right)) { if (it) act { move(1) } }
                }
            } else {
                Text(
                    stringResource(R.string.runner_help), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding(),
                )
            }
        },
    ) {
        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = area }
                .pointerInput(game) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var total = Offset.Zero
                        var fired = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            total += ch.positionChange()
                            if (!fired && total.getDistance() > swipePx) {
                                fired = true
                                if (abs(total.x) > abs(total.y)) act { move(if (total.x > 0) 1 else -1) }
                                else if (total.y < 0) act { jump() } else act { slide() }
                            }
                            if (!ch.pressed) break
                        }
                        if (!fired) act { start() }
                    }
                },
        ) {
            @Suppress("UNUSED_EXPRESSION") frame
            drawRunner(game, Color(progress.suit.color), Color(progress.trail.color), reduced)
        }
        // Run missions, top-left.
        Column(Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x99030510)).padding(8.dp)) {
            Text(stringResource(R.string.runner_missions), style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted)
            @Suppress("UNUSED_EXPRESSION") missionsDone
            game.missions.forEach { m ->
                val label = stringResource(
                    when (m.type) {
                        RunnerGame.MissionType.CELLS -> R.string.runner_mission_cells
                        RunnerGame.MissionType.SLIDES -> R.string.runner_mission_slides
                        RunnerGame.MissionType.JUMPS -> R.string.runner_mission_jumps
                        RunnerGame.MissionType.METERS -> R.string.runner_mission_meters
                        RunnerGame.MissionType.LANES -> R.string.runner_mission_lanes
                    },
                    m.target,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (m.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null, tint = if (m.done) EfAiColors.success else EfAiColors.textMuted, modifier = Modifier.size(14.dp))
                    Text(" $label", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        zoneBanner?.let { z ->
            Text(
                stringResource(ZONE_NAMES[z]), style = MaterialTheme.typography.headlineSmall, color = ZONE_LOOKS[z].accent,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 96.dp),
            )
        }
        if (!started && !paused) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.arcade_tap_to_start), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(ZONE_NAMES[0]), color = ZONE_LOOKS[0].accent)
                FilterChip(selected = buttons, onClick = { buttons = !buttons }, label = { Text(stringResource(R.string.runner_buttons)) })
            }
        }
        if (paused) PauseOverlay(onResume = { paused = false }, onRestart = { paused = false; seed = System.nanoTime() }, onQuit = back)
        if (crashed && outcome != null) {
            EndOverlay(
                title = stringResource(R.string.arcade_game_over),
                lines = listOf(
                    stringResource(R.string.runner_meters, game.dist.toInt()) + " · " + stringResource(R.string.runner_cells, game.cells),
                    stringResource(R.string.arcade_score, game.score),
                    stringResource(R.string.ach_progress, game.missionsDone, game.missions.size) + " " + stringResource(R.string.runner_missions).lowercase(),
                ),
                outcome = outcome,
                primary = stringResource(R.string.game_again),
                onPrimary = { seed = System.nanoTime() },
                onQuit = back,
            )
        }
    }
}

private const val CAM_BACK = 6.0
private const val CAM_H = 4.0
private const val LANE_W = 1.6

private fun DrawScope.drawRunner(g: RunnerGame, suit: Color, trail: Color, reduced: Boolean) {
    val look = ZONE_LOOKS[g.zone.ordinal]
    val w = size.width; val h = size.height
    val horizon = h * 0.30f
    val f = h * 0.75f
    val camX = g.rLaneX * LANE_W * 0.55
    fun sx(x: Double, d: Double) = (w / 2 + (x - camX) * f / d).toFloat()
    fun sy(y: Double, d: Double) = (horizon + (CAM_H - y) * f / d).toFloat()

    drawRect(Brush.verticalGradient(listOf(look.skyTop, look.skyBottom), endY = horizon * 1.05f), size = Size(w, horizon + 2))
    drawRect(look.skyBottom, Offset(0f, horizon), Size(w, h - horizon))
    for (s in STARS) if (s[1] < 0.4f) drawCircle(Color.White.copy(alpha = s[3] * 0.7f), s[2], Offset(s[0] * w, s[1] * horizon * 2.4f))
    // Black hole on the horizon grows with distance (largest in the final zone).
    val bhR = h * (0.04f + 0.02f * g.zone.ordinal)
    val bh = Offset(w * 0.5f, horizon - bhR * 0.4f)
    drawCircle(Brush.radialGradient(listOf(look.accent.copy(alpha = 0.35f), Color.Transparent), center = bh, radius = bhR * 3.5f), bhR * 3.5f, bh)
    drawOval(look.accent.copy(alpha = 0.8f), Offset(bh.x - bhR * 2.2f, bh.y - bhR * 0.28f), Size(bhR * 4.4f, bhR * 0.56f), style = Stroke(bhR * 0.18f))
    drawCircle(Color.Black, bhR, bh)

    // Track surface.
    val near = 1.2; val far = 160.0
    val edge = LANE_W * 1.5
    val track = Path().apply {
        moveTo(sx(-edge, near), sy(0.0, near)); lineTo(sx(-edge, far), sy(0.0, far))
        lineTo(sx(edge, far), sy(0.0, far)); lineTo(sx(edge, near), sy(0.0, near)); close()
    }
    drawPath(track, Brush.verticalGradient(listOf(look.skyBottom, look.track), startY = horizon, endY = h))
    // Lane lines and moving dashes.
    for (lx in doubleArrayOf(-LANE_W * 0.5, LANE_W * 0.5)) {
        var z = 8.0 - (g.rDist % 8.0)
        while (z < far) {
            val d0 = z + CAM_BACK; val d1 = z + 3.5 + CAM_BACK
            drawLine(look.accent.copy(alpha = 0.35f), Offset(sx(lx, d0), sy(0.0, d0)), Offset(sx(lx, d1), sy(0.0, d1)), (0.07 * f / d0).toFloat().coerceAtLeast(1f))
            z += 8.0
        }
    }
    for (lx in doubleArrayOf(-edge, edge)) drawLine(look.accent.copy(alpha = 0.7f), Offset(sx(lx, near), sy(0.0, near)), Offset(sx(lx, far), sy(0.0, far)), 3f)
    // Side pylons every 12 m for a sense of speed.
    run {
        var z = 12.0 - (g.rDist % 12.0)
        while (z < 120.0) {
            val d = z + CAM_BACK
            for (side in intArrayOf(-1, 1)) {
                val x = side * (edge + 0.8)
                val top = sy(3.2 + (if (g.zone.ordinal == 1) 2.5 else 0.0), d); val bot = sy(0.0, d)
                val pw = (0.25 * f / d).toFloat()
                drawRect(look.accent.copy(alpha = (0.55f * (1f - (z / 120.0).toFloat())).coerceAtLeast(0.05f)), Offset(sx(x, d) - pw / 2, top), Size(pw, bot - top))
            }
            z += 12.0
        }
    }

    // Obstacles and pickups, far to near.
    val drawables = ArrayList<Pair<Double, () -> Unit>>(g.obstacles.size + g.items.size)
    for (o in g.obstacles) {
        val d = o.z - g.rDist + CAM_BACK
        if (d < CAM_BACK - 0.6 || d > far) continue
        drawables += d to { drawObstacle(o, d, LANE_W, ::sx, ::sy, f, look, g.rTime, reduced) }
    }
    for (it in g.items) {
        if (it.taken) continue
        val d = it.z - g.rDist + CAM_BACK
        if (d < CAM_BACK - 0.6 || d > far) continue
        drawables += d to {
            val c = Offset(sx(it.x * LANE_W, d), sy(it.height, d))
            val r = (0.28 * f / d).toFloat()
            when (it.kind) {
                RunnerGame.Pickup.CELL -> {
                    drawCircle(Color(0x55E7D5B1), r * 1.6f, c)
                    drawCircle(EfAiColors.gold, r * 0.8f, c)
                    drawCircle(Color.White, r * 0.35f, c)
                }
                RunnerGame.Pickup.SHIELD -> { drawCircle(Color(0x668FC7C9), r * 1.8f, c); drawCircle(Color(0xFF8FC7C9), r * 1.5f, c, style = Stroke(r * 0.3f)) }
                RunnerGame.Pickup.MAGNET -> { drawCircle(Color(0x66D98F84), r * 1.8f, c); drawArc(Color(0xFFD98F84), 0f, 180f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(r * 0.5f)) }
            }
        }
    }
    drawables.sortByDescending { it.first }
    for ((_, draw) in drawables) draw()

    // The runner, seen from behind.
    val d = CAM_BACK
    val s = (f / d).toFloat()
    val x = sx(g.rLaneX * LANE_W, d)
    val footY = sy(g.rHeight, d)
    val ground = sy(0.0, d)
    drawOval(Color(0x66000000), Offset(x - 0.35f * s, ground - 0.06f * s), Size(0.7f * s, 0.12f * s))
    // Trail streaks.
    drawOval(Brush.radialGradient(listOf(trail.copy(alpha = 0.55f), Color.Transparent), center = Offset(x, ground), radius = 0.6f * s), Offset(x - 0.6f * s, ground - 0.14f * s), Size(1.2f * s, 0.28f * s))
    if (g.sliding && !g.airborne) {
        drawRoundRect(suit, Offset(x - 0.38f * s, footY - 0.55f * s), Size(0.76f * s, 0.5f * s), CornerRadius(0.2f * s))
        drawCircle(Color(0xFFF3F1EC), 0.24f * s, Offset(x, footY - 0.7f * s))
        drawRoundRect(Color(0xFF8C93AE), Offset(x - 0.22f * s, footY - 0.6f * s), Size(0.44f * s, 0.3f * s), CornerRadius(0.08f * s))
    } else {
        val ph = if (reduced) 0f else sin(g.rDist * 1.7).toFloat()
        val legLift = if (g.airborne) 0.15f else 0f
        drawRoundRect(suit.copy(alpha = 0.9f), Offset(x - 0.26f * s, footY - (0.75f - 0.12f * ph + legLift) * s), Size(0.2f * s, (0.75f - 0.12f * ph) * s), CornerRadius(0.08f * s))
        drawRoundRect(suit, Offset(x + 0.06f * s, footY - (0.75f + 0.12f * ph + legLift) * s), Size(0.2f * s, (0.75f + 0.12f * ph) * s), CornerRadius(0.08f * s))
        drawRoundRect(suit, Offset(x - 0.34f * s, footY - 1.45f * s), Size(0.68f * s, 0.75f * s), CornerRadius(0.2f * s))
        drawRoundRect(Color(0xFF8C93AE), Offset(x - 0.25f * s, footY - 1.38f * s), Size(0.5f * s, 0.5f * s), CornerRadius(0.1f * s))
        drawRoundRect(EfAiColors.gold, Offset(x - 0.12f * s, footY - 1.12f * s), Size(0.24f * s, 0.07f * s), CornerRadius(0.03f * s))
        drawCircle(Color(0xFFF3F1EC), 0.3f * s, Offset(x, footY - 1.68f * s))
    }
    if (g.shieldLeft > 0) drawCircle(Color(0x558FC7C9), 1.0f * s, Offset(x, footY - 0.8f * s), style = Stroke(0.05f * s))
    if (g.magnetLeft > 0) drawCircle(Color(0x33D98F84), 1.15f * s, Offset(x, footY - 0.8f * s), style = Stroke(0.03f * s))
    if (g.over) drawRect(Color(0x33FF6A6A))
}

private fun DrawScope.drawObstacle(
    o: RunnerGame.Obstacle, d: Double, laneW: Double,
    sx: (Double, Double) -> Float, sy: (Double, Double) -> Float, f: Float, look: ZoneLook, time: Double, reduced: Boolean,
) {
    val cx = o.lane * laneW
    val half = laneW * 0.44
    fun box(y0: Double, y1: Double, front: Color, top: Color) {
        val l = sx(cx - half, d); val r = sx(cx + half, d)
        val t = sy(y1, d); val b = sy(y0, d)
        val d2 = d + 0.8
        val tl = sx(cx - half, d2); val tr = sx(cx + half, d2); val tt = sy(y1, d2)
        drawPath(Path().apply { moveTo(l, t); lineTo(tl, tt); lineTo(tr, tt); lineTo(r, t); close() }, top)
        drawRect(front, Offset(l, t), Size(r - l, b - t))
    }
    when (o.kind) {
        RunnerGame.Kind.LOW_BARRIER -> {
            box(0.0, 0.85, Color(0xFF3B3F5E), look.accent.copy(alpha = 0.8f))
            val l = sx(cx - half, d); val r = sx(cx + half, d)
            drawRect(look.accent, Offset(l, sy(0.62, d)), Size(r - l, (0.08 * f / d).toFloat()))
        }
        RunnerGame.Kind.HIGH_BEAM -> {
            val l = sx(cx - half, d); val r = sx(cx + half, d)
            val pw = (0.14 * f / d).toFloat()
            drawRect(Color(0xFF59607E), Offset(l, sy(2.3, d)), Size(pw, sy(0.0, d) - sy(2.3, d)))
            drawRect(Color(0xFF59607E), Offset(r - pw, sy(2.3, d)), Size(pw, sy(0.0, d) - sy(2.3, d)))
            drawRect(Color(0xFFFF7A8A), Offset(l, sy(1.75, d)), Size(r - l, sy(1.15, d) - sy(1.75, d)))
            drawRect(Color(0xFFFFC2CC), Offset(l, sy(1.5, d)), Size(r - l, (0.06 * f / d).toFloat()))
        }
        RunnerGame.Kind.WALL -> box(0.0, 2.9, Color(0xFF262B45), Color(0xFF3B4266))
        RunnerGame.Kind.DRONE -> {
            val bob = if (reduced) 0.0 else sin(time * 5 + o.z) * 0.08
            val c = Offset(sx(cx, d), sy(1.45 + bob, d))
            val r = (0.55 * f / d).toFloat()
            drawOval(Color(0xFF59607E), Offset(c.x - r, c.y - r * 0.45f), Size(r * 2, r * 0.9f))
            drawCircle(Color(0xFFFF8A8A), r * 0.22f, c)
            drawLine(Color(0x99B9BFD3), Offset(c.x - r * 1.2f, c.y - r * 0.55f), Offset(c.x + r * 1.2f, c.y - r * 0.55f), r * 0.08f)
        }
        RunnerGame.Kind.GAP -> {
            val d2 = d + o.length
            val p = Path().apply {
                moveTo(sx(cx - half, d), sy(0.0, d)); lineTo(sx(cx - half, d2), sy(0.0, d2))
                lineTo(sx(cx + half, d2), sy(0.0, d2)); lineTo(sx(cx + half, d), sy(0.0, d)); close()
            }
            drawPath(p, Color.Black)
            drawPath(p, look.accent.copy(alpha = 0.7f), style = Stroke(2f))
        }
    }
}
