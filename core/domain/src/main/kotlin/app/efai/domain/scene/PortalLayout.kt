package app.efai.domain.scene

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The five areas of the universe, shown as portals orbiting the black hole. */
enum class Portal { TALK, EXPLORE, CREATE, PLAY, MY_UNIVERSE }

/** Screen placement of one portal. Coordinates are normalised to the scene viewport (0..1). */
data class PortalPlacement(
    val portal: Portal,
    val x: Float,
    val y: Float,
    /** 1 = nearest the viewer (bottom of the ellipse), 0 = farthest. */
    val depth: Float,
    val scale: Float,
)

/**
 * Single source of truth for where portals sit. The renderer draws planets at these positions and
 * the Compose overlay places accessible touch targets at the very same positions, so the 3D scene
 * never has to report per-frame positions back to the UI.
 */
object PortalLayout {
    /** Where the black hole's centre sits in the viewport (above centre to leave room for the composer). */
    const val CENTER_X = 0.5f
    const val CENTER_Y = 0.40f
    private const val RADIUS_X = 0.40f
    private const val RADIUS_Y = 0.12f

    fun place(rotation: Float, out: MutableList<PortalPlacement> = ArrayList(5)): List<PortalPlacement> {
        out.clear()
        val portals = Portal.entries
        for (i in portals.indices) {
            // Angle PI/2 = front (bottom of the ellipse in screen space).
            val a = rotation + (PI / 2).toFloat() + i * (2f * PI.toFloat() / portals.size)
            val depth = (sin(a) + 1f) * 0.5f
            out += PortalPlacement(
                portal = portals[i],
                x = CENTER_X + cos(a) * RADIUS_X,
                y = CENTER_Y + 0.17f + sin(a) * RADIUS_Y,
                depth = depth,
                scale = 0.62f + 0.38f * depth,
            )
        }
        return out
    }

    /** Rotation that brings [portal] to the front. */
    fun rotationFor(portal: Portal): Float = -portal.ordinal * (2f * PI.toFloat() / Portal.entries.size)
}
