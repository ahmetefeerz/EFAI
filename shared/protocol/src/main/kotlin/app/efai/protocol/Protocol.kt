package app.efai.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire protocol between the EfAi Android client and the EfAi backend proxy.
 *
 * The client never talks to Groq directly and never sees provider model ids:
 * it asks for a [Tier] and a [TaskKind]; the backend's model router picks an
 * allow-listed model.
 */
object ProtocolVersion {
    const val CURRENT = 1
}

val EfAiJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@Serializable
data class SessionRequest(
    val installId: String,
    val clientVersion: String,
)

@Serializable
data class SessionResponse(
    val token: String,
    val expiresAtEpochSec: Long,
)

@Serializable
enum class Tier {
    @SerialName("fast") FAST,
    @SerialName("deep") DEEP,
}

/** What the request is for. Drives prompt shaping and model-role selection on the backend. */
@Serializable
enum class TaskKind(val structured: Boolean) {
    @SerialName("chat") CHAT(false),
    @SerialName("explain") EXPLAIN(false),
    @SerialName("shorter") SHORTER(false),
    @SerialName("example") EXAMPLE(false),
    @SerialName("plan") PLAN(true),
    @SerialName("quiz") QUIZ(true),
    @SerialName("flashcards") FLASHCARDS(true),
    @SerialName("ideas") IDEAS(true),
    @SerialName("story") STORY(true),
    /** Design a 3D character from the user's description; answered as an [AvatarSpec]. */
    @SerialName("avatar") AVATAR(true),
}

@Serializable
enum class ChatRole {
    @SerialName("user") USER,
    @SerialName("assistant") ASSISTANT,
}

@Serializable
data class ChatMessageDto(
    val role: ChatRole,
    val content: String,
)

@Serializable
data class ChatRequest(
    val messages: List<ChatMessageDto>,
    val tier: Tier = Tier.FAST,
    val task: TaskKind = TaskKind.CHAT,
    /** BCP-47 language tag the answer should use, or null for "match the user's message". */
    val language: String? = null,
    val stream: Boolean = true,
    /** User-curated "world memory" notes the user explicitly chose to share. */
    val memory: List<String> = emptyList(),
    /** A plain-text document the user attached. Only accepted with [Tier.FAST]. */
    val attachment: DocumentAttachment? = null,
)

@Serializable
data class DocumentAttachment(
    val name: String,
    val text: String,
)

@Serializable
data class ChatResponse(
    val text: String,
    /** Model *role* (fast / deep / structured / fallback), never a provider model id. */
    val modelRole: String,
)

// ---- Server-sent event payloads for streaming chat ----

object StreamEvents {
    const val META = "meta"
    const val DELTA = "delta"
    const val DONE = "done"
    const val ERROR = "error"
}

@Serializable
data class StreamMeta(val modelRole: String)

@Serializable
data class StreamDelta(val text: String)

@Serializable
data class StreamDone(val finishReason: String? = null)

@Serializable
enum class ErrorCode {
    BAD_REQUEST,
    UNAUTHORIZED,
    RATE_LIMITED,
    QUOTA_EXHAUSTED,
    PAYLOAD_TOO_LARGE,
    NOT_CONFIGURED,
    NO_MODEL_AVAILABLE,
    UPSTREAM_AUTH,
    UPSTREAM_UNAVAILABLE,
    TIMEOUT,
    INTERNAL,
}

@Serializable
data class ErrorBody(
    val code: ErrorCode,
    val message: String,
    val retryAfterSec: Long? = null,
)

@Serializable
data class StatusResponse(
    val ok: Boolean,
    val configured: Boolean,
    /** Which model roles currently have at least one allow-listed, reachable model. */
    val roles: Map<String, Boolean>,
    val paidRoutingEnabled: Boolean,
    val serverVersion: String,
    val protocolVersion: Int = ProtocolVersion.CURRENT,
    /** True when the server can read answers aloud with a natural (cloud) voice via /v1/speech. */
    val speech: Boolean = false,
)

/** Read-aloud request; the answer is `audio/mpeg`. [voice] is a [VoiceCatalog] key. */
@Serializable
data class SpeechRequest(
    val text: String,
    val language: String,
    val voice: String = "female",
)

/**
 * One selectable natural voice. "female"/"male" are the standard voice of the answer's language;
 * the others are multilingual voices that speak every app language (HD = the most natural ones).
 * [azureName] is the provider voice name (operator detail, not a secret).
 */
data class VoiceOption(val key: String, val label: String, val female: Boolean, val hd: Boolean, val azureName: String?)

