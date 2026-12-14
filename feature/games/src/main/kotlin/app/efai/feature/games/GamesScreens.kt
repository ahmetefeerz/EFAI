package app.efai.feature.games

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.LinearProgressIndicator
import app.efai.domain.games.arcade.Achievement
import app.efai.domain.games.arcade.GameId
import app.efai.domain.games.arcade.SlingshotGame
import androidx.compose.material.icons.filled.Public
import app.efai.domain.games.arcade.Mission
import app.efai.domain.games.arcade.Platformer
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import android.os.Build
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ArtColors
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.EmptyState
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.SectionTitle
import app.efai.domain.games.QuizSession
import app.efai.domain.games.arcade.Cosmetic
import app.efai.domain.games.arcade.GameCenter
import app.efai.domain.games.arcade.GameProgress
import app.efai.domain.games.arcade.RunResult
import java.time.LocalDate
import app.efai.domain.games.ReflexGame
import app.efai.domain.games.StarPuzzle
import app.efai.domain.model.AppSettings
import app.efai.domain.model.LiveObject
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import app.efai.protocol.QuizObject
import app.efai.protocol.StructuredValidator
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

class GamesViewModel(private val services: EfAiServices) : ViewModel() {
    val settings = services.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val bestReflex = services.settings.bestScore("reflex").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val bestPuzzle = services.settings.bestScore("puzzle").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val quizzes = services.objects.observeAll().map { l -> l.filter { it.kind == LiveObjectKind.QUIZ } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<LiveObject>())

    val progress = services.settings.gameProgress.stateIn(viewModelScope, SharingStarted.Eagerly, GameProgress())

    fun submit(game: String, score: Int, onRecord: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onRecord(services.settings.submitScore(game, score)) }
    }

    /** Records a finished run in the game centre (best, totals, daily missions, achievements). */
    fun finish(result: RunResult, onDone: (ArcadeOutcome) -> Unit = {}) {
        viewModelScope.launch {
            val record = services.settings.submitScore(result.game.id, result.score)
            val unlocked = services.settings.updateGameProgress { GameCenter.record(it, result, LocalDate.now().toEpochDay()) }
            onDone(ArcadeOutcome(record, unlocked))
        }
    }

    /** Platformer level finished: stores its star rating, then records the run. */
    fun completeLevel(level: Int, stars: Int, result: RunResult, onDone: (ArcadeOutcome) -> Unit) {
        viewModelScope.launch {
            val fromLevel = services.settings.updateGameProgress { GameCenter.completeLevel(it, level, stars) }
            val record = services.settings.submitScore(result.game.id, result.score)
            val unlocked = services.settings.updateGameProgress { GameCenter.record(it, result, LocalDate.now().toEpochDay()) }
            onDone(ArcadeOutcome(record, fromLevel + unlocked))
        }
    }

    /** Slingshot level finished: stores its star rating, then records the run. */
    fun completeSling(level: Int, stars: Int, result: RunResult, onDone: (ArcadeOutcome) -> Unit) {
        viewModelScope.launch {
            val fromLevel = services.settings.updateGameProgress { GameCenter.completeSling(it, level, stars) }
            val record = services.settings.submitScore(result.game.id, result.score)
            val unlocked = services.settings.updateGameProgress { GameCenter.record(it, result, LocalDate.now().toEpochDay()) }
            onDone(ArcadeOutcome(record, fromLevel + unlocked))
        }
    }

    fun setCosmetic(c: Cosmetic) {
        viewModelScope.launch {
            services.settings.updateGameProgress { p -> (if (c.isTrail) p.copy(trail = c) else p.copy(suit = c)) to Unit }
        }
    }
    fun playing(p: Boolean) { services.presence.playing.value = p }
    override fun onCleared() { services.presence.playing.value = false }
}

data class GamesActions(val back: () -> Unit, val openGame: (String) -> Unit, val openSettings: () -> Unit)

