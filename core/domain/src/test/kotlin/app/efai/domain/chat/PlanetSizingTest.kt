package app.efai.domain.chat

import app.efai.domain.model.PlanetAppearance
import app.efai.domain.model.PlanetSizeMode
import app.efai.domain.model.PlanetSizing
import app.efai.domain.model.PlanetStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanetSizingTest {
    private val S = PlanetSizing

    @Test fun volumeCombinesMessagesAndTextAndIgnoresNegativeInput() {
        assertEquals(0L, S.volume(PlanetStats(0, 0)))
        assertEquals(1_000L + 160L * 4, S.volume(PlanetStats(4, 1_000)))
        assertEquals(0L, S.volume(PlanetStats(-3, -50)))
    }

    @Test fun radiusIsBoundedAndMonotonicInVolume() {
        var last = 0f
        var chars = 0L
        while (chars < 2_000_000L) {
            val r = S.autoRadius(PlanetStats((chars / 400).toInt(), chars))
            assertTrue(r in S.MIN_RADIUS..S.MAX_RADIUS)
            assertTrue(r >= last)
            last = r
            chars += 997
        }
        assertEquals(S.MAX_RADIUS, last)
        assertEquals(S.MIN_RADIUS, S.autoRadius(PlanetStats()))
    }

    @Test fun shortAndLongConversationsAreClearlyDifferentAndSimilarOnesMatch() {
        val short = S.autoRadius(PlanetStats(2, 120))            // one question, one short answer
        val medium = S.autoRadius(PlanetStats(8, 3_000))
        val long = S.autoRadius(PlanetStats(60, 40_000))
        assertTrue(medium > short * 1.3f)
        assertTrue(long > medium * 1.3f)
        // Similar conversations share a size level.
        assertEquals(S.autoRadius(PlanetStats(8, 2_900)), S.autoRadius(PlanetStats(9, 3_300)))
    }

    @Test fun growthHappensOnlyAtMeaningfulThresholds() {
        val a = PlanetStats(6, 2_000)
        assertFalse(S.crossesLevel(a, PlanetStats(7, 2_150)))   // one more short message
        assertTrue(S.crossesLevel(a, PlanetStats(12, 5_000)))
        // The number of distinct sizes is small (five levels).
        val sizes = (0 until 200).map { S.autoRadius(PlanetStats(it, it * 600L)) }.toSet()
        assertEquals(S.LEVELS, sizes.size)
    }

    @Test fun manualSizeIsNeverOverriddenAndAutoCanBeRestored() {
        val big = PlanetStats(200, 300_000)
        val manual = PlanetAppearance().withManualSize(0f)
        assertEquals(PlanetSizeMode.MANUAL, manual.sizeMode)
        assertEquals(S.MIN_RADIUS, S.radius(manual, big))
        assertEquals(S.MIN_RADIUS, S.radius(manual, PlanetStats()))
        val auto = manual.withAutoSize()
        assertEquals(S.MAX_RADIUS, S.radius(auto, big))
        // The manual value is remembered for when the user switches back.
        assertEquals(0f, auto.manualSize)
    }

    @Test fun sanitizedClampsStoredValues() {
        val s = PlanetAppearance(manualSize = 3f, hue = -0.25f, atmosphere = Float.NaN, glow = -1f, name = "   ").sanitized()
        assertEquals(1f, s.manualSize)
        assertEquals(0.75f, s.hue!!, 1e-5f)
        assertEquals(0.5f, s.atmosphere)
        assertEquals(0f, s.glow)
        assertNull(s.name)
        val long = PlanetAppearance(name = "x".repeat(100)).sanitized()
        assertEquals(PlanetAppearance.MAX_NAME, long.name!!.length)
    }
}
