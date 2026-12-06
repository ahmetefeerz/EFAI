package app.efai.domain.character

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** glTF-style metallic/roughness material. [emissive] > 0 makes the base colour glow. */
data class PbrMaterial(val name: String, val color: Long, val metallic: Float, val roughness: Float, val emissive: Float = 0f) {
    val r get() = ((color shr 16) and 0xFF) / 255f
    val g get() = ((color shr 8) and 0xFF) / 255f
    val b get() = (color and 0xFF) / 255f
}

/** Indexed triangle geometry in a node's local space (Y up, metres, +Z forward). */
class Geometry(val positions: FloatArray, val normals: FloatArray, val indices: IntArray) {
    val vertexCount get() = positions.size / 3
    val triangleCount get() = indices.size / 3
    fun min(axis: Int): Float { var m = Float.MAX_VALUE; var i = axis; while (i < positions.size) { if (positions[i] < m) m = positions[i]; i += 3 }; return m }
    fun max(axis: Int): Float { var m = -Float.MAX_VALUE; var i = axis; while (i < positions.size) { if (positions[i] > m) m = positions[i]; i += 3 }; return m }
}

class Primitive(val geometry: Geometry, val material: Int)

/**
 * One joint of the character. [translation] is relative to the parent; geometry is built around
 * the joint's pivot, so rotating a node (shoulder, elbow, hip…) animates everything below it.
 */
class Node(val name: String, val parent: Int, val translation: FloatArray, val primitives: List<Primitive>)

class CharacterModel(val nodes: List<Node>, val materials: List<PbrMaterial>) {
    val triangleCount get() = nodes.sumOf { n -> n.primitives.sumOf { it.geometry.triangleCount } }
    val vertexCount get() = nodes.sumOf { n -> n.primitives.sumOf { it.geometry.vertexCount } }
    fun indexOf(name: String) = nodes.indexOfFirst { it.name == name }

    /** World-space position of a node's pivot (bind pose). */
    fun worldPivot(i: Int): FloatArray {
        val out = FloatArray(3); var n = i
        while (n >= 0) { val t = nodes[n].translation; out[0] += t[0]; out[1] += t[1]; out[2] += t[2]; n = nodes[n].parent }
        return out
    }
}

/** Accumulates triangles for one material in one node. */
private class GeoBuilder {
    private var p = FloatArray(1024); private var n = FloatArray(1024); private var ps = 0
    private var idx = IntArray(2048); private var isz = 0
    val empty get() = isz == 0

