package app.efai.domain.games.arcade

import kotlinx.serialization.Serializable
import kotlin.math.min

/**
 * Fixed-timestep driver. The simulation always advances in [step]-second ticks, whatever the display
 * refresh rate (60, 90, 120 Hz) or a dropped frame, so physics and difficulty play the same on every
 * phone. Very long frames (app paused, debugger) are clamped instead of fast-forwarding the game.
 */
class FixedStep(val step: Double = 1.0 / 120.0, private val maxFrame: Double = 0.1) {
    private var acc = 0.0

    /** Runs [tick] as many whole steps as [frameSeconds] covers; returns the leftover fraction 0..1. */
    inline fun advance(frameSeconds: Double, tick: (Double) -> Unit): Double {
        accumulate(frameSeconds)
        while (consume()) tick(step)
        return fraction()
    }

    fun accumulate(frameSeconds: Double) { acc += min(frameSeconds.coerceAtLeast(0.0), maxFrame) }
    /** Takes one tick if available (a 1e-9 tolerance keeps float drift from postponing a tick). */
    fun consume(): Boolean = if (acc >= step - 1e-9) { acc -= step; true } else false
    fun fraction(): Double = (acc / step).coerceIn(0.0, 1.0)
    fun reset() { acc = 0.0 }
}

/** Every game in the game centre. [id] is the stable storage key. */
enum class GameId(val id: String) {
    REFLEX("reflex"), PUZZLE("puzzle"), QUEST("quest"),
    GLIDER("glider"), PLATFORMER("platformer"), RUNNER("runner"), SLING("sling");

    companion object { fun of(id: String) = entries.firstOrNull { it.id == id } }
}

/** What one finished session reports to the game centre. [stats] keys are game-specific counters. */
data class RunResult(val game: GameId, val score: Int, val seconds: Int, val stats: Map<String, Int> = emptyMap())

/** Cosmetic rewards unlocked by achievements. Purely visual; nothing is sold or time-gated. */
enum class Cosmetic(val color: Long) {
    TRAIL_GOLD(0xFFE7D5B1), TRAIL_TEAL(0xFF8FC7C9), TRAIL_VIOLET(0xFFA9A2D8), TRAIL_CORAL(0xFFD98F84),
    SUIT_WHITE(0xFFF3F1EC), SUIT_AMBER(0xFFD9A877), SUIT_TEAL(0xFF6FB7BA), SUIT_VIOLET(0xFF9C8FE0);

    val isTrail get() = name.startsWith("TRAIL")
}

/** An achievement: a lifetime goal over the stored counters, with an optional cosmetic reward. */
data class Achievement(val id: String, val target: Int, val reward: Cosmetic?, val progress: (GameProgress) -> Int)

/** Daily mission kinds. Targets are modest; missing a day costs nothing (no streak pressure). */
enum class MissionKind(val game: GameId, val statKey: String) {
    GLIDER_GATES(GameId.GLIDER, "gates"),
    GLIDER_STARS(GameId.GLIDER, "stars"),
    RUNNER_METERS(GameId.RUNNER, "meters"),
    RUNNER_CELLS(GameId.RUNNER, "cells"),
    RUNNER_SLIDES(GameId.RUNNER, "slides"),
    PLATFORM_SHARDS(GameId.PLATFORMER, "shards"),
    PLATFORM_LEVELS(GameId.PLATFORMER, "levels"),
    REFLEX_HITS(GameId.REFLEX, "score"),
    PUZZLE_SOLVED(GameId.PUZZLE, "solved"),
}

@Serializable
data class Mission(val kind: MissionKind, val target: Int)

/** Persistent game-centre state (stored as JSON on the device only). */
@Serializable
data class GameProgress(
    val best: Map<String, Int> = emptyMap(),
    val plays: Map<String, Int> = emptyMap(),
    val seconds: Map<String, Int> = emptyMap(),
    /** Lifetime counters, key "game.stat" (e.g. "runner.cells"). */
    val totals: Map<String, Int> = emptyMap(),
    val achievements: Set<String> = emptySet(),
    /** Daily missions: epoch day they belong to and progress per mission index. */
    val missionDay: Long = -1,
    val missionProgress: List<Int> = emptyList(),
    /** Platformer: best star rating (1..3) per level index; unlocked = completed + 1. */
    val levelStars: Map<Int, Int> = emptyMap(),
    /** Gravity Slingshot: best star rating (1..3) per level index. */
    val slingStars: Map<Int, Int> = emptyMap(),
    val trail: Cosmetic = Cosmetic.TRAIL_GOLD,
    val suit: Cosmetic = Cosmetic.SUIT_WHITE,
) {
    fun total(game: GameId, stat: String) = totals["${game.id}.$stat"] ?: 0
    fun bestOf(game: GameId) = best[game.id] ?: 0
    val levelsCompleted get() = levelStars.size
    val unlockedCosmetics: Set<Cosmetic>
        get() = setOf(Cosmetic.TRAIL_GOLD, Cosmetic.SUIT_WHITE) +
            GameCenter.ACHIEVEMENTS.filter { it.id in achievements }.mapNotNull { it.reward }
}

