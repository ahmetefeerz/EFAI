package app.efai.domain.scene

import kotlin.math.exp
import kotlin.math.ln

/** What the home camera is doing with respect to the user's zoom. */
enum class ExplorationMode {
    /** The normal home orbit: planets, labels and UI. */
    ORBIT,
    /** Zoomed in past [ExplorationPolicy.ENTER_ZOOM]: only the black hole, centred; planets hidden (not removed). */
    EXPLORING,
    /**
     * Zoomed in to [ExplorationPolicy.CRITICAL_ZOOM]: the camera is pulled in, the photon ring and
     * lensing intensify, and the existing short intro dive takes over and opens back onto the home
     * scene. Input is ignored until it has finished. An artistic transition, not a physical one.
     */
    HORIZON_ENTRY,
}

/**
 * Zoom of the home camera. Zoom 1 is the home orbit ([OrbitVariation.HOME]'s distance); zoom z puts
 * the camera at `HOME / z`. The camera really moves (perspective, lensing and parallax change with
 * distance): nothing is scaled as an image.
 */
object ExplorationPolicy {
    const val HOME_DISTANCE = 26f
    /** Zoomed out: the camera backs away to 26 / 0.75 ≈ 34.7. */
    const val MIN_ZOOM = 0.75f
    /** The deepest the user can pinch: 26 / 4.4 ≈ 5.9 (above the photon sphere and disk, always outside the horizon). */
    const val MAX_ZOOM = 4.4f
    /** Exploration starts here (camera at ≈ 16.3, just outside the disk's outer edge r = 13.5)... */
    const val ENTER_ZOOM = 1.6f
    /** ...and ends below this, so hovering around the threshold never flickers between the modes. */
    const val EXIT_ZOOM = 1.4f
    /** The event-horizon entry starts once the camera reaches 26 / 3.9 ≈ 6.7. */
    const val CRITICAL_ZOOM = 3.9f
    /** One tap of the + / − control. */
    const val STEP = 1.35f

    fun clamp(zoom: Float): Float = if (zoom.isNaN()) 1f else zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

    fun distanceFor(zoom: Float): Float = HOME_DISTANCE / clamp(zoom)

    /**
     * Next mode for the camera's current (smoothed) [zoom]. HORIZON_ENTRY is left only by
     * [afterHorizonEntry]: the zoom no longer decides while the dive plays.
     */
    fun next(mode: ExplorationMode, zoom: Float): ExplorationMode = when (mode) {
        ExplorationMode.ORBIT -> when {
            zoom >= CRITICAL_ZOOM -> ExplorationMode.HORIZON_ENTRY
            zoom >= ENTER_ZOOM -> ExplorationMode.EXPLORING
            else -> ExplorationMode.ORBIT
        }
        ExplorationMode.EXPLORING -> when {
            zoom >= CRITICAL_ZOOM -> ExplorationMode.HORIZON_ENTRY
            zoom < EXIT_ZOOM -> ExplorationMode.ORBIT
            else -> ExplorationMode.EXPLORING
        }
        ExplorationMode.HORIZON_ENTRY -> ExplorationMode.HORIZON_ENTRY
    }

    /** Where the camera comes back to after the entry: the home orbit, zoom reset. */
    const val ZOOM_AFTER_ENTRY = 1f
    fun afterHorizonEntry(): ExplorationMode = ExplorationMode.ORBIT

    /**
     * 0..1: how far into exploration the camera is, from the threshold to a little beyond it.
     * Drives the fade of planets, labels, particles and avatar and the re-centring of the hole.
     */
    fun exploreAmount(zoom: Float): Float = smooth(EXIT_ZOOM, ENTER_ZOOM + 0.25f, zoom)

    /** Extra camera elevation (degrees) as it nears the hole, so it looks over the disk rather than into its edge. */
    fun elevationFor(zoom: Float): Float = 9f * smooth(ENTER_ZOOM, MAX_ZOOM, zoom)

    /** Zoom after a pinch by [factor] from [zoom]. */
    fun pinch(zoom: Float, factor: Float): Float =
        if (!factor.isFinite() || factor <= 0f) clamp(zoom) else clamp(zoom * factor)

    fun stepIn(zoom: Float): Float = clamp(zoom * STEP)
    fun stepOut(zoom: Float): Float = clamp(zoom / STEP)

    /** Momentum after a pinch ends: [velocity] in log-zoom units per second decays over ~0.3 s. */
    fun fling(zoom: Float, velocity: Float): Float =
        if (!velocity.isFinite()) clamp(zoom) else clamp(exp(ln(clamp(zoom)) + velocity.coerceIn(-4f, 4f) * 0.28f))

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * Smooth, frame-rate independent zoom follower: a critically damped spring in log-zoom space, so
 * pinches and button steps accelerate and decelerate softly and a dropped frame never makes the
 * camera jump. Mutable and allocation free (the render thread owns one).
 */
class ZoomSpring(initial: Float = 1f) {
    var logZoom = ln(initial)
        private set
    private var velocity = 0f
    val zoom: Float get() = exp(logZoom)

    fun step(target: Float, dt: Float, stiffness: Float = 9f) {
        val t = ln(ExplorationPolicy.clamp(target))
        val d = dt.coerceIn(0f, 0.05f)
        // Semi-implicit Euler of x'' = w²(t - x) - 2w x' (critically damped, stable for w·dt < 1).
        velocity += (stiffness * stiffness * (t - logZoom) - 2f * stiffness * velocity) * d
        logZoom += velocity * d
    }

    fun snap(zoom: Float) { logZoom = ln(ExplorationPolicy.clamp(zoom)); velocity = 0f }
}
