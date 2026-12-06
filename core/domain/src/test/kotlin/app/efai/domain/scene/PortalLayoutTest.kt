package app.efai.domain.scene

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PortalLayoutTest {
    private val aspect = 1080f / 2340f
    private val shadowR = 0.11f

    private fun project(yaw: Float = 0f, pitch: Float = 0f): FloatArray {
        val cam = PortalLayout.homeCamera()
        PortalLayout.applyLook(cam, yaw, pitch)
        val out = FloatArray(PortalLayout.count * PortalLayout.STRIDE)
        PortalLayout.project(cam, 0.5f, aspect, shadowR, 0f, 0f, out)
        return out
    }
    private fun vis(out: FloatArray, i: Int) = out[i * PortalLayout.STRIDE + PortalLayout.VIS]
    private fun x(out: FloatArray, i: Int) = out[i * PortalLayout.STRIDE + PortalLayout.X]

    @Test fun allSectionPlanetsAreOnScreenAtRestAndSpreadOut() {
        val out = project()
        val xs = Portal.entries.map { p ->
            val i = PortalLayout.indexOf(p)
            assertTrue(vis(out, i) > 0.9f, "$p should be visible, was ${vis(out, i)}")
            x(out, i)
        }.sorted()
        for (k in 1 until xs.size) assertTrue(xs[k] - xs[k - 1] > 0.02f, "planets overlap: $xs")
    }

    @Test fun decorativeBodiesNeedTheUserToTurn() {
        val rest = project()
        val giant = PortalLayout.bodies.indexOfFirst { it.portal == null && it.radius > 3f }
        val moon = PortalLayout.bodies.indexOfFirst { it.portal == null && it.radius < 3f }
        assertEquals(0f, vis(rest, giant))
        assertEquals(0f, vis(rest, moon))
        // Turning to face them brings them into view.
        assertTrue((0 until 72).any { s -> vis(project(yaw = -s * PI.toFloat() / 36f), moon) > 0.5f })
        assertTrue((0 until 72).any { s -> vis(project(yaw = s * PI.toFloat() / 36f), giant) > 0.5f })
    }

    @Test fun bodiesBehindTheCameraAreNeverVisible() {
        val back = project(yaw = PI.toFloat())
        for (i in 0 until PortalLayout.count) {
            val z = back[i * PortalLayout.STRIDE + PortalLayout.DEPTH]
            if (z < 0.6f) assertEquals(0f, vis(back, i), "body $i is behind the camera")
        }
        // The two far giants beyond the hole are now behind the observer.
        assertEquals(0f, vis(back, PortalLayout.indexOf(Portal.CREATE)))
        assertEquals(0f, vis(back, PortalLayout.indexOf(Portal.PLAY)))
    }
}