@Composable
fun GamesHubScreen(services: EfAiServices, scene: BlackHoleSceneController, actions: GamesActions) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val bestReflex by vm.bestReflex.collectAsStateWithLifecycle()
    val bestPuzzle by vm.bestPuzzle.collectAsStateWithLifecycle()
    val quizzes by vm.quizzes.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now().toEpochDay() }
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    Column(Modifier.fillMaxSize().background(Color(0xB3030510))) {
        SceneTopBar(stringResource(R.string.portal_play), onBack = actions.back)
        if (!s.gamesEnabled) {
            EmptyState(stringResource(R.string.games_off_title), stringResource(R.string.games_off_body), Modifier.padding(16.dp)) {
                Button(onClick = actions.openSettings) { Text(stringResource(R.string.home_settings)) }
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { DailyMissions(GameCenter.missionProgress(progress, today)) }
            item { SectionTitle(stringResource(R.string.games_section_arcade)) }
            item { GameCard(Icons.Filled.FlightTakeoff, R.string.game_glider, R.string.game_glider_desc, stringResource(R.string.arcade_best, progress.bestOf(GameId.GLIDER))) { actions.openGame(GameId.GLIDER.id) } }
            item {
                val stars = progress.levelStars.values.sum()
                GameCard(Icons.Filled.Terrain, R.string.game_platformer, R.string.game_platformer_desc, stringResource(R.string.plat_stars, stars) + " · " + stringResource(R.string.ach_progress, progress.levelsCompleted, Platformer.LEVEL_COUNT)) { actions.openGame(GameId.PLATFORMER.id) }
            }
            item {
                val stars = progress.slingStars.values.sum()
                GameCard(Icons.Filled.Public, R.string.game_sling, R.string.game_sling_desc, stringResource(R.string.plat_stars, stars) + " · " + stringResource(R.string.ach_progress, progress.slingStars.size, SlingshotGame.LEVEL_COUNT)) { actions.openGame(GameId.SLING.id) }
            }
            item { GameCard(Icons.AutoMirrored.Filled.DirectionsRun, R.string.game_runner, R.string.game_runner_desc, stringResource(R.string.arcade_best, progress.bestOf(GameId.RUNNER))) { actions.openGame(GameId.RUNNER.id) } }
            item { SectionTitle(stringResource(R.string.games_section_classic)) }
            item { GameCard(Icons.Filled.Bolt, R.string.game_reflex, R.string.game_reflex_desc, stringResource(R.string.games_best, bestReflex)) { actions.openGame("reflex") } }
            item { GameCard(Icons.Filled.GridOn, R.string.game_puzzle, R.string.game_puzzle_desc, stringResource(R.string.games_solved, bestPuzzle)) { actions.openGame("puzzle") } }
            item { GameCard(Icons.Filled.Quiz, R.string.game_quest, R.string.game_quest_desc, null) { actions.openGame("quest") } }
            if (quizzes.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.games_from_chats)) }
                items(quizzes, key = { it.id }) { q ->
                    GlassPanel(Modifier.fillMaxWidth().clickable { actions.openGame("quest:${q.id}") }, padding = 14.dp) {
                        Text(q.title, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.games_achievements)) }
            items(GameCenter.ACHIEVEMENTS, key = { it.id }) { a -> AchievementRow(a, progress) }
            item { SectionTitle(stringResource(R.string.games_cosmetics)) }
            item { CosmeticPicker(progress, vm::setCosmetic) }
            item {
                SectionTitle(stringResource(R.string.games_stats))
                Text(
                    stringResource(R.string.games_stat_line, progress.plays.values.sum(), progress.seconds.values.sum() / 60),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item { Text(stringResource(R.string.games_fair_note), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted, modifier = Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
private fun DailyMissions(missions: List<Pair<Mission, Int>>) {
    GlassPanel(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.games_daily), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.games_daily_note), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
        missions.forEach { (m, v) ->
            val done = v >= m.target
            Column(Modifier.padding(top = 10.dp).semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(missionLabel(m), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        if (done) stringResource(R.string.games_mission_done) else stringResource(R.string.ach_progress, v, m.target),
                        style = MaterialTheme.typography.labelMedium, color = if (done) EfAiColors.success else EfAiColors.textMuted,
                    )
                }
                LinearProgressIndicator(
                    progress = { (v.toFloat() / m.target).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = if (done) EfAiColors.success else EfAiColors.gold,
                    trackColor = Color(0x22FFFFFF),
                )
            }
        }
    }
}

@Composable
private fun AchievementRow(a: Achievement, p: GameProgress) {
    val unlocked = a.id in p.achievements
    val value = a.progress(p).coerceAtMost(a.target)
    GlassPanel(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (unlocked) Icons.Filled.EmojiEvents else Icons.Filled.Lock, null, tint = if (unlocked) EfAiColors.gold else EfAiColors.textMuted)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(achievementTitle(a.id), style = MaterialTheme.typography.bodyLarge, color = if (unlocked) EfAiColors.text else EfAiColors.textMuted)
                a.reward?.let { Text(stringResource(R.string.ach_reward, cosmeticName(it)), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted) }
            }
            Text(stringResource(R.string.ach_progress, value, a.target), style = MaterialTheme.typography.labelMedium, color = if (unlocked) EfAiColors.success else EfAiColors.textMuted)
        }
    }
}

