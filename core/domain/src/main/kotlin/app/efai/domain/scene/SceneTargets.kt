package app.efai.domain.scene

import kotlin.math.PI

/**
 * Per-frame camera / look targets the renderer eases toward. Mutable on purpose: the render thread
 * fills one instance per frame so sampling allocates nothing.
 */
/**
 * Idle observer orbit, rad/s (~2 min per revolution): slow enough to read over, fast enough that
 * the lensed star field visibly streams around the hole.
 */
const val IDLE_ORBIT_SPEED = 0.05f

class SceneTargets {
    /** Camera distance from the hole, in Schwarzschild radii. */
    var distance = 26f
    /** Camera elevation above the disk plane, degrees. */
    var inclinationDeg = 9f
    /** Extra azimuth offset of the camera on its orbit, radians. */
    var azimuth = 0f
    /** Slow orbital drift speed, rad/s. */
    var orbitSpeed = IDLE_ORBIT_SPEED
    /** Disk tilt variation, degrees. */
    var diskTiltDeg = 0f
    /** Lensing multiplier (1 = baseline physically-inspired bending). */
    var lensStrength = 1f
    /** 0 = black hole view, 1 = full wormhole tunnel. */
    var tunnelMix = 0f
    /** Star streak stretch 0..1 (approach velocity cue). */
    var streak = 0f
    /** Disk brightness / turbulence speed multiplier. */
    var diskEnergy = 1f
    var exposure = 1f
    /** Particles streaming past the camera 0..1. */
    var particleFlow = 0f
    /** Palette hue shift for the current orbit. */
    var hueShift = 0f
    /** Seed of the procedural star field for the current orbit. */
    var starSeed = 0f
    /** How much the camera breathes (micro-orbit); reduced motion sets 0. */
    var breathing = 1f

    fun copyFrom(o: SceneTargets) {
        distance = o.distance; inclinationDeg = o.inclinationDeg; azimuth = o.azimuth; orbitSpeed = o.orbitSpeed
        diskTiltDeg = o.diskTiltDeg; lensStrength = o.lensStrength; tunnelMix = o.tunnelMix; streak = o.streak
        diskEnergy = o.diskEnergy; exposure = o.exposure; particleFlow = o.particleFlow; hueShift = o.hueShift
        starSeed = o.starSeed; breathing = o.breathing
    }
}

/** Deterministic look of an orbit, derived from a seed (a conversation's orbit seed or the home seed). */
data class OrbitVariation(
    val distance: Float,
    val inclinationDeg: Float,
    val azimuth: Float,
    val diskTiltDeg: Float,
    val hueShift: Float,
    val starSeed: Float,
) {
    companion object {
        fun fromSeed(seed: Long): OrbitVariation {
            if (seed == CinematicSnapshot.HOME_SEED) return HOME
            val r = SplitMix64(seed)
            return OrbitVariation(
                distance = 22f + r.nextFloat() * 7f,
                inclinationDeg = 5.5f + r.nextFloat() * 8f,
                azimuth = (r.nextFloat() * 2f * PI).toFloat(),
                diskTiltDeg = -7f + r.nextFloat() * 14f,
                hueShift = -0.07f + r.nextFloat() * 0.14f,
                starSeed = r.nextFloat() * 97f,
            )
        }

        /** The calm home orbit: slightly above the disk so the lensed arch reads clearly. */
        val HOME = OrbitVariation(
            distance = 26f, inclinationDeg = 8.5f, azimuth = 0f, diskTiltDeg = 0f, hueShift = 0f, starSeed = 11f,
        )
    }
}

/** Small deterministic PRNG (SplitMix64) so variations are identical on every device and run. */
class SplitMix64(seed: Long) {
    private var state = seed
    fun nextLong(): Long {
        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
    fun nextFloat(): Float = (nextLong() ushr 40).toFloat() / (1L shl 24).toFloat()
    fun nextInt(bound: Int): Int = ((nextLong() ushr 33) % bound).toInt()
}

/**
 * Converts a [CinematicSnapshot] at a point in time into [SceneTargets].
 * The renderer additionally smooths toward these targets, so discontinuities (skip, failure) glide.
 */
object SceneDirector {

