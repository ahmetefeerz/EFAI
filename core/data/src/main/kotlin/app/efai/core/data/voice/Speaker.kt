package app.efai.core.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import app.efai.domain.voice.Speech
import app.efai.protocol.Limits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** Natural (server-side neural) voice audio. Implemented over the EfAi backend's /v1/speech. */
interface CloudVoice {
    /** The voice ([app.efai.protocol.VoiceCatalog] key) to use now, or null when natural voice is off or known to be unavailable. */
    suspend fun voice(): String?
    /** MP3 bytes for [text]; throws on any failure (the caller falls back to the phone's voice). */
    suspend fun audio(text: String, language: String, voice: String): ByteArray
}

/**
 * Reads answers aloud. When the server offers a natural voice, the answer is spoken with it in
 * short chunks (the next chunk is fetched while the current one plays). On any failure, or when
 * natural voice is off, the phone's own text-to-speech engine continues from where it stopped.
 * Audio is kept only in one temporary cache file while it plays.
 */
class Speaker(
    private val context: Context,
    private val scope: CoroutineScope,
    private val cloud: CloudVoice? = null,
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: (() -> Unit)? = null
    private var lastUtterance: String? = null
    private var job: Job? = null
    private var player: MediaPlayer? = null

    private val mutableSpeaking = MutableStateFlow<String?>(null)
    /** Id of the message being read aloud, or null. */
    val speakingId: StateFlow<String?> = mutableSpeaking

    /** Whether any text-to-speech engine answered on this device (false until first use). */
    var available = true
        private set

    private fun engine(then: () -> Unit) {
        val existing = tts
        if (existing != null) { if (ready) then() else pending = then; return }
        pending = then
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            available = ready
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { if (utteranceId == lastUtterance) mutableSpeaking.value = null }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { mutableSpeaking.value = null }
                    override fun onError(utteranceId: String?, errorCode: Int) { mutableSpeaking.value = null }
                    override fun onStop(utteranceId: String?, interrupted: Boolean) { mutableSpeaking.value = null }
                })
                pending?.invoke()
            } else {
                mutableSpeaking.value = null
            }
            pending = null
        }
    }

    /** Reads [markdown] (an answer) aloud; anything already playing is replaced. */
    fun speak(messageId: String, markdown: String, fallbackLanguageTag: String) {
        val text = Speech.plainText(markdown)
        if (text.isBlank()) return
        halt()
        mutableSpeaking.value = messageId
        job = scope.launch(Dispatchers.Main.immediate) {
            val lang = Speech.guessLanguage(text, fallbackLanguageTag)
            val primary = Locale.forLanguageTag(lang).language
            val voice = if (primary in Limits.LANGUAGES) runCatching { cloud?.voice() }.getOrNull() else null
            if (voice == null) { device(messageId, Speech.chunks(text), lang); return@launch }
            val parts = Speech.chunks(text, CLOUD_CHUNK)
            val from = playCloud(parts, primary, voice)
            if (from < parts.size) device(messageId, parts.drop(from), lang)
            else if (mutableSpeaking.value == messageId) mutableSpeaking.value = null
        }
    }

    /**
     * Plays a short [text] in natural voice [voiceKey] so the user can compare voices. Never falls back
     * to the phone's voice (that would mislead); [onUnavailable] runs instead. [speakingId] is
     * "preview:<key>" while it plays.
     */
    fun preview(voiceKey: String, text: String, language: String, onUnavailable: () -> Unit) {
        halt()
        val id = PREVIEW_PREFIX + voiceKey
        mutableSpeaking.value = id
        job = scope.launch(Dispatchers.Main.immediate) {
            val bytes = try {
                cloud?.let { c -> withContext(Dispatchers.IO) { c.audio(text, language, voiceKey) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "voice preview unavailable (${e::class.simpleName})")
                null
            }
            val ok = bytes != null && play(bytes)
            if (mutableSpeaking.value == id) mutableSpeaking.value = null
            if (!ok) onUnavailable()
        }
    }

    /** Plays [parts] with the natural voice; returns the index of the first part not played. */
    private suspend fun playCloud(parts: List<String>, language: String, voice: String): Int = coroutineScope {
        val c = cloud ?: return@coroutineScope 0
        fun fetch(i: Int): Deferred<ByteArray?> = async(Dispatchers.IO) {
            try {
                c.audio(parts[i], language, voice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(TAG, "natural voice unavailable (${e::class.simpleName}); using the phone's voice")
                null
            }
        }
        var next = fetch(0)
        for (i in parts.indices) {
            val bytes = next.await() ?: return@coroutineScope i
            next = if (i + 1 < parts.size) fetch(i + 1) else CompletableDeferred(null)
            if (!play(bytes)) { next.cancel(); return@coroutineScope i }
        }
        parts.size
    }

    private suspend fun play(bytes: ByteArray): Boolean {
        val file = withContext(Dispatchers.IO) { File(context.cacheDir, CACHE_FILE).apply { writeBytes(bytes) } }
        return try {
            suspendCancellableCoroutine { cont ->
                val mp = MediaPlayer()
                val released = AtomicBoolean(false)
                fun release() { if (released.compareAndSet(false, true)) { runCatching { mp.release() }; if (player === mp) player = null } }
                fun finish(ok: Boolean) { release(); if (cont.isActive) cont.resume(ok) }
                player = mp
                cont.invokeOnCancellation { runCatching { mp.stop() }; release() }
                try {
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    mp.setDataSource(file.absolutePath)
                    mp.setOnPreparedListener { it.start() }
                    mp.setOnCompletionListener { finish(true) }
                    mp.setOnErrorListener { _, _, _ -> finish(false); true }
                    mp.prepareAsync()
                } catch (e: Exception) {
                    finish(false)
                }
            }
        } finally {
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { file.delete() }
        }
    }

    private fun device(messageId: String, parts: List<String>, lang: String) {
        if (mutableSpeaking.value != messageId || parts.isEmpty()) return
        engine {
            val t = tts ?: return@engine
            val locale = Locale.forLanguageTag(lang)
            if (t.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) t.language = locale
            parts.forEachIndexed { i, p ->
                val id = "$messageId#$i"
                if (i == parts.lastIndex) lastUtterance = id
                t.speak(p, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), id)
            }
        }
    }

    private fun halt() {
        job?.cancel(); job = null
        player?.let { p -> runCatching { p.stop() } }
        pending = null
        tts?.stop()
    }

    fun stop() {
        halt()
        mutableSpeaking.value = null
    }

    fun toggle(messageId: String, markdown: String, fallbackLanguageTag: String) {
        if (speakingId.value == messageId) stop() else speak(messageId, markdown, fallbackLanguageTag)
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    companion object {
        private const val TAG = "EfAiVoice"
        const val PREVIEW_PREFIX = "preview:"
        /** Short chunks let the first words start quickly; the rest is fetched while playing. */
        private const val CLOUD_CHUNK = 400
        private const val CACHE_FILE = "efai-voice.mp3"
    }
}
