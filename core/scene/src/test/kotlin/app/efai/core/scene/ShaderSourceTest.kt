package app.efai.core.scene

import java.io.File
import org.junit.Test
import org.junit.Assert.assertTrue

/**
 * Cheap static checks on the GLSL sources. A duplicate function (for example a helper that also
 * lives in common.glsl, which GlProgram prepends to every fragment shader) fails to compile on the
 * device and drops the app to the 2D fallback scene, so catch it on the JVM.
 */
class ShaderSourceTest {
    private val dir = File("src/main/assets/shaders")
    private val fn = Regex("""(?m)^\s*(?:float|int|bool|void|vec[234]|mat[234])\s+(\w+)\s*\(([^)]*)\)\s*\{""")

    private fun signatures(src: String) = fn.findAll(src).map { m ->
        val types = m.groupValues[2].split(',').map { it.trim().split(Regex("\\s+")).dropLast(1).joinToString(" ") }
        m.groupValues[1] + types
    }.toList()

    @Test
    fun noFunctionIsDefinedTwice() {
        val common = File(dir, "common.glsl").readText()
        val frags = dir.listFiles { f -> f.extension == "frag" }!!.toList()
        assertTrue("no shaders found in $dir", frags.isNotEmpty())
        for (f in frags) {
            val all = signatures(common) + signatures(f.readText())
            val dupes = all.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            assertTrue("${f.name}: defined twice (with common.glsl): $dupes", dupes.isEmpty())
        }
    }

    @Test
    fun everyUniformIsDeclaredOnce() {
        val u = Regex("""(?m)^\s*uniform\s+(?:(?:lowp|mediump|highp)\s+)?\w+\s+(\w+)""")
        dir.listFiles { f -> f.extension == "frag" || f.extension == "vert" }!!.forEach { f ->
            val names = u.findAll(f.readText()).map { it.groupValues[1] }.toList()
            val dupes = names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            assertTrue("${f.name}: uniform declared twice: $dupes", dupes.isEmpty())
        }
    }
}
