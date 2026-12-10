package app.efai.core.data

import app.efai.core.data.repo.CharacterDesigner
import android.content.Context
import androidx.room.Room
import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.crypto.KeystoreContentCipher
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.net.BackendClient
import app.efai.core.data.repo.ChatRepository
import app.efai.core.data.repo.CharacterRepository
import app.efai.core.data.repo.ConnectionMonitor
import app.efai.core.data.repo.DataControls
import app.efai.core.data.repo.LiveObjectRepository
import app.efai.core.data.repo.MemoryRepository
import app.efai.core.data.repo.PlanetRepository
import app.efai.core.data.settings.SettingsRepository
import app.efai.core.data.net.ChatErrorKind
import app.efai.core.data.net.ChatException
import app.efai.core.data.voice.CloudVoice
import app.efai.core.data.voice.Speaker
import app.efai.domain.voice.VoiceEngine
import app.efai.protocol.SpeechRequest
import app.efai.core.data.voice.VoiceReplies
import app.efai.domain.chat.UndoWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** UI presence hints that drive presentational avatar/scene reactions (never stored, never sent). */
class PresenceSignals {
    val composerFocused = MutableStateFlow(false)
    val playing = MutableStateFlow(false)
    val lastTouchMs = MutableStateFlow(0L)
    /** Microphone open for voice input. */
    val listening = MutableStateFlow(false)
}

/**
 * Manual dependency container (no DI framework: the graph is small and explicit).
 * Created once by the Application; everything heavy is lazy so cold start stays cheap.
 */
class EfAiServices(
    context: Context,
    val appScope: CoroutineScope,
    private val defaultBackendUrl: String,
    clientVersion: String,
    cipherOverride: ContentCipher? = null,
    dbOverride: EfAiDatabase? = null,
    httpOverride: io.ktor.client.HttpClient? = null,
    settingsOverride: SettingsRepository? = null,
) {
    private val app = context.applicationContext

    val cipher: ContentCipher by lazy { cipherOverride ?: KeystoreContentCipher() }
    val db: EfAiDatabase by lazy {
        dbOverride ?: Room.databaseBuilder(app, EfAiDatabase::class.java, "efai.db").addMigrations(*EfAiDatabase.MIGRATIONS).build()
    }
    val settings = settingsOverride ?: SettingsRepository(app)
    val presence = PresenceSignals()

    /** Effective backend URL: user override from settings, else the build default. */
    suspend fun backendUrl(): String = settings.settings.first().backendUrl.ifBlank { defaultBackendUrl }
    val buildDefaultBackendUrl: String get() = defaultBackendUrl

    val client: BackendClient by lazy {
        BackendClient(httpOverride ?: BackendClient.defaultHttpClient(), ::backendUrl, settings::installId, clientVersion)
    }
    val memory: MemoryRepository by lazy { MemoryRepository(db, cipher) }
    val objects: LiveObjectRepository by lazy { LiveObjectRepository(db, cipher) }
    val chat: ChatRepository by lazy { ChatRepository(db, cipher, client, settings, memory, objects, appScope) }
    /** Conversation deletions wait out a short "Undo" window in the app scope (see [UndoWindow]). */
    val pendingDeletes: UndoWindow<String> by lazy {
        UndoWindow<String>(appScope) { id -> chat.delete(id) }
    }
    val designer: CharacterDesigner by lazy { CharacterDesigner(client, settings) }
    val connection: ConnectionMonitor by lazy { ConnectionMonitor(app, client, appScope) }
    /** Saved 3D characters of the character studio (device-only). */
    val characters: CharacterRepository by lazy { CharacterRepository(java.io.File(app.filesDir, "characters")) }
    val planets: PlanetRepository by lazy { PlanetRepository(db, cipher) }
    val dataControls: DataControls by lazy { DataControls(db, cipher, settings, characters) }
    /** Reads answers aloud: natural voice through the server when available, else the phone's engine. */
    val speaker: Speaker by lazy { Speaker(app, appScope, NaturalVoice()) }

    /** Natural voice over /v1/speech; backs off for a while after "not configured" or quota answers. */
    private inner class NaturalVoice : CloudVoice {
        @Volatile private var pausedUntilMs = 0L

        override suspend fun voice(): String? {
            val s = settings.settings.first()
            if (s.voiceEngine != VoiceEngine.NATURAL) return null
            if (connection.naturalVoice.value == false || System.currentTimeMillis() < pausedUntilMs) return null
            return s.voice
        }

        override suspend fun audio(text: String, language: String, voice: String): ByteArray = try {
            client.speech(SpeechRequest(text, language, voice))
        } catch (e: ChatException) {
            val pauseSec = when (e.kind) {
                ChatErrorKind.NOT_CONFIGURED, ChatErrorKind.NO_BACKEND_URL -> 10 * 60L
                ChatErrorKind.SERVER_UNAVAILABLE -> 120L
                ChatErrorKind.QUOTA_EXHAUSTED, ChatErrorKind.RATE_LIMITED -> (e.retryAfterSec ?: 60L).coerceIn(30, 3600)
                else -> 0L
            }
            if (pauseSec > 0) pausedUntilMs = System.currentTimeMillis() + pauseSec * 1000
            throw e
        }
    }
    val voiceReplies: VoiceReplies by lazy { VoiceReplies(chat, settings, speaker, appScope) }

    /** Recognition language: the chosen answer language, else the phone's. */
    suspend fun recognitionLanguage(): String {
        val chosen = settings.settings.first().responseLanguage.tag
        val phone = java.util.Locale.getDefault()
        // Recognizers want a full tag (tr-TR, not tr).
        return when (chosen) {
            null -> if (phone.country.isNotEmpty()) phone.toLanguageTag() else fullTag(phone.language)
            else -> if (phone.language == chosen && phone.country.isNotEmpty()) phone.toLanguageTag() else fullTag(chosen)
        }
    }

    private fun fullTag(lang: String) = when (lang) {
        "tr" -> "tr-TR"; "en" -> "en-US"; "de" -> "de-DE"; "fr" -> "fr-FR"; "es" -> "es-ES"; "ar" -> "ar-SA"; else -> lang
    }
}
