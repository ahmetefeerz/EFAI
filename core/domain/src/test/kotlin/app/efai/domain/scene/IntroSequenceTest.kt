package app.efai.domain.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroSequenceTest {
    private val f = IntroFrame()

    private fun at(v: IntroVariant, ms: Long): IntroFrame { IntroSequence.sample(v, ms, f); return f }

    @Test fun policyPlaysFullOnEveryOpeningAndNothingOnRestore() {
        assertEquals(IntroVariant.FULL, IntroPolicy.choose(opening = true, reducedMotion = false, cinematicOff = false))
        assertEquals(IntroVariant.NONE, IntroPolicy.choose(opening = false, reducedMotion = false, cinematicOff = false))
        assertEquals(IntroVariant.REDUCED, IntroPolicy.choose(opening = true, reducedMotion = true, cinematicOff = false))
        assertEquals(IntroVariant.REDUCED, IntroPolicy.choose(opening = true, reducedMotion = false, cinematicOff = true))
        assertTrue(IntroPolicy.isReopen(30_000L)); assertFalse(IntroPolicy.isReopen(29_999L))
    }

    @Test fun fullStartsBlackAndFarThenFallsMonotonicallyTowardTheHorizon() {
        val start = at(IntroVariant.FULL, 0)
        assertEquals(0f, start.fade, 1e-4f)
        assertTrue(start.distance > 80f)
        assertEquals(IntroPhase.DEEP_SPACE, start.phase)
        var last = Float.MAX_VALUE
        var ms = 0L
        while (ms < 2_700L) {
            val d = at(IntroVariant.FULL, ms).distance
            assertTrue("distance must only decrease ($ms ms)", d <= last + 1e-4f)
            last = d
            ms += 16
        }
        assertTrue(last < 5f)
    }

    @Test fun fullPhasesFollowTheStoryboard() {
        assertEquals(IntroPhase.EMERGENCE, at(IntroVariant.FULL, 700).phase)
        assertEquals(IntroPhase.LENSING, at(IntroVariant.FULL, 1_300).phase)
        assertEquals(IntroPhase.VORTEX, at(IntroVariant.FULL, 1_900).phase)
        assertEquals(IntroPhase.EVENT_HORIZON, at(IntroVariant.FULL, 2_500).phase)
        assertEquals(IntroPhase.REVEAL, at(IntroVariant.FULL, 2_850).phase)
        assertEquals(IntroPhase.DONE, at(IntroVariant.FULL, 3_000).phase)
    }

    @Test fun darknessFullyCoversTheCutAndRevealOpensOntoHome() {
        val atCut = at(IntroVariant.FULL, 2_715)
        assertTrue("black core must cover the screen before the camera snaps home", atCut.blackout > 1.5f)
        val reveal = at(IntroVariant.FULL, 2_750)
        assertFalse(reveal.cameraActive)
        assertTrue(reveal.reveal < 0.2f)
        val done = at(IntroVariant.FULL, 3_000)
        assertEquals(1f, done.reveal, 1e-4f)
        assertEquals(1f, done.uiAlpha, 1e-4f)
        assertEquals(OrbitVariation.HOME.distance, done.distance, 1e-4f)
    }

    @Test fun noHarshFlash() {
        var ms = 0L
        while (ms <= 3_000L) {
            val fr = at(IntroVariant.FULL, ms)
            assertTrue(fr.fade in 0f..1f)
            assertTrue("chromatic aberration stays subtle", fr.chroma <= 0.006f)
            assertTrue("disk energy is bounded", fr.diskEnergy <= 1.7f)
            ms += 10
        }
    }

    @Test fun shortAndReducedAreBriefAndReducedHasNoCameraTravel() {
        assertEquals(IntroPhase.DONE, at(IntroVariant.SHORT, 900).phase)
        assertTrue(at(IntroVariant.SHORT, 300).cameraActive)
        var ms = 0L
        while (ms <= 450L) {
            val fr = at(IntroVariant.REDUCED, ms)
            assertFalse(fr.cameraActive)
            assertEquals(0f, fr.streak, 0f)
            assertEquals(0f, fr.distortion, 0f)
            ms += 15
        }
        assertEquals(IntroPhase.DONE, at(IntroVariant.REDUCED, 450).phase)
        assertEquals(IntroPhase.DONE, at(IntroVariant.NONE, 0).phase)
    }

    @Test fun holdAndSkipPointsSitBeforeTheHandOff() {
        assertTrue(IntroSequence.holdAtMs(IntroVariant.FULL) < IntroSequence.revealStartMs(IntroVariant.FULL))
        assertTrue(IntroSequence.holdAtMs(IntroVariant.SHORT) < IntroSequence.revealStartMs(IntroVariant.SHORT))
        assertEquals(IntroPhase.REVEAL, at(IntroVariant.FULL, IntroSequence.revealStartMs(IntroVariant.FULL)).phase)
        // Holding keeps the camera travelling (alive), never in the black.
        val held = at(IntroVariant.FULL, IntroSequence.holdAtMs(IntroVariant.FULL))
        assertTrue(held.cameraActive)
        assertTrue(held.blackout < 0.1f)
    }

    @Test fun tapHandsOverToShortAtTheMatchingCameraDistance() {
        val f = IntroFrame()
        IntroSequence.sample(IntroVariant.FULL, 1_300, f)
        assertTrue(IntroSequence.canSwitchToShort(IntroVariant.FULL, 1_300f))
        assertFalse(IntroSequence.canSwitchToShort(IntroVariant.FULL, 2_300f))
        assertFalse(IntroSequence.canSwitchToShort(IntroVariant.SHORT, 100f))
        val start = IntroSequence.shortStartFor(f.distance)
        val s = IntroFrame()
        IntroSequence.sample(IntroVariant.SHORT, start, s)
        // Same camera distance within 5 % (or SHORT's start when FULL was still farther away).
        if (f.distance < 30f) assertEquals(f.distance, s.distance, f.distance * 0.05f)
        else assertEquals(0L, start)
        assertTrue(start <= 460L) // never enters SHORT inside its dark core
        assertEquals(0L, IntroSequence.shortStartFor(200f))
        assertEquals(460L, IntroSequence.shortStartFor(1f))
    }

    @Test fun blendIsContinuousAtBothEnds() {
        val a = IntroFrame(); val b = IntroFrame(); val out = IntroFrame()
        IntroSequence.sample(IntroVariant.FULL, 900, a)
        IntroSequence.sample(IntroVariant.SHORT, 200, b)
        IntroSequence.blend(a, b, 0f, out)
        assertEquals(a.distance, out.distance, 1e-3f); assertEquals(a.streak, out.streak, 1e-6f)
        IntroSequence.blend(a, b, 1f, out)
        assertEquals(b.distance, out.distance, 1e-3f); assertEquals(b.blackout, out.blackout, 1e-6f)
        // Azimuth takes the short way round.
        a.azimuth = 3.1f; b.azimuth = -3.1f
        IntroSequence.blend(a, b, 0.5f, out)
        assertTrue(kotlin.math.abs(kotlin.math.abs(out.azimuth) - 3.14f) < 0.05f)
    }

    @Test fun inspectionClearsTheDiveEffectsAndClampsTheCamera() {
        val f = IntroFrame()
        IntroSequence.sample(IntroVariant.FULL, 2_000, f)
        assertTrue(f.vortex > 0.5f && f.streak > 0.3f)
        IntroSequence.inspect(f, 1f, distance = 0.5f, inclinationDeg = 120f, azimuth = 1f)
        assertEquals(IntroSequence.INSPECT_MIN_DISTANCE, f.distance, 0f)
        assertEquals(IntroSequence.INSPECT_MAX_INCLINATION, f.inclinationDeg, 0f)
        assertEquals(0f, f.vortex, 0f); assertEquals(0f, f.streak, 0f); assertEquals(0f, f.blackout, 0f)
        assertEquals(1f, f.fade, 0f); assertEquals(0f, f.uiAlpha, 0f)
        IntroSequence.inspect(f, 1f, distance = 500f, inclinationDeg = -90f, azimuth = 0f)
        assertEquals(IntroSequence.INSPECT_MAX_DISTANCE, f.distance, 0f)
        assertEquals(IntroSequence.INSPECT_MIN_INCLINATION, f.inclinationDeg, 0f)
    }
}
