package app.efai.core.scene

import android.graphics.Bitmap
import android.os.SystemClock
import app.efai.domain.chat.ThoughtShape
import app.efai.domain.model.AvatarMood
import app.efai.domain.model.CinematicMode
import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.CinematicEvent
import app.efai.domain.scene.DeviceClass
import app.efai.domain.scene.DeviceProfile
import app.efai.domain.scene.DeviceTiering
import app.efai.domain.scene.ExplorationMode
import app.efai.domain.scene.ExplorationPolicy
import app.efai.domain.scene.PlanetOrbits
import app.efai.domain.scene.ScenePlanet
import app.efai.domain.scene.IntroPhase
import app.efai.domain.scene.IntroSequence
import app.efai.domain.scene.IntroVariant
import app.efai.domain.scene.SceneAppearance
import app.efai.domain.scene.SceneFocus
import app.efai.domain.scene.SceneStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * App-facing implementation of [BlackHoleSceneController]. Lives for the whole process so the
 * cinematic state survives navigation and renderer re-creation; the GL renderer attaches to it.
 *
 * Threading: public methods are called from the main thread and only enqueue events or swap
 * volatile values. The render thread drains the queue once per frame. Nothing here touches GL.
 */
class SceneEngine(val deviceProfile: DeviceProfile) : BlackHoleSceneController {

    constructor(deviceClass: DeviceClass) : this(
        DeviceProfile(ramGb = when (deviceClass) { DeviceClass.HIGH -> 8.0; DeviceClass.MID -> 4.0; DeviceClass.LOW -> 2.0 }),
    )

    /** AUTO's starting guess before a GL context reports the GPU (see DeviceTiering). */
    val deviceClass: DeviceClass = DeviceTiering.classify(deviceProfile)

    /** Called (GL thread) with GL_RENDERER once a context exists, so the app can remember it. */
    @Volatile var onGpuDetected: ((String) -> Unit)? = null

    internal val events = ConcurrentLinkedQueue<CinematicEvent>()

    @Volatile internal var appearance = SceneAppearance()
    @Volatile internal var mood = AvatarMood.CALM
    @Volatile internal var moodChangedAtMs = 0L
    @Volatile internal var focus = SceneFocus.HOME
    // Look-around (user drag). Targets only; the renderer smooths, clamps and eases them back.
    @Volatile internal var lookYaw = 0f
    @Volatile internal var lookPitch = 0f
    @Volatile internal var lookHeld = false
    @Volatile internal var lookReleasedAtMs = 0L
    @Volatile internal var lookRecenterAtMs = 0L
    /** Latest body projection, published by the render thread (double-buffered, swapped by reference). */
    @Volatile internal var bodies: FloatArray? = null
    @Volatile internal var bodiesVersion = 0L
    /** Pending "pulled into the hole" visuals: hue, x, y (viewport) per entry. */
    internal val consumed = ConcurrentLinkedQueue<FloatArray>()
    @Volatile internal var reducedMotion = false
    @Volatile internal var motionParallax = true
    /** Normalised phone tilt in [-1, 1], written by [MotionTilt] on the sensor thread. */
    @Volatile internal var tiltX = 0f
    @Volatile internal var tiltY = 0f
    /** Lets the view (re)register the sensor when the preference or reduced motion changes. */
    @Volatile internal var onMotionAllowedChanged: (() -> Unit)? = null
    internal val motionAllowed get() = motionParallax && !reducedMotion
    @Volatile internal var qualityConfig = Triple(GraphicsProfile.AUTO, true, PowerMode.BALANCED)
    @Volatile internal var thermalStatus = 0
    @Volatile internal var batterySaver = false
    @Volatile internal var touch = floatArrayOf(0f, 0f, -1f) // x, y (gl uv), touchedAtMs (as float seconds)
    @Volatile internal var touchAtMs = 0L
    @Volatile internal var shape = ThoughtShape.PLAIN
    @Volatile internal var shapeAtMs = 0L
    @Volatile internal var ringBoostAtMs = 0L
    @Volatile internal var lastInteractionMs = 0L
    @Volatile internal var captureRequest: ((Bitmap?) -> Unit)? = null
    /** null = not decided yet (render black until the app chooses; a cold start always decides). */
    @Volatile internal var introVariant: IntroVariant? = null
    @Volatile internal var introReleased = false
    @Volatile internal var introSkipRequested = false
    /** Bumped for every opening; the renderer restarts its intro clock when it changes. */
    @Volatile internal var introGeneration = 0
    @Volatile internal var introShortRequested = false
    // Free inspection during the long intro. Targets only; the renderer smooths and clamps them.
    @Volatile internal var inspectActive = false
    @Volatile internal var inspectZoom = 1f
    @Volatile internal var inspectYaw = 0f
    @Volatile internal var inspectPitchDeg = 0f
    /** Camera distance when inspection began (set by the renderer) so zoom limits have no dead zone. */
    @Volatile internal var inspectBaseDistance = 20f

