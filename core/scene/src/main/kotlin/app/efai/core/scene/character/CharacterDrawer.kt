package app.efai.core.scene.character

import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import app.efai.domain.character.CharacterModel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

/**
 * GPU side of a studio character, shared by the studio viewport and the black-hole home scene:
 * mesh upload, the idle joint animation, and a metallic-roughness PBR pass (GGX, three lights,
 * hemisphere ambient). All methods run on the GL thread; [setModel] may be called from any thread.
 *
 * Output modes: [OUT_DISPLAY] tone maps + gamma (studio, straight to screen); [OUT_LINEAR] writes
 * linear HDR radiance (the scene's composite pass tone maps later); [OUT_LDR] tone maps without
 * gamma (the scene's LDR fallback path, matching avatar.frag).
 */
class CharacterDrawer {
    private class GpuPrim(val vbo: Int, val ibo: Int, val count: Int, val material: Int)
    private class GpuNode(val parent: Int, val t: FloatArray, val prims: List<GpuPrim>)

    private var pending: CharacterModel? = null
    private var current: CharacterModel? = null
    private var nodes: List<GpuNode> = emptyList()
    private var materials = FloatArray(0)
    private val names = ArrayList<String>()
    private var world = Array(0) { FloatArray(16) }
    private val tmp = FloatArray(16)

    private var pbr = 0
    private var lModel = -1; private var lViewProj = -1; private var lCam = -1; private var lLightDir = -1; private var lLightCol = -1
    private var lSky = -1; private var lGround = -1; private var lBase = -1; private var lMetal = -1; private var lRough = -1
    private var lEm = -1; private var lOut = -1; private var lExposure = -1; private var lTint = -1

    // Offscreen target (colour texture + depth renderbuffer) for compositing into another pass.
    private var fbo = 0; private var colorTex = 0; private var depthRb = 0
    var targetSize = 0; private set
    private var targetHdr = false
    private var blit = 0
    private var blitVao = 0

    val hasModel: Boolean get() = nodes.isNotEmpty()
    val texture: Int get() = colorTex

    /** Replaces the model (null clears it). Uploaded on the next [sync]. */
    fun setModel(m: CharacterModel?) {
        synchronized(this) {
            if (m === current && pending == null) return
            pending = m ?: EMPTY
        }
    }

    /** (Re)creates GL objects after a new context. Previous handles died with the old context. */
    fun onContextCreated() {
        nodes = emptyList(); fbo = 0; colorTex = 0; depthRb = 0; targetSize = 0; blit = 0; blitVao = 0
        pbr = program(VS, FS_PBR)
        lModel = loc("uModel"); lViewProj = loc("uViewProj"); lCam = loc("uCam"); lLightDir = loc("uLightDir"); lLightCol = loc("uLightCol")
        lSky = loc("uSky"); lGround = loc("uGround"); lBase = loc("uBase"); lMetal = loc("uMetal"); lRough = loc("uRough")
        lEm = loc("uEmissive"); lOut = loc("uOut"); lExposure = loc("uExposure"); lTint = loc("uTint")
        synchronized(this) { if (pending == null) pending = current ?: return }
    }

    /** Uploads a pending model. Call at the start of a frame. */
    fun sync() {
        val m = synchronized(this) { pending.also { pending = null } } ?: return
        for (n in nodes) for (p in n.prims) GLES30.glDeleteBuffers(2, intArrayOf(p.vbo, p.ibo), 0)
        names.clear()
        if (m === EMPTY) { nodes = emptyList(); current = null; return }
        current = m
        nodes = m.nodes.map { n ->
            names += n.name
            GpuNode(n.parent, n.translation, n.primitives.map { p ->
                val g = p.geometry
                val inter = FloatArray(g.vertexCount * 6)
                for (v in 0 until g.vertexCount) {
                    inter[v * 6] = g.positions[v * 3]; inter[v * 6 + 1] = g.positions[v * 3 + 1]; inter[v * 6 + 2] = g.positions[v * 3 + 2]
                    inter[v * 6 + 3] = g.normals[v * 3]; inter[v * 6 + 4] = g.normals[v * 3 + 1]; inter[v * 6 + 5] = g.normals[v * 3 + 2]
                }
                val idx = ShortArray(g.indices.size) { g.indices[it].toShort() }
                GpuPrim(floatBuffer(inter), shortBuffer(idx), idx.size, p.material)
            })
        }
        world = Array(nodes.size) { FloatArray(16) }
        materials = FloatArray(m.materials.size * 6)
        m.materials.forEachIndexed { i, mt ->
            materials[i * 6] = mt.r; materials[i * 6 + 1] = mt.g; materials[i * 6 + 2] = mt.b
            materials[i * 6 + 3] = mt.metallic; materials[i * 6 + 4] = mt.roughness; materials[i * 6 + 5] = mt.emissive
        }
    }

