package app.efai.domain.scene

import kotlin.math.exp
import kotlin.math.ln

/**
 * The launch cinematic: deep space -> black hole emergence -> gravitational lensing ->
 * particle vortex -> event horizon -> the darkness opens into the real home screen.
 *
 * It is not a video: it drives the same real-time renderer the home screen uses, so the last frame
 * of the intro *is* the home scene (the hand-off is an iris from the hole's centre, not a cut).
 * Pure and time-based: the renderer advances a dt-clamped clock, so a dropped frame never makes
 * the camera jump.
 */
enum class IntroVariant(val durationMs: Long) {
    /** Every opening of the app: the full ~3 s journey. */
    FULL(3_000L),
    /** The fast version; a single tap during FULL hands over to it (see [IntroSequence.shortStartFor]). */
    SHORT(900L),
    /** Reduced motion / cinematic off: no camera travel, a soft fade and iris only. */
    REDUCED(450L),
    /** Warm start (process alive, activity recreated, back from background): nothing to play. */
    NONE(0L),
}

/** Coarse phase published to the UI (low frequency). */
enum class IntroPhase {
    /** Waiting for the app to decide which variant to play (renders black, costs nothing). */
    PENDING,
    DEEP_SPACE, EMERGENCE, LENSING, VORTEX, EVENT_HORIZON,
    /** The hole's darkness is opening into the home screen: the UI starts fading in. */
    REVEAL,
    DONE,
}

object IntroPolicy {
    /**
     * Coming back after at least this long in the background counts as opening the app again.
     * Shorter trips (copying something from another app) resume where the user was.
     */
    const val REOPEN_AFTER_BACKGROUND_MS = 30_000L

    /**
     * Every opening plays the long cinematic (the user can tap for the short one). Reduced motion or
     * cinematics turned off get the gentle fade instead; a recreated or restored screen plays nothing.
     */
    fun choose(opening: Boolean, reducedMotion: Boolean, cinematicOff: Boolean): IntroVariant = when {
        !opening -> IntroVariant.NONE
        reducedMotion || cinematicOff -> IntroVariant.REDUCED
        else -> IntroVariant.FULL
    }

    fun isReopen(backgroundForMs: Long): Boolean = backgroundForMs >= REOPEN_AFTER_BACKGROUND_MS
}

/** One sampled intro frame. Mutable so the render thread fills a single instance (no allocation). */
class IntroFrame {
    var phase = IntroPhase.PENDING
    /** True while the camera is still travelling (the renderer overrides the orbit camera). */
    var cameraActive = false
    var distance = 26f
    var inclinationDeg = 8.5f
    var azimuth = 0f
    var lensStrength = 1f
    var diskEnergy = 1f
    var streak = 0f
    var particleFlow = 0f
    /** 0..1 particles spiral into the hole instead of drifting on the disk. */
    var vortex = 0f
    var chroma = 0f
    /** Radial pull/swirl toward the centre (screen-space lens distortion). */
    var distortion = 0f
    /** Radius (viewport heights) of the black core that swallows the view. 0 = none. */
    var blackout = 0f
    /** Iris that opens the home scene from the hole's centre: 0 closed .. 1 fully open. */
    var reveal = 1f
    /** Global fade from black at the very start. */
    var fade = 1f
    /** Portals (planets) and UI fade in together with the reveal. */
    var uiAlpha = 1f
    /** Scene exposure: dims at the horizon so the darkness, not the plasma, takes the frame. */
    var exposure = 1f
    /** 0 = hole at its home framing position, 1 = re-centred on the screen for the dive. */
    var centerMix = 0f

    fun copyFrom(o: IntroFrame) {
        phase = o.phase; cameraActive = o.cameraActive; distance = o.distance; inclinationDeg = o.inclinationDeg
        azimuth = o.azimuth; lensStrength = o.lensStrength; diskEnergy = o.diskEnergy; streak = o.streak
        particleFlow = o.particleFlow; vortex = o.vortex; chroma = o.chroma; distortion = o.distortion
        blackout = o.blackout; reveal = o.reveal; fade = o.fade; uiAlpha = o.uiAlpha; exposure = o.exposure
        centerMix = o.centerMix
    }
}

