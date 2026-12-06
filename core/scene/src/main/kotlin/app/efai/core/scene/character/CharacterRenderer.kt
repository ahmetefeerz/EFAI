package app.efai.core.scene.character

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.efai.domain.character.CharacterModel
import app.efai.domain.character.LightPreset
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time renderer for the character studio: GLES 3.0, metallic-roughness PBR (GGX), three
 * lights (key, fill, rim) plus a hemisphere ambient, ACES tone mapping, a planar projected shadow
 * on a ground disc (stencilled so overlaps don't double-darken), orbit camera and a subtle idle
 * animation driven through the model's joints.
 */
class CharacterRenderer : GLSurfaceView.Renderer {
    // Camera, written from the UI thread.
    @Volatile var yaw = 0.45f
    @Volatile var pitch = 0.12f
    @Volatile var distance = 4.0f
    @Volatile var animate = true
    @Volatile var light = LightPreset.STUDIO

    private val drawer = CharacterDrawer()

    private var shadow = 0
    private var ground = 0
    private var backdrop = 0
    private var groundVbo = 0
    private var groundCount = 0
    private var width = 1
    private var height = 1
    private val startNs = System.nanoTime()
    private var captureCb: ((Bitmap) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    private val proj = FloatArray(16); private val view = FloatArray(16); private val viewProj = FloatArray(16)
    private val tmp = FloatArray(16); private val tmp2 = FloatArray(16)
    private val shadowMat = FloatArray(16)
    private val lightDirs = FloatArray(9); private val lightCols = FloatArray(9)

    fun setModel(m: CharacterModel) = drawer.setModel(m)
    fun capture(cb: (Bitmap) -> Unit) { synchronized(this) { captureCb = cb } }
    fun resetCamera() { yaw = 0.45f; pitch = 0.12f; distance = 4.0f }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        drawer.onContextCreated(); shadow = program(VS, FS_SHADOW); ground = program(VS_GROUND, FS_GROUND); backdrop = program(VS_BG, FS_BG)
        // Ground disc as a triangle fan turned into triangles.
        val seg = 64
        val v = FloatArray((seg) * 9)
        for (i in 0 until seg) {
            val a0 = i * 2 * Math.PI / seg; val a1 = (i + 1) * 2 * Math.PI / seg
            val r = 1.7f
            floatArrayOf(0f, 0f, 0f, (r * cos(a1)).toFloat(), 0f, (r * sin(a1)).toFloat(), (r * cos(a0)).toFloat(), 0f, (r * sin(a0)).toFloat()).copyInto(v, i * 9)
        }
        groundVbo = buffer(GLES30.GL_ARRAY_BUFFER, v)
        groundCount = seg * 3
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h
        GLES30.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        drawer.sync()
        val t = if (animate) (System.nanoTime() - startNs) / 1e9f else 0f
        setupLights()

        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClearStencil(0)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT or GLES30.GL_STENCIL_BUFFER_BIT)

        // Backdrop gradient.
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisableVertexAttribArray(0); GLES30.glDisableVertexAttribArray(1)
        GLES30.glUseProgram(backdrop)
        val (top, bottom, glow) = backdropColors()
        u3(backdrop, "uTop", top); u3(backdrop, "uBottom", bottom); u3(backdrop, "uGlow", glow)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

        // Camera.
        val aspect = width / height.toFloat()
        Matrix.perspectiveM(proj, 0, 32f, aspect, 0.1f, 40f)
        val target = floatArrayOf(0f, 0.97f, 0f)
        val ex = target[0] + distance * cos(pitch) * sin(yaw)
        val ey = target[1] + distance * sin(pitch)
        val ez = target[2] + distance * cos(pitch) * cos(yaw)
        Matrix.setLookAtM(view, 0, ex, ey, ez, target[0], target[1], target[2], 0f, 1f, 0f)
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)

        if (drawer.hasModel) drawer.pose(t)

        // Ground disc.
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(ground)
        Matrix.setIdentityM(tmp, 0)
        mat(ground, "uModel", tmp); mat(ground, "uViewProj", viewProj)
        u3(ground, "uTint", glow)
        drawPositions(groundVbo, groundCount)

        // Planar shadow, stencilled so each pixel darkens once.
        if (drawer.hasModel) {
            GLES30.glEnable(GLES30.GL_STENCIL_TEST)
            GLES30.glStencilFunc(GLES30.GL_EQUAL, 0, 0xFF)
            GLES30.glStencilOp(GLES30.GL_KEEP, GLES30.GL_KEEP, GLES30.GL_INCR)
            GLES30.glUseProgram(shadow)
            mat(shadow, "uViewProj", viewProj)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(shadow, "uAlpha"), 0.55f)
            shadowMatrix(lightDirs[0], lightDirs[1], lightDirs[2])
            drawer.drawGeometry(shadow, shadowMat)
            GLES30.glDisable(GLES30.GL_STENCIL_TEST)
        }
        GLES30.glDisable(GLES30.GL_BLEND)

        // Character.
        if (drawer.hasModel) {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            val (sky, gnd) = ambient()
            drawer.drawPbr(viewProj, floatArrayOf(ex, ey, ez), lightDirs, lightCols, sky, gnd)
        }

        synchronized(this) { captureCb?.let { cb -> captureCb = null; readPixels(cb) } }
    }

    private fun setupLights() {
        fun set(i: Int, x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
            val l = kotlin.math.sqrt(x * x + y * y + z * z)
            lightDirs[i * 3] = x / l; lightDirs[i * 3 + 1] = y / l; lightDirs[i * 3 + 2] = z / l
            lightCols[i * 3] = r; lightCols[i * 3 + 1] = g; lightCols[i * 3 + 2] = b
        }
        when (light) {
            LightPreset.STUDIO -> { set(0, 0.6f, 1.0f, 0.8f, 3.2f, 3.0f, 2.8f); set(1, -0.9f, 0.4f, 0.6f, 0.9f, 1.0f, 1.2f); set(2, -0.2f, 0.6f, -1.0f, 2.2f, 2.2f, 2.4f) }
            LightPreset.DISK_GLOW -> { set(0, 0.8f, 0.5f, 0.6f, 3.6f, 2.3f, 1.2f); set(1, -0.8f, 0.2f, 0.7f, 0.6f, 0.5f, 1.2f); set(2, 0.0f, 0.4f, -1.0f, 2.0f, 1.2f, 2.6f) }
            LightPreset.COLD_SPACE -> { set(0, -0.5f, 1.0f, 0.7f, 2.2f, 2.6f, 3.4f); set(1, 0.9f, 0.3f, 0.5f, 0.4f, 0.5f, 0.8f); set(2, 0.3f, 0.5f, -1.0f, 1.6f, 2.2f, 3.0f) }
            LightPreset.SUNRISE -> { set(0, 0.9f, 0.35f, 0.5f, 3.6f, 2.6f, 1.6f); set(1, -0.8f, 0.5f, 0.5f, 0.7f, 0.8f, 1.1f); set(2, -0.4f, 0.3f, -1.0f, 2.6f, 1.8f, 1.2f) }
        }
    }

    private fun backdropColors(): Triple<FloatArray, FloatArray, FloatArray> = when (light) {
        LightPreset.STUDIO -> Triple(floatArrayOf(0.05f, 0.06f, 0.11f), floatArrayOf(0.01f, 0.012f, 0.03f), floatArrayOf(0.55f, 0.5f, 0.45f))
        LightPreset.DISK_GLOW -> Triple(floatArrayOf(0.08f, 0.04f, 0.06f), floatArrayOf(0.01f, 0.005f, 0.02f), floatArrayOf(0.95f, 0.55f, 0.25f))
        LightPreset.COLD_SPACE -> Triple(floatArrayOf(0.02f, 0.05f, 0.1f), floatArrayOf(0.0f, 0.01f, 0.03f), floatArrayOf(0.35f, 0.55f, 0.8f))
        LightPreset.SUNRISE -> Triple(floatArrayOf(0.12f, 0.07f, 0.06f), floatArrayOf(0.02f, 0.015f, 0.03f), floatArrayOf(1.0f, 0.7f, 0.4f))
    }

    private fun ambient(): Pair<FloatArray, FloatArray> = when (light) {
        LightPreset.STUDIO -> floatArrayOf(0.32f, 0.34f, 0.42f) to floatArrayOf(0.09f, 0.08f, 0.08f)
        LightPreset.DISK_GLOW -> floatArrayOf(0.3f, 0.22f, 0.3f) to floatArrayOf(0.16f, 0.08f, 0.04f)
        LightPreset.COLD_SPACE -> floatArrayOf(0.2f, 0.28f, 0.42f) to floatArrayOf(0.03f, 0.05f, 0.08f)
        LightPreset.SUNRISE -> floatArrayOf(0.4f, 0.32f, 0.3f) to floatArrayOf(0.14f, 0.09f, 0.06f)
    }

    /** Projects onto the plane y = 0.002 along the key light (planar shadow matrix, column-major). */
    private fun shadowMatrix(lx: Float, ly: Float, lz: Float) {
        val px = 0f; val py = 1f; val pz = 0f; val pw = -0.002f
        val d = px * lx + py * ly + pz * lz // light is directional (w = 0)
        val l = floatArrayOf(lx, ly, lz, 0f); val p = floatArrayOf(px, py, pz, pw)
        for (c in 0..3) for (r in 0..3) shadowMat[c * 4 + r] = (if (r == c) d else 0f) - l[r] * p[c]
    }

    private fun readPixels(cb: (Bitmap) -> Unit) {
        val buf = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(buf)
        val flipped = android.graphics.Matrix().apply { preScale(1f, -1f) }
        val out = Bitmap.createBitmap(bmp, 0, 0, width, height, flipped, false)
        bmp.recycle()
        main.post { cb(out) }
    }

    private fun drawPositions(vbo: Int, count: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, count)
    }

    private fun mat(prog: Int, name: String, m: FloatArray) = GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(prog, name), 1, false, m, 0)
    private fun u3(prog: Int, name: String, v: FloatArray) = GLES30.glUniform3f(GLES30.glGetUniformLocation(prog, name), v[0], v[1], v[2])

    private fun buffer(target: Int, data: FloatArray): Int {
        val id = IntArray(1); GLES30.glGenBuffers(1, id, 0)
        val fb: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(data)
        fb.position(0)
        GLES30.glBindBuffer(target, id[0]); GLES30.glBufferData(target, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
        return id[0]
    }

    private fun program(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) Log.e("EfAiStudio", "shader: " + GLES30.glGetShaderInfoLog(s))
            return s
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs)); GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("EfAiStudio", "link: " + GLES30.glGetProgramInfoLog(p))
        return p
    }

    private companion object {
        const val VS = CharacterDrawer.VS

        const val FS_SHADOW = """#version 300 es
precision mediump float;
uniform float uAlpha;
out vec4 frag;
void main() { frag = vec4(0.0, 0.0, 0.02, uAlpha); }"""

        const val VS_GROUND = """#version 300 es
layout(location=0) in vec3 aPos;
uniform mat4 uModel; uniform mat4 uViewProj;
out vec2 vXZ;
void main() { vXZ = aPos.xz; gl_Position = uViewProj * uModel * vec4(aPos, 1.0); }"""

        const val FS_GROUND = """#version 300 es
precision mediump float;
in vec2 vXZ; uniform vec3 uTint;
out vec4 frag;
void main() {
  float r = length(vXZ) / 1.7;
  float a = smoothstep(1.0, 0.15, r) * 0.38;
  float ring = smoothstep(0.012, 0.0, abs(r - 0.62)) * 0.25 + smoothstep(0.01, 0.0, abs(r - 0.93)) * 0.18;
  frag = vec4(mix(vec3(0.07, 0.08, 0.13), uTint, 0.25 + ring), a + ring * 0.6);
}"""

        const val VS_BG = """#version 300 es
out vec2 vUv;
void main() { vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2); vUv = p; gl_Position = vec4(p * 2.0 - 1.0, 0.999, 1.0); }"""

        const val FS_BG = """#version 300 es
precision mediump float;
in vec2 vUv; uniform vec3 uTop; uniform vec3 uBottom; uniform vec3 uGlow;
out vec4 frag;
void main() {
  vec3 c = mix(uBottom, uTop, vUv.y);
  float g = exp(-pow(length((vUv - vec2(0.5, 0.58)) * vec2(1.0, 1.6)) * 2.6, 2.0));
  c += uGlow * g * 0.22;
  frag = vec4(c, 1.0);
}"""
    }
}