    // Home zoom / black-hole exploration (written by the UI, followed by the renderer's spring).
    @Volatile internal var homeZoom = 1f
    /** Mirror of the renderer's exploration mode, for routing gestures (the renderer owns it). */
    @Volatile internal var exploration = ExplorationMode.ORBIT
    /** Exploration orbit around the hole (drag while exploring): radians / degrees. */
    @Volatile internal var exploreYaw = 0f
    @Volatile internal var explorePitchDeg = 0f
    @Volatile internal var planets: List<ScenePlanet> = emptyList()
    @Volatile internal var planetsVersion = 0L
    @Volatile internal var planetProj: FloatArray? = null
    @Volatile internal var planetProjVersion = 0L

    internal val mutableStatus = MutableStateFlow(SceneStatus())
    override val status: StateFlow<SceneStatus> = mutableStatus

    private fun now() = SystemClock.uptimeMillis()
    private fun interact() { lastInteractionMs = now() }

    override fun onQuestionSubmitted(requestId: String, orbitSeed: Long, mode: CinematicMode) {
        interact(); events += CinematicEvent.QuestionSubmitted(requestId, orbitSeed, mode)
    }
    override fun onFirstToken(requestId: String) { events += CinematicEvent.FirstToken(requestId) }
    override fun onAnswerCompleted(requestId: String, shape: ThoughtShape) {
        events += CinematicEvent.AnswerCompleted(requestId)
        this.shape = shape
        shapeAtMs = now()
        ringBoostAtMs = now()
    }
    override fun onRequestFailed(requestId: String) { events += CinematicEvent.RequestFailed(requestId) }
    override fun onRequestCancelled(requestId: String) { events += CinematicEvent.RequestCancelled(requestId) }
    override fun skipCinematic() { interact(); events += CinematicEvent.Skip }
    override fun returnHome() { interact(); events += CinematicEvent.ReturnHome }
    override fun enterOrbit(orbitSeed: Long) { events += CinematicEvent.EnterOrbit(orbitSeed) }

    override fun setQualityProfile(profile: GraphicsProfile, autoAdjust: Boolean, powerMode: PowerMode) {
        qualityConfig = Triple(profile, autoAdjust, powerMode)
    }

    override fun setReducedMotion(enabled: Boolean) {
        if (enabled != reducedMotion) {
            reducedMotion = enabled
            events += CinematicEvent.ReducedMotionChanged(enabled)
            onMotionAllowedChanged?.invoke()
        }
    }

    override fun setMotionParallax(enabled: Boolean) {
        if (enabled != motionParallax) { motionParallax = enabled; onMotionAllowedChanged?.invoke() }
    }

    override fun setAppearance(appearance: SceneAppearance) { this.appearance = appearance }

    override fun setAvatarMood(mood: AvatarMood) {
        if (mood != this.mood) { this.mood = mood; moodChangedAtMs = now() }
    }

    override fun setFocus(focus: SceneFocus) { if (focus != this.focus) { this.focus = focus; interact() } }

    override fun look(dYaw: Float, dPitch: Float) {
        interact()
        when (exploration) {
            // Exploring: the drag circles the camera around the hole instead of turning the view away.
            ExplorationMode.EXPLORING -> {
                exploreYaw -= dYaw * EXPLORE_YAW_GAIN
                explorePitchDeg = (explorePitchDeg - dPitch * EXPLORE_PITCH_GAIN).coerceIn(-EXPLORE_MAX_PITCH, EXPLORE_MAX_PITCH)
                return
            }
            ExplorationMode.HORIZON_ENTRY -> return
            ExplorationMode.ORBIT -> Unit
        }
        lookHeld = true
        lookRecenterAtMs = 0L
        lookYaw += dYaw
        lookPitch = (lookPitch + dPitch).coerceIn(-MAX_LOOK_PITCH, MAX_LOOK_PITCH)
    }

    override fun releaseLook() { lookHeld = false; lookReleasedAtMs = now() }

    override fun recenterLook() { lookHeld = false; lookRecenterAtMs = now() }

    override fun zoomBy(factor: Float) {
        if (exploration == ExplorationMode.HORIZON_ENTRY) return
        interact(); homeZoom = ExplorationPolicy.pinch(homeZoom, factor)
    }
    override fun zoomStep(zoomIn: Boolean) {
        if (exploration == ExplorationMode.HORIZON_ENTRY) return
        interact(); homeZoom = if (zoomIn) ExplorationPolicy.stepIn(homeZoom) else ExplorationPolicy.stepOut(homeZoom)
    }
    override fun endZoom(velocity: Float) {
        if (exploration == ExplorationMode.HORIZON_ENTRY) return
        interact(); homeZoom = ExplorationPolicy.fling(homeZoom, velocity)
    }
    override fun exitExploration() {
        if (exploration == ExplorationMode.HORIZON_ENTRY) return
        interact()
        homeZoom = 1f; exploreYaw = 0f; explorePitchDeg = 0f
        recenterLook()
    }
    override fun setConversationPlanets(planets: List<ScenePlanet>) {
        val p = planets.take(PlanetOrbits.MAX_SHOWN)
        if (p != this.planets) { this.planets = p; planetsVersion++ }
    }
    override fun readPlanets(out: FloatArray): Long {
        val b = planetProj ?: return 0L
        val v = planetProjVersion
        b.copyInto(out, 0, 0, minOf(b.size, out.size))
        return v
    }