    private fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float) {
        if (ps + 3 > p.size) { p = p.copyOf(p.size * 2); n = n.copyOf(n.size * 2) }
        val l = sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 1e-8f } ?: 1f
        p[ps] = x; p[ps + 1] = y; p[ps + 2] = z
        n[ps] = nx / l; n[ps + 1] = ny / l; n[ps + 2] = nz / l
        ps += 3
    }

    private fun tri(a: Int, b: Int, c: Int) {
        if (isz + 3 > idx.size) idx = idx.copyOf(idx.size * 2)
        idx[isz] = a; idx[isz + 1] = b; idx[isz + 2] = c; isz += 3
    }

    /** Builds a (segU+1)×(segV+1) grid from [f] (u,v in 0..1 → position + normal), CCW outward. */
    private inline fun grid(segU: Int, segV: Int, f: (Float, Float, FloatArray) -> Unit) {
        val base = ps / 3
        val o = FloatArray(6)
        for (i in 0..segU) for (j in 0..segV) {
            f(i / segU.toFloat(), j / segV.toFloat(), o)
            vertex(o[0], o[1], o[2], o[3], o[4], o[5])
        }
        val row = segV + 1
        for (i in 0 until segU) for (j in 0 until segV) {
            val a = base + i * row + j; val b = a + 1; val c = a + row; val d = c + 1
            tri(a, b, c); tri(c, b, d)
        }
    }

    /**
     * Superellipsoid: e1 shapes the vertical profile, e2 the horizontal one. (1,1) sphere,
     * (0.2..0.4) rounded box, (0.2, 1) rounded cylinder. [tilt] pitches it about X (radians).
     */
    fun superEllipsoid(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, e1: Float = 1f, e2: Float = 1f, segU: Int = 20, segV: Int = 12, tilt: Float = 0f) {
        val ct = cos(tilt); val st = sin(tilt)
        grid(segU, segV) { u, v, o ->
            val lon = (-PI + u * 2 * PI).toFloat()
            val lat = (-PI / 2 + v * PI).toFloat()
            val x = rx * sp(cos(lat), e1) * sp(cos(lon), e2)
            val y = ry * sp(sin(lat), e1)
            val z = rz * sp(cos(lat), e1) * sp(sin(lon), e2)
            var nx = sp(cos(lat), 2 - e1) * sp(cos(lon), 2 - e2) / rx
            var ny = sp(sin(lat), 2 - e1) / ry
            var nz = sp(cos(lat), 2 - e1) * sp(sin(lon), 2 - e2) / rz
            if (abs(nx) + abs(ny) + abs(nz) < 1e-6f) { nx = 0f; ny = sign(sin(lat)); nz = 0f }
            o[0] = cx + x; o[1] = cy + y * ct - z * st; o[2] = cz + y * st + z * ct
            o[3] = nx; o[4] = ny * ct - nz * st; o[5] = ny * st + nz * ct
        }
    }

    /** Part of a sphere: longitude [lon0, lon1] around +Z = 0, latitude [lat0, lat1] (radians). */
    fun sphereSegment(cx: Float, cy: Float, cz: Float, r: Float, lon0: Float, lon1: Float, lat0: Float, lat1: Float, segU: Int = 18, segV: Int = 10, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f) {
        grid(segU, segV) { u, v, o ->
            val lon = lon0 + (lon1 - lon0) * u
            val lat = lat0 + (lat1 - lat0) * v
            // lon measured from +Z towards +X; written so the grid winds CCW seen from outside.
            val dx = cos(lat) * sin(-lon); val dy = sin(lat); val dz = cos(lat) * cos(-lon)
            o[0] = cx + r * sx * dx; o[1] = cy + r * sy * dy; o[2] = cz + r * sz * dz
            o[3] = dx / sx; o[4] = dy / sy; o[5] = dz / sz
        }
    }

    /** Torus around the Y axis (ring in the XZ plane), or around Z when [facing] is true. */
    fun torus(cx: Float, cy: Float, cz: Float, ringR: Float, tubeR: Float, segU: Int = 24, segV: Int = 8, facing: Boolean = false) {
        grid(segU, segV) { u, v, o ->
            val a = (u * 2 * PI).toFloat(); val b = (v * 2 * PI).toFloat()
            val nx = cos(b) * cos(a); val ny = sin(b); val nz = cos(b) * sin(a)
            val x = (ringR + tubeR * cos(b)) * cos(a); val y = tubeR * sin(b); val z = (ringR + tubeR * cos(b)) * sin(a)
            if (!facing) { o[0] = cx + x; o[1] = cy + y; o[2] = cz + z; o[3] = nx; o[4] = ny; o[5] = nz }
            else { o[0] = cx + x; o[1] = cy + z; o[2] = cz - y; o[3] = nx; o[4] = nz; o[5] = -ny }
        }
    }

    fun build() = Geometry(p.copyOf(ps), n.copyOf(ps), idx.copyOf(isz))

    private fun sp(x: Float, e: Float): Float = sign(x) * abs(x).pow(e)
}

/** Builds a rigged, PBR-materialled 3D model from a [CharacterSpec]. Pure Kotlin, deterministic. */
object CharacterMeshBuilder {
    const val M_SUIT = 0; const val M_ACCENT = 1; const val M_TRIM = 2; const val M_VISOR = 3
    const val M_GLOVE = 4; const val M_BOOT = 5; const val M_LIGHT = 6; const val M_SHELL = 7

    fun materials(s: CharacterSpec): List<PbrMaterial> {
        val m = s.material
        val robot = s.type == CharacterType.ROBOT
        return listOf(
            PbrMaterial("suit", s.primary, m.metallic, m.roughness),
            PbrMaterial("accent", s.secondary, m.metallic * 0.6f, (m.roughness * 0.8f).coerceAtLeast(0.2f)),
            PbrMaterial("trim", 0xFF3A3F52, 0.85f, 0.35f),
            PbrMaterial("visor", s.visor, if (robot) 0.2f else 0.95f, if (robot) 0.3f else 0.06f, if (robot) 2.2f else 0f),
            PbrMaterial("gloves", s.gloveColor, if (s.gloves == GloveStyle.ARMORED) 0.55f else 0.08f, if (s.gloves == GloveStyle.ARMORED) 0.38f else 0.72f),
            PbrMaterial("boots", s.bootColor, if (s.boots == BootStyle.MAGNETIC) 0.6f else 0.15f, if (s.boots == BootStyle.MAGNETIC) 0.35f else 0.62f),
            PbrMaterial("light", if (robot) s.visor else s.secondary, 0f, 0.5f, 2.5f),
            PbrMaterial("helmet", s.primary, if (robot) m.metallic else 0.05f, if (robot) m.roughness else minOf(m.roughness, 0.3f)),
        )
    }

