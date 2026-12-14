package app.efai.feature.games

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ArtColors
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.domain.games.arcade.GameId
import app.efai.domain.games.arcade.Platformer
import app.efai.domain.games.arcade.RunResult
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val LEVEL_NAMES = listOf(R.string.plat_name_1, R.string.plat_name_2, R.string.plat_name_3, R.string.plat_name_4, R.string.plat_name_5, R.string.plat_name_6)

/** "Kuasar Yolu": level select, then the side-scrolling platformer. */
@Composable
fun PlatformerScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val progress by vm.progress.collectAsStateWithLifecycle()
    var level by rememberSaveable { mutableStateOf<Int?>(null) }
    // The game covers the whole screen: stop the 3D scene so it doesn't compete for the GPU.
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.COVERED) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }

    val current = level
    if (current == null) {
        Column(Modifier.fillMaxSize().background(Color(0xF0030510))) {
            SceneTopBar(stringResource(R.string.game_platformer), onBack = back)
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text(stringResource(R.string.plat_levels_title), style = MaterialTheme.typography.titleMedium) }
                items(Platformer.LEVEL_COUNT) { i ->
                    val unlocked = i == 0 || progress.levelStars.containsKey(i - 1)
                    val stars = progress.levelStars[i] ?: 0
                    val title = stringResource(R.string.plat_level, i + 1) + " · " + stringResource(LEVEL_NAMES[i])
                    val desc = if (unlocked) title + ", " + stringResource(R.string.plat_stars, stars) else title + ", " + stringResource(R.string.plat_locked)
                    GlassPanel(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = unlocked, role = Role.Button) { level = i }
                            .semantics(mergeDescendants = true) { contentDescription = desc },
                        padding = 14.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, color = if (unlocked) EfAiColors.text else EfAiColors.textMuted)
                                if (!unlocked) Text(stringResource(R.string.plat_locked), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
                            }
                            if (unlocked) repeat(3) { s -> Icon(if (s < stars) Icons.Filled.Star else Icons.Filled.StarBorder, null, tint = EfAiColors.gold) }
                            else Icon(Icons.Filled.Lock, null, tint = EfAiColors.textMuted)
                        }
                    }
                }
                item { Text(stringResource(R.string.plat_help), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted, modifier = Modifier.navigationBarsPadding()) }
            }
        }
    } else {
        PlatformerPlay(vm, current, onLevel = { level = it }, back = { level = null })
    }
}