    /**
     * Poses the joints for time [t]. [energy] (0..1+) scales the idle motion, [wave] (0..1) raises the
     * right arm in a greeting, [lean] tilts the head (thinking).
     */
    fun pose(t: Float, energy: Float = 1f, wave: Float = 0f, lean: Float = 0f) {
        for ((i, n) in nodes.withIndex()) {
            Matrix.setIdentityM(tmp, 0)
            var bob = 0f
            val name = names[i]
            if (name == "pelvis") bob = 0.008f * energy * sin(t * 1.6f)
            Matrix.translateM(tmp, 0, n.t[0], n.t[1] + bob, n.t[2])
            when (name) {
                "torso" -> { Matrix.rotateM(tmp, 0, 1.2f * energy * sin(t * 1.6f), 1f, 0f, 0f); Matrix.rotateM(tmp, 0, 2.5f * sin(t * 0.5f), 0f, 1f, 0f) }
                "head" -> {
                    Matrix.rotateM(tmp, 0, 7f * energy * sin(t * 0.45f), 0f, 1f, 0f)
                    Matrix.rotateM(tmp, 0, -2f + 2f * sin(t * 0.7f), 1f, 0f, 0f)
                    if (lean != 0f) Matrix.rotateM(tmp, 0, 12f * lean, 0f, 0f, 1f)
                }
                "armL" -> { Matrix.rotateM(tmp, 0, 7f + 2f * energy * sin(t * 1.6f), 0f, 0f, 1f); Matrix.rotateM(tmp, 0, 3f * sin(t * 0.8f), 1f, 0f, 0f) }
                "armR" -> {
                    val raise = wave * (150f + 12f * sin(t * 9f))
                    Matrix.rotateM(tmp, 0, -7f - 2f * energy * sin(t * 1.6f) - raise, 0f, 0f, 1f)
                    Matrix.rotateM(tmp, 0, -3f * sin(t * 0.8f), 1f, 0f, 0f)
                }
                "forearmL", "forearmR" -> Matrix.rotateM(tmp, 0, -12f, 1f, 0f, 0f)
                "legL" -> Matrix.rotateM(tmp, 0, 2.5f, 0f, 0f, 1f)
                "legR" -> Matrix.rotateM(tmp, 0, -2.5f, 0f, 0f, 1f)
            }
            if (n.parent < 0) System.arraycopy(tmp, 0, world[i], 0, 16)
            else Matrix.multiplyMM(world[i], 0, world[n.parent], 0, tmp, 0)
        }
    }

    /** Draws every primitive with [program] bound, setting its uModel to `pre * world` (e.g. a shadow projection). */
    fun drawGeometry(program: Int, pre: FloatArray?) {
        val l = GLES30.glGetUniformLocation(program, "uModel")
        for ((i, n) in nodes.withIndex()) {
            if (pre != null) Matrix.multiplyMM(tmp, 0, pre, 0, world[i], 0) else System.arraycopy(world[i], 0, tmp, 0, 16)
            GLES30.glUniformMatrix4fv(l, 1, false, tmp, 0)
            for (p in n.prims) drawPrim(p)
        }
    }

