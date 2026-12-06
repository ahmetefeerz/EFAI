package app.efai.core.scene.character

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.view.Choreographer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.efai.core.scene.DeviceSignals
import app.efai.domain.character.CharacterMeshBuilder
import app.efai.domain.character.CharacterModel
import app.efai.domain.character.CharacterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Handle the studio uses to drive the viewport (camera reset, thumbnails). */
@Stable
class CharacterViewportState {
    internal var view: CharacterGlView? = null
    fun resetCamera() { view?.renderer?.resetCamera(); view?.wake() }
    /** Accessible alternative to the drag gesture. */
    fun rotateBy(radians: Float) { view?.renderer?.let { it.yaw += radians }; view?.wake() }
    /** Renders the current frame into a bitmap (delivered on the main thread). */
    fun capture(cb: (Bitmap) -> Unit) { view?.let { it.renderer.capture(cb); it.wake() } }
}

/**
 * GLSurfaceView paced by Choreographer: 30 fps while the idle animation runs, full rate while the
 * user is touching it, and no frames at all when motion is reduced and nothing changes.
 */
@SuppressLint("ViewConstructor")
internal class CharacterGlView(context: Context) : GLSurfaceView(context) {
    val renderer = CharacterRenderer()
    private var running = false
    private var last = 0L
    @Volatile var interactingUntil = 0L
    @Volatile private var dirty = true

    private val pacer = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!running) return
            val interacting = System.nanoTime() < interactingUntil
            val interval = if (interacting) 0L else 33_000_000L
            if ((renderer.animate || interacting || dirty) && now - last >= interval) {
                last = now; dirty = false; requestRender()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 8)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun wake() { dirty = true; interactingUntil = System.nanoTime() + 300_000_000L }

    fun start() {
        if (running) return
        running = true; onResume(); dirty = true
        Choreographer.getInstance().postFrameCallback(pacer)
    }

    fun stop() {
        if (!running) return
        running = false
        Choreographer.getInstance().removeFrameCallback(pacer)
        onPause()
    }
}

/**
 * Interactive 3D view of [spec]: drag to orbit, pinch to zoom, double-tap to reset. The mesh is
 * rebuilt off the main thread whenever the spec changes. Returns false via [onUnsupported] on
 * devices without GLES 3 (the studio then shows a notice instead of a broken view).
 */
@Composable
fun CharacterViewport(
    spec: CharacterSpec,
    animate: Boolean,
    state: CharacterViewportState,
    modifier: Modifier = Modifier,
    onModel: (CharacterModel) -> Unit = {},
    onUnsupported: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val gles3 = remember { DeviceSignals.supportsGles3(context) }
    if (!gles3) { onUnsupported(); return }
    val view = remember { CharacterGlView(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, view) {
        state.view = view
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> view.start()
                Lifecycle.Event.ON_PAUSE -> view.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.start()
        onDispose { lifecycle.removeObserver(obs); view.stop(); if (state.view === view) state.view = null }
    }
    LaunchedEffect(spec) {
        val model = withContext(Dispatchers.Default) { CharacterMeshBuilder.build(spec) }
        view.renderer.setModel(model)
        view.renderer.light = spec.light
        view.wake()
        onModel(model)
    }
    LaunchedEffect(animate) { view.renderer.animate = animate; view.wake() }
    Box(modifier) {
        AndroidView({ view }, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val r = view.renderer
                        r.yaw -= pan.x * 0.008f
                        r.pitch = (r.pitch + pan.y * 0.006f).coerceIn(-0.25f, 1.1f)
                        r.distance = (r.distance / zoom).coerceIn(1.4f, 7f)
                        view.wake()
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { state.resetCamera() }) },
        )
    }
}