@Composable
private fun PlatformerPlay(vm: GamesViewModel, level: Int, onLevel: (Int?) -> Unit, back: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val (blips, haptic) = rememberFeedback(settings)
    val reduced = LocalEfAiExtras.current.reducedMotion
    var attempt by remember { mutableIntStateOf(0) }
    val game = remember(level, attempt) { Platformer(level) }
    var paused by remember { mutableStateOf(false) }
    var finished by remember(game) { mutableStateOf(false) }
    var outcome by remember(game) { mutableStateOf<ArcadeOutcome?>(null) }
    var shards by remember(game) { mutableIntStateOf(0) }
    var deaths by remember(game) { mutableIntStateOf(0) }
    var frame by remember { mutableIntStateOf(0) }
    val cam = remember(game) { floatArrayOf(-1f, 1f / 60f) } // [0] camera x, [1] last frame seconds
    PauseOnBackground { paused = true; game.left = false; game.right = false; game.jump(false) }

    FrameLoop(running = !paused && !finished, key = game) { dt ->
        cam[1] = dt.toFloat()
        game.update(dt)
        for (e in game.drainEvents()) when (e) {
            Platformer.Event.JUMP, Platformer.Event.DOUBLE_JUMP, Platformer.Event.BOUNCE -> blips?.jump()
            Platformer.Event.SHARD -> { blips?.pickup(); shards = game.shards }
            Platformer.Event.CHECKPOINT -> { blips?.hit(); haptic(HapticFeedbackConstants.CLOCK_TICK) }
            Platformer.Event.STOMP -> { blips?.hit(); haptic(HapticFeedbackConstants.VIRTUAL_KEY) }
            Platformer.Event.DEATH -> {
                blips?.crash(); deaths = game.deaths
                haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
            }
            Platformer.Event.GOAL -> {
                blips?.win(); finished = true
                vm.completeLevel(
                    level, game.stars,
                    RunResult(GameId.PLATFORMER, game.score, game.time.toInt(), mapOf("shards" to game.shards, "levels" to 1)),
                ) { outcome = it }
            }
            else -> Unit
        }
        frame++
    }

    ArcadeFrame(
        title = stringResource(R.string.plat_level, level + 1) + " · " + stringResource(LEVEL_NAMES[level]),
        onBack = back,
        onPause = if (!finished) ({ paused = true }) else null,
        hud = {
            HudText(stringResource(R.string.plat_shards, shards, game.totalShards), EfAiColors.gold)
            HudText(stringResource(R.string.plat_deaths, deaths), EfAiColors.textMuted)
        },
        bottom = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).navigationBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HoldButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.plat_left)) { game.left = it }
                Spacer(Modifier.width(14.dp))
                HoldButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.plat_right)) { game.right = it }
                Spacer(Modifier.weight(1f))
                HoldButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.plat_jump), Modifier.size(84.dp), tapHoldMs = 260) { game.jump(it) }
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") frame
            drawPlatformer(game, cam, Color(progress.suit.color), reduced)
        }
        if (paused) PauseOverlay(onResume = { paused = false }, onRestart = { paused = false; attempt++ }, onQuit = back)
        if (finished && outcome != null) {
            val next = level + 1
            EndOverlay(
                title = stringResource(R.string.plat_complete),
                lines = listOf(
                    stringResource(R.string.plat_shards, game.shards, game.totalShards) + " · " + stringResource(R.string.plat_deaths, game.deaths),
                    stringResource(R.string.arcade_score, game.score),
                ),
                outcome = outcome,
                stars = game.stars,
                primary = stringResource(if (next < Platformer.LEVEL_COUNT) R.string.plat_next else R.string.plat_levels_title),
                onPrimary = { if (next < Platformer.LEVEL_COUNT) onLevel(next) else onLevel(null) },
                secondary = stringResource(R.string.arcade_restart) to { attempt++ },
                onQuit = back,
            )
        }
    }
}

private fun DrawScope.drawPlatformer(g: Platformer, cam: FloatArray, suit: Color, reduced: Boolean) {
    // Fit ~12 tiles across a portrait phone; the level sits on the bottom edge, sky above.
    val tile = min(size.height / g.height, size.width / 12f)
    val oy = size.height - g.height * tile
    val viewW = size.width / tile
    val target = (g.rPx + Platformer.PW / 2 - viewW * 0.4).toFloat().coerceIn(0f, max(0f, g.width - viewW))
    // Frame-rate independent follow (same feel as 0.12 per frame at 60 Hz).
    cam[0] = if (cam[0] < 0f) target else cam[0] + (target - cam[0]) * (1f - kotlin.math.exp(-cam[1].coerceIn(0f, 0.1f) * 7.7f))
    val cx = cam[0]
    val t = g.rTime.toFloat()

    // Backdrop: deep space, parallax stars, a far black hole on the horizon.
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0A0F26), Color(0xFF03040C))))
    for (s in STARS) {
        val par = 0.05f + s[2] * 0.03f
        var x = (s[0] - cx * par / viewW) % 1f; if (x < 0) x += 1f
        drawCircle(Color.White.copy(alpha = s[3] * 0.7f), s[2], Offset(x * size.width, s[1] * size.height * 0.8f))
    }
    val bh = Offset(size.width * (0.75f - (cx / g.width) * 0.3f), size.height * 0.28f)
    drawCircle(Brush.radialGradient(listOf(Color(0x55E7A86A), Color(0x22A9A2D8), Color.Transparent), center = bh, radius = tile * 4f), tile * 4f, bh)
    drawOval(Color(0x88F2C28A), Offset(bh.x - tile * 2.4f, bh.y - tile * 0.35f), Size(tile * 4.8f, tile * 0.7f), style = Stroke(tile * 0.12f))
    drawCircle(Color.Black, tile * 0.9f, bh)

    fun sx(x: Double) = ((x - cx) * tile).toFloat()
    translate(top = oy) { drawWorld(g, tile, cx, viewW, suit, reduced) }
}

