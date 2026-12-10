package app.efai.domain.scene

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The five areas of the universe, shown as planets orbiting the black hole. */
enum class Portal { TALK, EXPLORE, CREATE, PLAY, MY_UNIVERSE }

/**
 * A body of the home scene, placed in world space around the hole (the hole is the origin, the
 * disk lies in y = 0, the home camera sits at r = 26 on +z, 8.5° above the disk).
 *
 * Positions are given in an orbit frame whose azimuth follows the observer's orbit (so a new
 * orbit after an answer does not strand the planets out of view), plus a slow libration.
 */
data class SceneBody(
    /** Section this planet opens, or null for a purely decorative body. */
    val portal: Portal?,
    val orbitRadius: Float,
    /** Degrees around the hole from the camera's side (0 = between camera and hole). */
    val angleDeg: Float,
    val height: Float,
    /** Physical radius (world units; the event horizon is 1). */
    val radius: Float,
    /** Amplitude of the slow orbital libration, degrees. */
    val swayDeg: Float,
)

/**
 * Single source of truth for the home scene's bodies and their true perspective projection.
 *
 * The renderer projects every body with its real camera each frame (including the user's look
 * direction) and publishes the result; the Compose overlay reads those numbers in the layout
 * phase to place accessible touch targets and labels exactly on the planets. Bodies behind the
 * camera, off screen, or hidden behind the black hole's shadow get visibility 0 and are neither
 * drawn nor offered as touch targets.
 */
object PortalLayout {
    /** Where the optical axis meets the viewport (above centre to leave room for the composer). */
    const val CENTER_X = 0.5f
    const val CENTER_Y = 0.40f
    /** Where the hole sits behind content screens (chat, lists): near the top, under the bar. */
    const val CONTENT_CENTER_Y = 0.20f

    /**
     * Five section planets in front of the home camera (two far giants beyond the hole, three small
     * worlds between the camera and the hole, all outside the disk's outer edge r = 13.5), plus a
     * moon off to the right and a gas giant behind the camera that only come into view when the
     * user turns to look at them.
     */
    val bodies: List<SceneBody> = listOf(
        SceneBody(Portal.TALK, 17.06f, 4.2f, 1.18f, 0.26f, 0.5f),
        SceneBody(Portal.EXPLORE, 15.12f, -5.8f, 0.80f, 0.30f, 0.5f),
        SceneBody(Portal.CREATE, 21.34f, 167.1f, 3.87f, 1.30f, 2.0f),
        SceneBody(Portal.PLAY, 25.19f, -167.1f, 1.89f, 1.45f, 2.0f),
        SceneBody(Portal.MY_UNIVERSE, 19.14f, 2.3f, 0.59f, 0.20f, 0.3f),
        SceneBody(null, 24f, 75f, -2.0f, 0.9f, 3f),
        SceneBody(null, 40f, 25f, 6.0f, 4.5f, 1.5f),
    )
    val count: Int get() = bodies.size

    /** Floats per body in [project]'s output. */
    const val STRIDE = 5
    const val X = 0      // viewport x, 0..1 (left to right)
    const val Y = 1      // viewport y, 0..1 (top to bottom)
    const val R = 2      // radius in viewport-height units
    const val VIS = 3    // 0 = not visible, 1 = fully visible
    const val DEPTH = 4  // distance along the view direction

    private const val NEAR = 0.6f

    /**
     * Projects every body. [cam] holds position (0..2), right (3..5), up (6..8) and forward (9..11)
     * of the actual camera, [fovTan] the half-height tangent, [shadowR] the shadow radius in
     * viewport-height units. [frameAz] is the orbit frame's azimuth (radians), [time] seconds of
     * libration (pass a constant for reduced motion). Writes [count] * [STRIDE] floats into [out].
     */
    fun project(
        cam: FloatArray, fovTan: Float, aspect: Float, shadowR: Float,
        frameAz: Float, time: Float, out: FloatArray,
    ) {
        for (i in bodies.indices) {
            worldPos(i, frameAz, time, tmp)
            projectSphere(cam, fovTan, aspect, shadowR, tmp[0], tmp[1], tmp[2], bodies[i].radius, out, i * STRIDE)
        }
    }

