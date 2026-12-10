package app.efai.core.scene

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.efai.domain.scene.PortalLayout
import kotlin.math.min

/**
 * Full-screen black-hole scene. Rendering starts on RESUMED and stops on PAUSE, so nothing is drawn
 * in the background or with the screen off. If GLES3 is unavailable or the renderer reports a fatal
 * failure, a static Compose composition with the same silhouette is shown instead; chat is
 * unaffected either way because no app state lives in the renderer.
 */
@Composable
fun BlackHoleScene(engine: SceneEngine, modifier: Modifier = Modifier, forceFallback: Boolean = false) {
    val context = LocalContext.current
    val gles3 = remember { DeviceSignals.supportsGles3(context) }
    val status by engine.status.collectAsStateWithLifecycle()
    if (!gles3 || forceFallback || status.fallback) {
        StaticSceneFallback(modifier)
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember { SceneView(context, engine) }
    DisposableEffect(lifecycle, view) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.start()
                Lifecycle.Event.ON_PAUSE -> view.stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.start()
        val detach = DeviceSignals.attach(context, engine)
        onDispose {
            lifecycle.removeObserver(observer)
            view.stop()
            detach()
        }
    }
    LaunchedEffect(status.running) { view.nudge() }
    AndroidView(factory = { view }, modifier = modifier.fillMaxSize())
}

/** Low-cost 2D composition: dark shadow, lensed ring and disk band. Used when 3D is unavailable. */
@Composable
fun StaticSceneFallback(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF02030A), Color(0xFF070B1C), Color(0xFF02030A))))
        val c = Offset(size.width * PortalLayout.CENTER_X, size.height * PortalLayout.CENTER_Y)
        val r = min(size.width, size.height) * 0.13f
        // Stars (deterministic).
        var s = 0x2545F491L
        repeat(140) {
            s = s * 6364136223846793005L + 1442695040888963407L
            val x = ((s ushr 33) % 10000) / 10000f * size.width
            s = s * 6364136223846793005L + 1442695040888963407L
            val y = ((s ushr 33) % 10000) / 10000f * size.height
            val a = 0.2f + ((s ushr 20) % 100) / 160f
            drawCircle(Color.White.copy(alpha = a), radius = 1.2f, center = Offset(x, y))
        }
        // Disk band seen almost edge-on.
        rotate(-6f, c) {
            scale(1f, 0.18f, c) {
                drawCircle(
                    Brush.radialGradient(
                        0.0f to Color(0x00FFFFFF), 0.34f to Color(0xFFFFE7C2), 0.5f to Color(0xCCFF8A3D),
                        0.75f to Color(0x669A3A88), 1f to Color(0x00203A66), center = c, radius = r * 4.2f,
                    ),
                    radius = r * 4.2f, center = c,
                )
            }
        }
        // Lensed arc over the top + photon ring.
        drawCircle(
            Brush.radialGradient(
                0.0f to Color.Transparent, 0.78f to Color.Transparent, 0.86f to Color(0xFFFFD9A0),
                0.95f to Color(0x55FF7A30), 1f to Color.Transparent, center = c, radius = r * 1.55f,
            ),
            radius = r * 1.55f, center = c,
        )
        drawCircle(Color.Black, radius = r * 1.18f, center = c)
        // Photon ring: a faint hairline at the shadow edge, as in the 3D scene (not a bright outline).
        drawCircle(Color(0x40FFF1D6), radius = r * 1.185f, center = c, style = Stroke(width = r * 0.012f))
        // The home planets at their rest positions (same projection the 3D scene uses).
        val bodies = PortalLayout.restProjection(size.width / size.height)
        for (i in 0 until PortalLayout.count) {
            val o = i * PortalLayout.STRIDE
            if (bodies[o + PortalLayout.VIS] < 0.5f) continue
            val portal = PortalLayout.bodies[i].portal ?: continue
            val col = ScenePalettes.portal(portal)
            val pc = Offset(bodies[o + PortalLayout.X] * size.width, bodies[o + PortalLayout.Y] * size.height)
            val pr = bodies[o + PortalLayout.R] * size.height
            val base = Color(col[0].coerceIn(0f, 1f), col[1].coerceIn(0f, 1f), col[2].coerceIn(0f, 1f))
            drawCircle(Brush.radialGradient(listOf(base, base.copy(alpha = 0.35f), Color.Transparent), center = pc - Offset(pr * 0.3f, pr * 0.3f), radius = pr * 1.6f), radius = pr, center = pc)
        }
    }
}