    /** PBR pass; depth test must already be set up by the caller. */
    fun drawPbr(
        viewProj: FloatArray, cam: FloatArray, lightDirs: FloatArray, lightCols: FloatArray,
        sky: FloatArray, ground: FloatArray, out: Int = OUT_DISPLAY, exposure: Float = 1f, tint: FloatArray = ONE,
    ) {
        if (nodes.isEmpty()) return
        GLES30.glUseProgram(pbr)
        GLES30.glUniformMatrix4fv(lViewProj, 1, false, viewProj, 0)
        GLES30.glUniform3f(lCam, cam[0], cam[1], cam[2])
        GLES30.glUniform3fv(lLightDir, 3, lightDirs, 0)
        GLES30.glUniform3fv(lLightCol, 3, lightCols, 0)
        GLES30.glUniform3f(lSky, sky[0], sky[1], sky[2]); GLES30.glUniform3f(lGround, ground[0], ground[1], ground[2])
        GLES30.glUniform1i(lOut, out); GLES30.glUniform1f(lExposure, exposure)
        GLES30.glUniform3f(lTint, tint[0], tint[1], tint[2])
        for ((i, n) in nodes.withIndex()) {
            GLES30.glUniformMatrix4fv(lModel, 1, false, world[i], 0)
            for (p in n.prims) {
                val o = p.material * 6
                GLES30.glUniform3f(lBase, materials[o], materials[o + 1], materials[o + 2])
                GLES30.glUniform1f(lMetal, materials[o + 3])
                GLES30.glUniform1f(lRough, materials[o + 4])
                GLES30.glUniform1f(lEm, materials[o + 5])
                drawPrim(p)
            }
        }
    }

    // ------------------------------------------------------------ offscreen + composite

    /** Binds a square offscreen target of [size] px (created/resized as needed), cleared to transparent. */
    fun bindTarget(size: Int, hdr: Boolean): Boolean {
        if (fbo == 0 || size != targetSize || hdr != targetHdr) {
            releaseTarget()
            val tex = IntArray(1); GLES30.glGenTextures(1, tex, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
            if (hdr) GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, size, size, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
            else GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, size, size, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            val rb = IntArray(1); GLES30.glGenRenderbuffers(1, rb, 0)
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rb[0])
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, size, size)
            val f = IntArray(1); GLES30.glGenFramebuffers(1, f, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, f[0])
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex[0], 0)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, rb[0])
            fbo = f[0]; colorTex = tex[0]; depthRb = rb[0]; targetSize = size; targetHdr = hdr
            if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                releaseTarget(); return false
            }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, targetSize, targetSize)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        return true
    }

    /** Draws the offscreen texture (premultiplied) into the NDC rect of the currently bound target. */
    fun composite(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float) {
        if (colorTex == 0) return
        if (blit == 0) {
            blit = program(VS_BLIT, FS_BLIT)
            val v = IntArray(1); GLES30.glGenVertexArrays(1, v, 0); blitVao = v[0]
        }
        GLES30.glBindVertexArray(blitVao)
        GLES30.glUseProgram(blit)
        GLES30.glUniform4f(GLES30.glGetUniformLocation(blit, "uRect"), x0, y0, x1, y1)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(blit, "uAlpha"), alpha)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(blit, "uTex"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTex)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun releaseTarget() {
        if (fbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        if (colorTex != 0) GLES30.glDeleteTextures(1, intArrayOf(colorTex), 0)
        if (depthRb != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(depthRb), 0)
        fbo = 0; colorTex = 0; depthRb = 0; targetSize = 0
    }

    // ------------------------------------------------------------ helpers

    private fun loc(name: String) = GLES30.glGetUniformLocation(pbr, name)

    private fun drawPrim(p: GpuPrim) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, p.vbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, p.ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, p.count, GLES30.GL_UNSIGNED_SHORT, 0)
    }

    companion object {
        const val OUT_DISPLAY = 0
        const val OUT_LINEAR = 1
        const val OUT_LDR = 2
        private val ONE = floatArrayOf(1f, 1f, 1f)
        private val EMPTY = CharacterModel(emptyList(), emptyList())

        fun floatBuffer(data: FloatArray): Int {
            val id = IntArray(1); GLES30.glGenBuffers(1, id, 0)
            val fb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(data)
            fb.position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id[0]); GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
            return id[0]
        }

        private fun shortBuffer(data: ShortArray): Int {
            val id = IntArray(1); GLES30.glGenBuffers(1, id, 0)
            val sb = ByteBuffer.allocateDirect(data.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(data)
            sb.position(0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, id[0]); GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, data.size * 2, sb, GLES30.GL_STATIC_DRAW)
            return id[0]
        }

        fun program(vs: String, fs: String): Int {
            fun compile(type: Int, src: String): Int {
                val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
                val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
                if (ok[0] == 0) Log.e("EfAiCharacter", "shader: " + GLES30.glGetShaderInfoLog(s))
                return s
            }
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs)); GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs))
            GLES30.glLinkProgram(p)
            val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) Log.e("EfAiCharacter", "link: " + GLES30.glGetProgramInfoLog(p))
            return p
        }

        const val VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNrm;