@Composable
private fun CosmeticPicker(p: GameProgress, onPick: (Cosmetic) -> Unit) {
    val owned = p.unlockedCosmetics
    GlassPanel(Modifier.fillMaxWidth()) {
        listOf(R.string.games_trail to Cosmetic.entries.filter { it.isTrail }, R.string.games_suit to Cosmetic.entries.filter { !it.isTrail }).forEach { (title, list) ->
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                list.forEach { c ->
                    val has = c in owned
                    val selected = c == p.trail || c == p.suit
                    val name = cosmeticName(c)
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Color(c.color).copy(alpha = if (has) 1f else 0.25f))
                            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else EfAiColors.outline, CircleShape)
                            .clickable(enabled = has, role = Role.RadioButton, onClickLabel = name) { onPick(c) }
                            .semantics { contentDescription = name; stateDescription = if (selected) "✓" else if (has) "" else "🔒" },
                        contentAlignment = Alignment.Center,
                    ) { if (!has) Icon(Icons.Filled.Lock, null, tint = Color(0xCCFFFFFF), modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
}

@Composable
private fun GameCard(icon: ImageVector, title: Int, desc: Int, meta: String?, onClick: () -> Unit) {
    GlassPanel(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0x33FFC978)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = EfAiColors.gold) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                meta?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = EfAiColors.gold, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}

@Composable
internal fun rememberFeedback(settings: AppSettings): Pair<Blips?, (Int) -> Unit> {
    val view = LocalView.current
    val blips = remember(settings.soundEnabled) { if (settings.soundEnabled) Blips() else null }
    DisposableEffect(blips) { onDispose { blips?.release() } }
    val haptic: (Int) -> Unit = { k -> if (settings.hapticsEnabled) view.performHapticFeedback(k) }
    return blips to haptic
}

/** "Foton Yakala" — tap when the photon crosses the bright arc. Assist and relaxed modes for accessibility. */
@Composable
fun ReflexGameScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val (blips, haptic) = rememberFeedback(settings)
    val reduced = LocalEfAiExtras.current.reducedMotion
    var assist by rememberSaveable { mutableStateOf(reduced) }
    var relaxed by rememberSaveable { mutableStateOf(false) }
    var seed by rememberSaveable { mutableLongStateOf(System.nanoTime()) }
    val game = remember(seed, assist, relaxed) { ReflexGame(seed, assist, relaxed) }
    var running by remember(game) { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(0L) }
    var record by remember(game) { mutableStateOf(false) }
    var announce by remember { mutableStateOf("") }
    val hitText = stringResource(R.string.reflex_hit); val missText = stringResource(R.string.reflex_miss)
    val tapArea = stringResource(R.string.reflex_tap_area)

    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }
    LaunchedEffect(game, running) {
        if (!running) return@LaunchedEffect
        game.start(withFrameMillis { it })
        while (running && !game.over) { now = withFrameMillis { it } }
        if (game.over) { running = false; blips?.win(); vm.finish(RunResult(GameId.REFLEX, game.score, 0, mapOf("score" to game.score))) { record = it.record } }
    }

    fun tap() {
        if (!running) return
        when (game.tap(now)) {
            ReflexGame.Outcome.HIT -> { blips?.hit(); haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY); announce = hitText }
            ReflexGame.Outcome.MISS -> { blips?.miss(); haptic(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS); announce = missText }
            ReflexGame.Outcome.IGNORED -> Unit
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xB3030510))) {
        SceneTopBar(stringResource(R.string.game_reflex), onBack = back)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = assist, onClick = { assist = !assist; seed = System.nanoTime() }, label = { Text(stringResource(R.string.game_assist)) })
            FilterChip(selected = relaxed, onClick = { relaxed = !relaxed; seed = System.nanoTime() }, label = { Text(stringResource(R.string.game_relaxed)) })
        }
        Text(
            stringResource(R.string.reflex_score, game.score, if (relaxed) 0 else ReflexGame.MAX_MISSES - game.misses),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite; stateDescription = announce },
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().pointerInput(game) { detectTapGestures { tap() } }
                .semantics { role = Role.Button; contentDescription = tapArea },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth(0.85f).aspectRatio(1f)) {
                val c = Offset(size.width / 2, size.height / 2)
                val r = size.minDimension * 0.4f
                drawCircle(Color.Black, r * 0.62f, c)
                drawCircle(Color(0x33FFD9A0), r, c, style = Stroke(r * 0.12f))
                val startDeg = Math.toDegrees((game.targetCenter - game.targetHalfWidth).toDouble()).toFloat()
                val sweep = Math.toDegrees((2 * game.targetHalfWidth).toDouble()).toFloat()
                drawArc(ArtColors.gold, startDeg, sweep, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(r * 0.14f, cap = StrokeCap.Round))
                val a = game.angleAt(now)
                val p = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
                drawCircle(Color.White, r * 0.07f, p)
                drawCircle(Color(0x66FFFFFF), r * 0.14f, p)
            }
            if (!running) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (game.over) {
                        Text(stringResource(R.string.reflex_over, game.score), style = MaterialTheme.typography.headlineSmall)
                        if (record) Text(stringResource(R.string.games_new_record), color = EfAiColors.gold)
                    }
                    Button(onClick = { if (game.over) seed = System.nanoTime(); running = true }, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(if (game.over) R.string.game_again else R.string.action_start))
                    }
                }
            }
        }
        Text(stringResource(R.string.reflex_help), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted, modifier = Modifier.padding(16.dp).navigationBarsPadding())
    }
}