    override fun readBodies(out: FloatArray): Long {
        val b = bodies ?: return 0L
        val v = bodiesVersion
        b.copyInto(out, 0, 0, minOf(b.size, out.size))
        return v
    }

    override fun onConversationConsumed(hue: Float, x: Float, y: Float) {
        interact()
        if (consumed.size < 4) consumed += floatArrayOf(hue, x, y)
    }

    override fun onTouch(x: Float, y: Float) {
        touch = floatArrayOf(x, 1f - y, 0f)
        touchAtMs = now()
        interact()
    }

    override fun startIntro(variant: IntroVariant) {
        introShortRequested = false
        introSkipRequested = false
        resetInspect()
        introVariant = variant
        introGeneration++
    }
    override fun releaseIntro() { introReleased = true }
    override fun skipIntro() { introSkipRequested = true; introReleased = true }

    override fun prepareOpening() {
        introVariant = null
        introShortRequested = false
        introSkipRequested = false
        resetInspect()
        introGeneration++
    }

    override fun requestShortIntro(): Boolean {
        interact()
        val phase = mutableStatus.value.introPhase
        val early = phase == IntroPhase.PENDING || phase == IntroPhase.DEEP_SPACE || phase == IntroPhase.EMERGENCE ||
            phase == IntroPhase.LENSING || phase == IntroPhase.VORTEX
        return if (introVariant == IntroVariant.FULL && early) {
            introShortRequested = true
            true
        } else {
            false
        }
    }

    override fun beginInspect(): Boolean {
        val phase = mutableStatus.value.introPhase
        val early = phase == IntroPhase.DEEP_SPACE || phase == IntroPhase.EMERGENCE ||
            phase == IntroPhase.LENSING || phase == IntroPhase.VORTEX
        if (introVariant != IntroVariant.FULL || !early || introShortRequested) return inspectActive
        interact()
        inspectActive = true
        return true
    }

    override fun onInspectGesture(panX: Float, panY: Float, zoom: Float) {
        if (!inspectActive) return
        interact()
        val base = inspectBaseDistance.coerceAtLeast(0.1f)
        val minZoom = base / IntroSequence.INSPECT_MAX_DISTANCE
        val maxZoom = base / IntroSequence.INSPECT_MIN_DISTANCE
        if (zoom.isFinite() && zoom > 0f) inspectZoom = (inspectZoom * zoom).coerceIn(minZoom, maxZoom)
        // A full-width drag turns the view ~200°; dragging up looks from higher above the disk.
        inspectYaw -= panX * 3.5f
        inspectPitchDeg = (inspectPitchDeg + panY * 90f).coerceIn(-80f, 80f)
    }

    override fun onInspectFling(velocityX: Float, velocityY: Float) {
        if (!inspectActive) return
        // Momentum: carry on for ~a quarter second's worth of motion; the renderer eases to a stop.
        onInspectGesture(velocityX * 0.25f, velocityY * 0.25f, 1f)
    }

    private fun resetInspect() {
        inspectActive = false; inspectZoom = 1f; inspectYaw = 0f; inspectPitchDeg = 0f
    }

    companion object {
        const val MAX_LOOK_PITCH = 0.6f
        /** A full-width drag circles ~140° around the hole; a full-height drag tilts ~50°. */
        const val EXPLORE_YAW_GAIN = 1.0f
        const val EXPLORE_PITCH_GAIN = 70f
        const val EXPLORE_MAX_PITCH = 28f
    }

    override fun pause() { events += CinematicEvent.Pause }
    override fun resume() { events += CinematicEvent.Resume; interact() }

    fun onThermalStatus(status: Int) { thermalStatus = status }
    fun onBatterySaver(enabled: Boolean) { batterySaver = enabled }

    /** "Cosmic photo": grabs the next rendered frame (scene only — never chat content). */
    fun captureFrame(callback: (Bitmap?) -> Unit) { captureRequest = callback }

    internal fun markFallback(reason: String) {
        android.util.Log.w("EfAiScene", "Falling back to the static scene: $reason")
        mutableStatus.value = mutableStatus.value.copy(fallback = true, running = false, introPhase = app.efai.domain.scene.IntroPhase.DONE)
    }
}
