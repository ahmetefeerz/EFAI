package app.efai.core.scene

import app.efai.domain.model.AppTheme
import app.efai.domain.model.DiskPalette
import app.efai.domain.scene.Portal
import kotlin.math.pow

/**
 * Colour direction (linear RGB). The default "Golden Horizon" follows the brief: white-gold inner
 * disk -> amber/coral -> violet -> cold blue/teal at the rim. All palettes are original.
 */
object ScenePalettes {
    data class Disk(val hot: FloatArray, val warm: FloatArray, val mid: FloatArray, val cold: FloatArray)

    fun disk(p: DiskPalette): Disk = when (p) {
        DiskPalette.GOLDEN_HORIZON -> Disk(f(1.0f, 0.92f, 0.76f), f(1.0f, 0.52f, 0.2f), f(0.62f, 0.2f, 0.5f), f(0.12f, 0.42f, 0.62f))
        DiskPalette.COLD_NEBULA -> Disk(f(0.86f, 0.93f, 1.0f), f(0.42f, 0.62f, 1.0f), f(0.34f, 0.24f, 0.78f), f(0.08f, 0.46f, 0.56f))
        DiskPalette.RED_GIANT -> Disk(f(1.0f, 0.84f, 0.68f), f(1.0f, 0.34f, 0.1f), f(0.58f, 0.1f, 0.2f), f(0.24f, 0.08f, 0.3f))
        DiskPalette.AURORA -> Disk(f(0.9f, 1.0f, 0.9f), f(0.34f, 0.92f, 0.62f), f(0.2f, 0.44f, 0.84f), f(0.44f, 0.2f, 0.68f))
    }

    /** What the app theme does to the scene (all linear RGB). */
    data class Ambient(
        /** Colour of the sky mist (scaled by its density in the shader). */
        val mist: FloatArray,
        /** Multiplier on the whole frame before tone mapping; kept close to 1 so the disk stays itself. */
        val grade: FloatArray,
        /** Amount of drifting snow (0 = none). */
        val snow: Float = 0f,
        /** Colour saturation of the frame (1 = as rendered; MIDNIGHT is nearly monochrome). */
        val saturation: Float = 1f,
    )

    fun ambient(t: AppTheme, season: Int): Ambient = when (t) {
        AppTheme.EVENT_HORIZON -> Ambient(nebula(t, season), f(1f, 1f, 1f))
        AppTheme.MIDNIGHT -> Ambient(nebula(t, season), f(0.96f, 0.96f, 0.98f), saturation = 0.18f)
        AppTheme.GOLDEN_HOUR -> Ambient(nebula(t, season), f(1.12f, 1.0f, 0.8f))
        AppTheme.CHERRY_RED -> Ambient(nebula(t, season), f(1.1f, 0.88f, 0.9f))
        AppTheme.SNOWFALL -> Ambient(nebula(t, season), f(0.95f, 1.0f, 1.08f), snow = 1f, saturation = 0.8f)
        AppTheme.ESPRESSO -> Ambient(nebula(t, season), f(1.08f, 0.97f, 0.84f), saturation = 0.78f)
        AppTheme.OCEAN_DEPTH -> Ambient(nebula(t, season), f(0.9f, 1.02f, 1.1f))
        AppTheme.LAVENDER_HAZE -> Ambient(nebula(t, season), f(1.03f, 0.95f, 1.08f), saturation = 0.9f)
        AppTheme.FOREST -> Ambient(nebula(t, season), f(0.95f, 1.05f, 0.92f), saturation = 0.88f)
    }

    fun nebula(t: AppTheme, season: Int): FloatArray {
        val base = when (t) {
            AppTheme.EVENT_HORIZON -> f(0.24f, 0.32f, 0.62f)
            AppTheme.MIDNIGHT -> f(0.36f, 0.36f, 0.4f)
            AppTheme.GOLDEN_HOUR -> f(0.95f, 0.55f, 0.18f)
            AppTheme.CHERRY_RED -> f(0.66f, 0.09f, 0.16f)
            AppTheme.SNOWFALL -> f(0.5f, 0.62f, 0.85f)
            AppTheme.ESPRESSO -> f(0.62f, 0.38f, 0.2f)
            AppTheme.OCEAN_DEPTH -> f(0.12f, 0.5f, 0.62f)
            AppTheme.LAVENDER_HAZE -> f(0.42f, 0.26f, 0.56f)
            AppTheme.FOREST -> f(0.2f, 0.56f, 0.3f)
        }
        val tint = when (season) {
            0 -> f(0.9f, 0.95f, 1.15f)
            1 -> f(0.9f, 1.12f, 0.95f)
            2 -> f(1.1f, 1.0f, 0.9f)
            3 -> f(1.15f, 0.95f, 0.8f)
            else -> f(1f, 1f, 1f)
        }
        return f(base[0] * tint[0], base[1] * tint[1], base[2] * tint[2])
    }

    fun seasonHueShift(season: Int): Float = when (season) { 0 -> -0.015f; 1 -> 0.02f; 2 -> 0.008f; 3 -> -0.025f; else -> 0f }

    fun portal(p: Portal): FloatArray = when (p) {
        Portal.TALK -> f(1.0f, 0.72f, 0.38f)
        Portal.EXPLORE -> f(0.3f, 0.82f, 0.86f)
        Portal.CREATE -> f(1.0f, 0.46f, 0.42f)
        Portal.PLAY -> f(0.66f, 0.46f, 1.0f)
        Portal.MY_UNIVERSE -> f(0.42f, 0.62f, 1.0f)
    }

    /** HSV (hue 0..1) to linear RGB. */
    fun hsvLinear(h: Float, s: Float, v: Float): FloatArray {
        val i = ((h % 1f + 1f) % 1f * 6f)
        val sector = i.toInt()
        val f = i - sector
        val p = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
        val (r, g, b) = when (sector) {
            0 -> Triple(v, t, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, t)
            3 -> Triple(p, q, v); 4 -> Triple(t, p, v); else -> Triple(v, p, q)
        }
        return f(r.pow(2.2f), g.pow(2.2f), b.pow(2.2f))
    }

    private fun f(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)
}
