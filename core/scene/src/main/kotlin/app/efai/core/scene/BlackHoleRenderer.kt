package app.efai.core.scene

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.efai.core.scene.character.CharacterDrawer
import app.efai.core.scene.gl.GlProgram
import app.efai.core.scene.gl.LabAssets
import app.efai.core.scene.gl.RenderTarget
import app.efai.core.scene.gl.ShaderException
import app.efai.core.scene.gl.ShaderLibrary
import app.efai.domain.chat.ThoughtShape
import app.efai.domain.model.AvatarMood
import app.efai.domain.model.QualityTier
import app.efai.domain.scene.CinematicMachine
import app.efai.domain.scene.CinematicSnapshot
import app.efai.domain.scene.ExplorationMode
import app.efai.domain.scene.ExplorationPolicy
import app.efai.domain.scene.PlanetOrbits
import app.efai.domain.scene.ZoomSpring
import app.efai.domain.scene.IntroFrame
import app.efai.domain.scene.IntroVariant
import app.efai.domain.scene.IntroPhase
import app.efai.domain.scene.IntroSequence
import app.efai.domain.scene.PortalLayout
import app.efai.domain.scene.DeviceTiering
import app.efai.domain.scene.QualityGovernor
import app.efai.domain.scene.QualitySettings
import app.efai.domain.scene.SceneDirector
import app.efai.domain.scene.SceneFocus
import app.efai.domain.scene.SceneTargets
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * GLES 3.0 renderer for the EfAi home scene. Runs entirely on the GLSurfaceView render thread.
 *
 * Per frame: drain semantic events -> advance the cinematic state machine -> sample camera targets
 * -> smooth them (critically damped, dt-clamped so hitches never make the camera jump) ->
 * scene pass (ray-marched lensing + disk + stars + tunnel + portals) at a reduced render scale ->
 * dust particles -> avatar SDF -> bloom chain -> composite/tonemap at display resolution.
 */
