package app.efai.domain.character

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes a [CharacterModel] as a glTF 2.0 binary (.glb): node hierarchy with translations,
 * one mesh per node (one primitive per material), metallic-roughness PBR materials, POSITION +
 * NORMAL + 16/32-bit indices. Opens in Blender, three.js, Windows 3D Viewer, model-viewer, etc.
 */
object GlbWriter {
    private const val FLOAT = 5126
    private const val USHORT = 5123
    private const val UINT = 5125
    private const val ARRAY_BUFFER = 34962
    private const val ELEMENT_ARRAY_BUFFER = 34963

    fun write(model: CharacterModel, name: String = "EfAi character"): ByteArray {
        val bin = ByteArrayOutputStream()
        val views = ArrayList<JsonObject>()
        val accessors = ArrayList<JsonObject>()

        fun align() { while (bin.size() % 4 != 0) bin.write(0) }
        fun view(bytes: ByteArray, target: Int): Int {
            align()
            val offset = bin.size()
            bin.write(bytes)
            views += buildJsonObject { put("buffer", 0); put("byteOffset", offset); put("byteLength", bytes.size); put("target", target) }
            return views.size - 1
        }
        fun floats(a: FloatArray) = ByteBuffer.allocate(a.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(a) }.array()

        val meshes = ArrayList<JsonObject>()
        val nodeMesh = IntArray(model.nodes.size) { -1 }
        model.nodes.forEachIndexed { ni, node ->
            if (node.primitives.isEmpty()) return@forEachIndexed
            val prims = buildJsonArray {
                for (p in node.primitives) {
                    val g = p.geometry
                    val pv = view(floats(g.positions), ARRAY_BUFFER)
                    accessors += buildJsonObject {
                        put("bufferView", pv); put("componentType", FLOAT); put("count", g.vertexCount); put("type", "VEC3")
                        putJsonArray("min") { for (a in 0..2) add(JsonPrimitive(g.min(a))) }
                        putJsonArray("max") { for (a in 0..2) add(JsonPrimitive(g.max(a))) }
                    }
                    val posAcc = accessors.size - 1
                    val nv = view(floats(g.normals), ARRAY_BUFFER)
                    accessors += buildJsonObject { put("bufferView", nv); put("componentType", FLOAT); put("count", g.vertexCount); put("type", "VEC3") }
                    val nrmAcc = accessors.size - 1
                    val small = g.vertexCount <= 65535
                    val ib = if (small) {
                        ByteBuffer.allocate(g.indices.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { g.indices.forEach { putShort(it.toShort()) } }.array()
                    } else {
                        ByteBuffer.allocate(g.indices.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { g.indices.forEach { putInt(it) } }.array()
                    }
                    val iv = view(ib, ELEMENT_ARRAY_BUFFER)
                    accessors += buildJsonObject { put("bufferView", iv); put("componentType", if (small) USHORT else UINT); put("count", g.indices.size); put("type", "SCALAR") }
                    add(buildJsonObject {
                        putJsonObject("attributes") { put("POSITION", posAcc); put("NORMAL", nrmAcc) }
                        put("indices", accessors.size - 1)
                        put("material", p.material)
                        put("mode", 4)
                    })
                }
            }
            meshes += buildJsonObject { put("name", node.name); put("primitives", prims) }
            nodeMesh[ni] = meshes.size - 1
        }
        align()

        val nodes = buildJsonArray {
            model.nodes.forEachIndexed { i, n ->
                add(buildJsonObject {
                    put("name", n.name)
                    if (n.translation.any { it != 0f }) putJsonArray("translation") { n.translation.forEach { add(JsonPrimitive(it)) } }
                    if (nodeMesh[i] >= 0) put("mesh", nodeMesh[i])
                    val kids = model.nodes.indices.filter { model.nodes[it].parent == i }
                    if (kids.isNotEmpty()) putJsonArray("children") { kids.forEach { add(JsonPrimitive(it)) } }
                })
            }
        }
        val materials = buildJsonArray {
            for (m in model.materials) add(buildJsonObject {
                put("name", m.name)
                putJsonObject("pbrMetallicRoughness") {
                    putJsonArray("baseColorFactor") { add(JsonPrimitive(lin(m.r))); add(JsonPrimitive(lin(m.g))); add(JsonPrimitive(lin(m.b))); add(JsonPrimitive(1f)) }
                    put("metallicFactor", m.metallic)
                    put("roughnessFactor", m.roughness)
                }
                if (m.emissive > 0f) putJsonArray("emissiveFactor") { add(JsonPrimitive(lin(m.r))); add(JsonPrimitive(lin(m.g))); add(JsonPrimitive(lin(m.b))) }
                if (m.name == "visor") put("doubleSided", true)
            })
        }
        val roots = model.nodes.indices.filter { model.nodes[it].parent < 0 }
        val json = buildJsonObject {
            putJsonObject("asset") { put("version", "2.0"); put("generator", "EfAi Character Studio") }
            put("scene", 0)
            putJsonArray("scenes") { add(buildJsonObject { put("name", name); putJsonArray("nodes") { roots.forEach { add(JsonPrimitive(it)) } } }) }
            put("nodes", nodes)
            put("meshes", JsonArray(meshes))
            put("materials", materials)
            put("accessors", JsonArray(accessors))
            put("bufferViews", JsonArray(views))
            putJsonArray("buffers") { add(buildJsonObject { put("byteLength", bin.size()) }) }
        }.toString().toByteArray(Charsets.UTF_8)

        val jsonPadded = json.copyOf((json.size + 3) / 4 * 4).also { for (i in json.size until it.size) it[i] = ' '.code.toByte() }
        val binBytes = bin.toByteArray()
        val total = 12 + 8 + jsonPadded.size + 8 + binBytes.size
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67) // "glTF"
            putInt(2)
            putInt(total)
            putInt(jsonPadded.size); putInt(0x4E4F534A) // "JSON"
            put(jsonPadded)
            putInt(binBytes.size); putInt(0x004E4942) // "BIN\0"
            put(binBytes)
        }.array()
    }

    /** sRGB → linear, since glTF colour factors are linear. */
    private fun lin(c: Float): Float = if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
}
