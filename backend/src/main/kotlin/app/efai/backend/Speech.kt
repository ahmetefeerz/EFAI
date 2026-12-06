package app.efai.backend

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/** A neural voice: Azure voice name and its locale. */
data class Voice(val name: String, val locale: String, val multilingual: Boolean = false)

/** The read-aloud boundary. Azure AI Speech today; another TTS provider later behind the same call. */
interface SpeechSynth {
    /** Returns MP3 bytes. Throws [UpstreamException] on provider failure. */
    suspend fun synthesize(text: String, voice: Voice): ByteArray
}

object Voices {
    private val defaults = mapOf(
        "tr" to Triple("tr-TR-EmelNeural", "tr-TR-AhmetNeural", "tr-TR"),
        "en" to Triple("en-US-JennyNeural", "en-US-GuyNeural", "en-US"),
        "de" to Triple("de-DE-KatjaNeural", "de-DE-ConradNeural", "de-DE"),
        "fr" to Triple("fr-FR-DeniseNeural", "fr-FR-HenriNeural", "fr-FR"),
        "es" to Triple("es-ES-ElviraNeural", "es-ES-AlvaroNeural", "es-ES"),
        "ar" to Triple("ar-SA-ZariyahNeural", "ar-SA-HamedNeural", "ar-SA"),
    )

    /**
     * Voice for an app language and a [app.efai.protocol.VoiceCatalog] key. Multilingual catalog voices
     * speak the language via <lang>; "female"/"male" use the language's standard voice, which env
     * VOICE_TR_FEMALE etc. can override.
     */
    fun forLanguage(language: String, gender: String, overrides: Map<String, String> = emptyMap()): Voice? {
        val (f, m, locale) = defaults[language] ?: return null
        app.efai.protocol.VoiceCatalog.find(gender)?.azureName?.let { return Voice(it, locale, multilingual = true) }
        val male = gender == "male"
        val key = "VOICE_${language.uppercase()}_${if (male) "MALE" else "FEMALE"}"
        return Voice(overrides[key] ?: if (male) m else f, locale)
    }

    fun escapeXml(s: String): String = buildString(s.length + 16) {
        for (c in s) when (c) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;")
            '"' -> append("&quot;"); '\'' -> append("&apos;")
            in '\u0000'..'\u0008', '\u000B', '\u000C', in '\u000E'..'\u001F', '\u007F' -> append(' ')
            else -> append(c)
        }
    }

    fun ssml(text: String, v: Voice): String =
        "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='${v.locale}'>" +
            "<voice name='${escapeXml(v.name)}'>" +
            (if (v.multilingual) "<lang xml:lang='${v.locale}'>${escapeXml(text)}</lang>" else escapeXml(text)) +
            "</voice></speak>"
}

/** Azure AI Speech REST client. The key lives only here and is never logged; text is never logged. */
class AzureSpeech(private val config: ServerConfig, private val client: HttpClient = GroqUpstream.defaultClient(config)) : SpeechSynth {
    override suspend fun synthesize(text: String, voice: Voice): ByteArray {
        val resp = try {
            client.post("https://${config.azureSpeechRegion}.tts.speech.microsoft.com/cognitiveservices/v1") {
                header("Ocp-Apim-Subscription-Key", config.azureSpeechKey)
                header("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
                header("User-Agent", "efai-backend")
                contentType(ContentType("application", "ssml+xml"))
                setBody(Voices.ssml(text, voice))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val timeout = e::class.simpleName?.contains("Timeout", ignoreCase = true) == true
            throw UpstreamException(0, null, "Speech network error", timeout = timeout)
        }
        if (!resp.status.isSuccess()) {
            runCatching { resp.bodyAsText() } // drain; never log
            throw UpstreamException(resp.status.value, null, "Speech status ${resp.status.value}")
        }
        return resp.readRawBytes()
    }
}

/** Daily character budgets (per user and global) so read-aloud stays inside the provider's free tier. */
class CharBudget(
    private val perUser: Int,
    private val global: Int,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val counts = ConcurrentHashMap<String, Pair<Long, Int>>()

    @Synchronized
    fun tryConsume(subject: String, chars: Int): Boolean {
        val day = clock() / 86_400_000
        fun used(k: String) = counts[k]?.takeIf { it.first == day }?.second ?: 0
        val u = used("u:$subject"); val g = used("*")
        if (u + chars > perUser || g + chars > global) return false
        counts["u:$subject"] = day to u + chars
        counts["*"] = day to g + chars
        return true
    }

    fun prune() {
        val day = clock() / 86_400_000
        counts.entries.removeIf { it.value.first != day }
    }
}
