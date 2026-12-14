package app.efai.feature.games

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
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
import app.efai.domain.games.arcade.RunResult
import app.efai.domain.games.arcade.SlingshotGame
import app.efai.domain.games.arcade.SlingshotGame.Phase
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** "Kütleçekim Sapanı": aim once, let curved space carry the probe to the beacon. */
@Composable
fun SlingshotScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val (blips, haptic) = rememberFeedback(settings)
    val reduced = LocalEfAiExtras.current.reducedMotion
    val unlockedUpTo = min(progress.slingStars.size, SlingshotGame.LEVEL_COUNT - 1)
    var levelIdx by rememberSaveable { mutableIntStateOf(-1) }
    if (levelIdx < 0) levelIdx = unlockedUpTo
    var assist by rememberSaveable { mutableStateOf(false) }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var outcome by remember(levelIdx, attempt) { mutableStateOf<ArcadeOutcome?>(null) }
    var frame by remember { mutableIntStateOf(0) }
    val game = remember(levelIdx, assist, attempt) { SlingshotGame(SlingshotGame.LEVELS[levelIdx], assist) }
    var phase by remember(game) { mutableStateOf(Phase.AIMING) }
    var shards by remember(game) { mutableIntStateOf(0) }
    val preview = remember { FloatArray(2 * 400) }
    val trail = remember(game) { ArrayDeque<Offset>() }
    val moving = game.level.planets.any { it.omega != 0.0 }
    val tapArea = stringResource(R.string.sling_tap_area)

    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.COVERED) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }
    PauseOnBackground { paused = true }

    fun redraw() { frame++ }
    fun retry() { game.retry(); trail.clear(); phase = game.phase; shards = 0; redraw() }

    // Static levels idle without a frame loop while aiming; input redraws them.
    val animating = phase == Phase.FLYING || (phase != Phase.AIMING && game.endAge < 1.6) || (moving && phase == Phase.AIMING)
    FrameLoop(running = !paused && animating, key = game) { dt ->
        game.update(dt)
        for (e in game.drainEvents()) when (e) {
            SlingshotGame.Event.LAUNCH -> blips?.jump()
            SlingshotGame.Event.SHARD -> { blips?.pickup(); haptic(HapticFeedbackConstants.CLOCK_TICK); shards = game.shardsCollected }
            SlingshotGame.Event.ARRIVE -> {
                blips?.win()
                val stars = game.stars
                vm.completeSling(levelIdx, stars, RunResult(GameId.SLING, stars, game.flightTime.toInt(), mapOf("levels" to 1, "shards" to game.shardsCollected))) { outcome = it }
            }
            SlingshotGame.Event.CAPTURE, SlingshotGame.Event.CRASH, SlingshotGame.Event.LOST -> {
                blips?.crash()
                haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
            }
        }
        phase = game.phase
        if (phase == Phase.FLYING) { trail.addFirst(Offset(game.renderX.toFloat(), game.renderY.toFloat())); if (trail.size > 40) trail.removeLast() }
        redraw()
    }

    val angleDeg = (((-game.aimAngle * 180 / PI) % 360 + 360) % 360).roundToInt()
    val powerPct = (game.aimPower * 100).roundToInt()

    ArcadeFrame(
        title = stringResource(R.string.game_sling),
        onBack = back,
        onPause = if (outcome == null) ({ paused = true }) else null,
        hud = {
            HudText(stringResource(R.string.plat_level, levelIdx + 1))
            HudText(stringResource(R.string.sling_shots, game.shots), EfAiColors.textMuted)
            HudText(stringResource(R.string.plat_shards, shards, game.shardTaken.size), EfAiColors.gold)
        },
        bottom = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SlingshotGame.LEVEL_COUNT) { i ->
                        val open = i <= unlockedUpTo
                        FilterChip(
                            selected = i == levelIdx,
                            enabled = open,
                            onClick = { levelIdx = i; attempt++ },
                            label = { Text(if (open) "${i + 1}" + "★".repeat(progress.slingStars[i] ?: 0) else "${i + 1}") },
                            leadingIcon = if (open) null else ({ Icon(Icons.Filled.Lock, stringResource(R.string.plat_locked)) }),
                        )
                    }
                }
                Text(
                    stringResource(R.string.sling_aim, angleDeg, powerPct),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val aiming = phase == Phase.AIMING && !paused
                    FilledTonalIconButton(onClick = { game.nudgeAngle(5.0); redraw() }, enabled = aiming) {
                        Icon(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.sling_angle_more))
                    }
                    FilledTonalIconButton(onClick = { game.nudgeAngle(-5.0); redraw() }, enabled = aiming) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.sling_angle_less))
                    }
                    FilledTonalIconButton(onClick = { game.nudgePower(-0.05); redraw() }, enabled = aiming) {
                        Icon(Icons.Filled.Remove, stringResource(R.string.sling_power_less))
                    }
                    FilledTonalIconButton(onClick = { game.nudgePower(0.05); redraw() }, enabled = aiming) {
                        Icon(Icons.Filled.Add, stringResource(R.string.sling_power_more))
                    }
                    Button(onClick = { game.launch(); phase = game.phase; redraw() }, enabled = aiming && game.aimPower >= SlingshotGame.MIN_POWER, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.sling_launch))
                    }
                }
                Text(stringResource(R.string.sling_help), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val scale = min(wPx / 1.0f, hPx / 1.8f) * 0.96f
            val origin = Offset(wPx / 2, hPx / 2)
            fun toWorldDx(px: Float) = (px / scale).toDouble()
            var dragStart by remember { mutableStateOf<Offset?>(null) }
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(game) {
                        detectDragGestures(
                            onDragStart = { if (game.phase == Phase.AIMING) dragStart = it },
                            onDragEnd = {
                                if (dragStart != null) { game.launch(); phase = game.phase }
                                dragStart = null; redraw()
                            },
                            onDragCancel = { dragStart = null },
                            onDrag = { change, _ ->
                                val s = dragStart ?: return@detectDragGestures
                                val d = change.position - s
                                game.setPull(toWorldDx(d.x), toWorldDx(d.y)); redraw()
                            },
                        )
                    }
                    .pointerInput(game) { detectTapGestures { if (game.phase != Phase.AIMING && game.phase != Phase.ARRIVED) retry() } }
                    .semantics { contentDescription = tapArea },
            ) {
                @Suppress("UNUSED_EXPRESSION") frame
                val n = game.preview(preview)
                drawSling(game, origin, scale, preview, n, trail, Color(progress.trail.color), reduced, dragStart != null)
            }
            if (phase == Phase.CAPTURED || phase == Phase.CRASHED || phase == Phase.LOST) {
                val msg = stringResource(
                    when (phase) {
                        Phase.CAPTURED -> R.string.sling_captured
                        Phase.CRASHED -> R.string.sling_crashed
                        else -> R.string.sling_lost
                    },
                )
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(16.dp).semantics { liveRegion = LiveRegionMode.Assertive },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(msg, style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { retry() }) { Text(stringResource(R.string.sling_retry)) }
                }
            }
            if (phase == Phase.AIMING && game.shots == 0 && !paused) {
                FilterChip(
                    selected = assist,
                    onClick = { assist = !assist; attempt++ },
                    label = { Text(stringResource(R.string.game_assist)) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
            if (paused) PauseOverlay(onResume = { paused = false }, onRestart = { paused = false; attempt++ }, onQuit = back)
            if (phase == Phase.ARRIVED && outcome != null) {
                val last = levelIdx >= SlingshotGame.LEVEL_COUNT - 1
                EndOverlay(
                    title = stringResource(R.string.plat_complete),
                    lines = listOf(stringResource(R.string.sling_shots, game.shots)),
                    outcome = outcome,
                    stars = game.stars,
                    primary = stringResource(if (last) R.string.game_again else R.string.plat_next),
                    onPrimary = { if (!last) levelIdx++; attempt++ },
                    onQuit = back,
                    secondary = if (last) null else stringResource(R.string.arcade_restart) to { attempt++ },
                )
            }
        }
    }
}

