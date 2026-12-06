package app.efai

import android.content.Context
import android.provider.Settings
import app.efai.core.data.EfAiServices
import app.efai.core.data.repo.RequestEvent
import app.efai.core.scene.SceneEngine
import app.efai.domain.character.CharacterMeshBuilder
import app.efai.domain.character.CharacterModel
import app.efai.domain.character.CharacterSpec
import app.efai.domain.chat.Seasons
import app.efai.domain.model.AvatarMoods
import app.efai.domain.model.ConnectionState
import app.efai.domain.model.reducedMotionActive
import app.efai.domain.scene.SceneAppearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Bridges app state to the black-hole scene with *semantic* calls only: request lifecycle ->
 * cinematic events, settings -> quality/appearance, presence -> presentational mood. The scene
 * never drives app logic, so a renderer failure can't affect chat.
 */
class SceneCoordinator(
    private val context: Context,
    private val services: EfAiServices,
    private val engine: SceneEngine,
    private val scope: CoroutineScope,
) {
    /** System "remove animations" (animator duration scale 0) — re-read on resume. */
    val systemReducedMotion = MutableStateFlow(readSystemReducedMotion())

    private val waitingFirstToken = HashSet<String>()
    private val streaming = HashSet<String>()
    @Volatile private var lastCompletedMs = 0L
    @Volatile private var lastFailedMs = 0L

    fun readSystemReducedMotion(): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    fun onResume() { systemReducedMotion.value = readSystemReducedMotion() }

    fun start() {
        scope.launch { services.characters.load() }
        scope.launch {
            // The studio character (if one is chosen) is rebuilt only when its spec changes.
            var builtSpec: CharacterSpec? = null
            var builtModel: CharacterModel? = null
            combine(services.settings.settings, services.characters.characters) { s, chars -> s to chars }.collect { (s, chars) ->
                engine.setQualityProfile(s.graphicsProfile, s.autoQualityAdjust, s.powerMode)
                val spec = s.avatar.characterId?.let { id -> chars.firstOrNull { it.id == id } }
                if (spec != builtSpec) {
                    builtModel = spec?.let { withContext(Dispatchers.Default) { runCatching { CharacterMeshBuilder.build(it) }.getOrNull() } }
                    builtSpec = spec
                }
                val month = Calendar.getInstance().get(Calendar.MONTH) + 1
                engine.setAppearance(
                    SceneAppearance(
                        avatar = s.avatar,
                        palette = s.diskPalette,
                        particleDensity = s.particleDensity,
                        ambient = s.ambientTheme,
                        season = if (s.seasonalTheme) Seasons.forMonth(month) else -1,
                        character = builtModel,
                    ),
                )
            }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(services.settings.settings, systemReducedMotion) { s, sys -> s.reducedMotionActive(sys) }
                .distinctUntilChanged()
                .collect { engine.setReducedMotion(it) }
        }
        scope.launch {
            services.settings.settings.map { it.motionParallax }.distinctUntilChanged().collect { engine.setMotionParallax(it) }
        }
        scope.launch {
            services.chat.events.collect { e ->
                when (e) {
                    is RequestEvent.Started -> {
                        waitingFirstToken += e.requestId
                        val mode = services.settings.current().cinematicMode
                        engine.onQuestionSubmitted(e.requestId, e.orbitSeed, mode)
                    }
                    is RequestEvent.FirstToken -> {
                        waitingFirstToken -= e.requestId; streaming += e.requestId
                        engine.onFirstToken(e.requestId)
                    }
                    is RequestEvent.Completed -> {
                        clear(e.requestId); lastCompletedMs = System.currentTimeMillis()
                        engine.onAnswerCompleted(e.requestId, e.shape)
                    }
                    is RequestEvent.Failed -> {
                        clear(e.requestId); lastFailedMs = System.currentTimeMillis()
                        engine.onRequestFailed(e.requestId)
                    }
                    is RequestEvent.Cancelled -> { clear(e.requestId); engine.onRequestCancelled(e.requestId) }
                }
            }
        }
        // Presentational mood at 4 Hz (cheap; only reads in-memory state).
        scope.launch {
            val reactions = services.settings.settings.map { it.avatarReactions }
            var reactionsEnabled = true
            launch { reactions.collect { reactionsEnabled = it } }
            while (isActive) {
                val now = System.currentTimeMillis()
                val p = services.presence
                engine.setAvatarMood(
                    AvatarMoods.resolve(
                        reactionsEnabled = reactionsEnabled,
                        offline = services.connection.state.value == ConnectionState.OFFLINE,
                        lastRequestFailed = now - lastFailedMs < 6_000,
                        streaming = streaming.isNotEmpty(),
                        waitingForFirstToken = waitingFirstToken.isNotEmpty(),
                        composerFocused = p.composerFocused.value,
                        playing = p.playing.value,
                        justCompleted = now - lastCompletedMs < 3_000,
                        recentlyTouched = now - p.lastTouchMs.value < 2_000,
                        listening = p.listening.value,
                        speaking = services.speaker.speakingId.value != null,
                    ),
                )
                delay(250)
            }
        }
    }

    private fun clear(id: String) { waitingFirstToken -= id; streaming -= id }
}
