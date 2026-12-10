package app.efai.domain.scene

import app.efai.domain.model.ConversationPlanet
import app.efai.domain.model.PlanetAppearance
import app.efai.domain.model.PlanetSizeMode
import app.efai.domain.model.PlanetSizing
import app.efai.domain.model.PlanetStats
import app.efai.domain.model.PlanetSurface
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ExplorationTest {
    private val P = ExplorationPolicy

    @Test fun zoomIsClampedAndMapsToARealCameraDistance() {
        assertEquals(26f, P.distanceFor(1f))
        assertEquals(P.MAX_ZOOM, P.clamp(100f))
        assertEquals(P.MIN_ZOOM, P.clamp(0.01f))
        assertEquals(1f, P.clamp(Float.NaN))
        // Even at full zoom the camera stays outside the photon sphere (1.5 rs) and the inner disk.
        assertTrue(P.distanceFor(P.MAX_ZOOM) > 5f)
        assertTrue(P.distanceFor(P.MIN_ZOOM) > 26f)
        assertTrue(P.ENTER_ZOOM > P.EXIT_ZOOM && P.CRITICAL_ZOOM > P.ENTER_ZOOM && P.MAX_ZOOM > P.CRITICAL_ZOOM)
    }

    @Test fun pinchAndStepsStayInRangeAndIgnoreGarbage() {
        assertEquals(2f, P.pinch(1f, 2f), 1e-5f)
        assertEquals(1.5f, P.pinch(1.5f, Float.NaN))
        assertEquals(1.5f, P.pinch(1.5f, -3f))
        assertEquals(P.MAX_ZOOM, P.pinch(4f, 10f))
        assertEquals(1.35f, P.stepIn(1f), 1e-5f)
        assertEquals(1f, P.stepOut(1.35f), 1e-5f)
        var z = 1f
        repeat(20) { z = P.stepIn(z) }
        assertEquals(P.MAX_ZOOM, z)
        assertTrue(P.fling(2f, 3f) > 2f)
        assertTrue(P.fling(2f, -3f) < 2f)
        assertEquals(2f, P.fling(2f, Float.POSITIVE_INFINITY))
    }

    @Test fun modeHasHysteresisSoTheThresholdNeverFlickers() {
        var m = ExplorationMode.ORBIT
        m = P.next(m, 1.55f); assertEquals(ExplorationMode.ORBIT, m)
        m = P.next(m, 1.6f); assertEquals(ExplorationMode.EXPLORING, m)
        // Small wobble around the entry threshold stays in exploration.
        for (z in floatArrayOf(1.58f, 1.5f, 1.45f, 1.59f, 1.41f)) { m = P.next(m, z); assertEquals(ExplorationMode.EXPLORING, m) }
        m = P.next(m, 1.39f); assertEquals(ExplorationMode.ORBIT, m)
    }

    @Test fun criticalProximityStartsTheEntryWhichOnlyEndsExplicitly() {
        var m = P.next(ExplorationMode.EXPLORING, P.CRITICAL_ZOOM)
        assertEquals(ExplorationMode.HORIZON_ENTRY, m)
        // While the dive plays the zoom no longer decides (input is locked).
        m = P.next(m, 1f); assertEquals(ExplorationMode.HORIZON_ENTRY, m)
        assertEquals(ExplorationMode.ORBIT, P.afterHorizonEntry())
        assertEquals(1f, P.ZOOM_AFTER_ENTRY)
        // A jump straight past the threshold (fast fling) also enters.
        assertEquals(ExplorationMode.HORIZON_ENTRY, P.next(ExplorationMode.ORBIT, 4.2f))
    }

    @Test fun exploreAmountFadesSmoothlyAndElevationGrowsMonotonically() {
        assertEquals(0f, P.exploreAmount(1f))
        assertEquals(1f, P.exploreAmount(2.5f))
        var last = -1f
        var z = 1f
        while (z <= P.MAX_ZOOM) {
            val a = P.exploreAmount(z)
            val e = P.elevationFor(z)
            assertTrue(a >= last)
            assertTrue(e in 0f..9f)
            last = a
            z += 0.05f
        }
    }

    @Test fun zoomSpringAcceleratesAndDeceleratesWithoutOvershootAndIsFrameRateIndependent() {
        fun run(dt: Float): FloatArray {
            val s = ZoomSpring(1f)
            val out = FloatArray(60)
            var t = 0f
            var i = 0
            while (i < out.size) { s.step(3f, dt); t += dt; if (abs(t - (i + 1) * 0.05f) < dt / 2) { out[i] = s.zoom; i++ } }
            return out
        }
        val a = run(1f / 60f)
        val b = run(1f / 30f)
        // Starts slowly (no instant jump), ends at the target, never beyond it.
        assertTrue(a[0] < 1.2f)
        assertEquals(3f, a.last(), 0.02f)
        assertTrue(a.all { it <= 3.0005f })
        for (i in 1 until a.size) assertTrue(a[i] >= a[i - 1] - 1e-5f)
        // 30 vs 60 fps follow the same curve closely.
        for (i in a.indices) assertEquals(a[i], b[i], 0.08f)
        val s = ZoomSpring(2f); s.snap(1f); assertEquals(1f, s.zoom, 1e-5f)
    }

    @Test fun orbitsComeFromTheSeedAloneAndStayInTheFarField() {
        for (seed in listOf(0L, 1L, 2L, -5L, 123456789L, Long.MAX_VALUE, Long.MIN_VALUE)) {
            val o = PlanetOrbits.orbitFor(seed)
            assertEquals(o, PlanetOrbits.orbitFor(seed))
            assertTrue(o.radius in 31f..38f)
            assertTrue(abs(o.angleDeg - 180f) <= 10f)
            // Above the disk plane, so never hidden behind the shadow.
            assertTrue(o.height >= 3f)
        }
        assertNotEquals(PlanetOrbits.orbitFor(1L), PlanetOrbits.orbitFor(2L))
    }

    @Test fun conversationPlanetsAreVisibleOnTheHomeCamera() {
        val cam = PortalLayout.homeCamera()
        val w = FloatArray(3)
        for (seed in 0L until 200L) {
            PlanetOrbits.worldPos(PlanetOrbits.orbitFor(seed), seed, 0f, 0f, w)
            val dx = w[0] - cam[0]; val dy = w[1] - cam[1]; val dz = w[2] - cam[2]
            val z = dx * cam[9] + dy * cam[10] + dz * cam[11]
            val px = (dx * cam[3] + dy * cam[4] + dz * cam[5]) / z
            val py = (dx * cam[6] + dy * cam[7] + dz * cam[8]) / z
            val sx = PortalLayout.CENTER_X + px / 0.45f
            val sy = PortalLayout.CENTER_Y - py
            assertTrue(z > 40f, "seed $seed depth $z")
            assertTrue(sx in 0.15f..0.85f, "seed $seed x $sx")
            assertTrue(sy in 0.1f..0.3f, "seed $seed y $sy")
        }
    }

    private fun planet(id: String, pinned: Boolean = false, updated: Long = 0L, seed: Long = id.hashCode().toLong()) =
        ConversationPlanet(id, "t", 0L, updated, pinned, seed, PlanetAppearance(), PlanetStats(), 0.3f)

    @Test fun selectionPrefersPinnedThenRecentAndKeepsAStableOrder() {
        val list = (0 until 12).map { planet("c$it", pinned = it == 0, updated = it.toLong()) }
        val shown = PlanetOrbits.select(list)
        assertEquals(PlanetOrbits.MAX_SHOWN, shown.size)
        assertTrue(shown.any { it.conversationId == "c0" })
        assertFalse(shown.any { it.conversationId == "c1" })
        assertEquals(shown.map { it.conversationId }.sorted(), shown.map { it.conversationId })
        // Updating one conversation keeps the slot order of the others.
        val again = PlanetOrbits.select(list.map { if (it.conversationId == "c7") it.copy(updatedAt = 99L) else it })
        assertEquals(shown.map { it.conversationId }, again.map { it.conversationId })
    }

    @Test fun planetUsesTheUsersChoicesOverDerivedOnes() {
        val p = planet("x", seed = 42L)
        assertEquals(0.3f, p.hue)
        assertEquals(PlanetSizing.defaultSurface(42L), p.surface)
        val q = p.copy(appearance = PlanetAppearance(hue = 0.8f, surface = PlanetSurface.ICE, sizeMode = PlanetSizeMode.MANUAL, manualSize = 1f))
        assertEquals(0.8f, q.hue)
        assertEquals(PlanetSurface.ICE, q.surface)
        assertEquals(PlanetSizing.MAX_RADIUS, q.radius)
    }
}
