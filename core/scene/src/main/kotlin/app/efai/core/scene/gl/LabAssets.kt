package app.efai.core.scene.gl

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Data produced by the Blender lab (Pagae_Blender_Lab/Scripts, see docs/BLACK_HOLE_MODEL.md) and
 * shipped under assets/lab/:
 *
 *  - geodesic_v2.bin: exact Schwarzschild photon orbits, u(psi) and psi(u) per impact parameter.
 *    Medium and Low trace every pixel's ray with it (a handful of texture reads) instead of
 *    marching; verified against direct RK4 integration (median radius error 0.01 %).
 *  - sky_band.png: the galactic band and emission nebulae, baked in the lab (one lookup instead
 *    of two 3D noise evaluations per pixel).
 *
 * Parsed once per process (the CPU copies survive GL context loss); [upload] recreates the
 * textures in a new context.
 */
internal class LabAssets private constructor(
    val lut: Lut?,
    private val sky: Bitmap?,
) {
    class Lut(
        val rows: Int,
        val cols: Int,
        /** (b_c, b_max, x_c, d0) in Rs units, as the shader's uLutMeta. */
        val meta: FloatArray,
        val rowData: ByteBuffer,   // RG32F, rows x 1: (u_end, psi_end)
        val u: ByteBuffer,         // R16F, cols x rows
        val psi: ByteBuffer,       // R16F, cols x rows
    )

    class Textures(val lutU: Int, val lutPsi: Int, val lutRow: Int, val sky: Int, val skyLevels: Int) {
        val hasLut get() = lutU != 0
    }

    /** Must run on the GL thread with a current context. Missing data gives zero texture ids. */
    fun upload(): Textures {
        var lu = 0; var lp = 0; var lr = 0
        lut?.let { t ->
            lu = texture(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R16F, t.cols, t.rows, 0, GLES30.GL_RED, GLES30.GL_HALF_FLOAT, t.u.rewind())
            lp = texture(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R16F, t.cols, t.rows, 0, GLES30.GL_RED, GLES30.GL_HALF_FLOAT, t.psi.rewind())
            lr = texture(GLES30.GL_NEAREST, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RG32F, t.rows, 1, 0, GLES30.GL_RG, GLES30.GL_FLOAT, t.rowData.rewind())
        }
        var s = 0; var levels = 1
        sky?.let { bmp ->
            s = texture(GLES30.GL_LINEAR_MIPMAP_LINEAR, GLES30.GL_REPEAT)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            levels = 32 - Integer.numberOfLeadingZeros(maxOf(bmp.width, bmp.height))
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return Textures(lu, lp, lr, s, levels)
    }

    private fun texture(filter: Int, wrap: Int): Int {
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, if (filter == GLES30.GL_NEAREST) GLES30.GL_NEAREST else GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        return id[0]
    }

    companion object {
        const val LUT_PATH = "lab/geodesic_v2.bin"
        const val SKY_PATH = "lab/sky_band.png"

        @Volatile private var cached: LabAssets? = null

        fun get(assets: AssetManager): LabAssets = cached ?: synchronized(this) {
            cached ?: LabAssets(
                runCatching { parseLut(assets.open(LUT_PATH).use { it.readBytes() }) }.getOrNull(),
                runCatching { assets.open(SKY_PATH).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false }) } }.getOrNull(),
            ).also { cached = it }
        }

        /** Parses the "EFGL" v2 layout written by make_geodesic_lut.py; throws on anything else. */
        fun parseLut(bytes: ByteArray): Lut {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size >= 32 && bytes[0] == 'E'.code.toByte() && bytes[1] == 'F'.code.toByte() &&
                bytes[2] == 'G'.code.toByte() && bytes[3] == 'L'.code.toByte()) { "not a geodesic table" }
            b.position(4)
            val version = b.int; val rows = b.int; val cols = b.int
            require(version == 2 && rows in 2..4096 && cols in 2..4096) { "unsupported table v$version ${rows}x$cols" }
            val meta = FloatArray(4) { b.float }
            val need = 32 + rows * 8 + rows * cols * 4
            require(bytes.size == need) { "table size ${bytes.size} != $need" }
            val uEnd = FloatArray(rows) { b.float }
            val psiEnd = FloatArray(rows) { b.float }
            val rowData = direct(rows * 8).also { rd -> for (i in 0 until rows) { rd.putFloat(uEnd[i]); rd.putFloat(psiEnd[i]) } }
            val u = direct(rows * cols * 2).also { it.put(bytes, b.position(), rows * cols * 2) }
            val psi = direct(rows * cols * 2).also { it.put(bytes, b.position() + rows * cols * 2, rows * cols * 2) }
            return Lut(rows, cols, meta, rowData, u, psi)
        }

        private fun direct(n: Int) = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
    }
}