/** "Yıldız Söndür" — lights-out style logic puzzle with a hint button. */
@Composable
fun PuzzleGameScreen(services: EfAiServices, scene: BlackHoleSceneController, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val best by vm.bestPuzzle.collectAsStateWithLifecycle()
    val (blips, haptic) = rememberFeedback(settings)
    var size by rememberSaveable { mutableIntStateOf(4) }
    var seed by rememberSaveable { mutableLongStateOf(System.nanoTime()) }
    val puzzle = remember(seed, size) { StarPuzzle.generate(seed, size, presses = size + 2) }
    var tick by remember { mutableIntStateOf(0) }
    var hint by remember(puzzle) { mutableStateOf<Pair<Int, Int>?>(null) }
    var counted by remember(puzzle) { mutableStateOf(false) }
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }
    @Suppress("UNUSED_EXPRESSION") tick

    Column(Modifier.fillMaxSize().background(Color(0xB3030510)), horizontalAlignment = Alignment.CenterHorizontally) {
        SceneTopBar(stringResource(R.string.game_puzzle), onBack = back)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(3, 4, 5).forEach { n ->
                FilterChip(selected = size == n, onClick = { size = n; seed = System.nanoTime() }, label = { Text("$n×$n") })
            }
        }
        Text(
            stringResource(R.string.puzzle_status, puzzle.litCount, puzzle.moves),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in 0 until puzzle.size) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in 0 until puzzle.size) {
                        val lit = puzzle.isLit(r, c)
                        val isHint = hint == (r to c)
                        val lbl = stringResource(R.string.puzzle_cell, r + 1, c + 1)
                        val st = stringResource(if (lit) R.string.puzzle_lit else R.string.puzzle_dark)
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                                .background(if (lit) EfAiColors.gold.copy(alpha = 0.9f) else Color(0xFF151B33))
                                .border(if (isHint) 3.dp else 1.dp, if (isHint) EfAiColors.teal else EfAiColors.outline, CircleShape)
                                .clickable(enabled = !puzzle.solved, role = Role.Button, onClickLabel = lbl) {
                                    puzzle.press(r, c); hint = null; tick++
                                    haptic(HapticFeedbackConstants.CLOCK_TICK)
                                    if (puzzle.solved && !counted) { counted = true; blips?.win(); vm.finish(RunResult(GameId.PUZZLE, best + 1, 0, mapOf("solved" to 1))) }
                                }
                                .semantics { contentDescription = lbl; stateDescription = st },
                        )
                    }
                }
            }
        }
        if (puzzle.solved) Text(stringResource(R.string.puzzle_solved, puzzle.moves), color = EfAiColors.success, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(12.dp)) {
            OutlinedButton(onClick = { hint = puzzle.hint() }, enabled = !puzzle.solved) { Text(stringResource(R.string.puzzle_hint)) }
            Button(onClick = { seed = System.nanoTime() }) { Text(stringResource(R.string.puzzle_new)) }
        }
        Text(stringResource(R.string.puzzle_help), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted, modifier = Modifier.padding(16.dp).navigationBarsPadding())
    }
}

