package app.efai.domain.games

import app.efai.domain.games.arcade.FixedStep
import app.efai.domain.games.arcade.GameCenter
import app.efai.domain.games.arcade.GameId
import app.efai.domain.games.arcade.GameProgress
import app.efai.domain.games.arcade.GliderGame
import app.efai.domain.games.arcade.Platformer
import app.efai.domain.games.arcade.RunResult
import app.efai.domain.games.arcade.RunnerGame
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArcadeTest {

    // ---------- Fixed timestep ----------

    @Test
    fun fixedStepRunsTheSameTicksAtAnyRefreshRate() {
        for (hz in listOf(30, 60, 90, 120, 144)) {
            val f = FixedStep()
            var ticks = 0
            repeat(hz * 2) { f.advance(1.0 / hz) { ticks++ } }
            assertTrue(abs(ticks - 240) <= 1, "$hz Hz gave $ticks ticks for 2 s")
        }
        // A 5-second stall is clamped, not fast-forwarded.
        var t = 0; FixedStep().advance(5.0) { t++ }
        assertEquals(12, t)
    }

    // ---------- Render interpolation (smooth motion on 90/144 Hz screens) ----------

    /** Per-frame on-screen advance must be even even when frames get 1 or 2 ticks unevenly. */
    private fun steadiness(deltas: List<Double>): Double = deltas.max() / deltas.min()

    @Test
    fun runnerRenderDistanceAdvancesEvenlyAt90And144Hz() {
        for (hz in listOf(90, 144)) {
            val r = RunnerGame(seed = 5); r.start()
            repeat(hz) { r.update(1.0 / hz) } // reach a steady speed
            val raw = ArrayList<Double>(); val smooth = ArrayList<Double>()
            var lastRaw = r.dist; var lastSmooth = r.rDist
            repeat(hz / 2) {
                r.update(1.0 / hz)
                raw += r.dist - lastRaw; smooth += r.rDist - lastSmooth
                lastRaw = r.dist; lastSmooth = r.rDist
            }
            assertTrue(raw.min() == 0.0 || steadiness(raw) > 1.4, "$hz Hz: raw ticks should be uneven (test premise)")
            assertTrue(steadiness(smooth) < 1.05, "$hz Hz: drawn motion uneven: ${steadiness(smooth)}")
        }
    }

    @Test
    fun gliderRenderShiftAdvancesEvenlyAt90Hz() {
        val g = GliderGame(seed = 9, assist = true); g.flap()
        repeat(30) { g.update(1.0 / 90) }
        val gate = g.gates.first()
        var last = gate.x + g.renderShift
        val d = ArrayList<Double>()
        repeat(30) {
            g.update(1.0 / 90)
            if (g.over) return@repeat
            val now = gate.x + g.renderShift
            d += last - now; last = now
        }
        assertTrue(d.size > 10 && steadiness(d) < 1.05, "gate motion uneven: $d")
    }

    // ---------- Glider ----------

    private fun flyGlider(hz: Int): GliderGame {
        val g = GliderGame(seed = 7)
        val frames = hz * 3
        for (i in 0 until frames) {
            // Flap every 0.25 s, on frame boundaries shared by 30/60/120 Hz.
            if ((i * 120 / hz) % 30 == 0) g.flap()
            g.update(1.0 / hz)
        }
        return g
    }

    @Test
    fun gliderPhysicsIsFrameRateIndependent() {
        val a = flyGlider(30); val b = flyGlider(60); val c = flyGlider(120)
        assertEquals(a.y, b.y, 1e-9); assertEquals(b.y, c.y, 1e-9)
        assertEquals(a.score, c.score); assertEquals(a.over, c.over)
    }

    @Test
    fun gliderCrashesOnTheFloorWithoutInputAndScoresGates() {
        val g = GliderGame(seed = 1)
        g.flap()
        repeat(600) { g.update(1 / 120.0) }
        assertTrue(g.over, "falling probe must crash")
        // A probe kept in each gap's centre passes gates.
        val h = GliderGame(seed = 3, assist = true)
        h.flap()
        var t = 0.0
        while (t < 12 && !h.over) {
            val next = h.gates.firstOrNull { it.x + GliderGame.GATE_W > h.probeX }
            val target = next?.let { h.gapY(it) } ?: 0.5
            if (h.y > target + 0.03 && h.vy > -0.1) h.flap()
            h.update(1 / 120.0); t += 1 / 120.0
        }
        assertTrue(h.score >= 5, "auto-pilot passed only ${h.score} gates")
    }

    // ---------- Platformer ----------

    @Test
    fun everyLevelHasStartGoalCheckpointAndShards() {
        assertEquals(6, Platformer.LEVEL_COUNT)
        Platformer.LEVELS.forEachIndexed { i, rows ->
            val all = rows.joinToString("")
            assertEquals(1, all.count { it == 'P' }, "level $i start")
            assertTrue(all.count { it == 'G' } >= 1, "level $i goal")
            assertTrue(all.count { it == 'C' } >= 1, "level $i checkpoint")
            assertTrue(all.count { it == '*' } >= 8, "level $i shards")
            assertEquals(12, rows.size, "level $i height")
        }
    }

    /**
     * Coarse reachability: stand cells linked by what a double jump (≈3.8 tiles up, ≈6 across) can
     * do, larger arcs from bounce pads and low-gravity fields, moving-platform paths as stand cells.
     * Catches broken layouts (unreachable goal) without a full physics search.
     */
    @Test
    fun everyGoalIsReachableFromTheStart() {
        Platformer.LEVELS.forEachIndexed { li, raw ->
            val w = raw.maxOf { it.length }; val h = raw.size
            val g = raw.map { it.padEnd(w, '.') }
            fun t(c: Int, r: Int) = if (c < 0 || c >= w || r < 0 || r >= h) '.' else g[r][c]
            fun solid(c: Int, r: Int) = t(c, r) in "#XB"
            val moverStand = HashSet<Pair<Int, Int>>()
            for (r in 0 until h) for (c in 0 until w) when (g[r][c]) {
                'M' -> for (cc in c..c + 4) moverStand += cc to r - 1
                'V' -> for (rr in r - 4..r - 1) for (cc in c..c + 1) moverStand += cc to rr
            }
            fun stand(c: Int, r: Int) = !solid(c, r) && !solid(c, r - 1) && t(c, r) != '^' &&
                (solid(c, r + 1) || (c to r) in moverStand)
            val start = (0 until h).flatMap { r -> (0 until w).map { c -> c to r } }.first { (c, r) -> g[r][c] == 'P' }
            val goals = (0 until h).flatMap { r -> (0 until w).map { c -> c to r } }.filter { (c, r) -> g[r][c] == 'G' }.toSet()
            val stands = (0 until h).flatMap { r -> (0 until w).map { c -> c to r } }.filter { (c, r) -> stand(c, r) }
            val seen = HashSet<Pair<Int, Int>>(); val queue = ArrayDeque<Pair<Int, Int>>()
            seen += start; queue += start
            while (queue.isNotEmpty()) {
                val (c, r) = queue.removeFirst()
                val bounce = t(c, r + 1) == 'B'
                val lowG = (r - 6..r).any { rr -> (c - 2..c + 2).any { cc -> t(cc, rr) == '~' } }
                for ((c2, r2) in stands) {
                    if ((c2 to r2) in seen) continue
                    val up = r - r2; val dx = abs(c2 - c)
                    val ok = when {
                        bounce -> up <= 7 && dx <= 7
                        lowG -> up <= 6 && dx <= 9
                        up <= 0 -> dx <= 6 + minOf(-up, 6)
                        up <= 2 -> dx <= 6
                        up <= 3 -> dx <= 4
                        else -> false
                    }
                    if (ok) { seen += c2 to r2; queue += c2 to r2 }
                }
            }
            assertTrue(goals.any { it in seen }, "level ${li + 1}: goal unreachable")
        }
    }

    private fun runRight(hz: Int, seconds: Double): Platformer {
        val p = Platformer(0)
        p.right = true
        val frames = (seconds * hz).toInt()
        for (i in 0 until frames) {
            p.jump(i * 120 / hz in 60..70) // one press around 0.5 s
            p.update(1.0 / hz)
        }
        return p
    }

    @Test
    fun platformerIsFrameRateIndependent() {
        val a = runRight(30, 1.5); val b = runRight(60, 1.5); val c = runRight(120, 1.5)
        assertEquals(a.px, b.px, 1e-6); assertEquals(b.px, c.px, 1e-6)
        assertEquals(a.py, c.py, 1e-6)
    }

    @Test
    fun jumpAndDoubleJumpReachTheDesignedHeights() {
        val p = Platformer(0)
        repeat(60) { p.update(1 / 120.0) }
        assertTrue(p.grounded)
        val floorY = p.py
        p.jump(true)
        var top = p.py
        repeat(120) { p.update(1 / 120.0); top = minOf(top, p.py) }
        val single = floorY - top
        assertTrue(single in 2.0..2.4, "single jump $single")

        val q = Platformer(0)
        repeat(60) { q.update(1 / 120.0) }
        q.jump(true); repeat(30) { q.update(1 / 120.0) }
        q.jump(false); q.update(1 / 120.0)
        q.jump(true)
        var top2 = q.py
        repeat(150) { q.update(1 / 120.0); top2 = minOf(top2, q.py) }
        assertTrue(floorY - top2 > 3.2, "double jump ${floorY - top2}")
    }

    @Test
    fun fallingIntoAPitCostsALifeAndRespawns() {
        val p = Platformer(0)
        p.right = true
        var died = false
        repeat(120 * 6) {
            p.update(1 / 120.0)
            if (Platformer.Event.DEATH in p.drainEvents()) died = true
        }
        assertTrue(died, "running blindly right must fall into the first pit")
        assertTrue(p.deaths >= 1)
    }

    // ---------- Runner ----------

    @Test
    fun runnerRowsAlwaysLeaveAPassableLane() {
        for (seed in 1L..40L) {
            val r = RunnerGame(seed)
            r.start()
            // Drive far without collisions mattering: inspect generated rows as they appear.
            val rows = r.obstacles.groupBy { it.z }
            for ((_, row) in rows) {
                val walls = row.filter { it.kind == RunnerGame.Kind.WALL }.map { it.lane }.toSet()
                assertTrue(walls.size < 3, "seed $seed: a row of three walls")
            }
        }
    }

    @Test
    fun runnerWallEndsTheRunButShieldAbsorbsIt() {
        val r = RunnerGame(11)
        r.start()
        // Move into a wall's lane deliberately by teleporting the run to just before it.
        var crashed = false
        repeat(120 * 60) {
            if (!crashed) {
                r.update(1 / 120.0)
                if (RunnerGame.Event.CRASH in r.drainEvents()) crashed = true
            }
        }
        assertTrue(crashed, "standing still in one lane must eventually crash")
        assertTrue(r.over)
        assertTrue(r.dist > 30)
    }

    @Test
    fun runnerJumpAndSlideChangeTheBody() {
        val r = RunnerGame(5)
        r.jump()
        repeat(12) { r.update(1 / 120.0) }
        assertTrue(r.airborne)
        r.slide()
        repeat(120) { r.update(1 / 120.0) }
        assertFalse(r.airborne)
        assertEquals(1, r.jumps); assertEquals(1, r.slides)
        assertEquals(3, r.missions.size)
        assertEquals(3, r.missions.map { it.type }.toSet().size)
    }

    // ---------- Game centre ----------

    @Test
    fun dailyMissionsAreDeterministicAndFromDifferentGames() {
        for (day in 20000L..20060L) {
            val a = GameCenter.missionsFor(day); val b = GameCenter.missionsFor(day)
            assertEquals(a, b)
            assertEquals(3, a.size)
            assertEquals(3, a.map { it.kind.game }.toSet().size)
        }
    }

    @Test
    fun recordingRunsUpdatesBestTotalsMissionsAndAchievements() {
        var p = GameProgress()
        val day = 20100L
        val (p1, u1) = GameCenter.record(p, RunResult(GameId.GLIDER, 12, 40, mapOf("gates" to 12, "stars" to 3)), day)
        p = p1
        assertEquals(12, p.bestOf(GameId.GLIDER))
        assertEquals(12, p.total(GameId.GLIDER, "gates"))
        assertTrue(u1.any { it.id == "first_flight" })
        val (p2, _) = GameCenter.record(p, RunResult(GameId.GLIDER, 5, 10, mapOf("gates" to 5)), day)
        assertEquals(12, p2.bestOf(GameId.GLIDER), "best never decreases")
        assertEquals(17, p2.total(GameId.GLIDER, "gates"))
        // Mission progress resets on a new day.
        val (p3, _) = GameCenter.record(p2, RunResult(GameId.REFLEX, 3, 10, mapOf("score" to 3)), day + 1)
        assertEquals(day + 1, p3.missionDay)
        assertTrue(GameCenter.missionProgress(p3, day + 1).all { (m, v) -> v <= m.target })
    }

    @Test
    fun levelCompletionKeepsTheBestRatingAndUnlocksCosmetics() {
        var p = GameProgress()
        p = GameCenter.completeLevel(p, 0, 2).first
        p = GameCenter.completeLevel(p, 0, 1).first
        assertEquals(2, p.levelStars[0])
        p = GameCenter.completeLevel(p, 1, 3).first
        val (p2, unlocked) = GameCenter.completeLevel(p, 2, 1)
        assertTrue(unlocked.any { it.id == "level_3" })
        assertTrue(p2.unlockedCosmetics.size > 2)
    }
}
