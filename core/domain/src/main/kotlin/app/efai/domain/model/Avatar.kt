package app.efai.domain.model

/**
 * Four original character forms, rendered procedurally (signed distance fields) by the scene module.
 * Enum names are kept stable for stored settings; the visual design is the professional revision
 * (no faces — state is expressed with light).
 */
enum class AvatarFamily {
    /** Orb: polished sphere split by a luminous seam, with a fine ring. */
    PUFF,
    /** Prism: elongated faceted crystal with a glowing girdle. */
    PRISM,
    /** Gyro: dark glass core held by two precision rings. */
    COG,
    /** Lotus: five slender petals around a luminous core. */
    SPROUT,
}

enum class AvatarMaterial { MATTE, GLOSSY, METAL, GLOW }

enum class AvatarExpression { CHEERFUL, CURIOUS, SERENE, SLEEPY }

enum class AvatarAccessory { NONE, HALO, MOONS, VISOR }

enum class AvatarMotion { FLOAT, BOUNCE, ORBIT }

data class AvatarConfig(
    /** Off by default: the black hole alone is EfAi's identity until the user designs a character. */
    val visible: Boolean = false,
    val family: AvatarFamily = AvatarFamily.PUFF,
    /** Base hue in [0, 1). */
    val hue: Float = 0.58f,
    val material: AvatarMaterial = AvatarMaterial.GLOSSY,
    val expression: AvatarExpression = AvatarExpression.CHEERFUL,
    val accessory: AvatarAccessory = AvatarAccessory.NONE,
    val motion: AvatarMotion = AvatarMotion.FLOAT,
    /** Optional name the user (or EfAi, when designing) gave the character. */
    val name: String = "",
    /**
     * Id of a saved studio character to show instead of the built-in family, or null. If that
     * character is deleted the scene falls back to [family].
     */
    val characterId: String? = null,
)

/** Maps a schema-validated [app.efai.protocol.AvatarSpec] designed by EfAi onto the procedural options. */
object AvatarSpecs {
    fun toConfig(spec: app.efai.protocol.AvatarSpec, current: AvatarConfig): AvatarConfig = current.copy(
        visible = true,
        family = when (spec.form) { "prism" -> AvatarFamily.PRISM; "gyro" -> AvatarFamily.COG; "lotus" -> AvatarFamily.SPROUT; else -> AvatarFamily.PUFF },
        hue = (spec.hue / 360f).coerceIn(0f, 0.9999f),
        material = when (spec.surface) { "matte" -> AvatarMaterial.MATTE; "metal" -> AvatarMaterial.METAL; "glow" -> AvatarMaterial.GLOW; else -> AvatarMaterial.GLOSSY },
        expression = when (spec.tone) { "vivid" -> AvatarExpression.CHEERFUL; "focused" -> AvatarExpression.CURIOUS; "dim" -> AvatarExpression.SLEEPY; else -> AvatarExpression.SERENE },
        accessory = when (spec.detail) { "ring" -> AvatarAccessory.HALO; "moons" -> AvatarAccessory.MOONS; "band" -> AvatarAccessory.VISOR; else -> AvatarAccessory.NONE },
        motion = when (spec.motion) { "breathe" -> AvatarMotion.BOUNCE; "spin" -> AvatarMotion.ORBIT; else -> AvatarMotion.FLOAT },
        name = spec.name,
    )

    /** The inverse, used to give the model the current character when the user asks for changes. */
    fun toSpecJson(c: AvatarConfig): String {
        val form = when (c.family) { AvatarFamily.PRISM -> "prism"; AvatarFamily.COG -> "gyro"; AvatarFamily.SPROUT -> "lotus"; else -> "orb" }
        val surface = when (c.material) { AvatarMaterial.MATTE -> "matte"; AvatarMaterial.METAL -> "metal"; AvatarMaterial.GLOW -> "glow"; else -> "glossy" }
        val tone = when (c.expression) { AvatarExpression.CHEERFUL -> "vivid"; AvatarExpression.CURIOUS -> "focused"; AvatarExpression.SLEEPY -> "dim"; else -> "calm" }
        val detail = when (c.accessory) { AvatarAccessory.HALO -> "ring"; AvatarAccessory.MOONS -> "moons"; AvatarAccessory.VISOR -> "band"; else -> "none" }
        val motion = when (c.motion) { AvatarMotion.BOUNCE -> "breathe"; AvatarMotion.ORBIT -> "spin"; else -> "drift" }
        val name = c.name.replace("\"", "").replace("\\", "")
        return """{"name":"$name","form":"$form","hue":${(c.hue * 360f).toInt()},"surface":"$surface","tone":"$tone","detail":"$detail","motion":"$motion","summary":""}"""
    }
}

/**
 * Presentational reaction states for the black hole and avatar. These describe what the *app* is
 * doing (listening, waiting for the server, ...); they are never presented as a reading of the
 * user's feelings.
 */
enum class AvatarMood { CALM, NOTICE, LISTENING, THINKING, ANSWERING, DELIGHT, ERROR, OFFLINE, PLAYING }

object AvatarMoods {
    /**
     * Picks the mood from app signals, most urgent first.
     * [reactionsEnabled] = false keeps everything CALM (the user turned reactions off).
     */
    fun resolve(
        reactionsEnabled: Boolean,
        offline: Boolean,
        lastRequestFailed: Boolean,
        streaming: Boolean,
        waitingForFirstToken: Boolean,
        composerFocused: Boolean,
        playing: Boolean,
        justCompleted: Boolean,
        recentlyTouched: Boolean,
        /** The microphone is open (voice input). */
        listening: Boolean = false,
        /** An answer is being read aloud. */
        speaking: Boolean = false,
    ): AvatarMood {
        if (!reactionsEnabled) return AvatarMood.CALM
        return when {
            playing -> AvatarMood.PLAYING
            listening -> AvatarMood.LISTENING
            lastRequestFailed -> AvatarMood.ERROR
            streaming || speaking -> AvatarMood.ANSWERING
            waitingForFirstToken -> AvatarMood.THINKING
            offline -> AvatarMood.OFFLINE
            justCompleted -> AvatarMood.DELIGHT
            composerFocused -> AvatarMood.LISTENING
            recentlyTouched -> AvatarMood.NOTICE
            else -> AvatarMood.CALM
        }
    }
}