private fun DrawScope.drawSling(
    g: SlingshotGame, o: Offset, s: Float, preview: FloatArray, n: Int,
    trail: ArrayDeque<Offset>, trailColor: Color, reduced: Boolean, dragging: Boolean,
) {
    fun p(x: Double, y: Double) = Offset(o.x + x.toFloat() * s, o.y + y.toFloat() * s)
    fun p(v: Offset) = Offset(o.x + v.x * s, o.y + v.y * s)
    val l = g.level
    val t = g.renderTime
    drawRect(Brush.verticalGradient(listOf(Color(0xFF050817), Color(0xFF01020A))))
    for (st in STARS) drawCircle(Color.White.copy(alpha = st[3] * 0.7f), st[2] * 0.8f, Offset(st[0] * size.width, st[1] * size.height))

    // The black hole: faint pull contours, back of the disk, shadow, lensed arc, front of the disk.
    val hc = p(l.holeX, l.holeY)
    val hr = (SlingshotGame.HORIZON * s).toFloat()
    val strength = (l.holeGm / 0.03).toFloat().coerceIn(0.6f, 1.8f)
    for (k in 1..3) drawCircle(Color(0x148FC7C9), hr * (2.2f + k * 1.6f) * strength, hc, style = Stroke(1.5f))
    drawCircle(Brush.radialGradient(listOf(Color(0x55E7A86A), Color.Transparent), hc, hr * 5f), hr * 5f, hc)
    val diskW = hr * 4.6f; val diskH = hr * 1.25f
    val spin = if (reduced) 0f else (t * 40).toFloat()
    // Back half (above the shadow): dimmer.
    drawArc(Color(0x99C9874F), 180f, 180f, false, Offset(hc.x - diskW, hc.y - diskH), Size(diskW * 2, diskH * 2), style = Stroke(hr * 0.5f))
    drawCircle(Color.Black, hr * 1.05f, hc)
    // Lensed image of the far disk, bent over the top of the shadow.
    drawArc(Color(0xCCFFD9A8), 200f, 140f, false, Offset(hc.x - hr * 1.35f, hc.y - hr * 1.35f), Size(hr * 2.7f, hr * 2.7f), style = Stroke(hr * 0.22f, cap = StrokeCap.Round))
    drawCircle(Color(0x66FFE6C4), hr * 1.12f, hc, style = Stroke(hr * 0.08f))
    // Front half (below the shadow): brighter, Doppler-brighter on the approaching (left) side.
    drawArc(
        Brush.horizontalGradient(listOf(Color(0xFFFFF0D8), Color(0xFFE79A6A), Color(0xFF8A4A6A)), hc.x - diskW, hc.x + diskW),
        0f, 180f, false, Offset(hc.x - diskW, hc.y - diskH), Size(diskW * 2, diskH * 2), style = Stroke(hr * 0.55f),
    )
    // Moving hot knots in the disk give it a sense of rotation.
    for (k in 0 until 6) {
        val a = (spin + k * 60f) * (PI / 180).toFloat()
        val kx = hc.x + cos(a) * diskW; val ky = hc.y + sin(a) * diskH
        if (sin(a) > 0) drawCircle(Color(0xAAFFF3DC), hr * 0.12f, Offset(kx, ky))
    }

    // Planets with orbit guides, lit from the hole.
    for (b in l.planets) {
        if (b.omega != 0.0) drawCircle(Color(0x1FFFFFFF), (b.orbit * s).toFloat(), p(b.cx, b.cy), style = Stroke(1.2f))
        val c = p(b.x(t), b.y(t))
        val r = (b.radius * s).toFloat()
        val toHole = atan2(hc.y - c.y, hc.x - c.x)
        val lit = Offset(c.x + cos(toHole) * r * 0.45f, c.y + sin(toHole) * r * 0.45f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF9FB6D8), Color(0xFF34406A), Color(0xFF0B0E1E)), lit, r * 1.5f), r, c)
        drawCircle(Color(0x338FC7C9), r * 1.08f, c, style = Stroke(r * 0.08f))
    }

    // Beacon.
    val tc = p(l.targetX, l.targetY)
    val tr = (SlingshotGame.TARGET_R * s).toFloat()
    val pulse = if (reduced) 1f else 0.85f + 0.15f * sin(t * 3).toFloat()
    drawCircle(Color(0x338FC7C9), tr * 1.6f * pulse, tc)
    drawCircle(ArtColors.teal, tr, tc, style = Stroke(3f))
    drawCircle(ArtColors.teal.copy(alpha = 0.8f), tr * 0.25f, tc)

    // Shards.
    for (i in g.shardTaken.indices) if (!g.shardTaken[i]) drawStar(p(l.shards[i * 2], l.shards[i * 2 + 1]), s * 0.022f, ArtColors.gold, (t * 1.5).toFloat())

    // Launch pad and aim.
    val pad = p(l.padX, l.padY)
    drawCircle(Color(0x55FFFFFF), s * 0.03f, pad, style = Stroke(2f))
    if (g.phase == Phase.AIMING) {
        val len = s * (0.05f + 0.14f * g.aimPower.toFloat())
        val tip = Offset(pad.x + cos(g.aimAngle).toFloat() * len, pad.y + sin(g.aimAngle).toFloat() * len)
        drawLine(if (dragging) ArtColors.gold else Color(0xAAE7D5B1), pad, tip, strokeWidth = 4f, cap = StrokeCap.Round)
        for (i in 0 until n) {
            val a = 1f - i / n.toFloat()
            drawCircle(Color.White.copy(alpha = 0.55f * a), 2.6f, p(Offset(preview[i * 2], preview[i * 2 + 1])))
        }
    }

    // Trail and probe.
    trail.forEachIndexed { i, v ->
        val a = 1f - i / trail.size.toFloat()
        drawCircle(trailColor.copy(alpha = 0.4f * a), s * 0.011f * (0.4f + 0.6f * a), p(v))
    }
    val probe = p(g.renderX, g.renderY)
    val pr = (SlingshotGame.PROBE_R * s).toFloat()
    when (g.phase) {
        Phase.CAPTURED -> {
            // Tidal stretch: the probe spirals in, is drawn out along its fall and fades into the ring.
            val k = (g.endAge / 0.9).toFloat().coerceIn(0f, 1f)
            if (k < 1f) {
                val ang = atan2(probe.y - hc.y, probe.x - hc.x) + (if (reduced) 0f else k * 2.4f)
                val dist = (1f - k) * (probe - hc).getDistance()
                val pos = Offset(hc.x + cos(ang) * dist, hc.y + sin(ang) * dist)
                withTransform({ rotate(ang * 180f / PI.toFloat() + 90f, pos) }) {
                    drawOval(Color(0xFFFFE8C8).copy(alpha = 1f - k), Offset(pos.x - pr * (1f - k * 0.7f), pos.y - pr * (1f + k * 4f)), Size(pr * 2 * (1f - k * 0.7f), pr * 2 * (1f + k * 4f)))
                }
                drawCircle(Color(0xFFFFE6C4).copy(alpha = 0.35f * (1f - k)), hr * 1.2f, hc, style = Stroke(hr * 0.2f))
            }
        }
        Phase.CRASHED -> {
            val k = (g.endAge * 2).toFloat().coerceIn(0f, 1f)
            drawCircle(Color(0xFFFFC080).copy(alpha = 0.6f * (1 - k)), pr * (2 + 8 * k), probe)
        }
        Phase.AIMING -> drawCircle(Color(0xFFF3F1EC), pr, pad)
        else -> {
            drawCircle(Brush.radialGradient(listOf(Color(0x66FFE9C4), Color.Transparent), probe, pr * 3.5f), pr * 3.5f, probe)
            drawCircle(Color(0xFFF3F1EC), pr, probe)
        }
    }
}