private fun DrawScope.drawWorld(g: Platformer, tile: Float, cx: Float, viewW: Float, suit: Color, reduced: Boolean) {
    val t = g.rTime.toFloat()
    fun sx(x: Double) = ((x - cx) * tile).toFloat()
    val c0 = max(0, floor(cx).toInt() - 1)
    val c1 = min(g.width - 1, ceil(cx + viewW).toInt() + 1)
    for (r in 0 until g.height) for (c in c0..c1) {
        val x = sx(c.toDouble()); val y = r * tile
        when (g.tile(c, r)) {
            '#' -> {
                val solidAbove = g.tile(c, r - 1).let { it == '#' || it == 'X' || it == 'B' }
                drawRect(Color(0xFF1A2140), Offset(x, y), Size(tile + 0.5f, tile + 0.5f))
                drawRect(Color(0xFF232C52), Offset(x + tile * 0.08f, y + tile * 0.08f), Size(tile * 0.84f, tile * 0.84f))
                if (!solidAbove) {
                    drawRect(Color(0xFF8FC7C9), Offset(x, y), Size(tile + 0.5f, tile * 0.09f))
                    drawRect(Color(0x338FC7C9), Offset(x, y + tile * 0.09f), Size(tile + 0.5f, tile * 0.12f))
                }
            }
            'X' -> {
                val k = g.crumble(c, r).toFloat()
                if (k < 1f) {
                    val shake = if (k > 0f && !reduced) sin(t * 70f) * tile * 0.04f else 0f
                    drawRect(Color(0xFF5A4636).copy(alpha = 1f - k * 0.6f), Offset(x + shake, y), Size(tile, tile * (1f - k * 0.3f)))
                    drawLine(Color(0xFF2A1F18), Offset(x + tile * 0.2f + shake, y), Offset(x + tile * 0.5f + shake, y + tile * 0.6f), tile * 0.05f)
                    drawLine(Color(0xFF2A1F18), Offset(x + tile * 0.5f + shake, y + tile * 0.6f), Offset(x + tile * 0.8f + shake, y + tile * 0.4f), tile * 0.05f)
                    drawRect(Color(0xFFD9A877), Offset(x + shake, y), Size(tile, tile * 0.07f))
                }
            }
            'B' -> {
                drawRect(Color(0xFF1A2140), Offset(x, y), Size(tile, tile))
                drawRoundRect(Color(0xFF6FB7BA), Offset(x + tile * 0.08f, y - tile * 0.12f), Size(tile * 0.84f, tile * 0.3f), CornerRadius(tile * 0.15f))
            }
            '^' -> {
                val p = Path()
                for (i in 0 until 3) {
                    val bx = x + i * tile / 3
                    p.moveTo(bx, y + tile); p.lineTo(bx + tile / 6, y + tile * 0.45f); p.lineTo(bx + tile / 3, y + tile)
                }
                drawPath(p, Color(0xFFD98F84))
            }
            'L' -> {
                if (g.laserOn(c)) {
                    drawRect(Color(0x55FF6A8A), Offset(x + tile * 0.3f, y), Size(tile * 0.4f, tile))
                    drawRect(Color(0xFFFFB3C4), Offset(x + tile * 0.45f, y), Size(tile * 0.1f, tile))
                } else {
                    drawRect(Color(0x22FF6A8A), Offset(x + tile * 0.47f, y), Size(tile * 0.06f, tile))
                }
                if (g.tile(c, r - 1) != 'L') drawRoundRect(Color(0xFF59607E), Offset(x + tile * 0.2f, y - tile * 0.1f), Size(tile * 0.6f, tile * 0.22f), CornerRadius(tile * 0.08f))
            }
            '~' -> {
                drawRect(Color(0x16A9A2D8), Offset(x, y), Size(tile + 0.5f, tile + 0.5f))
                val ph = ((t * 0.6f + c * 0.37f + r * 0.71f) % 1f)
                drawCircle(Color(0x66A9A2D8), tile * 0.05f, Offset(x + tile * ((c * 0.618f) % 1f), y + tile * (1f - ph)))
            }
            '*' -> if (!g.isCollected(c, r)) {
                val bob = if (reduced) 0f else sin(t * 3f + c) * tile * 0.06f
                drawStar(Offset(x + tile / 2, y + tile / 2 + bob), tile * 0.28f, ArtColors.gold, t * 1.5f)
            }
            'C' -> {
                val active = g.checkpointCol == c
                drawRect(Color(0xFFB9BFD3), Offset(x + tile * 0.45f, y + tile * 0.05f), Size(tile * 0.08f, tile * 0.95f))
                val flag = Path().apply { moveTo(x + tile * 0.53f, y + tile * 0.08f); lineTo(x + tile * 0.95f, y + tile * 0.22f); lineTo(x + tile * 0.53f, y + tile * 0.38f); close() }
                drawPath(flag, if (active) Color(0xFF8FC7C9) else Color(0xFF59607E))
            }
            'G' -> {
                val center = Offset(x + tile / 2, y + tile * 0.4f)
                drawCircle(Brush.radialGradient(listOf(Color(0x99F2C28A), Color.Transparent), center = center, radius = tile * 1.3f), tile * 1.3f, center)
                rotate(if (reduced) 0f else t * 40f, center) {
                    drawOval(Color(0xFFF2C28A), Offset(center.x - tile * 0.75f, center.y - tile * 0.18f), Size(tile * 1.5f, tile * 0.36f), style = Stroke(tile * 0.1f))
                }
                drawCircle(Color.Black, tile * 0.3f, center)
                drawCircle(Color(0xFFFFE6C2), tile * 0.33f, center, style = Stroke(tile * 0.04f))
            }
        }
    }
    // Moving platforms.
    for (m in g.movers) {
        val x = sx(g.rX(m))
        if (x > size.width || x + m.w * tile < 0) continue
        drawRoundRect(Color(0xFF3B3570), Offset(x, (g.rY(m) * tile).toFloat()), Size((m.w * tile).toFloat(), (m.h * tile).toFloat()), CornerRadius(tile * 0.12f))
        drawRoundRect(Color(0xFFA9A2D8), Offset(x, (g.rY(m) * tile).toFloat()), Size((m.w * tile).toFloat(), tile * 0.07f), CornerRadius(tile * 0.05f))
    }
    // Drones.
    for (d in g.drones) if (d.alive) {
        val dx = sx(g.rX(d)); val dy = (d.y * tile).toFloat()
        val w = (d.w * tile).toFloat(); val h = (d.h * tile).toFloat()
        drawOval(Color(0xFF59607E), Offset(dx, dy + h * 0.2f), Size(w, h * 0.7f))
        drawCircle(Color(0xFFFF8A8A), h * 0.16f, Offset(dx + w * (if (d.dir > 0) 0.7f else 0.3f), dy + h * 0.5f))
        val blade = if (reduced) 1f else abs(sin(t * 30f))
        drawLine(Color(0xAAB9BFD3), Offset(dx + w / 2 - w * 0.45f * blade, dy + h * 0.1f), Offset(dx + w / 2 + w * 0.45f * blade, dy + h * 0.1f), tile * 0.05f)
    }
    // Player.
    if (g.respawnIn <= 0) drawAstronaut(g, sx(g.rPx), (g.rPy * tile).toFloat(), tile, suit, reduced)
    else {
        val k = (g.respawnIn / 0.7).toFloat()
        drawCircle(Color(0xFFFFC080).copy(alpha = 0.5f * k), tile * (1.6f - k), Offset(sx(g.rPx) + tile * 0.35f, (g.rPy * tile).toFloat() + tile * 0.45f), style = Stroke(tile * 0.08f))
    }
}