/** Pure game-centre rules (unit tested): recording a run, achievements, daily missions. */
object GameCenter {
    val ACHIEVEMENTS: List<Achievement> = listOf(
        Achievement("first_flight", 1, null) { it.plays[GameId.GLIDER.id] ?: 0 },
        Achievement("gate_keeper", 100, Cosmetic.TRAIL_TEAL) { it.total(GameId.GLIDER, "gates") },
        Achievement("glider_25", 25, Cosmetic.TRAIL_VIOLET) { it.bestOf(GameId.GLIDER) },
        Achievement("runner_1k", 1000, Cosmetic.SUIT_AMBER) { it.bestOf(GameId.RUNNER) },
        Achievement("runner_cells", 500, Cosmetic.TRAIL_CORAL) { it.total(GameId.RUNNER, "cells") },
        Achievement("marathon", 10_000, Cosmetic.SUIT_VIOLET) { it.total(GameId.RUNNER, "meters") },
        Achievement("level_3", 3, Cosmetic.SUIT_TEAL) { it.levelsCompleted },
        Achievement("all_levels", Platformer.LEVEL_COUNT, null) { it.levelsCompleted },
        Achievement("three_stars", Platformer.LEVEL_COUNT * 3, null) { it.levelStars.values.sum() },
        Achievement("sling_master", SlingshotGame.LEVELS.size, null) { it.slingStars.size },
        Achievement("explorer", 6, null) { GameId.entries.count { g -> (it.plays[g.id] ?: 0) > 0 } },
    )

    private val POOL: List<Pair<MissionKind, IntArray>> = listOf(
        MissionKind.GLIDER_GATES to intArrayOf(10, 15, 20),
        MissionKind.GLIDER_STARS to intArrayOf(3, 5, 8),
        MissionKind.RUNNER_METERS to intArrayOf(600, 1000, 1500),
        MissionKind.RUNNER_CELLS to intArrayOf(40, 60, 90),
        MissionKind.RUNNER_SLIDES to intArrayOf(5, 8, 12),
        MissionKind.PLATFORM_SHARDS to intArrayOf(8, 12, 16),
        MissionKind.PLATFORM_LEVELS to intArrayOf(1, 1, 2),
        MissionKind.REFLEX_HITS to intArrayOf(8, 12, 16),
        MissionKind.PUZZLE_SOLVED to intArrayOf(1, 2, 3),
    )

    /** Three missions for [epochDay], deterministic (same on every launch that day), different games. */
    fun missionsFor(epochDay: Long): List<Mission> {
        var h = epochDay * 0x9E3779B97F4A7C15uL.toLong()
        fun next(n: Int): Int { h = h xor (h ushr 31); h *= -0x40a7b892e31b1a47L; h = h xor (h ushr 29); return ((h ushr 1) % n).toInt() }
        val chosen = ArrayList<Mission>()
        val usedGames = HashSet<GameId>()
        var guard = 0
        while (chosen.size < 3 && guard++ < 100) {
            val (kind, targets) = POOL[next(POOL.size)]
            if (kind.game in usedGames) continue
            usedGames += kind.game
            chosen += Mission(kind, targets[next(targets.size)])
        }
        return chosen
    }

    /** Applies a finished run; returns the new state and the achievements it unlocked. */
    fun record(p: GameProgress, r: RunResult, epochDay: Long): Pair<GameProgress, List<Achievement>> {
        val g = r.game.id
        val totals = p.totals.toMutableMap()
        for ((k, v) in r.stats) if (v > 0) totals["$g.$k"] = (totals["$g.$k"] ?: 0) + v
        val missions = missionsFor(epochDay)
        val base = if (p.missionDay == epochDay && p.missionProgress.size == missions.size) p.missionProgress else List(missions.size) { 0 }
        val missionProgress = missions.mapIndexed { i, m ->
            val add = if (m.kind.game == r.game) r.stats[m.kind.statKey] ?: 0 else 0
            min(m.target, base[i] + add)
        }
        var next = p.copy(
            best = p.best + (g to maxOf(p.best[g] ?: 0, r.score)),
            plays = p.plays + (g to (p.plays[g] ?: 0) + 1),
            seconds = p.seconds + (g to (p.seconds[g] ?: 0) + r.seconds),
            totals = totals,
            missionDay = epochDay,
            missionProgress = missionProgress,
        )
        val unlocked = ACHIEVEMENTS.filter { it.id !in next.achievements && it.progress(next) >= it.target }
        if (unlocked.isNotEmpty()) next = next.copy(achievements = next.achievements + unlocked.map { it.id })
        return next to unlocked
    }

    /** Stores a finished platformer level (keeps the best rating). */
    fun completeLevel(p: GameProgress, level: Int, stars: Int): Pair<GameProgress, List<Achievement>> {
        val next = p.copy(levelStars = p.levelStars + (level to maxOf(p.levelStars[level] ?: 0, stars.coerceIn(1, 3))))
        val unlocked = ACHIEVEMENTS.filter { it.id !in next.achievements && it.progress(next) >= it.target }
        return next.copy(achievements = next.achievements + unlocked.map { it.id }) to unlocked
    }

    /** Stores a finished slingshot level (keeps the best rating). */
    fun completeSling(p: GameProgress, level: Int, stars: Int): Pair<GameProgress, List<Achievement>> {
        val next = p.copy(slingStars = p.slingStars + (level to maxOf(p.slingStars[level] ?: 0, stars.coerceIn(1, 3))))
        val unlocked = ACHIEVEMENTS.filter { it.id !in next.achievements && it.progress(next) >= it.target }
        return next.copy(achievements = next.achievements + unlocked.map { it.id }) to unlocked
    }

    fun missionProgress(p: GameProgress, epochDay: Long): List<Pair<Mission, Int>> {
        val missions = missionsFor(epochDay)
        val prog = if (p.missionDay == epochDay && p.missionProgress.size == missions.size) p.missionProgress else List(missions.size) { 0 }
        return missions.zip(prog)
    }
}
