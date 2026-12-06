package app.efai.domain.character

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CharacterTest {

    private fun spec(seed: Long) = CharacterGenerator.random(seed, "id$seed", "C$seed")

    @Test
    fun generatorIsDeterministicAndVaried() {
        assertEquals(spec(9), spec(9))
        val many = (1L..40L).map { spec(it) }
        assertTrue(many.map { it.type }.toSet().size == 2, "both archetypes appear")
        assertTrue(many.map { it.helmet }.toSet().size == 3)
        assertTrue(many.map { it.primary }.toSet().size >= 5)
        assertNotEquals(spec(1), spec(2))
        assertTrue(many.none { it.primary == it.secondary })
    }

    @Test
    fun specSurvivesJson() {
        val s = spec(5).copy(accessories = setOf(Accessory.ANTENNA, Accessory.TOOL_BELT))
        val json = Json.encodeToString(CharacterSpec.serializer(), s)
        assertEquals(s, Json.decodeFromString(CharacterSpec.serializer(), json))
    }

    @Test
    fun meshesAreValidRealGeometryForEveryOption() {
        val variants = buildList {
            for (t in CharacterType.entries) for (h in HelmetStyle.entries) for (bp in BackpackStyle.entries) for (st in SuitStyle.entries)
                add(CharacterSpec("x", "x", type = t, helmet = h, backpack = bp, suit = st, gloves = GloveStyle.ARMORED, boots = BootStyle.MAGNETIC, accessories = Accessory.entries.toSet()))
        }
        for (s in variants) {
            val m = CharacterMeshBuilder.build(s)
            assertTrue(m.triangleCount in 5_000..40_000, "triangles ${m.triangleCount} for $s")
            for (n in m.nodes) for (p in n.primitives) {
                val g = p.geometry
                assertTrue(g.vertexCount < 65_535)
                assertTrue(g.indices.all { it in 0 until g.vertexCount })
                assertTrue(g.positions.none { it.isNaN() } && g.normals.none { it.isNaN() })
                for (i in 0 until g.vertexCount) {
                    val l = sqrt(g.normals[i * 3] * g.normals[i * 3] + g.normals[i * 3 + 1] * g.normals[i * 3 + 1] + g.normals[i * 3 + 2] * g.normals[i * 3 + 2])
                    assertTrue(abs(l - 1f) < 1e-3f, "unit normals")
                }
                assertTrue(p.material in m.materials.indices)
            }
        }
    }

    @Test
    fun theFigureStandsOnTheGroundAtHumanHeight() {
        val m = CharacterMeshBuilder.build(spec(3))
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        m.nodes.forEachIndexed { i, n ->
            val w = m.worldPivot(i)
            for (p in n.primitives) { minY = minOf(minY, w[1] + p.geometry.min(1)); maxY = maxOf(maxY, w[1] + p.geometry.max(1)) }
        }
        assertTrue(abs(minY) < 0.04f, "feet at y=$minY")
        assertTrue(maxY in 1.7f..2.3f, "top at y=$maxY")
        // A real rig: limbs are separate joints with parents.
        for (j in listOf("armL", "forearmL", "gloveL", "legR", "shinR", "bootR", "head", "backpack")) assertTrue(m.indexOf(j) > 0, j)
    }

    @Test
    fun glbIsAWellFormedGltf2Binary() {
        val model = CharacterMeshBuilder.build(spec(7))
        val glb = GlbWriter.write(model, "Test")
        val bb = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, bb.int)
        assertEquals(2, bb.int)
        assertEquals(glb.size, bb.int)
        val jsonLen = bb.int
        assertEquals(0x4E4F534A, bb.int)
        assertEquals(0, jsonLen % 4)
        val jsonBytes = ByteArray(jsonLen).also { bb.get(it) }
        val binLen = bb.int
        assertEquals(0x004E4942, bb.int)
        assertEquals(0, binLen % 4)
        assertEquals(glb.size, 12 + 8 + jsonLen + 8 + binLen)

        val root = Json.parseToJsonElement(jsonBytes.decodeToString().trimEnd()).jsonObject
        assertEquals("2.0", root["asset"]!!.jsonObject["version"]!!.jsonPrimitive.content)
        assertEquals(binLen, root["buffers"]!!.jsonArray[0].jsonObject["byteLength"]!!.jsonPrimitive.int)
        val prims = model.nodes.sumOf { it.primitives.size }
        assertEquals(prims * 3, root["accessors"]!!.jsonArray.size)
        assertEquals(model.nodes.size, root["nodes"]!!.jsonArray.size)
        assertEquals(model.materials.size, root["materials"]!!.jsonArray.size)
        for (v in root["bufferViews"]!!.jsonArray) {
            val o = v.jsonObject
            val off = o["byteOffset"]!!.jsonPrimitive.int; val len = o["byteLength"]!!.jsonPrimitive.int
            assertEquals(0, off % 4)
            assertTrue(off + len <= binLen)
        }
        assertTrue(glb.size < 3_000_000, "GLB ${glb.size} bytes")
    }
}