    /**
     * Projects one sphere of [radius] at world ([wx], [wy], [wz]) into [out] at offset [o]
     * ([STRIDE] floats), exactly as [project] does for the section bodies (conversation planets use it too).
     */
    fun projectSphere(
        cam: FloatArray, fovTan: Float, aspect: Float, shadowR: Float,
        wx: Float, wy: Float, wz: Float, radius: Float, out: FloatArray, o: Int,
    ) {
        val k = 1f / (2f * fovTan)
        // The hole (origin) in view space, for shadow occlusion.
        val hz = -dot(cam, 0, 9) // (0 - pos) . fwd
        val hx = -dot(cam, 0, 3); val hy = -dot(cam, 0, 6)
        val hpx = if (hz > 0f) hx / hz * k else 0f
        val hpy = if (hz > 0f) hy / hz * k else 0f
        val dx = wx - cam[0]; val dy = wy - cam[1]; val dz = wz - cam[2]
        val z = dx * cam[9] + dy * cam[10] + dz * cam[11]
        out[o + DEPTH] = z
        if (z < NEAR) { out[o + VIS] = 0f; out[o + X] = -1f; out[o + Y] = -1f; out[o + R] = 0f; return }
        val px = (dx * cam[3] + dy * cam[4] + dz * cam[5]) / z * k
        val py = (dx * cam[6] + dy * cam[7] + dz * cam[8]) / z * k
        val r = radius / z * k
        out[o + X] = CENTER_X + px / aspect
        out[o + Y] = CENTER_Y - py
        out[o + R] = r
        // Near-plane fade, off-screen cull, and the shadow hiding bodies that are behind the hole.
        var vis = smooth(NEAR, NEAR + 2f + radius, z)
        val sx = out[o + X]; val sy = out[o + Y]; val rx = r / aspect
        if (sx + rx < -0.02f || sx - rx > 1.02f || sy + r < -0.02f || sy - r > 1.02f) vis = 0f
        if (hz > 0f && z > hz) {
            val d = sqrt((px - hpx) * (px - hpx) + (py - hpy) * (py - hpy))
            vis *= smooth(shadowR - r, shadowR + r, d)
        }
        out[o + VIS] = vis
    }

    private val tmp = FloatArray(3)

    /** World position of body [i] (for lighting); see [project] for the parameters. */
    fun worldPos(i: Int, frameAz: Float, time: Float, out: FloatArray) {
        val b = bodies[i]
        val sway = b.swayDeg * sin(time * (0.05f + 0.013f * i) + i * 1.9f)
        val a = frameAz + ((b.angleDeg + sway) * PI / 180.0).toFloat()
        out[0] = b.orbitRadius * sin(a); out[1] = b.height; out[2] = b.orbitRadius * cos(a)
    }

    /** Index of the body that opens [portal]. */
    fun indexOf(portal: Portal): Int = bodies.indexOfFirst { it.portal == portal }

    private fun dot(c: FloatArray, a: Int, b: Int) = c[a] * c[b] + c[a + 1] * c[b + 1] + c[a + 2] * c[b + 2]
    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Projection with the home camera at rest, for when no renderer runs (static fallback, tests):
     * the same planet positions the 3D scene shows on arrival.
     */
    fun restProjection(aspect: Float, out: FloatArray = FloatArray(count * STRIDE)): FloatArray {
        val cam = homeCamera()
        // Shadow radius for r = 26: tan(asin(2.598 / 26)) / (2 * 0.5).
        project(cam, 0.5f, aspect, 0.1004f, 0f, 0f, out)
        return out
    }

    /** The home camera at rest (no look offset): used by tests and before the first frame. */
    fun homeCamera(out: FloatArray = FloatArray(12), azimuth: Float = 0f, inclinationDeg: Float = 8.5f, distance: Float = 26f): FloatArray {
        val inc = (inclinationDeg * PI / 180.0).toFloat()
        out[0] = distance * cos(inc) * sin(azimuth); out[1] = distance * sin(inc); out[2] = distance * cos(inc) * cos(azimuth)
        val n = 1f / sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
        out[9] = -out[0] * n; out[10] = -out[1] * n; out[11] = -out[2] * n
        var rx = -out[11]; var rz = out[9]
        val rl = 1f / sqrt(rx * rx + rz * rz); rx *= rl; rz *= rl
        out[3] = rx; out[4] = 0f; out[5] = rz
        out[6] = -rz * out[10]; out[7] = rz * out[9] - rx * out[11]; out[8] = rx * out[10]
        return out
    }

    /** Turns [cam]'s view direction in place by [yaw] (around world up) and [pitch] (around its right axis). */
    fun applyLook(cam: FloatArray, yaw: Float, pitch: Float) {
        if (yaw == 0f && pitch == 0f) return
        val cy = cos(yaw); val sy = sin(yaw)
        for (v in intArrayOf(3, 6, 9)) {
            val x = cam[v]; val z = cam[v + 2]
            cam[v] = x * cy + z * sy; cam[v + 2] = -x * sy + z * cy
        }
        val cp = cos(pitch); val sp = sin(pitch)
        for (j in 0..2) {
            val u = cam[6 + j]; val f = cam[9 + j]
            cam[6 + j] = u * cp - f * sp; cam[9 + j] = f * cp + u * sp
        }
    }
}