internal class BlackHoleRenderer(
    private val engine: SceneEngine,
    assets: AssetManager,
    private val onFrameBudgetChanged: (Int) -> Unit,
) : GLSurfaceView.Renderer {

    private val shaders = ShaderLibrary(assets)
    private val labSource = assets
    private val mainHandler = Handler(Looper.getMainLooper())

    private class TierPrograms(val scene: GlProgram, val composite: GlProgram, val avatar: GlProgram)
    private val tierPrograms = HashMap<QualityTier, TierPrograms>()
    private var bloomDown: GlProgram? = null
    private var bloomUp: GlProgram? = null
    private var particles: GlProgram? = null
    private var portalProg: GlProgram? = null
    private var emptyVao = 0
    /** Baked disk turbulence (see disk_bake.frag); 0 until baked for the current context. */
    private var diskNoiseTex = 0
    /** Blender-lab data (geodesic table, sky band) as textures for the current context. */
    private var labTex: LabAssets.Textures? = null

    private var surfaceW = 1
    private var surfaceH = 1
    private var sceneTarget: RenderTarget? = null
    private val bloomTargets = ArrayList<RenderTarget>()
    private var hdr = true
    private var targetsKey = ""
    private var initialisedOnce = false
    private var failed = false

    private val governor = QualityGovernor(engine.deviceClass) { SystemClock.uptimeMillis() }
        .also { it.onDisplayRefresh(engine.deviceProfile.maxRefreshHz) }
    private var snapshot = CinematicSnapshot()
    private val target = SceneTargets()
    private val cur = SceneTargets()
    private var firstFrame = true

    private var lastFrameNs = 0L
    private var time = 0f
    private var diskTime = 0f
    private var orbitAccum = 0f
    private var centerX = PortalLayout.CENTER_X
    /** Smoothed phone tilt (see MotionTilt); 0 when the feature is off. */
    private var tiltX = 0f
    private var tiltY = 0f
    private var centerY = 1f - PortalLayout.CENTER_Y
    private var portalAlpha = 1f
    private var dim = 0f
    private var avatarX = 0.5f
    private var avatarY = 0.57f
    private var avatarSize = 0.085f
    /** Where the hole's projection has moved on screen (look-around, zoom), viewport units. */
    private var holeDx = 0f
    private var holeDy = 0f
    /** 1 while the character rides with the hole (home view), 0 where it has a fixed place. */
    private var avatarFollow = 1f
    private var avatarAlpha = 1f

    /** The user's studio character, drawn in place of the SDF avatar when one is chosen. */
    private val character = CharacterDrawer()
    private val chProj = FloatArray(16); private val chView = FloatArray(16); private val chViewProj = FloatArray(16)
    private val chLightDirs = FloatArray(9); private val chLightCols = FloatArray(9)
    private var waveStartMs = 0L
    private var desat = 0f
    private var energyMood = 1f

    // Launch cinematic (see IntroSequence). Driven by a dt-clamped clock on this thread.
    private val intro = IntroFrame()
    private var introClockMs = 0f
    private var introDone = false
    private var introCamera = false
    /** Engine opening this renderer has consumed; a new one restarts the clock. */
    private var seenGeneration = -1
    /** Variant actually playing (FULL can hand over to SHORT on a tap). */
    private var playing: IntroVariant? = null
    private val switchFrom = IntroFrame()
    /** ms since the FULL -> SHORT hand-off, or < 0 when not blending. */
    private var switchElapsedMs = -1f
    // Free inspection (pinch / drag during FULL).
    private var inspecting = false
    private var inspectSettle = 0f
    private var inspD0 = 20f
    private var inspI0 = 8f
    private var inspA0 = 0f
    private var zoomS = 1f
    private var yawS = 0f
    private var pitchS = 0f

    private val camPos = FloatArray(3)
    private val camFwd = FloatArray(3)
    private val camRight = FloatArray(3)
    private val camUp = FloatArray(3)
    private val view = FloatArray(16)
    private val proj = FloatArray(16)
    private val viewProj = FloatArray(16)
    /** pos, right, up, fwd of the actual camera (look applied), for body projection. */
    private val camArr = FloatArray(12)
    // Look-around, smoothed (radians).
    private var lookYawS = 0f
    private var lookPitchS = 0f
    // Per instance of the body pass: (x, y gl uv, radius, alpha), (rgb, seed), (light/dir xyz, mode).
    private val portalData = FloatArray(MAX_INSTANCES * 4)
    private val portalCols = FloatArray(MAX_INSTANCES * 4)
    private val portalLight = FloatArray(MAX_INSTANCES * 4)
    private val bodyProj = FloatArray(PortalLayout.count * PortalLayout.STRIDE)
    private val bodyPub = arrayOf(FloatArray(bodyProj.size), FloatArray(bodyProj.size))
    private val portalLook = FloatArray(MAX_INSTANCES * 4)

    // Home zoom and black-hole exploration (see ExplorationPolicy): the camera really moves.
    private val zoomSpring = ZoomSpring(1f)
    /** The zoom applied to the camera this frame (the spring's, or the horizon pull's). */
    private var camZoom = 1f
    private var exploration = ExplorationMode.ORBIT
    /** 0..1: planets, labels, particles and avatar fade out and the hole is centred as this grows. */
    private var exploreMix = 0f
    private var exploreYawS = 0f
    private var explorePitchS = 0f
    private var horizonPullMs = -1f
    private var horizonPullFrom = 1f
    private var horizonDive = false
    /** ms into the hand-off from the zoom's horizon pull to the wormhole passage; < 0 when idle. */
    private var handoffMs = -1f
    private var handoffZoom0 = 1f
    /** The horizon passage is playing: planets and the character stay hidden until it lands home. */
    private var horizonPassage = false
    private var passageHide = 0f
    private var lensMul = 1f
    private var horizonEmphasis = 0f
    private var frameDt = 0f

    // Conversation planets (looks from the app, orbits from their seeds, sizes eased on growth).
    private var planetsSeen = -1L
    private var planetCount = 0
    private val planetSeeds = LongArray(PlanetOrbits.MAX_SHOWN)
    private val planetOrbit = arrayOfNulls<PlanetOrbits.Orbit>(PlanetOrbits.MAX_SHOWN)
    private val planetTargetR = FloatArray(PlanetOrbits.MAX_SHOWN)
    private val planetR = FloatArray(PlanetOrbits.MAX_SHOWN)
    private val planetCol = FloatArray(PlanetOrbits.MAX_SHOWN * 3)
    private val planetLook = FloatArray(PlanetOrbits.MAX_SHOWN * 4)
    private val planetProj = FloatArray(PlanetOrbits.MAX_SHOWN * PortalLayout.STRIDE)
    private val planetPub = arrayOf(FloatArray(planetProj.size), FloatArray(planetProj.size))
    private var planetPubIdx = 0
    private var bodyPubIdx = 0
    private val bodyW = FloatArray(3)
    // Conversations being pulled into the hole: start ms, hue, start x, start y (gl uv); start < 0 = free.
    private val infalls = FloatArray(MAX_INFALLS * 4) { if (it % 4 == 0) -1f else 0f }
    private var instanceCount = 0
    /** Instances [0, farCount) lie beyond the hole and are drawn under the disk's light. */
    private var farCount = 0
    private var bodyFrameAz = 0f

    private var fpsFrames = 0
    private var fpsWindowStartMs = 0L
    private var lastPublishedTier: QualityTier? = null

    // ---------------------------------------------------------------- lifecycle

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        if (initialisedOnce) engine.events += app.efai.domain.scene.CinematicEvent.RendererLost
        // Any previous GL objects died with the old context; just forget them.
        tierPrograms.clear(); bloomDown = null; bloomUp = null; particles = null; portalProg = null
        sceneTarget = null; bloomTargets.clear(); targetsKey = ""
        failed = false
        try {
            // The GPU name sharpens AUTO's first guess (only until measurements have moved it).
            GLES30.glGetString(GLES30.GL_RENDERER)?.takeIf { it.isNotBlank() }?.let { gpu ->
                governor.refineStart(DeviceTiering.classify(engine.deviceProfile.copy(gpuRenderer = gpu)))
                runCatching { engine.onGpuDetected?.invoke(gpu) }
            }
            val vao = IntArray(1)
            GLES30.glGenVertexArrays(1, vao, 0)
            emptyVao = vao[0]
            bloomDown = shaders.build("fullscreen.vert", "bloom_down.frag")
            bloomUp = shaders.build("fullscreen.vert", "bloom_up.frag")
            particles = shaders.build("particles.vert", "particles.frag")
            portalProg = shaders.build("portal.vert", "portal.frag")
            character.onContextCreated()
            diskNoiseTex = bakeDiskNoise()
            // Parsed once per process, on this (GL) thread so the UI thread never waits for it.
            labTex = runCatching { LabAssets.get(labSource).upload() }
                .onFailure { Log.w("EfAiScene", "Lab assets unavailable, using the procedural fallbacks", it) }
                .getOrNull()
            programsFor(governor.currentTier())
        } catch (e: ShaderException) {
            fail(e.message ?: "shader error")
            return
        }
        if (initialisedOnce) engine.events += app.efai.domain.scene.CinematicEvent.RendererRecovered
        initialisedOnce = true
        lastFrameNs = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceW = width.coerceAtLeast(1)
        surfaceH = height.coerceAtLeast(1)
        targetsKey = ""
    }

    /**
     * Renders the disk turbulence once into a 1024 x 2048 RG8 texture (tiling in T) and builds its
     * mip chain. ~5 MB of GPU memory; takes a few milliseconds once per GL context.
     */
    private fun bakeDiskNoise(): Int {
        val prog = shaders.build("fullscreen.vert", "disk_bake.frag", mapOf("BAKE_OCTAVES" to 5))
        val tex = IntArray(1); GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, DISK_NOISE_LEVELS, GLES30.GL_RG8, DISK_NOISE_W, DISK_NOISE_H)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        val fbo = IntArray(1); GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[0], 0)
        GLES30.glViewport(0, 0, DISK_NOISE_W, DISK_NOISE_H)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(emptyVao)
        prog.use()
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glDeleteFramebuffers(1, fbo, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        prog.release()
        return tex[0]
    }

    private fun fail(reason: String) {
        failed = true
        engine.markFallback(reason)
    }

    /** Compiles the tier's programs once; on failure walks down the tiers before giving up. */
    private fun programsFor(tier: QualityTier): TierPrograms {
        tierPrograms[tier]?.let { return it }
        val q = QualitySettings.of(tier)
        val defines = mapOf(
            "RAY_STEPS" to q.raySteps,
            "OCTAVES" to q.diskOctaves,
            "STAR_LAYERS" to q.starLayers,
            // The baked sky band costs one texture read, so every tier gets it.
            "NEBULA" to if ((labTex?.sky ?: 0) != 0) 1 else 0,
            // Every tier traces rays with the exact geodesic table (the RAY_STEPS march is only the
            // fallback if the table is missing); tiers differ in how many disk images they shade.
            "LUT_GEODESICS" to if (usesLut()) 1 else 0,
            "LUT_CROSSINGS" to when (tier) { QualityTier.ULTRA -> 5; QualityTier.HIGH -> 4; QualityTier.MEDIUM -> 3; QualityTier.LOW -> 2 },
            "ANALYTIC_GLOW" to if (q.bloomLevels == 0) 1 else 0,
            "STREAK_SAMPLES" to when (tier) { QualityTier.ULTRA -> 12; QualityTier.HIGH -> 10; QualityTier.MEDIUM -> 7; QualityTier.LOW -> 5 },
            "AVATAR_STEPS" to q.avatarSteps,
            // Extra disk-texture mip bias in tenths of a level. Low/Medium render the scene at
            // 0.44/0.58 scale, where the lensed arc's fine filaments otherwise alias into moire.
            "DISK_LOD_BIAS_X10" to when (tier) { QualityTier.ULTRA, QualityTier.HIGH -> 0; QualityTier.MEDIUM -> 0; QualityTier.LOW -> 0 },
        )
        return try {
            val p = TierPrograms(
                scene = shaders.build("fullscreen.vert", "blackhole.frag", defines),
                composite = shaders.build("fullscreen.vert", "composite.frag", defines),
                avatar = shaders.build("avatar.vert", "avatar.frag", defines),
            )
            tierPrograms[tier] = p
            p
        } catch (e: ShaderException) {
            if (tier == QualityTier.LOW) throw e
            Log.w("EfAiScene", "Tier $tier failed to compile, trying lower", e)
            programsFor(QualityTier.entries[tier.ordinal + 1]).also { tierPrograms[tier] = it }
        }
    }

    private fun usesLut() = labTex?.hasLut == true

    private fun ensureTargets(q: QualitySettings) {
        val shortSide = min(surfaceW, surfaceH)
        val scaledShort = min((shortSide * q.renderScale).toInt(), q.maxShortSidePx).coerceAtLeast(160)
        val scale = scaledShort.toFloat() / shortSide
        val w = (surfaceW * scale).toInt().coerceAtLeast(16)
        val h = (surfaceH * scale).toInt().coerceAtLeast(16)
        val key = "$w x $h / ${q.bloomLevels}"
        if (key == targetsKey) return
        sceneTarget?.release(); bloomTargets.forEach { it.release() }; bloomTargets.clear()
        var t = if (hdr) RenderTarget.create(w, h, true) else null
        if (t == null) { hdr = false; t = RenderTarget.create(w, h, false) }
        sceneTarget = t ?: run { fail("no render target"); return }
        if (hdr) {
            var bw = w / 2; var bh = h / 2
            for (i in 0 until q.bloomLevels) {
                if (bw < 8 || bh < 8) break
                RenderTarget.create(bw, bh, true)?.let { bloomTargets += it }
                bw /= 2; bh /= 2
            }
        }
        targetsKey = key
    }

    // ---------------------------------------------------------------- frame

    override fun onDrawFrame(gl: GL10?) {
        if (failed) { GLES30.glClearColor(0f, 0f, 0f, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT); return }
        val nowNs = System.nanoTime()
        val nowMs = SystemClock.uptimeMillis()
        val dt = (if (lastFrameNs == 0L) 0f else ((nowNs - lastFrameNs) / 1e9f).coerceIn(0f, 0.05f)) * (if (slowMotion) 0.2f else 1f)
        val intervalMs = if (lastFrameNs == 0L) 0f else (nowNs - lastFrameNs) / 1e6f
        lastFrameNs = nowNs
        frameDt = dt

        // 1. Events and quality.
        while (true) { val e = engine.events.poll() ?: break; snapshot = CinematicMachine.reduce(snapshot, e, nowMs) }
        snapshot = CinematicMachine.tick(snapshot, nowMs)
        val (profile, autoAdjust, powerMode) = engine.qualityConfig
        governor.configure(profile, autoAdjust, powerMode)
        governor.onThermalStatus(engine.thermalStatus)
        governor.onBatterySaver(engine.batterySaver)
        if (intervalMs in 1f..250f && engine.focus != SceneFocus.COVERED) governor.onFrame(intervalMs)
        val q = forcedTier?.let { QualitySettings.of(it) } ?: governor.settings()
        val programs = try { programsFor(q.tier) } catch (e: ShaderException) { fail(e.message ?: "shader"); return }
        ensureTargets(q)
        val scene = sceneTarget ?: return

        // 1b. Launch intro: black until the app has chosen a variant, then a time-based sequence.
        var introOn = false
        if (engine.introGeneration != seenGeneration) {
            seenGeneration = engine.introGeneration
            introClockMs = 0f; introDone = false; playing = null
            inspecting = false; switchElapsedMs = -1f
        }
        if (!introDone) {
            val requested = engine.introVariant
            if (requested == null) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(0, 0, surfaceW, surfaceH)
                GLES30.glClearColor(0f, 0f, 0f, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                publishIntro(IntroPhase.PENDING)
                onFrameBudgetChanged(q.maxFps)
                return
            }
            var variant = playing ?: requested.also { playing = it }
            // Tap: FULL hands over to SHORT, entered where its camera matches the picture on screen
            // and cross-faded from it. Too late for that: FULL simply finishes its own dive.
            // Left alone for a while after looking around: carry on into the home screen with the
            // same cross-faded hand-off a tap uses (never stranded on a UI-less screen).
            if (inspecting && nowMs - engine.lastInteractionMs > INSPECT_RESUME_MS) engine.introShortRequested = true
            if (engine.introShortRequested) {
                engine.introShortRequested = false
                if (IntroSequence.canSwitchToShort(variant, introClockMs)) {
                    switchFrom.copyFrom(intro)
                    introClockMs = IntroSequence.shortStartFor(intro.distance).toFloat()
                    variant = IntroVariant.SHORT; playing = variant
                    switchElapsedMs = 0f
                    inspecting = false; engine.inspectActive = false
                } else {
                    engine.introSkipRequested = true
                }
            }
            if (engine.introSkipRequested) {
                engine.introSkipRequested = false
                val reveal = IntroSequence.revealStartMs(variant).toFloat()
                if (introClockMs < reveal) {
                    // Jump to the reveal, cross-faded from the current picture (no hard cut).
                    switchFrom.copyFrom(intro); switchElapsedMs = 0f
                    introClockMs = reveal
                    inspecting = false; engine.inspectActive = false
                }
            }
            // Pinch / drag: the dive pauses where it is and the user looks around freely.
            if (engine.inspectActive && !inspecting && IntroSequence.canInspect(variant, introClockMs)) {
                inspecting = true; inspectSettle = 0f
                inspD0 = intro.distance; inspI0 = intro.inclinationDeg; inspA0 = intro.azimuth
                engine.inspectBaseDistance = inspD0
                zoomS = engine.inspectZoom; yawS = engine.inspectYaw; pitchS = engine.inspectPitchDeg
            }
            if (!inspecting) {
                val hold = IntroSequence.holdAtMs(variant).toFloat()
                val next = introClockMs + dt * 1000f
                // Not ready yet: stay alive near the horizon (disk keeps spinning) instead of freezing.
                introClockMs = if (!engine.introReleased && hold > 0f && next >= hold) max(introClockMs, hold) else next
            }
            IntroSequence.sample(variant, introClockMs.toLong(), intro)
            if (inspecting) {
                inspectSettle = min(1f, inspectSettle + dt * 1000f / IntroSequence.INSPECT_SETTLE_MS)
                val k = 1f - exp(-dt * 9f)
                zoomS += (engine.inspectZoom - zoomS) * k
                yawS += (engine.inspectYaw - yawS) * k
                pitchS += (engine.inspectPitchDeg - pitchS) * k
                val e = inspectSettle * inspectSettle * (3f - 2f * inspectSettle)
                IntroSequence.inspect(intro, e, inspD0 / zoomS, inspI0 + pitchS, inspA0 + yawS)
            }
            if (switchElapsedMs >= 0f) {
                switchElapsedMs += dt * 1000f
                val w = IntroSequence.smooth(0f, IntroSequence.SWITCH_BLEND_MS, switchElapsedMs)
                if (w < 1f) IntroSequence.blend(switchFrom, intro, w, intro) else switchElapsedMs = -1f
            }
            if (intro.phase == IntroPhase.DONE) introDone = true else introOn = true
            publishIntro(intro.phase)
        }
        updateExploration(dt, introOn, snapshot.reducedMotion)

        // 2. Camera targets + smoothing.
        SceneDirector.sample(snapshot, nowMs, target)
        if (firstFrame) { cur.copyFrom(target); firstFrame = false }
        val reduced = snapshot.reducedMotion
        val k = if (reduced) 3f else 5.5f
        smooth(dt, k, if (reduced) 8f else 9f)
        if (introOn) applyIntro()
        val mood = engine.mood
        val moodEnergy = when (mood) {
            AvatarMood.THINKING -> 1.25f; AvatarMood.ANSWERING -> 1.15f; AvatarMood.ERROR -> 0.8f
            AvatarMood.OFFLINE -> 0.75f; AvatarMood.DELIGHT -> 1.1f; else -> 1f
        }
        energyMood += (moodEnergy - energyMood) * (1f - exp(-dt * 2f))
        val motionScale = if (reduced) 0.2f else 1f
        time += dt
        diskTime += dt * cur.diskEnergy * energyMood * motionScale
        orbitAccum += dt * cur.orbitSpeed * motionScale
        desat += ((if (mood == AvatarMood.OFFLINE) 0.3f else 0f) - desat) * (1f - exp(-dt * 2f))
        if (freezeClock) { time = FREEZE_TIME; diskTime = FREEZE_DISK_TIME; orbitAccum = 0f }

        // Focus framing.
        val focus = engine.focus
        val (tcx, tcy, tPortal, tDim) = when (focus) {
            SceneFocus.HOME -> Quad(PortalLayout.CENTER_X, 1f - PortalLayout.CENTER_Y, 1f, 0f)
            SceneFocus.CONTENT -> Quad(0.5f, 1f - PortalLayout.CONTENT_CENTER_Y, 0f, 0.12f)
            SceneFocus.AVATAR_EDITOR -> Quad(0.5f, 0.72f, 0f, 0.25f)
            SceneFocus.COVERED -> Quad(0.5f, 0.6f, 0f, 0.5f)
        }
        val fk = 1f - exp(-dt * 4f)
        // Exploring: the hole moves to the screen centre (smoothly, with the zoom).
        val ecx = tcx + (0.5f - tcx) * exploreMix
        val ecy = tcy + (0.5f - tcy) * exploreMix
        centerX += (ecx - centerX) * fk; centerY += (ecy - centerY) * fk
        // Phone tilt: eased so sensor noise never shows; muted during the intro and active cinematics.
        val tiltGain = if (reduced || !engine.motionAllowed || introOn || snapshot.state.isActiveCinematic) 0f else 1f
        val tk = 1f - exp(-dt * 6f)
        tiltX += (engine.tiltX * tiltGain - tiltX) * tk
        tiltY += (engine.tiltY * tiltGain - tiltY) * tk
        portalAlpha += (tPortal - portalAlpha) * fk; dim += (tDim - dim) * fk
        val uiAlpha = if (introOn) intro.uiAlpha else 1f
        if (introOn && intro.cameraActive) {
            // The dive is framed on the screen centre; the cut snaps back (hidden by the darkness).
            centerX = ecx + (0.5f - ecx) * intro.centerMix
            centerY = ecy + (0.5f - ecy) * intro.centerMix
        }
        val app = engine.appearance
        val (tax, tay, tas) = when (focus) {
            SceneFocus.HOME -> Triple(0.5f, 1f - 0.575f, 0.075f)
            SceneFocus.CONTENT -> Triple(0.86f, 1f - 0.11f, 0.05f)
            SceneFocus.AVATAR_EDITOR -> Triple(0.5f, 1f - 0.27f, 0.2f)
            SceneFocus.COVERED -> Triple(0.5f, 0.5f, 0.05f)
        }
        avatarX += (tax - avatarX) * fk; avatarY += (tay - avatarY) * fk; avatarSize += (tas - avatarSize) * fk
        avatarFollow += ((if (focus == SceneFocus.HOME) 1f else 0f) - avatarFollow) * fk
        // In content views (chat, lists) the 3D avatar would sit under the top bar's controls; the
        // answer row already shows the avatar's badge there, so the figure fades out.
        avatarAlpha += ((if (app.avatar.visible && focus != SceneFocus.CONTENT) (1f - exploreMix) * (1f - passageHide) else 0f) - avatarAlpha) * fk

        updateLook(dt, nowMs, focus, introOn, reduced)
        computeCamera()
        val aspect = surfaceW.toFloat() / surfaceH
        val fov = FOV_TAN
        // Static observer at r: sin(alpha) = b_c sqrt(1 - Rs/r) / r (the shader traces the same).
        val lensK = cur.lensStrength * lensMul
        val camR = sqrt(camPos[0] * camPos[0] + camPos[1] * camPos[1] + camPos[2] * camPos[2])
        val shadowAngle = asin(min(2.5980762f * lensK * sqrt(max(1f - lensK / camR, 0.0025f)) / camR, 0.999f))
        val shadowR = tan(shadowAngle) / (2f * fov)

        // 3. Scene pass.
        scene.bind()
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(emptyVao)
        val pal = ScenePalettes.disk(app.palette)
        val hueShift = cur.hueShift + ScenePalettes.seasonHueShift(app.season)
        programs.scene.apply {
            use()
            f("uAspect", aspect); v2("uCenter", centerX, centerY); f("uFov", fov)
            f("uPixelAngle", 2f * fov / scene.height)
            v3("uCamPos", camPos); v3("uCamRight", camRight); v3("uCamUp", camUp); v3("uCamFwd", camFwd)
            f("uTime", time); f("uDiskTime", diskTime); f("uLens", cur.lensStrength * lensMul); f("uTunnel", cur.tunnelMix)
            f("uDiskEnergy", cur.diskEnergy * energyMood); f("uHueShift", hueShift); f("uStarSeed", cur.starSeed)
            // Theme saturation combines with the state desaturation (error/offline greys further).
            val themeSat = ScenePalettes.ambient(app.theme, app.season).saturation
            f("uDesat", 1f - (1f - desat) * themeSat)
            f("uRingBoost", max(ringBoost(nowMs), horizonEmphasis)); f("uShadowR", shadowR)
            if (freezeClock && ++freezeLogFrame % 120 == 0) {
                Log.d("EfAiFreeze", "cam ${camPos.joinToString()} | R ${camRight.joinToString()} | U ${camUp.joinToString()} | F ${camFwd.joinToString()} | " +
                    "c $centerX $centerY | aspect $aspect | lens ${cur.lensStrength} | tier ${q.tier} | scene ${scene.width}x${scene.height}")
            }
            run {
                val hz = -(camPos[0] * camFwd[0] + camPos[1] * camFwd[1] + camPos[2] * camFwd[2])
                if (hz > 0.1f) {
                    val k = 1f / (hz * 2f * fov)
                    val hpx = -(camPos[0] * camRight[0] + camPos[1] * camRight[1] + camPos[2] * camRight[2]) * k
                    val hpy = -(camPos[0] * camUp[0] + camPos[1] * camUp[1] + camPos[2] * camUp[2]) * k
                    v2("uHolePc", hpx, hpy)
                    // The character belongs to the hole's world: when the user drags the view it
                    // moves with the hole instead of staying glued to the screen.
                    holeDx = (hpx / aspect).coerceIn(-0.8f, 0.8f); holeDy = hpy.coerceIn(-0.8f, 0.8f)
                } else v2("uHolePc", 1e3f, 1e3f)
            }
            v3("uPal0", pal.hot); v3("uPal1", pal.warm); v3("uPal2", pal.mid); v3("uPal3", pal.cold)
            val amb = ScenePalettes.ambient(app.theme, app.season)
            v3("uNebula", amb.mist); v3("uGrade", amb.grade)
            f("uSnow", if (reduced) amb.snow * 0.6f else amb.snow)
            val shapeAge = (nowMs - engine.shapeAtMs) / 1000f
            f("uShape", engine.shape.ordinal.toFloat())
            f("uShapeAmt", if (engine.shape == ThoughtShape.PLAIN || reduced) 0f else (1f - shapeAge / 5f).coerceIn(0f, 1f) * 0.8f * (1f - exploreMix))
            f("uLdr", if (hdr) 0f else 1f); f("uExposure", cur.exposure)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, diskNoiseTex)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            i("uDebug", shaderDebug); i("uDiskNoise", 1); v2("uDiskNoiseSize", DISK_NOISE_W.toFloat(), DISK_NOISE_H.toFloat())
            labTex?.let { lt ->
                if (lt.sky != 0) {
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE5); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lt.sky)
                    i("uSkyBand", 5); f("uSkyBandLevels", lt.skyLevels.toFloat())
                }
                val t = LabAssets.get(labSource).lut
                if (lt.hasLut && t != null) {
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lt.lutU)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lt.lutPsi)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE4); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lt.lutRow)
                    i("uLutU", 2); i("uLutPsi", 3); i("uLutRow", 4)
                    v4("uLutMeta", t.meta[0], t.meta[1], t.meta[2], t.meta[3]); v2("uLutN", t.rows.toFloat(), t.cols.toFloat())
                }
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            }
        }
        if (!skipScene) GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3) else { GLES30.glClearColor(0f, 0f, 0f, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT) }

        // 3b. Bodies (section planets, moon, giant) and conversations falling in: small instanced
        // quads, premultiplied over the scene, each covering only its own body and glow.
        fillBodies(aspect, shadowR, reduced, nowMs, uiAlpha, pal)
        if (instanceCount > 0 && shaderDebug != 3) {
            GLES30.glEnable(GLES30.GL_BLEND)
            portalProg!!.apply {
                use()
                v4Array("uPortals", portalData, instanceCount); v4Array("uPortalCol", portalCols, instanceCount)
                v4Array("uLight", portalLight, instanceCount); v4Array("uPortalLook", portalLook, instanceCount)
                f("uAspect", aspect); f("uTime", time); v3("uPal1", pal.warm)
                f("uLdr", if (hdr) 0f else 1f); f("uExposure", cur.exposure)
            }
            // Beyond the hole: under whatever the disk and shadow already cover (scene alpha).
            if (farCount > 0) {
                GLES30.glBlendFunc(GLES30.GL_ONE_MINUS_DST_ALPHA, GLES30.GL_ONE)
                portalProg!!.i("uFirst", 0)
                GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, farCount)
            }
            if (instanceCount > farCount) {
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                portalProg!!.i("uFirst", farCount)
                GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, instanceCount - farCount)
            }
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // 4. Dust particles (additive).
        // Exploring hides the dust so only the hole itself remains (the disk keeps its own motion).
        val particleCount = (q.particleCount * app.particleDensity.coerceIn(0f, 1f) * (1f - exploreMix)).toInt()
        if (particleCount > 0 && cur.tunnelMix < 0.98f && !skipParticles) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            particles!!.apply {
                use()
                mat4("uViewProj", viewProj)
                v2("uCenterNdc", centerX * 2f - 1f, centerY * 2f - 1f)
                f("uTime", time); f("uDiskTime", diskTime); f("uFlow", cur.particleFlow)
                f("uEnergy", cur.diskEnergy * energyMood * (1f - cur.tunnelMix))
                f("uPointScale", scene.height * 0.02f); f("uShadowB", 2.598f * cur.lensStrength)
                v3("uCamPos", camPos); v3("uCamFwd", camFwd)
                v3("uPal0", pal.hot); v3("uPal1", pal.warm); v3("uPal2", pal.mid); f("uHueShift", hueShift)
                f("uIntensity", if (hdr) 1.6f else 0.6f)
                f("uVortex", if (introOn) intro.vortex else 0f)
                // A steady fraction of the dust spirals in: the hole visibly pulls on its disk.
                f("uInflow", if (reduced) 0f else 0.3f)
            }
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, particleCount)
        }

        // 5. Avatar.
        character.setModel(app.character)
        character.sync()
        if (avatarAlpha * uiAlpha > 0.01f && !skipAvatar) {
            if (character.hasModel) drawCharacter(scene, aspect, pal, nowMs, uiAlpha)
            else drawAvatar(programs.avatar, aspect, pal, nowMs, uiAlpha)
        }
        GLES30.glDisable(GLES30.GL_BLEND)

        // 6. Bloom chain.
        var bloomTex = scene.texture
        if (hdr && bloomTargets.isNotEmpty() && !skipBloom) {
            val down = bloomDown!!; val up = bloomUp!!
            var src = scene
            for ((i, t) in bloomTargets.withIndex()) {
                t.bind(); down.use()
                bindTex(src.texture); down.i("uSrc", 0)
                down.v2("uTexel", 1f / src.width, 1f / src.height)
                down.f("uThreshold", if (i == 0) BLOOM_THRESHOLD else 0f)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
                src = t
            }
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            for (i in bloomTargets.size - 1 downTo 1) {
                val from = bloomTargets[i]; val to = bloomTargets[i - 1]
                to.bind(); up.use()
                bindTex(from.texture); up.i("uSrc", 0)
                up.v2("uTexel", 1f / from.width, 1f / from.height)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            }
            GLES30.glDisable(GLES30.GL_BLEND)
            bloomTex = bloomTargets[0].texture
        }

        // 7. Composite to the screen.
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceW, surfaceH)
        programs.composite.apply {
            use()
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scene.texture); i("uScene", 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bloomTex); i("uBloom", 1)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            f("uBloomAmt", if (bloomTargets.isEmpty()) 0f else BLOOM_AMOUNT)
            f("uExposure", cur.exposure); v2("uCenter", centerX, centerY)
            f("uStreak", if (reduced) 0f else cur.streak); f("uDim", dim)
            val introChroma = if (introOn && q.tier != QualityTier.LOW) intro.chroma else 0f
            f("uChroma", max(if (q.chromaticAberration && !reduced) 0.0012f else 0f, introChroma)) // stronger values fringe every star
            if (introOn) v4("uIntro", intro.blackout, intro.reveal, intro.distortion, intro.fade) else v4("uIntro", 0f, 1f, 0f, 1f)
            f("uAspect", aspect); f("uTime", time); f("uLdr", if (hdr) 0f else 1f)
            val touchAge = (nowMs - engine.touchAtMs) / 1000f
            val t = engine.touch
            v4("uTouch", t[0], t[1], touchAge, if (engine.touchAtMs == 0L || reduced) 0f else 1f)
            v3("uTouchCol", pal.hot)
        }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

        // Sample real GPU+CPU work (not vsync-paced interval) every WORK_SAMPLE_EVERY frames so the
        // governor can upgrade under a frame cap and downgrade when work exceeds the budget.
        if (++workFrameCounter >= (if (perfLog) 1 else WORK_SAMPLE_EVERY) && engine.focus != SceneFocus.COVERED) {
            workFrameCounter = 0
            GLES30.glFinish()
            val workMs = (System.nanoTime() - nowNs) / 1e6f
            governor.onWorkSample(workMs)
            if (perfLog) perfSample(workMs, nowMs, q, scene)
        }

        engine.captureRequest?.let { cb -> engine.captureRequest = null; capture(cb) }
        publishStatus(nowMs, q)
    }

    private var workFrameCounter = 0

    // Developer-only measurement (off unless `adb shell setprop log.tag.EfAiPerf DEBUG`): every frame's
    // CPU+GPU work is timed with glFinish and p50/p95 are logged every 2 s. Stays on the device; no telemetry.
    private val perfLog = Log.isLoggable("EfAiPerf", Log.DEBUG)
    private val skipScene = perfLog && Log.isLoggable("EfAiSkipScene", Log.DEBUG)
    private val skipBloom = perfLog && Log.isLoggable("EfAiSkipBloom", Log.DEBUG)
    private val skipParticles = perfLog && Log.isLoggable("EfAiSkipParts", Log.DEBUG)
    private val shaderDebug = if (!perfLog) 0 else (1..4).firstOrNull { Log.isLoggable("EfAiAbl$it", Log.DEBUG) } ?: 0
    private val skipAvatar = perfLog && Log.isLoggable("EfAiSkipAvatar", Log.DEBUG)
    /**
     * Developer-only: freeze scene time, disk phase and orbit drift (`setprop log.tag.EfAiFreeze DEBUG`)
     * so two builds render the same frame and screenshots can be compared pixel by pixel.
     */
    private val freezeClock = perfLog && Log.isLoggable("EfAiFreeze", Log.DEBUG)
    /** Developer check only (needs EfAiPerf too): everything runs at 1/5 speed to inspect transitions frame by frame. */
    private val slowMotion = perfLog && Log.isLoggable("EfAiSlowMo", Log.DEBUG)
    private var freezeLogFrame = 0
    /** Developer-only: pin a tier for measurement (`setprop log.tag.EfAiTierHIGH DEBUG`). */
    private val forcedTier = if (!perfLog) null else QualityTier.entries.firstOrNull { Log.isLoggable("EfAiTier${it.name}", Log.DEBUG) }
    private val perfWork = FloatArray(512)
    private var perfN = 0
    private var perfStartMs = 0L
    private fun perfSample(workMs: Float, nowMs: Long, q: QualitySettings, scene: RenderTarget) {
        if (perfN < perfWork.size) perfWork[perfN++] = workMs
        if (perfStartMs == 0L) perfStartMs = nowMs
        if (nowMs - perfStartMs < 2000) return
        val sorted = perfWork.copyOf(perfN).sorted()
        val fps = perfN * 1000f / (nowMs - perfStartMs)
        Log.d("EfAiPerf", "tier=${q.tier} target=${scene.width}x${scene.height} hdr=$hdr fps=%.1f work_p50=%.2f work_p95=%.2f thermal=${engine.thermalStatus} focus=${engine.focus} state=${snapshot.effectiveState}"
            .format(fps, sorted[sorted.size / 2], sorted[(sorted.size * 95) / 100]))
        perfN = 0; perfStartMs = nowMs
    }

    private data class Quad(val a: Float, val b: Float, val c: Float, val d: Float)

    private fun smooth(dt: Float, k: Float, kTunnel: Float) {
        val a = 1f - exp(-dt * k)
        val at = 1f - exp(-dt * kTunnel)
        cur.distance += (target.distance - cur.distance) * a
        cur.inclinationDeg += (target.inclinationDeg - cur.inclinationDeg) * a
        cur.azimuth += angleDelta(target.azimuth, cur.azimuth) * a
        cur.orbitSpeed += (target.orbitSpeed - cur.orbitSpeed) * a
        cur.diskTiltDeg += (target.diskTiltDeg - cur.diskTiltDeg) * a
        cur.lensStrength += (target.lensStrength - cur.lensStrength) * a
        cur.tunnelMix += (target.tunnelMix - cur.tunnelMix) * at
        cur.streak += (target.streak - cur.streak) * at
        cur.diskEnergy += (target.diskEnergy - cur.diskEnergy) * a
        cur.exposure += (target.exposure - cur.exposure) * a
        cur.particleFlow += (target.particleFlow - cur.particleFlow) * a
        cur.hueShift += (target.hueShift - cur.hueShift) * a
        cur.breathing += (target.breathing - cur.breathing) * a
        cur.starSeed = target.starSeed // star layout swaps are hidden inside the tunnel
    }

    private fun angleDelta(to: Float, from: Float): Float {
        var d = (to - from) % (2f * PI.toFloat())
        if (d > PI) d -= 2f * PI.toFloat()
        if (d < -PI) d += 2f * PI.toFloat()
        return d
    }

    /**
     * During the camera part of the intro the sequence owns the camera outright (it is already a
     * smooth, time-based curve). At the cut inside the darkness the camera snaps to the home orbit,
     * hidden by the black core, so the reveal opens onto exactly the scene the home screen uses.
     */
    private fun applyIntro() {
        if (intro.cameraActive) {
            introCamera = true
            cur.distance = intro.distance; cur.inclinationDeg = intro.inclinationDeg; cur.azimuth = intro.azimuth
            cur.lensStrength = intro.lensStrength; cur.streak = intro.streak; cur.particleFlow = intro.particleFlow
            cur.diskEnergy = intro.diskEnergy; cur.tunnelMix = 0f; cur.breathing = 0f; cur.exposure = intro.exposure
            orbitAccum = 0f
        } else {
            if (introCamera) { cur.copyFrom(target); orbitAccum = 0f; introCamera = false }
            cur.diskEnergy = intro.diskEnergy
        }
    }

    private fun publishIntro(phase: IntroPhase) {
        val st = engine.mutableStatus.value
        if (st.introPhase != phase) engine.mutableStatus.value = st.copy(introPhase = phase)
    }

    private fun computeCamera() {
        val b = cur.breathing
        // Tilt turns the observer a little around the hole (up to ~7° sideways, ~4° vertically):
        // the lensed disk and the star field shift with true 3D parallax, the silhouette stays put.
        val az = cur.azimuth + orbitAccum + b * 0.02f * sin(time * 0.23f) + tiltX * TILT_YAW + exploreYawS * exploreMix
        // The bodies' orbit frame follows the observer (breathing included) so near planets do not
        // swing across the screen; only a little of the tilt is left to them as depth parallax.
        bodyFrameAz = az - tiltX * TILT_YAW * 0.15f
        val inc = Math.toRadians((cur.inclinationDeg + b * 0.35f * sin(time * 0.17f) + tiltY * TILT_PITCH_DEG +
            ExplorationPolicy.elevationFor(camZoom) + explorePitchS * exploreMix).toDouble()).toFloat()
        // Zoom moves the camera along its orbit radius (a real dolly, never an image scale).
        val d = cur.distance * (1f + 0.005f * b * sin(time * 0.31f)) / camZoom
        camPos[0] = d * cos(inc) * sin(az); camPos[1] = d * sin(inc); camPos[2] = d * cos(inc) * cos(az)
        val inv = 1f / sqrt(camPos[0] * camPos[0] + camPos[1] * camPos[1] + camPos[2] * camPos[2])
        camFwd[0] = -camPos[0] * inv; camFwd[1] = -camPos[1] * inv; camFwd[2] = -camPos[2] * inv
        // right = normalize(cross(fwd, worldUp))
        var rx = -camFwd[2]; var ry = 0f; var rz = camFwd[0]
        val rl = 1f / sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
        rx *= rl; rz *= rl
        // up = cross(right, fwd)
        var ux = ry * camFwd[2] - rz * camFwd[1]
        var uy = rz * camFwd[0] - rx * camFwd[2]
        var uz = rx * camFwd[1] - ry * camFwd[0]
        // Roll by the orbit's disk tilt.
        val roll = Math.toRadians(cur.diskTiltDeg.toDouble()).toFloat()
        val cr = cos(roll); val sr = sin(roll)
        camRight[0] = rx * cr + ux * sr; camRight[1] = ry * cr + uy * sr; camRight[2] = rz * cr + uz * sr
        camUp[0] = ux * cr - rx * sr; camUp[1] = uy * cr - ry * sr; camUp[2] = uz * cr - rz * sr
        // The user's look direction turns the view in place (the observer stays in orbit).
        camArr[0] = camPos[0]; camArr[1] = camPos[1]; camArr[2] = camPos[2]
        for (j in 0..2) { camArr[3 + j] = camRight[j]; camArr[6 + j] = camUp[j]; camArr[9 + j] = camFwd[j] }
        PortalLayout.applyLook(camArr, lookYawS, lookPitchS)
        for (j in 0..2) { camRight[j] = camArr[3 + j]; camUp[j] = camArr[6 + j]; camFwd[j] = camArr[9 + j] }
        ux = camUp[0]; uy = camUp[1]; uz = camUp[2]

        val aspect = surfaceW.toFloat() / surfaceH
        val fovyDeg = Math.toDegrees(2.0 * atan(FOV_TAN.toDouble())).toFloat()
        Matrix.perspectiveM(proj, 0, fovyDeg, aspect, 0.1f, 300f)
        Matrix.setLookAtM(view, 0, camPos[0], camPos[1], camPos[2], camPos[0] + camFwd[0], camPos[1] + camFwd[1], camPos[2] + camFwd[2], ux, uy, uz)
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)
    }

    /**
     * Look-around: follows the finger quickly, holds a moment after release, then eases back to the
     * hole. Always recentred outside the home screen, during the intro and during cinematics.
     */
    private fun updateLook(dt: Float, nowMs: Long, focus: SceneFocus, introOn: Boolean, reduced: Boolean) {
        val free = focus == SceneFocus.HOME && !introOn && !snapshot.state.isActiveCinematic && exploration == ExplorationMode.ORBIT
        val released = !engine.lookHeld && engine.lookReleasedAtMs != 0L && nowMs - engine.lookReleasedAtMs > LOOK_HOLD_MS
        val recenter = !free || engine.lookRecenterAtMs != 0L || released
        if (recenter) {
            // Return the short way round, never by spinning through several turns.
            val twoPi = 2f * PI.toFloat()
            val turns = Math.round(lookYawS / twoPi).toFloat() * twoPi
            lookYawS -= turns
            engine.lookYaw = 0f; engine.lookPitch = 0f
            if (abs(lookYawS) < 1e-3f && abs(lookPitchS) < 1e-3f) { engine.lookRecenterAtMs = 0L; engine.lookReleasedAtMs = 0L }
        }
        val k = when {
            engine.lookHeld -> 16f
            recenter -> if (reduced) 8f else 2.4f
            else -> 6f
        }
        val a = 1f - exp(-dt * k)
        lookYawS += (engine.lookYaw - lookYawS) * a
        lookPitchS += (engine.lookPitch - lookPitchS) * a
    }

    /**
     * Projects the home bodies with the real camera, fills the instance arrays and publishes the
     * projection for the Compose overlay (touch targets and labels sit exactly on the planets).
     */
    private fun fillBodies(aspect: Float, shadowR: Float, reduced: Boolean, nowMs: Long, uiAlpha: Float, pal: ScenePalettes.Disk) {
        val frameAz = bodyFrameAz
        val t = if (reduced) 0f else time
        PortalLayout.project(camArr, FOV_TAN, aspect, shadowR, frameAz, t, bodyProj)
        publishBodies()
        projectPlanets(aspect, shadowR, frameAz, t, reduced)
        var n = 0
        // Exploring: every planet fades out and is then not drawn at all (its state is kept).
        val bodyAlpha = portalAlpha * uiAlpha * (1f - exploreMix) * (1f - passageHide)
        val holeDepth = -(camPos[0] * camFwd[0] + camPos[1] * camFwd[1] + camPos[2] * camFwd[2])
        farCount = 0
        if (bodyAlpha > 0.001f) for (pass in 0..1) {
            val far = pass == 0
            for (i in 0 until PortalLayout.count) {
                val o = i * PortalLayout.STRIDE
                val vis = bodyProj[o + PortalLayout.VIS]
                if (vis <= 0.001f) continue
                if ((bodyProj[o + PortalLayout.DEPTH] > holeDepth) != far) continue
                val body = PortalLayout.bodies[i]
                portalData[n * 4] = centerX + (bodyProj[o + PortalLayout.X] - PortalLayout.CENTER_X)
                portalData[n * 4 + 1] = centerY + (PortalLayout.CENTER_Y - bodyProj[o + PortalLayout.Y])
                portalData[n * 4 + 2] = bodyProj[o + PortalLayout.R]
                portalData[n * 4 + 3] = vis * bodyAlpha
                val c = body.portal?.let { ScenePalettes.portal(it) } ?: if (body.radius > 3f) GIANT_COLOR else MOON_COLOR
                portalCols[n * 4] = c[0]; portalCols[n * 4 + 1] = c[1]; portalCols[n * 4 + 2] = c[2]
                portalCols[n * 4 + 3] = i * 1.7f
                // Light comes from the hole and its disk: direction body -> hole in view space.
                PortalLayout.worldPos(i, frameAz, t, bodyW)
                val dx = -bodyW[0]; val dy = -bodyW[1]; val dz = -bodyW[2]
                val inv = 1f / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
                portalLight[n * 4] = (dx * camRight[0] + dy * camRight[1] + dz * camRight[2]) * inv
                portalLight[n * 4 + 1] = (dx * camUp[0] + dy * camUp[1] + dz * camUp[2]) * inv
                portalLight[n * 4 + 2] = (dx * camFwd[0] + dy * camFwd[1] + dz * camFwd[2]) * inv
                portalLight[n * 4 + 3] = 0f
                portalLook[n * 4] = -1f; portalLook[n * 4 + 1] = 0.5f; portalLook[n * 4 + 2] = 0f; portalLook[n * 4 + 3] = 0f
                n++
            }
            for (j in 0 until planetCount) {
                val o = j * PortalLayout.STRIDE
                val vis = planetProj[o + PortalLayout.VIS]
                if (vis <= 0.001f || n >= MAX_INSTANCES - MAX_INFALLS) continue
                if ((planetProj[o + PortalLayout.DEPTH] > holeDepth) != far) continue
                portalData[n * 4] = centerX + (planetProj[o + PortalLayout.X] - PortalLayout.CENTER_X)
                portalData[n * 4 + 1] = centerY + (PortalLayout.CENTER_Y - planetProj[o + PortalLayout.Y])
                portalData[n * 4 + 2] = planetProj[o + PortalLayout.R]
                portalData[n * 4 + 3] = vis * bodyAlpha
                portalCols[n * 4] = planetCol[j * 3]; portalCols[n * 4 + 1] = planetCol[j * 3 + 1]; portalCols[n * 4 + 2] = planetCol[j * 3 + 2]
                portalCols[n * 4 + 3] = (abs(planetSeeds[j] % 997L)).toFloat() * 0.0131f
                PlanetOrbits.worldPos(planetOrbit[j]!!, planetSeeds[j], frameAz, t, bodyW)
                val dx = -bodyW[0]; val dy = -bodyW[1]; val dz = -bodyW[2]
                val inv = 1f / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
                portalLight[n * 4] = (dx * camRight[0] + dy * camRight[1] + dz * camRight[2]) * inv
                portalLight[n * 4 + 1] = (dx * camUp[0] + dy * camUp[1] + dz * camUp[2]) * inv
                portalLight[n * 4 + 2] = (dx * camFwd[0] + dy * camFwd[1] + dz * camFwd[2]) * inv
                portalLight[n * 4 + 3] = 0f
                for (c in 0..3) portalLook[n * 4 + c] = planetLook[j * 4 + c]
                n++
            }
            if (far) farCount = n
        }
        val firstInfall = n
        n = fillInfalls(n, aspect, shadowR, reduced, nowMs, uiAlpha)
        for (i in firstInfall until n) { portalLook[i * 4] = -1f; portalLook[i * 4 + 1] = 0.5f; portalLook[i * 4 + 2] = 0f; portalLook[i * 4 + 3] = 0f }
        instanceCount = n
    }

    /**
     * Home zoom, black-hole exploration and the event-horizon entry. Runs every frame before the
     * camera is computed; allocation free.
     */
    private fun updateExploration(dt: Float, introOn: Boolean, reduced: Boolean) {
        if (horizonPassage && handoffMs < 0f && !snapshot.state.isActiveCinematic) horizonPassage = false
        passageHide += ((if (horizonPassage) 1f else 0f) - passageHide) * (1f - exp(-dt * if (horizonPassage) 12f else 2.5f))
        if (handoffMs >= 0f) {
            // The wormhole is fading in over the pulled-in view: ease the zoom out underneath it so
            // the camera reaches the passage's own framing without a visible jump.
            handoffMs += dt * 1000f
            val q = (handoffMs / HANDOFF_MS).coerceIn(0f, 1f)
            val e = q * q * (3f - 2f * q)
            camZoom = handoffZoom0 + (1f - handoffZoom0) * e
            exploreMix = 1f - e; lensMul = 1f + 0.25f * (1f - e); horizonEmphasis = 1f - e
            engine.homeZoom = 1f; engine.exploreYaw = 0f; engine.explorePitchDeg = 0f
            if (q >= 1f) {
                handoffMs = -1f
                zoomSpring.snap(1f); camZoom = 1f; exploreMix = 0f; lensMul = 1f; horizonEmphasis = 0f
                exploreYawS = 0f; explorePitchS = 0f
            }
            return
        }
        if (horizonDive) {
            // Inside the darkness (or the dive was skipped / has finished): back to the home orbit,
            // hidden by the black core, so the reveal opens on the start scene with zoom reset.
            if (!introOn || !intro.cameraActive) {
                horizonDive = false
                zoomSpring.snap(ExplorationPolicy.ZOOM_AFTER_ENTRY); camZoom = ExplorationPolicy.ZOOM_AFTER_ENTRY
                exploreMix = 0f; exploreYawS = 0f; explorePitchS = 0f; lensMul = 1f; horizonEmphasis = 0f
                engine.homeZoom = ExplorationPolicy.ZOOM_AFTER_ENTRY; engine.exploreYaw = 0f; engine.explorePitchDeg = 0f
                setExploration(ExplorationPolicy.afterHorizonEntry())
            }
            return
        }
        if (exploration == ExplorationMode.HORIZON_ENTRY) {
            horizonPullMs += dt * 1000f
            val p = if (reduced) 1f else (horizonPullMs / HORIZON_PULL_MS).coerceIn(0f, 1f)
            val e = p * p // accelerating, like a fall
            camZoom = exp(ln(horizonPullFrom) + (ln(HORIZON_PULL_ZOOM) - ln(horizonPullFrom)) * e)
            horizonEmphasis = p * p * (3f - 2f * p)
            lensMul = 1f + 0.25f * e
            exploreMix = 1f
            if (p >= 1f) { if (reduced) startHorizonDive(true) else startHorizonPassage() }
            return
        }
        val homeFree = engine.focus == SceneFocus.HOME && !introOn && !snapshot.state.isActiveCinematic
        if (!homeFree) { engine.homeZoom = 1f; engine.exploreYaw = 0f; engine.explorePitchDeg = 0f }
        zoomSpring.step(engine.homeZoom, dt, if (reduced) 16f else 9f)
        camZoom = zoomSpring.zoom
        val next = ExplorationPolicy.next(exploration, camZoom)
        if (next == ExplorationMode.HORIZON_ENTRY) { horizonPullMs = 0f; horizonPullFrom = camZoom }
        if (next != exploration) setExploration(next)
        if (exploration == ExplorationMode.ORBIT) { engine.exploreYaw = 0f; engine.explorePitchDeg = 0f }
        exploreMix = ExplorationPolicy.exploreAmount(camZoom)
        val k = 1f - exp(-dt * if (reduced) 14f else 6f)
        exploreYawS += (engine.exploreYaw - exploreYawS) * k
        explorePitchS += (engine.explorePitchDeg - explorePitchS) * k
    }

    /**
     * Hands the camera to the existing short intro dive, entered where its camera matches the one on
     * screen and cross-faded from it (no cut). Reduced motion: the gentle fade-and-iris instead.
     */
    /**
     * Crossing the horizon plays the question's passage: the pull was the approach, the wormhole
     * and the emergence follow (CinematicEvent.HorizonEntry), arriving on the home orbit.
     */
    private fun startHorizonPassage() {
        val dNow = cur.distance / camZoom
        engine.events += app.efai.domain.scene.CinematicEvent.HorizonEntry
        // Jump the smoothed orbit to the passage's distance and hold the on-screen distance with
        // the zoom, which then eases back to 1 while the tunnel covers the view.
        cur.distance = PASSAGE_DISTANCE
        handoffZoom0 = (PASSAGE_DISTANCE / dNow).coerceAtLeast(1f)
        camZoom = handoffZoom0
        handoffMs = 0f; horizonPullMs = -1f; inspecting = false
        horizonPassage = true; passageHide = 1f
        setExploration(ExplorationPolicy.afterHorizonEntry())
    }

    private fun startHorizonDive(reduced: Boolean) {
        val dist = cur.distance / camZoom
        if (reduced) {
            playing = IntroVariant.REDUCED; introClockMs = 0f; switchElapsedMs = -1f
        } else {
            switchFrom.phase = IntroPhase.EVENT_HORIZON; switchFrom.cameraActive = true
            switchFrom.distance = dist
            switchFrom.inclinationDeg = cur.inclinationDeg + ExplorationPolicy.elevationFor(camZoom) + explorePitchS * exploreMix
            switchFrom.azimuth = cur.azimuth + orbitAccum + exploreYawS * exploreMix
            switchFrom.lensStrength = cur.lensStrength * lensMul; switchFrom.diskEnergy = cur.diskEnergy
            switchFrom.streak = cur.streak; switchFrom.particleFlow = cur.particleFlow; switchFrom.vortex = 0f
            switchFrom.chroma = 0f; switchFrom.distortion = 0f; switchFrom.blackout = 0f; switchFrom.reveal = 1f
            switchFrom.fade = 1f; switchFrom.uiAlpha = 0f; switchFrom.exposure = cur.exposure; switchFrom.centerMix = 1f
            introClockMs = IntroSequence.shortStartFor(dist).toFloat()
            playing = IntroVariant.SHORT; switchElapsedMs = 0f
        }
        introDone = false; inspecting = false
        horizonDive = true; horizonPullMs = -1f
        // The dive owns the camera from here: no zoom or exploration orbit on top of it.
        zoomSpring.snap(1f); camZoom = 1f; exploreYawS = 0f; explorePitchS = 0f; lensMul = 1f; horizonEmphasis = 0f
        engine.homeZoom = 1f; engine.exploreYaw = 0f; engine.explorePitchDeg = 0f
    }

    private fun setExploration(m: ExplorationMode) {
        exploration = m
        engine.exploration = m
        val st = engine.mutableStatus.value
        if (st.exploration != m) engine.mutableStatus.value = st.copy(exploration = m)
    }

    /** Picks up a new planet list (only when it changed): orbits from seeds, sizes carried over by identity. */
    private fun syncPlanets() {
        val v = engine.planetsVersion
        if (v == planetsSeen) return
        planetsSeen = v
        val list = engine.planets
        val oldN = planetCount
        val oldSeeds = planetSeeds.copyOf(oldN)
        val oldR = planetR.copyOf(oldN)
        planetCount = min(list.size, PlanetOrbits.MAX_SHOWN)
        for (j in 0 until planetCount) {
            val p = list[j]
            planetSeeds[j] = p.seed
            planetOrbit[j] = PlanetOrbits.orbitFor(p.seed)
            planetTargetR[j] = p.radius
            val prev = oldSeeds.indexOf(p.seed)
            // An existing planet keeps its current size and grows from it; a new one emerges from nothing.
            planetR[j] = if (prev >= 0) oldR[prev] else 0f
            val (sat, value) = when (p.style) { 1 -> 0.28f to 0.95f; 2 -> 0.78f to 0.62f; else -> 0.5f to 0.85f }
            hsv(p.hue, sat, value, planetCol, j * 3)
            planetLook[j * 4] = p.surface.toFloat(); planetLook[j * 4 + 1] = p.atmosphere
            planetLook[j * 4 + 2] = p.glow; planetLook[j * 4 + 3] = if (p.rings) 1f else 0f
        }
        for (i in planetCount * PortalLayout.STRIDE until planetProj.size) planetProj[i] = 0f
    }

    private fun projectPlanets(aspect: Float, shadowR: Float, frameAz: Float, t: Float, reduced: Boolean) {
        syncPlanets()
        val g = 1f - exp(-frameDt * if (reduced) 8f else 1.8f)
        for (j in 0 until planetCount) {
            planetR[j] += (planetTargetR[j] - planetR[j]) * g
            PlanetOrbits.worldPos(planetOrbit[j]!!, planetSeeds[j], frameAz, t, bodyW)
            PortalLayout.projectSphere(camArr, FOV_TAN, aspect, shadowR, bodyW[0], bodyW[1], bodyW[2], planetR[j], planetProj, j * PortalLayout.STRIDE)
        }
        val prev = planetPub[planetPubIdx]
        var changed = engine.planetProjVersion == 0L
        if (!changed) for (j in planetProj.indices) if (abs(planetProj[j] - prev[j]) > 1e-4f) { changed = true; break }
        if (!changed) return
        planetPubIdx = 1 - planetPubIdx
        planetProj.copyInto(planetPub[planetPubIdx])
        engine.planetProj = planetPub[planetPubIdx]
        engine.planetProjVersion++
    }

    private fun hsv(h: Float, s: Float, v: Float, out: FloatArray, o: Int) {
        val hh = ((h % 1f) + 1f) % 1f * 6f
        val i = hh.toInt().coerceIn(0, 5)
        val f = hh - i
        val p = v * (1f - s); val q = v * (1f - s * f); val tt = v * (1f - s * (1f - f))
        val (r, g, b) = when (i) { 0 -> Triple(v, tt, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, tt); 3 -> Triple(p, q, v); 4 -> Triple(tt, p, v); else -> Triple(v, p, q) }
        out[o] = r; out[o + 1] = g; out[o + 2] = b
    }

    private fun publishBodies() {
        val prev = bodyPub[bodyPubIdx]
        var changed = false
        for (j in bodyProj.indices) if (abs(bodyProj[j] - prev[j]) > 1e-4f) { changed = true; break }
        if (!changed && engine.bodiesVersion != 0L) return
        bodyPubIdx = 1 - bodyPubIdx
        bodyProj.copyInto(bodyPub[bodyPubIdx])
        engine.bodies = bodyPub[bodyPubIdx]
        engine.bodiesVersion++
    }

    /**
     * A deleted conversation falls into the hole: it spirals in prograde, accelerating, is stretched
     * along its path by tidal forces as it nears the shadow, and fades into the photon ring, which
     * brightens softly once. Reduced motion: a short, straight fade toward the hole instead.
     */
    private fun fillInfalls(start: Int, aspect: Float, shadowR: Float, reduced: Boolean, nowMs: Long, uiAlpha: Float): Int {
        var n = start
        while (true) {
            val e = engine.consumed.poll() ?: break
            var slot = (0 until MAX_INFALLS).firstOrNull { infalls[it * 4] < 0f } ?: 0
            infalls[slot * 4] = (nowMs % 1_000_000L).toFloat(); infalls[slot * 4 + 1] = e[0]
            infalls[slot * 4 + 2] = e[1]; infalls[slot * 4 + 3] = 1f - e[2]
        }
        val dur = if (reduced) INFALL_REDUCED_MS else INFALL_MS
        val now = (nowMs % 1_000_000L).toFloat()
        for (s in 0 until MAX_INFALLS) {
            val st = infalls[s * 4]
            if (st < 0f) continue
            var age = now - st
            if (age < 0f) age += 1_000_000f
            val tt = age / dur
            if (tt >= 1f) { infalls[s * 4] = -1f; continue }
            if (tt > 0.86f && tt - (16f / dur) <= 0.86f) engine.ringBoostAtMs = nowMs
            if (n >= MAX_INSTANCES) continue
            val sx = infalls[s * 4 + 2]; val sy = infalls[s * 4 + 3]
            val p = infallPos(sx, sy, tt, aspect, reduced, tmpA)
            val q = infallPos(sx, sy, (tt + 0.01f).coerceAtMost(1f), aspect, reduced, tmpB)
            var vx = (q[0] - p[0]) * aspect; var vy = q[1] - p[1]
            val vl = sqrt(vx * vx + vy * vy).coerceAtLeast(1e-6f); vx /= vl; vy /= vl
            val ease = tt * tt
            val fadeIn = (tt / 0.08f).coerceIn(0f, 1f)
            val fadeOut = ((1f - tt) / 0.14f).coerceIn(0f, 1f)
            portalData[n * 4] = p[0]; portalData[n * 4 + 1] = p[1]
            portalData[n * 4 + 2] = max(shadowR * 0.18f, 0.03f * (1f - 0.65f * ease))
            portalData[n * 4 + 3] = fadeIn * fadeOut * uiAlpha
            val c = ScenePalettes.hsvLinear(infalls[s * 4 + 1], 0.55f, 1f)
            portalCols[n * 4] = c[0]; portalCols[n * 4 + 1] = c[1]; portalCols[n * 4 + 2] = c[2]; portalCols[n * 4 + 3] = s.toFloat()
            portalLight[n * 4] = vx; portalLight[n * 4 + 1] = vy
            portalLight[n * 4 + 2] = if (reduced) 1f else 1f + 7f * ease * ease // tidal stretch
            portalLight[n * 4 + 3] = 1f
            n++
        }
        return n
    }

    private val tmpA = FloatArray(2)
    private val tmpB = FloatArray(2)

    private fun infallPos(sx: Float, sy: Float, t: Float, aspect: Float, reduced: Boolean, out: FloatArray): FloatArray {
        val hx = centerX; val hy = centerY
        val rx = (sx - hx) * aspect; val ry = sy - hy
        if (reduced) {
            val k = 1f - t * t
            out[0] = hx + rx * k / aspect; out[1] = hy + ry * k
            return out
        }
        val e = t * t * (1.6f - 0.6f * t) // slow start, accelerating fall
        val r0 = sqrt(rx * rx + ry * ry)
        val r = r0 * (1f - e)
        // Prograde, like the disk; foreshortened vertically like the disk plane seen from orbit.
        val a = atan2(ry, rx) - 2.4f * PI.toFloat() * e
        out[0] = hx + cos(a) * r / aspect
        out[1] = hy + sin(a) * r * (0.35f + 0.65f * (1f - e))
        return out
    }

    private fun ringBoost(nowMs: Long): Float {
        val age = (nowMs - engine.ringBoostAtMs) / 1000f
        return if (engine.ringBoostAtMs == 0L || age > 2.5f) 0f else sin(age / 2.5f * PI.toFloat())
    }

    private fun drawAvatar(p: GlProgram, aspect: Float, pal: ScenePalettes.Disk, nowMs: Long, uiAlpha: Float) {
        val a = engine.appearance.avatar
        // Foreground parallax: the character is nearer than the hole, so tilting the phone (which
        // turns the observer around the hole) slides it a little against the hole and turns it.
        val avatarX = avatarX + (holeDx - tiltX * AVATAR_TILT_SHIFT) * avatarFollow
        val avatarY = avatarY + (holeDy - tiltY * AVATAR_TILT_SHIFT * 0.7f) * avatarFollow
        val halfH = avatarSize
        val halfW = avatarSize / aspect
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        p.use()
        p.v4("uRect", (avatarX - halfW) * 2f - 1f, (avatarY - halfH) * 2f - 1f, (avatarX + halfW) * 2f - 1f, (avatarY + halfH) * 2f - 1f)
        p.f("uTime", time)
        p.i("uFamily", a.family.ordinal); p.i("uMaterial", a.material.ordinal); p.i("uExpression", a.expression.ordinal)
        p.i("uAccessory", a.accessory.ordinal); p.i("uMotion", a.motion.ordinal)
        p.i("uMood", engine.mood.ordinal); p.f("uMoodTime", (nowMs - engine.moodChangedAtMs) / 1000f)
        p.v3("uBase", ScenePalettes.hsvLinear(a.hue, 0.55f, 0.9f))
        p.v3("uKeyCol", pal.hot[0] * 1.1f, pal.hot[1] * 1.0f, pal.hot[2] * 0.9f)
        p.v3("uRimCol", pal.cold[0] * 1.4f, pal.cold[1] * 1.4f, pal.cold[2] * 1.6f)
        var kx = (centerX + holeDx * avatarFollow - avatarX) * aspect; var ky = centerY + holeDy * avatarFollow - avatarY
        val kl = sqrt(kx * kx + ky * ky).coerceAtLeast(1e-4f); kx /= kl; ky /= kl
        p.v2("uKeyDir", kx, ky)
        p.f("uLdr", if (hdr) 0f else 1f); p.f("uExposure", cur.exposure)
        p.f("uAlpha", avatarAlpha * uiAlpha * (1f - cur.tunnelMix * 0.9f))
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /**
     * Renders the studio character into its own small depth-tested target, then composites it
     * (premultiplied) at the avatar's place in the scene target. Lit by the disk palette: warm key
     * from the black hole's direction, cold fill and rim, so it sits in the scene rather than on it.
     */
    private fun drawCharacter(scene: RenderTarget, aspect: Float, pal: ScenePalettes.Disk, nowMs: Long, uiAlpha: Float) {
        // Foreground parallax: the character is nearer than the hole, so tilting the phone (which
        // turns the observer around the hole) slides it a little against the hole and turns it.
        val avatarX = avatarX + (holeDx - tiltX * AVATAR_TILT_SHIFT) * avatarFollow
        val avatarY = avatarY + (holeDy - tiltY * AVATAR_TILT_SHIFT * 0.7f) * avatarFollow
        val halfH = avatarSize * (if (engine.focus == SceneFocus.AVATAR_EDITOR) 1.1f else 1.45f)
        val halfW = halfH / aspect
        val px = (halfH * 2f * scene.height).toInt().coerceIn(96, 512)
        if (!character.bindTarget(px, hdr)) { scene.bind(); return }

        val mood = engine.mood
        val moodAge = (nowMs - engine.moodChangedAtMs) / 1000f
        if (mood == AvatarMood.DELIGHT || mood == AvatarMood.NOTICE) { if (waveStartMs == 0L) waveStartMs = nowMs } else waveStartMs = 0L
        val waveAge = if (waveStartMs == 0L) 9f else (nowMs - waveStartMs) / 1000f
        val wave = if (waveAge < 1.6f) sin((waveAge / 1.6f) * PI.toFloat()) else 0f
        val energy = when (mood) { AvatarMood.ANSWERING, AvatarMood.PLAYING -> 1.6f; AvatarMood.THINKING -> 1.2f; AvatarMood.OFFLINE -> 0.4f; else -> 1f }
        val lean = if (mood == AvatarMood.THINKING) min(moodAge * 2f, 1f) else 0f
        character.pose(time, energy, wave, lean)

        val yaw = 0.3f * sin(time * 0.23f) + (if (mood == AvatarMood.LISTENING) -0.25f else 0f) + tiltX * 0.45f * avatarFollow
        val dist = 4.3f; val pitch = 0.1f
        val ex = dist * cos(pitch) * sin(yaw); val ey = 0.95f + dist * sin(pitch); val ez = dist * cos(pitch) * cos(yaw)
        Matrix.perspectiveM(chProj, 0, 32f, 1f, 0.1f, 40f)
        Matrix.setLookAtM(chView, 0, ex, ey, ez, 0f, 0.95f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(chViewProj, 0, chProj, 0, chView, 0)

        // Key light comes from the black hole's side of the screen.
        var kx = (centerX + holeDx * avatarFollow - avatarX) * aspect; var ky = centerY + holeDy * avatarFollow - avatarY
        val kl = sqrt(kx * kx + ky * ky).coerceAtLeast(1e-4f); kx /= kl; ky /= kl
        fun light(i: Int, x: Float, y: Float, z: Float, c: FloatArray, k: Float) {
            val l = sqrt(x * x + y * y + z * z)
            chLightDirs[i * 3] = x / l; chLightDirs[i * 3 + 1] = y / l; chLightDirs[i * 3 + 2] = z / l
            chLightCols[i * 3] = c[0] * k; chLightCols[i * 3 + 1] = c[1] * k; chLightCols[i * 3 + 2] = c[2] * k
        }
        val boost = 1f + 0.35f * ringBoost(nowMs)
        light(0, kx * 0.9f + ex * 0.1f, ky * 0.9f + 0.45f, 0.7f, pal.hot, 3.0f * boost)
        light(1, -kx, 0.3f, 0.6f, pal.cold, 0.9f)
        light(2, -kx * 0.3f, 0.5f, -1f, pal.cold, 2.6f)
        val sky = floatArrayOf(pal.cold[0] * 0.3f + 0.05f, pal.cold[1] * 0.3f + 0.05f, pal.cold[2] * 0.3f + 0.07f)
        val gnd = floatArrayOf(pal.warm[0] * 0.12f, pal.warm[1] * 0.12f, pal.warm[2] * 0.12f)
        val grey = if (mood == AvatarMood.OFFLINE || mood == AvatarMood.ERROR) 0.7f else 1f

        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        character.drawPbr(
            chViewProj, floatArrayOf(ex, ey, ez), chLightDirs, chLightCols, sky, gnd,
            if (hdr) CharacterDrawer.OUT_LINEAR else CharacterDrawer.OUT_LDR, cur.exposure, floatArrayOf(grey, grey, grey * 1.05f),
        )
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1)

        scene.bind()
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        character.composite(
            (avatarX - halfW) * 2f - 1f, (avatarY - halfH) * 2f - 1f, (avatarX + halfW) * 2f - 1f, (avatarY + halfH) * 2f - 1f,
            avatarAlpha * uiAlpha * (1f - cur.tunnelMix * 0.9f),
        )
        GLES30.glBindVertexArray(emptyVao)
    }

    private fun bindTex(tex: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
    }

    private fun capture(cb: (Bitmap?) -> Unit) {
        val bitmap = try {
            val buf = ByteBuffer.allocateDirect(surfaceW * surfaceH * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, surfaceW, surfaceH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            val raw = Bitmap.createBitmap(surfaceW, surfaceH, Bitmap.Config.ARGB_8888)
            buf.rewind(); raw.copyPixelsFromBuffer(buf)
            val m = android.graphics.Matrix().apply { preScale(1f, -1f) }
            Bitmap.createBitmap(raw, 0, 0, surfaceW, surfaceH, m, false).also { raw.recycle() }
        } catch (e: Throwable) { Log.w("EfAiScene", "capture failed", e); null }
        mainHandler.post { cb(bitmap) }
    }

    private fun publishStatus(nowMs: Long, q: QualitySettings) {
        fpsFrames++
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = nowMs
        val elapsed = nowMs - fpsWindowStartMs
        val tierChanged = q.tier != lastPublishedTier
        val st = engine.mutableStatus.value
        val stateChanged = st.state != snapshot.effectiveState || st.recovering != snapshot.recovering || !st.running
        if (elapsed >= 1000 || tierChanged || stateChanged) {
            val fps = if (elapsed > 0) fpsFrames * 1000f / elapsed else st.averageFps
            engine.mutableStatus.value = st.copy(
                running = true, state = snapshot.effectiveState, effectiveTier = q.tier,
                averageFps = if (elapsed >= 1000) fps else st.averageFps, recovering = snapshot.recovering, fallback = false,
            )
            if (elapsed >= 1000) { fpsFrames = 0; fpsWindowStartMs = nowMs }
            if (tierChanged) { lastPublishedTier = q.tier }
        }
        onFrameBudgetChanged(frameCap(q, nowMs))
    }

    /** Frame-rate cap for the pacer: tier cap, lower while reading content or idle, zero when covered. */
    private fun frameCap(q: QualitySettings, nowMs: Long): Int {
        val active = snapshot.state.isActiveCinematic || !introDone
        return when {
            engine.focus == SceneFocus.COVERED -> 0
            // Inspecting the hole: tier cap while the user interacts, calmer once they stop.
            inspecting -> if (nowMs - engine.lastInteractionMs > INSPECT_IDLE_MS) min(q.maxFps, 30) else q.maxFps
            // The ~3 s launch intro aims for 60 fps (or the tier's higher cap) even on tiers that idle
            // at 30, unless the device is hot or saving battery; it then hands back to the tier cap.
            !introDone && !engine.batterySaver && engine.thermalStatus < 2 -> max(q.maxFps, 60)
            snapshot.reducedMotion -> 15
            active -> q.maxFps
            engine.focus == SceneFocus.CONTENT -> min(q.maxFps, 30)
            nowMs - engine.lastInteractionMs > IDLE_AFTER_MS -> min(q.maxFps, 30)
            else -> q.maxFps
        }
    }

    companion object {
        /** tan(half vertical field of view). */
        const val FOV_TAN = 0.5f
        /** 7 section bodies + up to 8 conversation planets + 4 infalls (shader arrays hold 24). */
        const val MAX_INSTANCES = 24
        /** The pull toward the horizon before the dive: accelerating in, ring and lensing intensifying. */
        const val HORIZON_PULL_MS = 900f
        /** Zoom at the end of the pull (camera at ≈ 5.2, where the short dive picks it up). */
        const val HORIZON_PULL_ZOOM = 5f
        /** Hand-off from the horizon pull to the wormhole (the tunnel is opaque after ~420 ms). */
        const val HANDOFF_MS = 600f
        /** Orbit distance the wormhole passage is framed at (SceneDirector's transit distance). */
        const val PASSAGE_DISTANCE = 9.5f
        const val MAX_INFALLS = 4
        const val INFALL_MS = 2600f
        const val INFALL_REDUCED_MS = 700f
        const val LOOK_HOLD_MS = 6000L
        const val FREEZE_TIME = 40f
        const val FREEZE_DISK_TIME = 25f
        private val GIANT_COLOR = floatArrayOf(0.62f, 0.42f, 0.26f)
        private val MOON_COLOR = floatArrayOf(0.42f, 0.44f, 0.5f)
        private const val DISK_NOISE_W = 1024
        private const val DISK_NOISE_H = 2048
        private const val DISK_NOISE_LEVELS = 12
        const val IDLE_AFTER_MS = 20_000L
        const val INSPECT_IDLE_MS = 4_000L
        const val INSPECT_RESUME_MS = 8_000L
        const val TILT_YAW = 0.12f
        const val TILT_PITCH_DEG = 4f
        /** Viewport shift of the character at full phone tilt (foreground parallax). */
        const val AVATAR_TILT_SHIFT = 0.04f
        /** Only genuinely hot plasma blooms; lower values haze the shadow (seen on the emulator). */
        const val BLOOM_THRESHOLD = 2.2f
        private const val WORK_SAMPLE_EVERY = 20
        const val BLOOM_AMOUNT = 0.28f
    }
}
