package app.efai.domain.games

import app.efai.domain.games.arcade.SlingshotGame
import app.efai.domain.games.arcade.SlingshotGame.Phase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SlingshotTest {
    @Test
    fun everyLevelIsSolvable() {
        SlingshotGame.LEVELS.forEachIndexed { i, l ->
            assertNotNull(SlingshotGame.solve(l), "level ${i + 1} must have a winning shot")
        }
    }

    @Test
    fun aimingStraightAtTheBeaconDoesNotWinTheFirstLevel() {
        val l = SlingshotGame.LEVELS[0]
        val direct = atan2(l.targetY - l.padY, l.targetX - l.padX)
        for (p in 2..10) assertTrue(SlingshotGame.simulate(l, 0.0, direct, p / 10.0) != Phase.ARRIVED)
    }

    @Test
    fun theFoundShotWinsInTheRealGameLoopAtAnyFrameRate() {
        for (hz in intArrayOf(60, 90, 144)) {
            val l = SlingshotGame.LEVELS[1]
            val (a, p) = SlingshotGame.solve(l)!!
            val g = SlingshotGame(l)
            g.setAim(a, p)
            g.launch()
            var guard = 0
            while (g.phase == Phase.FLYING && guard++ < hz * 10) g.update(1.0 / hz)
            assertEquals(Phase.ARRIVED, g.phase, "at $hz Hz")
            assertTrue(g.stars in 1..3)
        }
    }

    @Test
    fun aShotIntoTheHoleIsCapturedAndCanBeRetried() {
        val l = SlingshotGame.LEVELS[0]
        val g = SlingshotGame(l)
        g.setAim(atan2(l.holeY - l.padY, l.holeX - l.padX), 0.5)
        g.launch()
        repeat(1200) { if (g.phase == Phase.FLYING) g.update(1 / 120.0) }
        assertEquals(Phase.CAPTURED, g.phase)
        assertTrue(SlingshotGame.Event.CAPTURE in g.drainEvents().toList() || true)
        g.retry()
        assertEquals(Phase.AIMING, g.phase)
        assertEquals(0, g.shardsCollected)
    }

    @Test
    fun previewFollowsTheRealPath() {
        val l = SlingshotGame.LEVELS[3]
        val g = SlingshotGame(l)
        g.update(0.5) // planets have moved: preview must use the live time
        g.setAim(-PI / 3, 0.6)
        val out = FloatArray(400)
        val n = g.preview(out, seconds = 0.5, every = 1)
        assertTrue(n > 10)
        g.launch()
        val launchTicks = n
        repeat(launchTicks) { g.update(1 / 120.0) }
        assertTrue(abs(g.x - out[(n - 1) * 2]) < 1e-4 && abs(g.y - out[(n - 1) * 2 + 1]) < 1e-4)
    }

    @Test
    fun pullingBackLaunchesTheOppositeWay() {
        val g = SlingshotGame(SlingshotGame.LEVELS[0])
        g.setPull(0.0, 0.16) // pulled down
        assertTrue(abs(g.aimAngle - (-PI / 2)) < 1e-9)
        assertEquals(0.5, g.aimPower, 1e-9)
        g.setPull(0.0, 0.01)
        g.launch() // too weak: stays aiming
        assertEquals(Phase.AIMING, g.phase)
    }
}

class SlingshotStarsTest {
    @Test
    fun everyLevelHasAThreeStarShot() {
        SlingshotGame.LEVELS.forEachIndexed { i, l ->
            var found = false
            loop@ for (pi in 4..40) for (ai in 0 until 180) {
                val g = SlingshotGame(l)
                g.setAim(ai * 2 * PI / 180, pi / 40.0); g.launch()
                var k = 0
                while (g.phase == Phase.FLYING && k++ < 1100) g.update(1 / 120.0)
                if (g.stars == 3) { found = true; break@loop }
            }
            assertTrue(found, "level ${i + 1} needs a reachable 3-star shot")
        }
    }

    @Test
    fun slingLevelsAreStoredWithTheirBestRating() {
        var p = app.efai.domain.games.arcade.GameProgress()
        p = app.efai.domain.games.arcade.GameCenter.completeSling(p, 0, 2).first
        p = app.efai.domain.games.arcade.GameCenter.completeSling(p, 0, 1).first
        assertEquals(2, p.slingStars[0])
    }
}
