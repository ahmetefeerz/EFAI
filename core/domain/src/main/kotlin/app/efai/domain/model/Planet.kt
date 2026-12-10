package app.efai.domain.model

import kotlin.math.abs

/** How a conversation planet's size is chosen. */
enum class PlanetSizeMode {
    /** From the conversation's content volume ([PlanetSizing]); grows at meaningful thresholds. */
    AUTO,
    /** The user's size ([PlanetAppearance.manualSize]); automatic sizing never touches it. */
    MANUAL,
}

/** Surface the planet shader draws. */
enum class PlanetSurface { BANDED, ROCKY, ICE, OCEAN, LAVA }

/** Overall colour treatment. */
enum class PlanetStyle { NATURAL, PASTEL, DEEP }

/**
 * The user's choices for one conversation's planet. Every field has an "automatic" default so a
 * planet looks right without any editing; null colour/surface mean "derived from the conversation".
 */
data class PlanetAppearance(
    val sizeMode: PlanetSizeMode = PlanetSizeMode.AUTO,
    /** 0..1 along [PlanetSizing.MIN_RADIUS]..[PlanetSizing.MAX_RADIUS]; used only in MANUAL mode. */
    val manualSize: Float = 0.5f,
    /** 0..1 hue; null = from the conversation's content (see app.efai.domain.chat.PlanetLooks). */
    val hue: Float? = null,
    /** null = picked from the conversation's seed. */
    val surface: PlanetSurface? = null,
    /** Atmosphere (rim scattering) strength, 0..1. */
    val atmosphere: Float = 0.5f,
    /** Self-illumination / light intensity, 0..1. */
    val glow: Float = 0.25f,
    val rings: Boolean = false,
    val style: PlanetStyle = PlanetStyle.NATURAL,
    /** The planet's own name; null = none (the scene then shows no title unless titles are allowed). */
    val name: String? = null,
) {
    /** Clamped copy: values read from storage or sliders can never leave their ranges. */
    fun sanitized(): PlanetAppearance = copy(
        manualSize = manualSize.finiteOr(0.5f).coerceIn(0f, 1f),
        hue = hue?.let { ((it.finiteOr(0f) % 1f) + 1f) % 1f },
        atmosphere = atmosphere.finiteOr(0.5f).coerceIn(0f, 1f),
        glow = glow.finiteOr(0.25f).coerceIn(0f, 1f),
        name = name?.trim()?.take(MAX_NAME)?.ifBlank { null },
    )

    /** Same appearance switched to MANUAL at [size] (0..1). Other choices are kept. */
    fun withManualSize(size: Float) = copy(sizeMode = PlanetSizeMode.MANUAL, manualSize = size.coerceIn(0f, 1f))

    /** Back to automatic sizing; the last manual size is remembered but not used. */
    fun withAutoSize() = copy(sizeMode = PlanetSizeMode.AUTO)

    companion object { const val MAX_NAME = 40 }
}

private fun Float.finiteOr(d: Float) = if (isFinite()) this else d

/** Content volume of a conversation, cached per planet so sizing never has to decrypt messages. */
data class PlanetStats(val messageCount: Int = 0, val charCount: Long = 0L)

/** One conversation as a planet: what the scene, the map and the editor need. */
data class ConversationPlanet(
    val conversationId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean,
    val orbitSeed: Long,
    val appearance: PlanetAppearance,
    val stats: PlanetStats,
    /** Content-derived hue used when the user has not chosen one. */
    val contentHue: Float,
) {
    val radius: Float get() = PlanetSizing.radius(appearance, stats)
    val hue: Float get() = appearance.hue ?: contentHue
    val surface: PlanetSurface get() = appearance.surface ?: PlanetSizing.defaultSurface(orbitSeed)
}

/**
 * Automatic planet size from a conversation's content volume.
 *
 * Volume combines the text length with the number of messages (a long exchange of short messages
 * also counts): `volume = characters + 160 * messages`. Size moves in five discrete levels, not
 * continuously, so a planet grows only when the conversation crosses a meaningful threshold and
 * conversations of similar length get the same size. The levels are spaced roughly x3.3 in volume
 * (a log scale), and the radius spans [MIN_RADIUS]..[MAX_RADIUS] (3.6x): a short chat and a long one
 * are clearly different, and no planet grows without bound.
 */
object PlanetSizing {
    /** World units (the event horizon radius is 1). */
    const val MIN_RADIUS = 0.32f
    const val MAX_RADIUS = 1.15f
    const val CHARS_PER_MESSAGE = 160L

    /** Volume at which each level starts: short, medium, long, very long, extensive. */
    val LEVEL_START = longArrayOf(0L, 1_500L, 5_000L, 16_000L, 50_000L)
    val LEVELS: Int get() = LEVEL_START.size

    fun volume(stats: PlanetStats): Long =
        stats.charCount.coerceAtLeast(0L) + CHARS_PER_MESSAGE * stats.messageCount.coerceAtLeast(0)

    fun level(stats: PlanetStats): Int {
        val v = volume(stats)
        var l = 0
        for (i in LEVEL_START.indices) if (v >= LEVEL_START[i]) l = i
        return l
    }

    fun radiusForLevel(level: Int): Float =
        MIN_RADIUS + (MAX_RADIUS - MIN_RADIUS) * level.coerceIn(0, LEVELS - 1) / (LEVELS - 1).toFloat()

    fun autoRadius(stats: PlanetStats): Float = radiusForLevel(level(stats))

    fun manualRadius(size: Float): Float = MIN_RADIUS + (MAX_RADIUS - MIN_RADIUS) * size.coerceIn(0f, 1f)

    fun radius(appearance: PlanetAppearance, stats: PlanetStats): Float = when (appearance.sizeMode) {
        PlanetSizeMode.MANUAL -> manualRadius(appearance.manualSize)
        PlanetSizeMode.AUTO -> autoRadius(stats)
    }

    /** True when going from [before] to [after] changes the automatic size (the scene animates only then). */
    fun crossesLevel(before: PlanetStats, after: PlanetStats): Boolean = level(before) != level(after)

    fun defaultSurface(seed: Long): PlanetSurface =
        PlanetSurface.entries[(abs(seed % 1_000L) % PlanetSurface.entries.size).toInt()]
}
