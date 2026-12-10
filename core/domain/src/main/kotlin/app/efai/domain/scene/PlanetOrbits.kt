package app.efai.domain.scene

import app.efai.domain.model.ConversationPlanet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where conversation planets orbit in the home scene.
 *
 * Every planet's orbit comes only from its conversation's seed, never from its place in a list, so
 * a planet that grows, or another conversation that is added or deleted, never moves the others.
 * Orbits lie beyond the hole (the far side of the home camera's view, 31..38 units out, a little
 * above the disk plane, so never behind the shadow), where they read as distant worlds behind the section planets and
 * never cover the composer or the shadow.
 */
object PlanetOrbits {
    /** At most this many conversation planets are in the scene at once (the rest live in "My Universe"). */
    const val MAX_SHOWN = 8

    data class Orbit(val radius: Float, val angleDeg: Float, val height: Float, val swayDeg: Float)

    fun orbitFor(seed: Long): Orbit {
        val h = mix(seed)
        val u1 = unit(h)
        val u2 = unit(h ushr 21)
        val u3 = unit(h ushr 42)
        val delta = -10f + 20f * u1
        var height = 3f + 7.5f * u3
        // Keep clear of the two far section giants (they sit near ±13° just above the disk).
        if (abs(delta) > 7f) height = max(height, 5.5f)
        return Orbit(radius = 31f + 7f * u2, angleDeg = 180f + delta, height = height, swayDeg = 0.6f)
    }

    /** World position (x, y, z) into [out]; [frameAz] and [time] as in [PortalLayout.worldPos]. */
    fun worldPos(o: Orbit, seed: Long, frameAz: Float, time: Float, out: FloatArray) {
        val phase = unit(mix(seed) ushr 7) * 6.283f
        val sway = o.swayDeg * sin(time * 0.04f + phase)
        val a = frameAz + ((o.angleDeg + sway) * PI / 180.0).toFloat()
        out[0] = o.radius * sin(a); out[1] = o.height; out[2] = o.radius * cos(a)
    }

    /**
     * Which conversations appear: pinned first, then the most recently active, at most [MAX_SHOWN].
     * The result is ordered by conversation id so the scene's slots do not reshuffle when one is updated.
     */
    fun select(planets: List<ConversationPlanet>): List<ConversationPlanet> =
        planets.sortedWith(compareByDescending<ConversationPlanet> { it.pinned }.thenByDescending { it.updatedAt })
            .take(MAX_SHOWN)
            .sortedBy { it.conversationId }

    private fun unit(h: Long): Float = ((h and 0xFFFFF).toFloat()) / 0xFFFFF.toFloat()

    /** SplitMix64 finaliser: neighbouring seeds land far apart. */
    private fun mix(seed: Long): Long {
        var z = seed + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}

/** What the renderer needs of a conversation planet (no title, no content). */
fun ConversationPlanet.toScenePlanet(): ScenePlanet = ScenePlanet(
    seed = orbitSeed,
    radius = radius,
    hue = hue,
    surface = surface.ordinal,
    style = appearance.style.ordinal,
    atmosphere = appearance.atmosphere,
    glow = appearance.glow,
    rings = appearance.rings,
)
