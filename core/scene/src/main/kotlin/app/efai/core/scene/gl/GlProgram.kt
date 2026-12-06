package app.efai.core.scene.gl

import android.content.res.AssetManager
import android.opengl.GLES30
import android.util.Log

class ShaderException(message: String) : Exception(message)

/** A linked GLES program with a uniform-location cache (lookups never allocate after warm-up). */
class GlProgram(val id: Int) {
    private val locations = HashMap<String, Int>()

    fun loc(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }

    fun use() = GLES30.glUseProgram(id)

    fun f(name: String, v: Float) { val l = loc(name); if (l >= 0) GLES30.glUniform1f(l, v) }
    fun i(name: String, v: Int) { val l = loc(name); if (l >= 0) GLES30.glUniform1i(l, v) }
    fun v2(name: String, x: Float, y: Float) { val l = loc(name); if (l >= 0) GLES30.glUniform2f(l, x, y) }
    fun v3(name: String, x: Float, y: Float, z: Float) { val l = loc(name); if (l >= 0) GLES30.glUniform3f(l, x, y, z) }
    fun v3(name: String, a: FloatArray) { val l = loc(name); if (l >= 0) GLES30.glUniform3f(l, a[0], a[1], a[2]) }
    fun v4(name: String, x: Float, y: Float, z: Float, w: Float) { val l = loc(name); if (l >= 0) GLES30.glUniform4f(l, x, y, z, w) }
    fun v4Array(name: String, data: FloatArray, count: Int) { val l = loc(name); if (l >= 0) GLES30.glUniform4fv(l, count, data, 0) }
    fun mat4(name: String, m: FloatArray) { val l = loc(name); if (l >= 0) GLES30.glUniformMatrix4fv(l, 1, false, m, 0) }

    fun release() = GLES30.glDeleteProgram(id)
}

/**
 * Loads GLSL from assets, injects the version line, per-tier defines and the shared helpers, and
 * compiles. Compilation happens on the GL thread only, never on the UI thread.
 */
class ShaderLibrary(private val assets: AssetManager) {
    private val sources = HashMap<String, String>()

    private fun source(name: String): String = sources.getOrPut(name) {
        assets.open("shaders/$name").bufferedReader().use { it.readText() }
    }

    fun build(vertex: String, fragment: String, defines: Map<String, Int> = emptyMap()): GlProgram {
        val vs = compile(GLES30.GL_VERTEX_SHADER, assemble(source(vertex), defines, includeCommon = false), vertex)
        val fs = try {
            compile(GLES30.GL_FRAGMENT_SHADER, assemble(source(fragment), defines, includeCommon = true), fragment)
        } catch (e: ShaderException) { GLES30.glDeleteShader(vs); throw e }
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw ShaderException("Link failed ($vertex + $fragment): $log")
        }
        return GlProgram(program)
    }

    private fun assemble(src: String, defines: Map<String, Int>, includeCommon: Boolean): String {
        if (src.trimStart().startsWith("#version")) return src
        val sb = StringBuilder("#version 300 es\n")
        for ((k, v) in defines) sb.append("#define ").append(k).append(' ').append(v).append('\n')
        if (includeCommon) sb.append("precision highp float;\n").append(source("common.glsl")).append('\n')
        sb.append(src)
        return sb.toString()
    }

    private fun compile(type: Int, src: String, name: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            Log.e("EfAiScene", "Shader compile failed: $name\n$log")
            throw ShaderException("Compile failed ($name): $log")
        }
        return shader
    }
}