object IntroSequence {
    /** FULL: the camera holds here if the home screen is not ready yet (alive, not frozen). */
    const val FULL_HOLD_MS = 2_400L
    const val SHORT_HOLD_MS = 520L

    fun holdAtMs(v: IntroVariant): Long = when (v) {
        IntroVariant.FULL -> FULL_HOLD_MS
        IntroVariant.SHORT -> SHORT_HOLD_MS
        else -> 0L
    }

    /** A tap before this point of FULL hands over to SHORT; later the dive is already ending. */
    const val SWITCH_BEFORE_MS = 2_200L
    /** Cross-fade from the picture on screen into SHORT, so the hand-off never jumps. */
    const val SWITCH_BLEND_MS = 350f

    // Free inspection (pinch / drag during FULL): camera limits that always keep the hole in view.
    const val INSPECT_MIN_DISTANCE = 3.2f
    const val INSPECT_MAX_DISTANCE = 90f
    const val INSPECT_MIN_INCLINATION = -35f
    const val INSPECT_MAX_INCLINATION = 60f
    /** Effects ease out over this long when inspection starts. */
    const val INSPECT_SETTLE_MS = 600f

    fun canSwitchToShort(v: IntroVariant, elapsedMs: Float): Boolean = v == IntroVariant.FULL && elapsedMs < SWITCH_BEFORE_MS
    fun canInspect(v: IntroVariant, elapsedMs: Float): Boolean = canSwitchToShort(v, elapsedMs)