    fun build(s: CharacterSpec): CharacterModel {
        val nodes = ArrayList<Node>()
        val robot = s.type == CharacterType.ROBOT
        val k = when (s.suit) { SuitStyle.SLEEK -> 0.88f; SuitStyle.CLASSIC -> 1f; SuitStyle.HEAVY -> 1.14f }
        val seg = if (robot) 16 else 20

        fun node(name: String, parent: Int, x: Float, y: Float, z: Float, parts: (Array<GeoBuilder>) -> Unit): Int {
            val b = Array(8) { GeoBuilder() }
            parts(b)
            val prims = b.indices.filter { !b[it].empty }.map { Primitive(b[it].build(), it) }
            nodes += Node(name, parent, floatArrayOf(x, y, z), prims)
            return nodes.size - 1
        }

        val root = node("root", -1, 0f, 0f, 0f) { }
        val pelvis = node("pelvis", root, 0f, 0.98f, 0f) { b ->
            b[M_SUIT].superEllipsoid(0f, 0f, 0f, 0.17f * k, 0.11f, 0.12f * k, 0.5f, 0.6f, seg, 10)
            b[M_TRIM].superEllipsoid(0f, 0.07f, 0f, 0.185f * k, 0.035f, 0.135f * k, 0.3f, 0.6f, seg, 6)
            if (Accessory.TOOL_BELT in s.accessories) {
                b[M_ACCENT].superEllipsoid(0.15f * k, 0.05f, 0.08f, 0.04f, 0.045f, 0.03f, 0.3f, 0.3f, 10, 6)
                b[M_ACCENT].superEllipsoid(-0.15f * k, 0.05f, 0.08f, 0.04f, 0.045f, 0.03f, 0.3f, 0.3f, 10, 6)
                b[M_TRIM].superEllipsoid(0f, 0.04f, -0.13f * k, 0.06f, 0.04f, 0.03f, 0.3f, 0.3f, 10, 6)
            }
        }
        val torso = node("torso", pelvis, 0f, 0.1f, 0f) { b ->
            val e = if (robot) 0.3f else 0.45f
            b[M_SUIT].superEllipsoid(0f, 0.22f, 0f, 0.215f * k, 0.25f, 0.145f * k, e, 0.55f, seg + 4, 14)
            b[M_ACCENT].superEllipsoid(0f, 0.28f, 0.125f * k, 0.13f * k, 0.11f, 0.04f, 0.3f, 0.35f, 14, 8)
            b[M_TRIM].superEllipsoid(0f, 0.13f, 0.14f * k, 0.07f, 0.045f, 0.03f, 0.25f, 0.3f, 10, 6)
            // Two status buttons on the chest box.
            b[M_LIGHT].superEllipsoid(-0.03f, 0.135f, 0.172f * k, 0.012f, 0.012f, 0.008f, 1f, 1f, 8, 6)
            b[M_LIGHT].superEllipsoid(0.03f, 0.135f, 0.172f * k, 0.012f, 0.012f, 0.008f, 1f, 1f, 8, 6)
            if (Accessory.CHEST_LIGHTS in s.accessories) {
                for (i in -1..1) b[M_LIGHT].superEllipsoid(i * 0.045f, 0.33f, 0.168f * k, 0.014f, 0.014f, 0.01f, 1f, 1f, 8, 6)
            }
            if (robot) b[M_TRIM].superEllipsoid(0f, 0.47f, 0f, 0.06f, 0.06f, 0.06f, 0.2f, 1f, 12, 6)
        }
        node("head", torso, 0f, 0.5f, 0f) { b ->
            if (!robot) {
                b[M_TRIM].torus(0f, -0.06f, 0f, 0.125f, 0.025f)
                when (s.helmet) {
                    HelmetStyle.DOME -> {
                        b[M_SHELL].superEllipsoid(0f, 0.09f, 0f, 0.19f, 0.19f, 0.19f, 1f, 1f, 28, 18)
                        b[M_VISOR].sphereSegment(0f, 0.09f, 0.004f, 0.193f, -1.0f, 1.0f, -0.55f, 0.75f, 20, 12)
                    }
                    HelmetStyle.VISOR_BAND -> {
                        b[M_SHELL].superEllipsoid(0f, 0.09f, 0f, 0.19f, 0.2f, 0.19f, 1f, 1f, 28, 18)
                        b[M_VISOR].sphereSegment(0f, 0.09f, 0.004f, 0.193f, -1.35f, 1.35f, -0.18f, 0.32f, 24, 6)
                        b[M_ACCENT].torus(0f, 0.25f, 0f, 0.1f, 0.012f, 20, 6)
                    }
                    HelmetStyle.ANGULAR -> {
                        b[M_SHELL].superEllipsoid(0f, 0.09f, -0.01f, 0.18f, 0.19f, 0.19f, 0.45f, 0.5f, 24, 16)
                        b[M_VISOR].superEllipsoid(0f, 0.1f, 0.15f, 0.135f, 0.09f, 0.055f, 0.35f, 0.4f, 16, 10)
                        b[M_ACCENT].superEllipsoid(0f, 0.27f, 0f, 0.03f, 0.03f, 0.15f, 0.3f, 0.3f, 8, 6)
                    }
                }
            } else {
                val e = when (s.helmet) { HelmetStyle.DOME -> 0.6f; HelmetStyle.VISOR_BAND -> 0.35f; HelmetStyle.ANGULAR -> 0.18f }
                b[M_SHELL].superEllipsoid(0f, 0.08f, 0f, 0.15f, 0.13f, 0.14f, e, e, 20, 12)
                val wide = if (s.helmet == HelmetStyle.VISOR_BAND) 0.13f else 0.1f
                b[M_VISOR].superEllipsoid(0f, 0.1f, 0.13f, wide, 0.03f, 0.02f, 0.3f, 0.3f, 12, 6)
                b[M_TRIM].superEllipsoid(0.16f, 0.08f, 0f, 0.025f, 0.05f, 0.05f, 0.2f, 1f, 12, 6)
                b[M_TRIM].superEllipsoid(-0.16f, 0.08f, 0f, 0.025f, 0.05f, 0.05f, 0.2f, 1f, 12, 6)
            }
            if (Accessory.ANTENNA in s.accessories) {
                b[M_TRIM].superEllipsoid(-0.11f, 0.33f, -0.04f, 0.008f, 0.1f, 0.008f, 0.2f, 1f, 8, 4)
                b[M_LIGHT].superEllipsoid(-0.11f, 0.44f, -0.04f, 0.022f, 0.022f, 0.022f, 1f, 1f, 10, 8)
            }
        }
        node("backpack", torso, 0f, 0.24f, -0.17f * k) { b ->
            if (s.backpack == BackpackStyle.NONE) return@node
            b[M_SUIT].superEllipsoid(0f, 0f, -0.03f, 0.18f * k, 0.21f, 0.07f, 0.35f, 0.35f, 16, 10)
            when (s.backpack) {
                BackpackStyle.OXYGEN_TWIN -> for (x in floatArrayOf(-0.09f, 0.09f)) {
                    b[M_ACCENT].superEllipsoid(x * k, 0f, -0.12f, 0.06f, 0.2f, 0.06f, 0.2f, 1f, 16, 8)
                    b[M_TRIM].superEllipsoid(x * k, 0.22f, -0.12f, 0.025f, 0.025f, 0.025f, 0.3f, 1f, 10, 6)
                }
                BackpackStyle.JETPACK -> for (x in floatArrayOf(-0.1f, 0.1f)) {
                    b[M_ACCENT].superEllipsoid(x * k, 0.02f, -0.11f, 0.055f, 0.17f, 0.055f, 0.25f, 1f, 16, 8)
                    b[M_TRIM].superEllipsoid(x * k, -0.21f, -0.11f, 0.05f, 0.05f, 0.05f, 0.6f, 1f, 14, 8)
                    b[M_LIGHT].torus(x * k, -0.26f, -0.11f, 0.035f, 0.01f, 16, 6)
                }
                BackpackStyle.SCIENCE -> {
                    b[M_ACCENT].superEllipsoid(0.13f * k, -0.05f, -0.09f, 0.06f, 0.12f, 0.05f, 0.3f, 0.3f, 12, 8)
                    b[M_TRIM].superEllipsoid(-0.1f, 0.25f, -0.06f, 0.008f, 0.08f, 0.008f, 0.2f, 1f, 8, 4)
                    b[M_TRIM].sphereSegment(-0.1f, 0.34f, -0.06f, 0.06f, -3.14f, 3.14f, 0.3f, 1.57f, 16, 5)
                    b[M_LIGHT].superEllipsoid(0.13f * k, 0.02f, -0.035f, 0.02f, 0.012f, 0.01f, 1f, 1f, 8, 6)
                }
                BackpackStyle.NONE -> Unit
            }
        }
        for (side in intArrayOf(1, -1)) {
            val sx = side.toFloat()
            val nm = if (side > 0) "L" else "R"
            val arm = node("arm$nm", torso, sx * 0.265f * k, 0.4f, 0f) { b ->
                val pad = if (s.suit == SuitStyle.HEAVY) 1.25f else 1f
                b[M_ACCENT].superEllipsoid(sx * 0.02f, 0f, 0f, 0.085f * pad, 0.065f * pad, 0.085f * pad, 0.6f, 1f, 16, 8)
                b[M_SUIT].superEllipsoid(0f, -0.15f, 0f, 0.064f * k, 0.165f, 0.064f * k, 0.8f, 1f, seg, 10)
                if (robot) b[M_TRIM].superEllipsoid(0f, -0.31f, 0f, 0.055f, 0.055f, 0.055f, 1f, 1f, 14, 8)
                if (side > 0 && Accessory.MISSION_PATCH in s.accessories)
                    b[M_LIGHT].superEllipsoid(sx * 0.062f * k, -0.09f, 0f, 0.008f, 0.035f, 0.035f, 1f, 1f, 12, 8)
                if (side < 0 && Accessory.SHOULDER_LAMP in s.accessories) {
                    b[M_TRIM].superEllipsoid(sx * 0.02f, 0.07f, 0.04f, 0.03f, 0.03f, 0.045f, 0.2f, 1f, 12, 6, tilt = 1.5708f)
                    b[M_LIGHT].superEllipsoid(sx * 0.02f, 0.07f, 0.09f, 0.022f, 0.022f, 0.008f, 1f, 1f, 10, 6)
                }
            }
            val fore = node("forearm$nm", arm, 0f, -0.31f, 0f) { b ->
                b[M_SUIT].superEllipsoid(0f, -0.13f, 0f, 0.057f * k, 0.15f, 0.057f * k, 0.8f, 1f, seg, 10)
                b[M_TRIM].torus(0f, -0.25f, 0f, 0.056f * k, 0.017f, 18, 6)
                if (!robot) b[M_ACCENT].superEllipsoid(0f, -0.12f, 0.05f * k, 0.03f, 0.04f, 0.015f, 0.3f, 0.3f, 8, 6)
            }
            node("glove$nm", fore, 0f, -0.28f, 0f) { b ->
                if (s.gloves == GloveStyle.ARMORED) {
                    b[M_GLOVE].superEllipsoid(0f, -0.06f, 0.005f, 0.062f, 0.075f, 0.05f, 0.45f, 0.6f, 14, 8)
                    b[M_TRIM].superEllipsoid(0f, -0.04f, 0.045f, 0.05f, 0.03f, 0.012f, 0.3f, 0.3f, 8, 6)
                } else {
                    b[M_GLOVE].superEllipsoid(0f, -0.06f, 0.005f, 0.052f, 0.07f, 0.042f, 0.7f, 0.8f, 14, 8)
                }
                b[M_GLOVE].superEllipsoid(-sx * 0.045f, -0.04f, 0.03f, 0.018f, 0.035f, 0.018f, 0.8f, 1f, 8, 6)
            }
            val leg = node("leg$nm", pelvis, sx * 0.1f * k, -0.06f, 0f) { b ->
                b[M_SUIT].superEllipsoid(0f, -0.2f, 0f, 0.085f * k, 0.22f, 0.085f * k, 0.8f, 1f, seg, 10)
            }
            val shin = node("shin$nm", leg, 0f, -0.43f, 0f) { b ->
                b[if (robot) M_TRIM else M_ACCENT].superEllipsoid(0f, 0f, 0.055f, 0.06f, 0.06f, 0.04f, 0.6f, 1f, 12, 8)
                b[M_SUIT].superEllipsoid(0f, -0.18f, 0f, 0.075f * k, 0.2f, 0.075f * k, 0.8f, 1f, seg, 10)
            }
            node("boot$nm", shin, 0f, -0.4f, 0f) { b ->
                b[M_BOOT].superEllipsoid(0f, -0.025f, 0.035f, 0.072f * k, 0.065f, 0.12f, 0.4f, 0.7f, 16, 10)
                if (s.boots == BootStyle.MAGNETIC) {
                    b[M_TRIM].superEllipsoid(0f, -0.08f, 0.035f, 0.078f * k, 0.018f, 0.125f, 0.25f, 0.5f, 14, 6)
                    b[M_LIGHT].superEllipsoid(0f, -0.06f, 0.155f, 0.04f, 0.008f, 0.006f, 1f, 1f, 8, 6)
                }
            }
        }
        return CharacterModel(nodes, materials(s))
    }
}