/** Quiz quest: the built-in offline starter quest, or a quiz object generated from a conversation. */
@Composable
fun QuestGameScreen(services: EfAiServices, scene: BlackHoleSceneController, objectId: String?, back: () -> Unit) {
    val vm: GamesViewModel = viewModel { GamesViewModel(services) }
    val quizzes by vm.quizzes.collectAsStateWithLifecycle()
    val res = LocalResources.current
    val quiz: QuizObject? = remember(objectId, quizzes) {
        if (objectId == null) {
            runCatching {
                val json = res.openRawResource(app.efai.feature.games.R.raw.starter_quest).bufferedReader().use { it.readText() }
                StructuredValidator.quiz(json)
            }.getOrNull()
        } else quizzes.firstOrNull { it.id == objectId }?.let { runCatching { StructuredValidator.quiz(it.payloadJson) }.getOrNull() }
    }
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    DisposableEffect(Unit) { vm.playing(true); onDispose { vm.playing(false) } }
    Column(Modifier.fillMaxSize().background(Color(0xB3030510))) {
        SceneTopBar(quiz?.title ?: stringResource(R.string.game_quest), onBack = back)
        if (quiz == null) {
            Text(stringResource(R.string.quest_loading), Modifier.padding(16.dp))
        } else {
            QuestPlay(quiz)
        }
    }
}

@Composable
private fun QuestPlay(quiz: QuizObject) {
    val session = remember(quiz) { QuizSession(quiz) }
    // QuizSession is plain (UI-free) state; mirror what the screen shows into Compose state so the
    // lazy list items recompose on a tap. (Reading a plain field inside LazyColumn items never updates.)
    var index by remember(quiz) { mutableIntStateOf(0) }
    var selected by remember(quiz) { mutableStateOf<Int?>(null) }
    var finished by remember(quiz) { mutableStateOf(false) }
    fun sync() { index = session.index; selected = session.selected }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (finished) {
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.quiz_result, session.correct, session.total), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.quiz_result_note), color = EfAiColors.textMuted)
                }
            }
            return@LazyColumn
        }
        val q = quiz.questions[index]
        item {
            Text(stringResource(R.string.quiz_progress, index + 1, session.total), color = EfAiColors.textMuted)
            GlassPanel(Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(q.prompt, style = MaterialTheme.typography.titleMedium) }
        }
        items(q.options.indices.toList()) { i ->
            val sel = selected
            val bg = when {
                sel == null -> EfAiColors.panel
                i == q.answerIndex -> Color(0xCC1E4D36)
                i == sel -> Color(0xCC5A1E24)
                else -> EfAiColors.panel
            }
            GlassPanel(Modifier.fillMaxWidth().clickable(enabled = sel == null, role = Role.Button) { session.answer(i); sync() }, color = bg, padding = 14.dp) {
                Text(q.options[i], style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (selected != null) item {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    stringResource(if (selected == q.answerIndex) R.string.quiz_correct else R.string.quiz_wrong),
                    color = if (selected == q.answerIndex) EfAiColors.success else EfAiColors.danger,
                    style = MaterialTheme.typography.titleMedium,
                )
                q.explanation?.let { Text(it, color = EfAiColors.textMuted) }
                Button(onClick = { if (!session.next()) finished = true; sync() }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.action_next))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp).navigationBarsPadding()) }
    }
}