private fun DrawScope.drawAstronaut(g: Platformer, x: Float, y: Float, tile: Float, suit: Color, reduced: Boolean) {
    val w = (Platformer.PW * tile).toFloat()
    val h = (Platformer.PH * tile).toFloat()
    val cx = x + w / 2
    val squash = if (reduced) 0f else (0.16f * max(0.0, 1 - g.sinceLand * 7).toFloat())
    val moving = g.grounded && abs(g.vx) > 0.4
    val phase = (g.stride * 2.4).toFloat()
    val f = g.facing.toFloat()
    scale(1f + squash * 0.5f, 1f - squash, pivot = Offset(cx, y + h)) {
        // Legs.
        val legSwing = if (moving) sin(phase) * w * 0.16f else if (!g.grounded) w * 0.08f else 0f
        val legTop = y + h * 0.66f
        drawRoundRect(suit.copy(alpha = 0.92f), Offset(cx - w * 0.26f + legSwing, legTop), Size(w * 0.2f, h * 0.34f), CornerRadius(w * 0.08f))
        drawRoundRect(suit, Offset(cx + w * 0.06f - legSwing, legTop), Size(w * 0.2f, h * 0.34f), CornerRadius(w * 0.08f))
        drawRoundRect(Color(0xFF59607E), Offset(cx - w * 0.28f + legSwing, y + h - h * 0.08f), Size(w * 0.24f, h * 0.08f), CornerRadius(w * 0.04f))
        drawRoundRect(Color(0xFF59607E), Offset(cx + w * 0.04f - legSwing, y + h - h * 0.08f), Size(w * 0.24f, h * 0.08f), CornerRadius(w * 0.04f))
        // Backpack (behind, opposite the facing side).
        drawRoundRect(Color(0xFF8C93AE), Offset(cx - f * w * 0.44f - w * 0.12f, y + h * 0.36f), Size(w * 0.24f, h * 0.3f), CornerRadius(w * 0.06f))
        // Torso.
        drawRoundRect(suit, Offset(cx - w * 0.3f, y + h * 0.34f), Size(w * 0.6f, h * 0.38f), CornerRadius(w * 0.14f))
        drawRoundRect(Color(0xFFE7D5B1), Offset(cx - w * 0.1f + f * w * 0.06f, y + h * 0.45f), Size(w * 0.2f, h * 0.1f), CornerRadius(w * 0.03f))
        // Arm.
        val armSwing = if (moving) -sin(phase) * w * 0.12f else if (!g.grounded) -w * 0.12f else 0f
        drawRoundRect(suit.copy(alpha = 0.95f), Offset(cx + f * w * 0.12f - w * 0.08f + armSwing * f, y + h * 0.4f), Size(w * 0.16f, h * 0.28f), CornerRadius(w * 0.07f))
        // Helmet + visor.
        val head = Offset(cx, y + h * 0.2f)
        drawCircle(Color(0xFFF3F1EC), w * 0.36f, head)
        drawOval(
            Brush.linearGradient(listOf(Color(0xFF2B3B5C), Color(0xFF8FC7C9), Color(0xFFE7D5B1)), start = Offset(head.x - w * 0.2f, head.y - w * 0.2f), end = Offset(head.x + w * 0.3f, head.y + w * 0.2f)),
            Offset(head.x - w * 0.24f + f * w * 0.08f, head.y - w * 0.16f), Size(w * 0.48f, w * 0.3f),
        )
        drawOval(Color(0x88FFFFFF), Offset(head.x - w * 0.12f + f * w * 0.12f, head.y - w * 0.12f), Size(w * 0.12f, w * 0.06f))
    }
    // Double-jump puff.
    if (g.jumpsUsed == 2 && g.vy < -6) {
        drawCircle(Color(0x558FC7C9), w * 0.5f, Offset(cx, y + h + w * 0.2f), style = Stroke(w * 0.06f))
    }
}
