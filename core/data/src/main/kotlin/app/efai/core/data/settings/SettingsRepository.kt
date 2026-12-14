package app.efai.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.efai.domain.model.AppTheme
import app.efai.domain.model.AppSettings
import app.efai.domain.model.AvatarAccessory
import app.efai.domain.model.AvatarConfig
import app.efai.domain.model.AvatarExpression
import app.efai.domain.model.AvatarFamily
import app.efai.domain.model.AvatarMaterial
import app.efai.domain.model.AvatarMotion
import app.efai.domain.model.CinematicMode
import app.efai.domain.model.DiskPalette
import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.model.ReducedMotionPref
import app.efai.domain.model.ResponseLanguage
import app.efai.domain.games.arcade.GameProgress
import app.efai.protocol.Tier
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.UUID

private val Context.efaiPrefs: DataStore<Preferences> by preferencesDataStore(name = "efai_settings")

/** User preferences (non-sensitive) in Jetpack DataStore. */
class SettingsRepository(private val store: DataStore<Preferences>) {
    private val progressJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    constructor(context: Context) : this(context.applicationContext.efaiPrefs)

    private object K {
        val graphics = stringPreferencesKey("graphics_profile")
        val autoAdjust = booleanPreferencesKey("auto_quality")
        val power = stringPreferencesKey("power_mode")
        val reduced = stringPreferencesKey("reduced_motion")
        val cinematic = stringPreferencesKey("cinematic_mode")
        val reactions = booleanPreferencesKey("avatar_reactions")
        val motionParallax = booleanPreferencesKey("motion_parallax")
        val voiceReplies = stringPreferencesKey("voice_replies")
        val voiceEngine = stringPreferencesKey("voice_engine")
        /** Pre-catalog setting ("FEMALE"/"MALE"); read once to pick the matching default voice. */
        val voiceGender = stringPreferencesKey("voice_gender")
        val voiceName = stringPreferencesKey("voice_name")
        val sound = booleanPreferencesKey("sound")
        val haptics = booleanPreferencesKey("haptics")
        val games = booleanPreferencesKey("games_enabled")
        val tier = stringPreferencesKey("default_tier")
        val language = stringPreferencesKey("response_language")
        val memory = booleanPreferencesKey("world_memory")
        val hideTitles = booleanPreferencesKey("hide_titles")
        val seasonal = booleanPreferencesKey("seasonal")
        val themeNight = booleanPreferencesKey("theme_night")
        val backendUrl = stringPreferencesKey("backend_url")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val palette = stringPreferencesKey("disk_palette")
        val particles = floatPreferencesKey("particle_density")
        val ambient = stringPreferencesKey("ambient")   // legacy (before 0.5.0), read once for migration
        val theme = stringPreferencesKey("theme")
        val avVisible = booleanPreferencesKey("avatar_visible")
        val avFamily = stringPreferencesKey("avatar_family")
        val avHue = floatPreferencesKey("avatar_hue")
        val avMaterial = stringPreferencesKey("avatar_material")
        val avExpression = stringPreferencesKey("avatar_expression")
        val avAccessory = stringPreferencesKey("avatar_accessory")
        val avMotion = stringPreferencesKey("avatar_motion")
        val avName = stringPreferencesKey("avatar_name")
        val avCharacter = stringPreferencesKey("avatar_character_id")
        val installId = stringPreferencesKey("install_id")
        fun best(game: String) = intPreferencesKey("best_$game")
        val gameProgress = stringPreferencesKey("game_progress")
    }

