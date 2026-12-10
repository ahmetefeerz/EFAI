package app.efai.domain.scene

import app.efai.domain.model.AmbientTheme
import app.efai.domain.model.AvatarConfig
import app.efai.domain.model.AvatarMood
import app.efai.domain.model.CinematicMode
import app.efai.domain.model.DiskPalette
import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.model.QualityTier
import app.efai.domain.chat.ThoughtShape
import kotlinx.coroutines.flow.StateFlow

/** Which screen the scene is behind. Drives framing, dimming and frame-rate. */
enum class SceneFocus {
    /** Home: full cinematic view, portals visible. */
    HOME,
    /** Chat/content over the scene: dimmed, slower idle, avatar small. */
    CONTENT,
    /** Avatar editor: avatar framed large. */
    AVATAR_EDITOR,
    /** Fully covered by an opaque screen: render at a trickle (or not at all). */
    COVERED,
}

data class SceneAppearance(
    val avatar: AvatarConfig = AvatarConfig(),
    val palette: DiskPalette = DiskPalette.GOLDEN_HORIZON,
    val particleDensity: Float = 0.7f,
    val ambient: AmbientTheme = AmbientTheme.DEEP_SPACE,
    /** Seasonal tint 0..3 (winter, spring, summer, autumn) or -1 for none. */
    val season: Int = -1,
    /** Mesh of the studio character chosen as EfAi's avatar (built off the GL thread), or null. */
    val character: app.efai.domain.character.CharacterModel? = null,
)

/** Low-frequency status the renderer publishes (only on change / about once a second, never per frame). */
data class SceneStatus(
    val running: Boolean = false,
    val state: CinematicState = CinematicState.IDLE_ORBIT,
    val effectiveTier: QualityTier = QualityTier.MEDIUM,
    val averageFps: Float = 0f,
    val recovering: Boolean = false,
    /** True when the device can't run the 3D scene at all and the static fallback is shown. */
    val fallback: Boolean = false,
    /** Launch cinematic phase; DONE once the home scene is fully revealed. */
    val introPhase: IntroPhase = IntroPhase.PENDING,
    /** Home zoom state: orbit, black-hole exploration, or the event-horizon entry. */
    val exploration: ExplorationMode = ExplorationMode.ORBIT,
)

/**
 * One conversation planet as the renderer draws it: no text, no content, only its look.
 * [surface] is a [app.efai.domain.model.PlanetSurface] ordinal, [style] a [app.efai.domain.model.PlanetStyle] ordinal.
 */
data class ScenePlanet(
    val seed: Long,
    val radius: Float,
    val hue: Float,
    val surface: Int,
    val style: Int,
    val atmosphere: Float,
    val glow: Float,
    val rings: Boolean,
)

/**
 * Narrow, semantic boundary between the Kotlin app and the real-time renderer. The app sends
 * meaningful events; frame loops, uniforms, particles and GPU resources stay inside the renderer.
 * No AI provider secret or chat content ever crosses this boundary.
 */
interface BlackHoleSceneController {
    val status: StateFlow<SceneStatus>

    fun onQuestionSubmitted(requestId: String, orbitSeed: Long, mode: CinematicMode)
    fun onFirstToken(requestId: String)
    fun onAnswerCompleted(requestId: String, shape: ThoughtShape)
    fun onRequestFailed(requestId: String)
    fun onRequestCancelled(requestId: String)
    fun skipCinematic()
    fun returnHome()
    fun enterOrbit(orbitSeed: Long)

    fun setQualityProfile(profile: GraphicsProfile, autoAdjust: Boolean, powerMode: PowerMode)
    fun setReducedMotion(enabled: Boolean)
    /** Phone-tilt camera parallax. Never active while reduced motion is on. */
    fun setMotionParallax(enabled: Boolean)
    fun setAppearance(appearance: SceneAppearance)
    fun setAvatarMood(mood: AvatarMood)
    fun setFocus(focus: SceneFocus)
    /**
     * Turns the observer's view direction by a drag ([dYaw], [dPitch] in radians; pitch is clamped).
     * The camera stays in its orbit; bodies behind it come into view only when the user turns.
     */
    fun look(dYaw: Float, dPitch: Float)
    /** Finger lifted: the view holds a moment, then eases back to the black hole. */
    fun releaseLook()
    /** Back to the black hole now (double tap, cinematics, leaving home). */
    fun recenterLook()
    /**
     * Copies the latest projection of the home scene's bodies ([PortalLayout.STRIDE] floats each)
     * into [out]. Returns a counter that changes whenever the projection changed (0 = none yet).
     * Meant to be read in the layout/draw phase, never to drive recomposition every frame.
     */
    fun readBodies(out: FloatArray): Long

    /** Home zoom by a pinch [factor] (>1 = closer): the camera really moves. Ignored during the horizon entry. */
    fun zoomBy(factor: Float)
    /** One step of the + / − control. */
    fun zoomStep(zoomIn: Boolean)
    /** Pinch ended with [velocity] (log-zoom per second): a short glide to a soft stop. */
    fun endZoom(velocity: Float)
    /** Leaves exploration: zoom back to the home orbit and the camera recentred, smoothly. */
    fun exitExploration()
    /** Conversation planets of the home scene, at most [PlanetOrbits.MAX_SHOWN]; [readPlanets] keeps this order. */
    fun setConversationPlanets(planets: List<ScenePlanet>)
    /** Projection of the conversation planets ([PortalLayout.STRIDE] floats each), like [readBodies]. */
    fun readPlanets(out: FloatArray): Long
    /**
     * Purely visual: a deleted conversation (drawn in [hue], 0..1) is pulled into the black hole
     * from viewport position ([x], [y]) — it spirals in, is stretched by tidal forces and its light
     * joins the disk. Never tied to the data change itself (see UndoWindow).
     */
    fun onConversationConsumed(hue: Float, x: Float, y: Float)
    /** A touch on the scene (normalised coordinates) — produces a small, local light response. */
    fun onTouch(x: Float, y: Float)

    /** Starts the launch cinematic chosen by [IntroPolicy] (NONE simply reveals the scene). */
    fun startIntro(variant: IntroVariant)
    /** The home screen is composed: the intro may finish (it holds near the horizon until then). */
    fun releaseIntro()
    /** Jump to the reveal (used when the renderer starts very late). */
    fun skipIntro()
    /** A new opening of the app: forget the previous intro and wait (black) for [startIntro]. */
    fun prepareOpening()
    /**
     * Single tap during the long intro: hand over to the short one, blended from the picture on
     * screen. Returns true if it switched (false: too late, the dive is already ending and simply
     * continues into its own reveal).
     */
    fun requestShortIntro(): Boolean
    /** Pinch or drag during the long intro: pauses the dive for free inspection. Returns false if too late. */
    fun beginInspect(): Boolean
    /** Inspection input: pan as a fraction of the view size, pinch [zoom] factor (>1 = closer). */
    fun onInspectGesture(panX: Float, panY: Float, zoom: Float)
    /** Finger lifted with velocity (view sizes per second): the camera glides to a soft stop. */
    fun onInspectFling(velocityX: Float, velocityY: Float)

    fun pause()
    fun resume()
}
