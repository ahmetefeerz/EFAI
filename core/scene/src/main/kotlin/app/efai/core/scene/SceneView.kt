package app.efai.core.scene

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.Choreographer
import android.view.MotionEvent
import app.efai.domain.scene.SceneFocus

/**
 * GLSurfaceView in RENDERMODE_WHEN_DIRTY driven by a Choreographer pacer: we only request a frame
 * when the current cap (set by the renderer from tier/focus/idle/reduced-motion) says one is due.
 * A cap of 0 stops requesting frames entirely (scene covered or paused) — no idle GPU work.
 */
@SuppressLint("ViewConstructor")
internal class SceneView(context: Context, private val engine: SceneEngine) : GLSurfaceView(context) {

    @Volatile private var fpsCap = 30
    private val tilt = MotionTilt(context, engine)
    private var lastRequestNs = 0L
    private var running = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            // A cap of 0 is only valid while covered. The renderer can't lift it itself (it isn't
            // drawing), so once focus leaves COVERED we restart at a safe cap until it reports again.
            val cap = fpsCap.let { if (it == 0 && engine.focus != SceneFocus.COVERED) 30.also { c -> fpsCap = c } else it }
            if (cap > 0) {
                // 0.5 ms slack so a 60 Hz cap on a 60 Hz display doesn't drop every other vsync.
                val minInterval = 1_000_000_000L / cap - 500_000L
                if (frameTimeNanos - lastRequestNs >= minInterval) {
                    lastRequestNs = frameTimeNanos
                    requestRender()
                }
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(BlackHoleRenderer(engine, context.assets) { cap -> fpsCap = cap })
        renderMode = RENDERMODE_WHEN_DIRTY
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        engine.onMotionAllowedChanged = { post { tilt.setActive(running && engine.motionAllowed) } }
    }

    fun start() {
        if (running) return
        running = true
        onResume()
        engine.resume()
        fpsCap = 30
        requestRender()
        Choreographer.getInstance().postFrameCallback(frameCallback)
        tilt.setActive(engine.motionAllowed)
    }

    fun stop() {
        if (!running) return
        running = false
        tilt.setActive(false)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        engine.pause()
        onPause()
        engine.mutableStatus.value = engine.mutableStatus.value.copy(running = false)
    }

    /** Developer-only experiment: shrink the GL surface; the display compositor upscales it. */
    private val surfaceScaleExp = when {
        !android.util.Log.isLoggable("EfAiPerf", android.util.Log.DEBUG) -> 1f
        android.util.Log.isLoggable("EfAiSurf50", android.util.Log.DEBUG) -> 0.5f
        android.util.Log.isLoggable("EfAiSurf72", android.util.Log.DEBUG) -> 0.72f
        else -> 1f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (surfaceScaleExp < 1f && w > 0 && h > 0) holder.setFixedSize((w * surfaceScaleExp).toInt(), (h * surfaceScaleExp).toInt())
    }

    /** Wakes the pacer immediately after a cap of 0 (e.g. focus returned from COVERED). */
    fun nudge() { if (running) requestRender() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = false
}
