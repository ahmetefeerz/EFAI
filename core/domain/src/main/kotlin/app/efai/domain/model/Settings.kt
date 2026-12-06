package app.efai.domain.model

import app.efai.protocol.Tier

enum class GraphicsProfile { AUTO, ULTRA, HIGH, MEDIUM, LOW }

/** The concrete tiers the renderer can run at (AUTO resolves to one of these). */
enum class QualityTier { ULTRA, HIGH, MEDIUM, LOW }

fun GraphicsProfile.fixedTier(): QualityTier? = when (this) {
    GraphicsProfile.AUTO -> null
    GraphicsProfile.ULTRA -> QualityTier.ULTRA
    GraphicsProfile.HIGH -> QualityTier.HIGH
    GraphicsProfile.MEDIUM -> QualityTier.MEDIUM
    GraphicsProfile.LOW -> QualityTier.LOW
}

/** "Otomatik / Yüksek kalite / Pil tasarrufu": bounds what AUTO may pick and caps frame rate. */
enum class PowerMode { BALANCED, HIGH_QUALITY, BATTERY_SAVER }

enum class ReducedMotionPref { SYSTEM, ON, OFF }

/** How much of the send cinematic plays. */
enum class CinematicMode { FULL, SHORT, OFF }

enum class ResponseLanguage(val tag: String?) { AUTO(null), TURKISH("tr"), ENGLISH("en"), GERMAN("de"), FRENCH("fr"), SPANISH("es"), ARABIC("ar") }

enum class DiskPalette { GOLDEN_HORIZON, COLD_NEBULA, RED_GIANT, AURORA }

enum class AmbientTheme { DEEP_SPACE, VIOLET_MIST, GLACIER }

data class AppSettings(
    val graphicsProfile: GraphicsProfile = GraphicsProfile.AUTO,
    val autoQualityAdjust: Boolean = true,
    val powerMode: PowerMode = PowerMode.BALANCED,
    val reducedMotion: ReducedMotionPref = ReducedMotionPref.SYSTEM,
    val cinematicMode: CinematicMode = CinematicMode.FULL,
    val avatarReactions: Boolean = true,
    /** Tilting the phone gently turns the camera around the black hole (motion sensor, on-device only). */
    val motionParallax: Boolean = true,
    val soundEnabled: Boolean = true,
    /** Read answers aloud (on-device text-to-speech). */
    val voiceReplies: app.efai.domain.voice.VoiceReplies = app.efai.domain.voice.VoiceReplies.VOICE_ONLY,
    val voiceEngine: app.efai.domain.voice.VoiceEngine = app.efai.domain.voice.VoiceEngine.NATURAL,
    /** Natural voice: an [app.efai.protocol.VoiceCatalog] key. */
    val voice: String = app.efai.protocol.VoiceCatalog.DEFAULT_FEMALE,
    val hapticsEnabled: Boolean = true,
    val gamesEnabled: Boolean = true,
    val defaultTier: Tier = Tier.FAST,
    val responseLanguage: ResponseLanguage = ResponseLanguage.AUTO,
    val worldMemoryEnabled: Boolean = false,
    val hideTitlesInMap: Boolean = true,
    val seasonalTheme: Boolean = true,
    /** Backend base URL; empty means "use the build default". */
    val backendUrl: String = "",
    val onboardingDone: Boolean = false,
    val diskPalette: DiskPalette = DiskPalette.GOLDEN_HORIZON,
    val particleDensity: Float = 0.7f,
    val ambientTheme: AmbientTheme = AmbientTheme.DEEP_SPACE,
    val avatar: AvatarConfig = AvatarConfig(),
)

/** Resolves the user's reduced-motion preference against the system setting. */
fun AppSettings.reducedMotionActive(systemReducedMotion: Boolean): Boolean = when (reducedMotion) {
    ReducedMotionPref.SYSTEM -> systemReducedMotion
    ReducedMotionPref.ON -> true
    ReducedMotionPref.OFF -> false
}