    val settings: Flow<AppSettings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs.write(next)
        }
    }

    suspend fun reset() {
        store.edit { prefs ->
            val keepId = prefs[K.installId]
            val bests = prefs.asMap().filterKeys { it.name.startsWith("best_") }
            val progress = prefs[K.gameProgress]
            prefs.clear()
            keepId?.let { prefs[K.installId] = it }
            progress?.let { prefs[K.gameProgress] = it }
            @Suppress("UNCHECKED_CAST")
            bests.forEach { (k, v) -> prefs[k as Preferences.Key<Int>] = v as Int }
        }
    }

    /** Clears everything including the anonymous install id and game records. */
    suspend fun wipe() { store.edit { it.clear() } }

    /** Random anonymous id used only to obtain backend session tokens (hashed again server-side). */
    suspend fun installId(): String {
        store.data.first()[K.installId]?.let { return it }
        val id = UUID.randomUUID().toString().replace("-", "")
        store.edit { if (it[K.installId] == null) it[K.installId] = id }
        return store.data.first()[K.installId] ?: id
    }

    /** Whether the full launch cinematic has been shown once on this install. */


    /** Game-centre progress (records, missions, achievements, cosmetics). Device-only JSON. */
    val gameProgress: Flow<GameProgress> = store.data.map { decodeProgress(it[K.gameProgress]) }

    /** Atomically transforms the stored progress; returns the value [transform] produced. */
    suspend fun <T> updateGameProgress(transform: (GameProgress) -> Pair<GameProgress, T>): T {
        var out: T? = null
        store.edit { prefs ->
            val (next, result) = transform(decodeProgress(prefs[K.gameProgress]))
            prefs[K.gameProgress] = progressJson.encodeToString(GameProgress.serializer(), next)
            out = result
        }
        @Suppress("UNCHECKED_CAST")
        return out as T
    }

    private fun decodeProgress(raw: String?): GameProgress =
        raw?.let { runCatching { progressJson.decodeFromString(GameProgress.serializer(), it) }.getOrNull() } ?: GameProgress()

    fun bestScore(game: String): Flow<Int> = store.data.map { it[K.best(game)] ?: 0 }

    /** Returns true if [score] is a new personal best. */
    suspend fun submitScore(game: String, score: Int): Boolean {
        var improved = false
        store.edit {
            val old = it[K.best(game)] ?: 0
            if (score > old) { it[K.best(game)] = score; improved = true }
        }
        return improved
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        val da = d.avatar
        return AppSettings(
            graphicsProfile = enumOr(this[K.graphics], d.graphicsProfile),
            autoQualityAdjust = this[K.autoAdjust] ?: d.autoQualityAdjust,
            powerMode = enumOr(this[K.power], d.powerMode),
            reducedMotion = enumOr(this[K.reduced], d.reducedMotion),
            cinematicMode = enumOr(this[K.cinematic], d.cinematicMode),
            avatarReactions = this[K.reactions] ?: d.avatarReactions,
            motionParallax = this[K.motionParallax] ?: d.motionParallax,
            soundEnabled = this[K.sound] ?: d.soundEnabled,
            voiceReplies = enumOr(this[K.voiceReplies], d.voiceReplies),
            voiceEngine = enumOr(this[K.voiceEngine], d.voiceEngine),
            voice = this[K.voiceName]?.takeIf { it in app.efai.protocol.VoiceCatalog.KEYS }
                ?: if (this[K.voiceGender] == "MALE") app.efai.protocol.VoiceCatalog.DEFAULT_MALE else d.voice,
            hapticsEnabled = this[K.haptics] ?: d.hapticsEnabled,
            gamesEnabled = this[K.games] ?: d.gamesEnabled,
            defaultTier = enumOr(this[K.tier], d.defaultTier),
            responseLanguage = enumOr(this[K.language], d.responseLanguage),
            worldMemoryEnabled = this[K.memory] ?: d.worldMemoryEnabled,
            hideTitlesInMap = this[K.hideTitles] ?: d.hideTitlesInMap,
            seasonalTheme = this[K.seasonal] ?: d.seasonalTheme,
            themeFollowsSystemDark = this[K.themeNight] ?: d.themeFollowsSystemDark,
            backendUrl = this[K.backendUrl] ?: d.backendUrl,
            onboardingDone = this[K.onboarding] ?: d.onboardingDone,
            diskPalette = enumOr(this[K.palette], d.diskPalette),
            particleDensity = (this[K.particles] ?: d.particleDensity).coerceIn(0f, 1f),
            theme = this[K.theme]?.let { enumOr(it, d.theme) } ?: AppTheme.fromLegacyAmbient(this[K.ambient]) ?: d.theme,
            avatar = AvatarConfig(
                visible = this[K.avVisible] ?: da.visible,
                family = enumOr(this[K.avFamily], da.family),
                hue = (this[K.avHue] ?: da.hue).let { if (it in 0f..1f) it else ((it % 1f) + 1f) % 1f },
                material = enumOr(this[K.avMaterial], da.material),
                expression = enumOr(this[K.avExpression], da.expression),
                accessory = enumOr(this[K.avAccessory], da.accessory),
                motion = enumOr(this[K.avMotion], da.motion),
                name = (this[K.avName] ?: da.name).take(24),
                characterId = this[K.avCharacter]?.takeIf { it.isNotBlank() },
            ),
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(s: AppSettings) {
        this[K.graphics] = s.graphicsProfile.name
        this[K.autoAdjust] = s.autoQualityAdjust
        this[K.power] = s.powerMode.name
        this[K.reduced] = s.reducedMotion.name
        this[K.cinematic] = s.cinematicMode.name
        this[K.reactions] = s.avatarReactions
        this[K.motionParallax] = s.motionParallax
        this[K.sound] = s.soundEnabled
        this[K.voiceReplies] = s.voiceReplies.name
        this[K.voiceEngine] = s.voiceEngine.name
        this[K.voiceName] = s.voice
        this[K.haptics] = s.hapticsEnabled
        this[K.games] = s.gamesEnabled
        this[K.tier] = s.defaultTier.name
        this[K.language] = s.responseLanguage.name
        this[K.memory] = s.worldMemoryEnabled
        this[K.hideTitles] = s.hideTitlesInMap
        this[K.seasonal] = s.seasonalTheme
        this[K.themeNight] = s.themeFollowsSystemDark
        this[K.backendUrl] = s.backendUrl.trim()
        this[K.onboarding] = s.onboardingDone
        this[K.palette] = s.diskPalette.name
        this[K.particles] = s.particleDensity.coerceIn(0f, 1f)
        this[K.theme] = s.theme.name
        this[K.avVisible] = s.avatar.visible
        this[K.avFamily] = s.avatar.family.name
        this[K.avHue] = s.avatar.hue
        this[K.avMaterial] = s.avatar.material.name
        this[K.avExpression] = s.avatar.expression.name
        this[K.avAccessory] = s.avatar.accessory.name
        this[K.avMotion] = s.avatar.motion.name
        this[K.avName] = s.avatar.name
        s.avatar.characterId?.let { this[K.avCharacter] = it } ?: remove(K.avCharacter)
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

}