    fun sample(s: CinematicSnapshot, nowMs: Long, out: SceneTargets) {
        val from = OrbitVariation.fromSeed(s.previousSeed)
        val to = OrbitVariation.fromSeed(s.orbitSeed)
        val p = s.progress(nowMs)
        applyOrbit(out, to)
        out.breathing = if (s.reducedMotion) 0f else 1f

        if (s.recovering) {
            // Low-cost calm orbit while the renderer recovers.
            out.orbitSpeed = 0.01f
            return
        }
        if (s.reducedMotion) {
            out.orbitSpeed = 0f
            return
        }
        when (s.state) {
            CinematicState.IDLE_ORBIT, CinematicState.NEW_ORBIT,
            CinematicState.PAUSED_OR_REDUCED_MOTION, CinematicState.RECOVERY -> Unit

            CinematicState.QUESTION_RECEIVED -> {
                applyOrbit(out, from)
                val e = Ease.outCubic(p)
                out.diskEnergy = lerp(1f, 1.22f, e)
                out.particleFlow = lerp(0f, 0.25f, e)
                out.distance = lerp(from.distance, from.distance - 2f, e)
            }

            CinematicState.GRAVITATIONAL_APPROACH -> {
                applyOrbit(out, from)
                val e = Ease.inOutCubic(p)
                out.distance = lerp(from.distance - 2f, 9.5f, e)
                out.inclinationDeg = lerp(from.inclinationDeg, 3.5f, e)
                out.lensStrength = lerp(1f, 1.55f, e)
                out.streak = lerp(0f, if (s.mode == app.efai.domain.model.CinematicMode.SHORT) 0.35f else 0.65f, Ease.inCubic(p))
                out.particleFlow = lerp(0.25f, 1f, e)
                out.diskEnergy = lerp(1.22f, 1.55f, e)
                out.exposure = lerp(1f, 1.12f, e)
            }

            CinematicState.WORMHOLE_TRANSIT -> {
                // Fade into the tunnel quickly, hold, and begin releasing near the end.
                val inP = smoothstep(0f, 0.28f, p)
                val outP = smoothstep(0.82f, 1f, p)
                out.tunnelMix = inP * (1f - 0.35f * outP)
                out.distance = 9.5f
                out.inclinationDeg = 3.5f
                out.lensStrength = 1.55f
                out.streak = lerp(0.65f, 1f, inP)
                out.particleFlow = 1f
                out.diskEnergy = 1.45f
                out.exposure = 1.1f
                // Star field of the destination starts to show through as we exit.
                out.starSeed = if (p < 0.5f) from.starSeed else to.starSeed
                out.hueShift = lerp(from.hueShift, to.hueShift, p)
            }

            CinematicState.ANSWER_EMERGENCE -> {
                val e = Ease.outCubic(p)
                val startDistance = if (s.mode == app.efai.domain.model.CinematicMode.SHORT) 12f else 13f
                out.tunnelMix = if (s.mode == app.efai.domain.model.CinematicMode.SHORT) 0f else 0.65f * (1f - smoothstep(0f, 0.45f, p))
                out.distance = lerp(startDistance, to.distance, e)
                out.inclinationDeg = lerp(3.5f, to.inclinationDeg, e)
                out.lensStrength = lerp(1.4f, 1f, e)
                out.streak = lerp(0.6f, 0f, e)
                out.particleFlow = lerp(0.8f, 0f, e)
                out.diskEnergy = lerp(1.4f, 1f, e)
                out.exposure = lerp(1.1f, 1f, e)
            }
        }
    }

    private fun applyOrbit(out: SceneTargets, v: OrbitVariation) {
        out.distance = v.distance
        out.inclinationDeg = v.inclinationDeg
        out.azimuth = v.azimuth
        out.orbitSpeed = IDLE_ORBIT_SPEED
        out.diskTiltDeg = v.diskTiltDeg
        out.lensStrength = 1f
        out.tunnelMix = 0f
        out.streak = 0f
        out.diskEnergy = 1f
        out.exposure = 1f
        out.particleFlow = 0f
        out.hueShift = v.hueShift
        out.starSeed = v.starSeed
    }

    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

object Ease {
    fun inCubic(t: Float) = t * t * t
    fun outCubic(t: Float): Float { val u = 1f - t; return 1f - u * u * u }
    fun inOutCubic(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else { val u = -2f * t + 2f; 1f - u * u * u / 2f }
}