    /**
     * Where to enter SHORT so its camera starts as close as possible to [distance] (the camera on
     * screen when the user tapped). Never later than the start of SHORT's dark core.
     */
    fun shortStartFor(distance: Float): Long {
        if (distance >= shortDistance(0f)) return 0L
        var lo = 0f
        var hi = SHORT_SWITCH_LATEST_S
        if (distance <= shortDistance(hi)) return (hi * 1000f).toLong()
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (shortDistance(mid) > distance) lo = mid else hi = mid
        }
        return (lo * 1000f).toLong()
    }

    /** [out] = [from] blended into [to] by [w] (0..1). [out] may be [to]. Azimuth takes the short way. */
    fun blend(from: IntroFrame, to: IntroFrame, w: Float, out: IntroFrame) {
        val x = w.coerceIn(0f, 1f)
        out.phase = to.phase
        out.cameraActive = from.cameraActive || to.cameraActive
        out.distance = exp(lerp(ln(from.distance.coerceAtLeast(0.1f)), ln(to.distance.coerceAtLeast(0.1f)), x))
        out.inclinationDeg = lerp(from.inclinationDeg, to.inclinationDeg, x)
        out.azimuth = from.azimuth + shortestAngle(from.azimuth, to.azimuth) * x
        out.lensStrength = lerp(from.lensStrength, to.lensStrength, x)
        out.diskEnergy = lerp(from.diskEnergy, to.diskEnergy, x)
        out.streak = lerp(from.streak, to.streak, x)
        out.particleFlow = lerp(from.particleFlow, to.particleFlow, x)
        out.vortex = lerp(from.vortex, to.vortex, x)
        out.chroma = lerp(from.chroma, to.chroma, x)
        out.distortion = lerp(from.distortion, to.distortion, x)
        out.blackout = lerp(from.blackout, to.blackout, x)
        out.reveal = lerp(from.reveal, to.reveal, x)
        out.fade = lerp(from.fade, to.fade, x)
        out.uiAlpha = lerp(from.uiAlpha, to.uiAlpha, x)
        out.exposure = lerp(from.exposure, to.exposure, x)
        out.centerMix = lerp(from.centerMix, to.centerMix, x)
    }

    /**
     * Free inspection: the dive's effects (streaks, vortex, distortion, darkening) ease out by
     * [amount] so the hole can be looked at calmly, and the camera is set to the user's view.
     * The disk, particles and lensing keep running in the renderer.
     */
    fun inspect(f: IntroFrame, amount: Float, distance: Float, inclinationDeg: Float, azimuth: Float) {
        val a = amount.coerceIn(0f, 1f)
        f.cameraActive = true
        f.distance = distance.coerceIn(INSPECT_MIN_DISTANCE, INSPECT_MAX_DISTANCE)
        f.inclinationDeg = inclinationDeg.coerceIn(INSPECT_MIN_INCLINATION, INSPECT_MAX_INCLINATION)
        f.azimuth = azimuth
        f.lensStrength = lerp(f.lensStrength, 1f, a)
        f.diskEnergy = lerp(f.diskEnergy, 1f, a)
        f.streak = lerp(f.streak, 0f, a)
        f.particleFlow = lerp(f.particleFlow, 0.15f, a)
        f.vortex = lerp(f.vortex, 0f, a)
        f.chroma = lerp(f.chroma, 0f, a)
        f.distortion = lerp(f.distortion, 0f, a)
        f.blackout = lerp(f.blackout, 0f, a)
        f.fade = lerp(f.fade, 1f, a)
        f.exposure = lerp(f.exposure, 1f, a)
        f.centerMix = lerp(f.centerMix, 1f, a)
        f.reveal = 1f
        f.uiAlpha = 0f
    }

    private const val SHORT_SWITCH_LATEST_S = 0.46f
    private fun shortDistance(t: Float): Float {
        val x = (t / 0.62f).coerceIn(0f, 1f)
        return exp(lerp(ln(30f), ln(2.8f), x * x * (1.6f - 0.6f * x)))
    }
    private fun shortestAngle(from: Float, to: Float): Float {
        val twoPi = (2.0 * kotlin.math.PI).toFloat()
        var d = (to - from) % twoPi
        if (d > kotlin.math.PI) d -= twoPi
        if (d < -kotlin.math.PI) d += twoPi
        return d
    }

    /** Where "skip" jumps to: the start of the reveal (never past the hand-off). */
    fun revealStartMs(v: IntroVariant): Long = when (v) {
        IntroVariant.FULL -> 2_720L
        IntroVariant.SHORT -> 640L
        IntroVariant.REDUCED -> 0L
        IntroVariant.NONE -> 0L
    }

    fun sample(v: IntroVariant, elapsedMs: Long, out: IntroFrame) {
        reset(out)
        when (v) {
            IntroVariant.NONE -> out.phase = IntroPhase.DONE
            IntroVariant.REDUCED -> reduced(elapsedMs, out)
            IntroVariant.SHORT -> short(elapsedMs, out)
            IntroVariant.FULL -> full(elapsedMs, out)
        }
    }

    private fun reset(o: IntroFrame) {
        o.phase = IntroPhase.DONE; o.cameraActive = false
        o.distance = OrbitVariation.HOME.distance; o.inclinationDeg = OrbitVariation.HOME.inclinationDeg; o.azimuth = 0f
        o.lensStrength = 1f; o.diskEnergy = 1f; o.streak = 0f; o.particleFlow = 0f; o.vortex = 0f
        o.chroma = 0f; o.distortion = 0f; o.blackout = 0f; o.reveal = 1f; o.fade = 1f; o.uiAlpha = 1f
        o.exposure = 1f; o.centerMix = 0f
    }

    // ---------------------------------------------------------------- FULL (3.0 s)

    private fun full(ms: Long, o: IntroFrame) {
        val t = ms / 1000f
        if (t >= 3f) return // DONE, home values from reset()
        val cut = 2.72f
        if (t < cut) {
            o.cameraActive = true
            o.phase = when {
                t < 0.40f -> IntroPhase.DEEP_SPACE
                t < 1.10f -> IntroPhase.EMERGENCE
                t < 1.60f -> IntroPhase.LENSING
                t < 2.20f -> IntroPhase.VORTEX
                else -> IntroPhase.EVENT_HORIZON
            }
            // Distance eased in log space: nearly still at first, then an accelerating fall.
            val x = (t / 2.70f).coerceIn(0f, 1f)
            val e = 0.5f * x * kotlin.math.sqrt(x) + 0.5f * x * x * x
            o.distance = exp(lerp(ln(95f), ln(2.6f), e))
            // Settle toward the disk plane for the lensing shot, then dive over the disk into the
            // shadow so the horizon (not a wall of plasma) fills the frame at the end.
            o.inclinationDeg = lerp(15f, 5f, smooth(0.2f, 1.8f, t)) + 11f * smooth(1.9f, 2.65f, t)
            // The camera spirals with the disk's rotation as it falls in.
            o.azimuth = lerp(-1.25f, 0f, ease(x))
            o.fade = smooth(0f, 0.55f, t)
            o.diskEnergy = (lerp(0.55f, 1.15f, smooth(0.3f, 1.2f, t)) + 0.5f * smooth(1.2f, 2.3f, t)) *
                (1f - 0.7f * smooth(2.1f, 2.6f, t))
            o.lensStrength = 1f + 0.25f * smooth(1.0f, 1.7f, t) + 0.35f * smooth(1.7f, 2.6f, t)
            o.particleFlow = 0.6f * smooth(1.45f, 2.2f, t)
            o.vortex = smooth(1.45f, 2.1f, t)
            o.streak = 0.85f * smooth(1.6f, 2.45f, t)
            o.distortion = 0.55f * smooth(2.1f, 2.68f, t)
            o.chroma = 0.0055f * smooth(2.2f, 2.5f, t) * (1f - smooth(2.6f, 2.72f, t))
            o.blackout = 1.7f * smooth(2.36f, 2.72f, t) * smooth(2.36f, 2.72f, t)
            o.exposure = 1f - 0.62f * smooth(2.2f, 2.68f, t)
            o.centerMix = smooth(1.9f, 2.55f, t)
            o.uiAlpha = 0f
            o.reveal = 1f
        } else {
            // Inside the darkness: camera is already at the home orbit, iris opens from the centre.
            o.phase = IntroPhase.REVEAL
            val r = smooth(cut, 3f, t)
            o.reveal = r
            o.uiAlpha = smooth(cut + 0.04f, 3f, t)
            o.diskEnergy = lerp(1.4f, 1f, r)
            o.distortion = 0.25f * (1f - r)
        }
    }

    // ---------------------------------------------------------------- SHORT (0.9 s)

    private fun short(ms: Long, o: IntroFrame) {
        val t = ms / 1000f
        if (t >= 0.9f) return
        val cut = 0.64f
        if (t < cut) {
            o.cameraActive = true
            o.phase = if (t < 0.35f) IntroPhase.EMERGENCE else IntroPhase.EVENT_HORIZON
            val x = (t / 0.62f).coerceIn(0f, 1f)
            o.distance = exp(lerp(ln(30f), ln(2.8f), x * x * (1.6f - 0.6f * x)))
            o.inclinationDeg = lerp(9f, 5f, x) + 10f * smooth(0.3f, 0.62f, t)
            o.azimuth = lerp(-0.45f, 0f, ease(x))
            o.fade = smooth(0f, 0.16f, t)
            o.diskEnergy = lerp(1f, 1.5f, x) * (1f - 0.6f * smooth(0.4f, 0.62f, t))
            o.lensStrength = lerp(1f, 1.45f, x)
            o.particleFlow = 0.5f * smooth(0.1f, 0.45f, t)
            o.vortex = smooth(0.1f, 0.4f, t)
            o.streak = 0.7f * smooth(0.25f, 0.55f, t)
            o.distortion = 0.4f * smooth(0.4f, 0.62f, t)
            o.blackout = 1.7f * smooth(0.46f, 0.64f, t)
            o.exposure = 1f - 0.55f * smooth(0.4f, 0.62f, t)
            o.centerMix = smooth(0.25f, 0.55f, t)
            o.uiAlpha = 0f
        } else {
            o.phase = IntroPhase.REVEAL
            val r = smooth(cut, 0.9f, t)
            o.reveal = r
            o.uiAlpha = r
            o.distortion = 0.2f * (1f - r)
        }
    }

    // ---------------------------------------------------------------- REDUCED (0.45 s)

    private fun reduced(ms: Long, o: IntroFrame) {
        val t = ms / 1000f
        if (t >= 0.45f) return
        o.phase = IntroPhase.REVEAL
        o.fade = smooth(0f, 0.3f, t)
        o.reveal = smooth(0f, 0.45f, t) * 0.6f + 0.4f
        o.uiAlpha = smooth(0.1f, 0.45f, t)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun ease(t: Float): Float = t * t * (3f - 2f * t)
    fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