/** Natural voices the app can offer and the server accepts (same list on Ktor and Vercel). */
object VoiceCatalog {
    val ALL: List<VoiceOption> = listOf(
        VoiceOption("ava-hd", "Ava HD", female = true, hd = true, azureName = "en-US-Ava:DragonHDLatestNeural"),
        VoiceOption("emma-hd", "Emma HD", female = true, hd = true, azureName = "en-US-Emma:DragonHDLatestNeural"),
        VoiceOption("ava", "Ava", female = true, hd = false, azureName = "en-US-AvaMultilingualNeural"),
        VoiceOption("emma", "Emma", female = true, hd = false, azureName = "en-US-EmmaMultilingualNeural"),
        VoiceOption("seraphina", "Seraphina", female = true, hd = false, azureName = "de-DE-SeraphinaMultilingualNeural"),
        VoiceOption("vivienne", "Vivienne", female = true, hd = false, azureName = "fr-FR-VivienneMultilingualNeural"),
        VoiceOption("female", "Standart", female = true, hd = false, azureName = null),
        VoiceOption("andrew-hd", "Andrew HD", female = false, hd = true, azureName = "en-US-Andrew:DragonHDLatestNeural"),
        VoiceOption("brian-hd", "Brian HD", female = false, hd = true, azureName = "en-US-Brian:DragonHDLatestNeural"),
        VoiceOption("andrew", "Andrew", female = false, hd = false, azureName = "en-US-AndrewMultilingualNeural"),
        VoiceOption("brian", "Brian", female = false, hd = false, azureName = "en-US-BrianMultilingualNeural"),
        VoiceOption("florian", "Florian", female = false, hd = false, azureName = "de-DE-FlorianMultilingualNeural"),
        VoiceOption("remy", "Remy", female = false, hd = false, azureName = "fr-FR-RemyMultilingualNeural"),
        VoiceOption("male", "Standart", female = false, hd = false, azureName = null),
    )
    const val DEFAULT_FEMALE = "ava-hd"
    const val DEFAULT_MALE = "andrew-hd"
    val KEYS: Set<String> = ALL.mapTo(LinkedHashSet()) { it.key }
    fun find(key: String): VoiceOption? = ALL.firstOrNull { it.key == key }
}

/** Why a user flags an AI answer (Play AI-generated content policy: in-app reporting). */
@Serializable
enum class ReportReason { OFFENSIVE, HARMFUL, SEXUAL, MISLEADING, OTHER }

/**
 * A user's report about one AI answer. [answer] is included only when the user leaves
 * "include the answer" on; nothing else from the conversation is sent.
 */
@Serializable
data class ReportRequest(
    val reason: ReportReason,
    val note: String = "",
    val answer: String? = null,
    val modelRole: String? = null,
    val language: String? = null,
)

@Serializable
data class ReportResponse(val id: String)

/** Shared request limits; enforced on the backend, pre-checked on the client. */
object Limits {
    const val MAX_MESSAGES = 40
    const val MAX_MESSAGE_CHARS = 8_000
    const val MAX_TOTAL_CHARS = 48_000
    const val MAX_MEMORY_ITEMS = 20
    const val MAX_MEMORY_CHARS = 300
    const val MAX_INSTALL_ID_CHARS = 64
    const val MAX_ATTACHMENT_CHARS = 24_000
    const val MAX_ATTACHMENT_NAME_CHARS = 120
    const val MAX_SPEECH_CHARS = 1_500
    const val MAX_REPORT_NOTE_CHARS = 500
    const val MAX_REPORT_ANSWER_CHARS = 4_000
    val SPEECH_VOICES: Set<String> get() = VoiceCatalog.KEYS
    /** Answer languages the app and backend support (BCP-47 primary tags). */
    val LANGUAGES: Set<String> = setOf("tr", "en", "de", "fr", "es", "ar")

    /** Shared request validation (backend enforces it; the client pre-checks). Returns an error or null. */
    fun validate(req: ChatRequest): String? {
        if (req.messages.isEmpty()) return "No messages"
        if (req.messages.size > MAX_MESSAGES) return "Too many messages"
        if (req.messages.any { it.content.length > MAX_MESSAGE_CHARS }) return "Message too long"
        if (req.messages.sumOf { it.content.length } > MAX_TOTAL_CHARS) return "Conversation too long"
        if (req.messages.last().role != ChatRole.USER) return "Last message must be from the user"
        if (req.memory.size > MAX_MEMORY_ITEMS) return "Too many memory notes"
        if (req.language != null && req.language !in LANGUAGES) return "Unsupported language"
        req.attachment?.let { a ->
            if (req.tier != Tier.FAST) return "Documents can only be used in Fast mode"
            if (a.name.length > MAX_ATTACHMENT_NAME_CHARS) return "Document name too long"
            if (a.text.isBlank()) return "Document is empty"
            if (a.text.length > MAX_ATTACHMENT_CHARS) return "Document too long"
        }
        return null
    }

    fun validate(req: ReportRequest): String? {
        if (req.note.length > MAX_REPORT_NOTE_CHARS) return "Note too long"
        if ((req.answer?.length ?: 0) > MAX_REPORT_ANSWER_CHARS) return "Answer too long"
        if (req.modelRole != null && req.modelRole.length > 16) return "Invalid model role"
        if (req.language != null && req.language !in LANGUAGES) return "Unsupported language"
        if (req.reason == ReportReason.OTHER && req.note.isBlank() && req.answer.isNullOrBlank()) return "Nothing to report"
        return null
    }

    fun validate(req: SpeechRequest): String? {
        if (req.text.isBlank()) return "Nothing to speak"
        if (req.text.length > MAX_SPEECH_CHARS) return "Text too long"
        if (req.language !in LANGUAGES) return "Unsupported language"
        if (req.voice !in SPEECH_VOICES) return "Unknown voice"
        return null
    }
}