uniform mat4 uModel; uniform mat4 uViewProj;
out vec3 vPos; out vec3 vNrm;
void main(){ vec4 w = uModel * vec4(aPos, 1.0); vPos = w.xyz; vNrm = mat3(uModel) * aNrm; gl_Position = uViewProj * w; }"""

        const val FS_PBR = """#version 300 es
precision highp float;
in vec3 vPos; in vec3 vNrm;
uniform vec3 uBase; uniform float uMetal; uniform float uRough; uniform float uEmissive;
uniform vec3 uCam; uniform vec3 uLightDir[3]; uniform vec3 uLightCol[3];
uniform vec3 uSky; uniform vec3 uGround; uniform vec3 uTint;
uniform int uOut; uniform float uExposure;
out vec4 frag;
const float PI = 3.14159265;
float D(float nh, float a) { float a2 = a * a; float d = nh * nh * (a2 - 1.0) + 1.0; return a2 / (PI * d * d); }
float G(float nv, float nl, float r) { float k = (r + 1.0) * (r + 1.0) / 8.0; return nv / (nv * (1.0 - k) + k) * nl / (nl * (1.0 - k) + k); }
vec3 aces(vec3 c) { return clamp(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0); }
void main() {
  vec3 n = normalize(vNrm); vec3 v = normalize(uCam - vPos);
  if (dot(n, v) < 0.0) n = -n;
  vec3 base = pow(uBase, vec3(2.2));
  float r = clamp(uRough, 0.05, 1.0); float a = r * r;
  vec3 f0 = mix(vec3(0.04), base, uMetal);
  float nv = max(dot(n, v), 1e-3);
  vec3 col = vec3(0.0);
  for (int i = 0; i < 3; i++) {
    vec3 l = uLightDir[i]; float nl = max(dot(n, l), 0.0);
    if (nl <= 0.0) continue;
    vec3 h = normalize(l + v); float nh = max(dot(n, h), 0.0); float vh = max(dot(v, h), 0.0);
    vec3 f = f0 + (1.0 - f0) * pow(1.0 - vh, 5.0);
    vec3 spec = D(nh, a) * G(nv, nl, r) * f / (4.0 * nv * nl + 1e-4);
    col += ((1.0 - f) * (1.0 - uMetal) * base / PI + spec) * uLightCol[i] * nl;
  }
  vec3 amb = mix(uGround, uSky, n.y * 0.5 + 0.5);
  vec3 rd = reflect(-v, n);
  vec3 env = mix(uGround * 0.8, uSky * 1.8, smoothstep(-0.25, 0.7, rd.y));
  vec3 fa = f0 + (max(vec3(1.0 - r), f0) - f0) * pow(1.0 - nv, 5.0);
  col += (1.0 - fa) * (1.0 - uMetal) * base * amb + fa * env * (1.0 - 0.6 * r);
  col += base * uEmissive;
  col *= uTint;
  if (uOut == 1) { frag = vec4(col, 1.0); return; }
  if (uOut == 2) { frag = vec4(aces(col * uExposure), 1.0); return; }
  frag = vec4(pow(aces(col), vec3(1.0 / 2.2)), 1.0);
}"""

        private const val VS_BLIT = """#version 300 es
uniform vec4 uRect;
out vec2 vUv;
void main() {
  vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
  vUv = c;
  gl_Position = vec4(mix(uRect.xy, uRect.zw, c), 0.0, 1.0);
}"""

        private const val FS_BLIT = """#version 300 es
precision mediump float;
in vec2 vUv; uniform sampler2D uTex; uniform float uAlpha;
out vec4 frag;
void main() { vec4 c = texture(uTex, vUv); frag = vec4(c.rgb * c.a, c.a) * uAlpha; }"""
    }
}
