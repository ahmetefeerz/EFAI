package app.efai.domain.chat

import app.efai.domain.model.Conversation
import app.efai.domain.model.Message
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.domain.model.ResponseLanguage
import app.efai.protocol.ChatMessageDto
import app.efai.protocol.ChatRole
import app.efai.protocol.Limits
import app.efai.protocol.TaskKind
import kotlin.math.abs

/** Follow-up actions offered under every assistant answer. */
enum class ContinuationAction(val task: TaskKind?) {
    EXPLAIN(TaskKind.EXPLAIN),
    SHORTER(TaskKind.SHORTER),
    EXAMPLE(TaskKind.EXAMPLE),
    TO_TASK(TaskKind.PLAN),
    MINI_GAME(TaskKind.QUIZ),
    /** Local-only: marks the conversation as a planet in My Universe. */
    SAVE_AS_PLANET(null),
}

object FollowUpPrompts {
    private val TEXTS: Map<String, Map<ContinuationAction, String>> = mapOf(
        "tr" to mapOf(
            ContinuationAction.EXPLAIN to "Bunu daha ayrıntılı açıkla.",
            ContinuationAction.SHORTER to "Bunu daha kısa anlat.",
            ContinuationAction.EXAMPLE to "Somut bir örnek ver.",
            ContinuationAction.TO_TASK to "Bunu adım adım bir görev listesine çevir.",
            ContinuationAction.MINI_GAME to "Bundan kısa bir mini oyun (quiz) yap.",
        ),
        "en" to mapOf(
            ContinuationAction.EXPLAIN to "Explain that in more depth.",
            ContinuationAction.SHORTER to "Say that more briefly.",
            ContinuationAction.EXAMPLE to "Give me a concrete example.",
            ContinuationAction.TO_TASK to "Turn this into a step-by-step task list.",
            ContinuationAction.MINI_GAME to "Make a short quiz game from this.",
        ),
        "de" to mapOf(
            ContinuationAction.EXPLAIN to "Erkläre das ausführlicher.",
            ContinuationAction.SHORTER to "Fasse das kürzer zusammen.",
            ContinuationAction.EXAMPLE to "Gib mir ein konkretes Beispiel.",
            ContinuationAction.TO_TASK to "Mach daraus eine Schritt-für-Schritt-Aufgabenliste.",
            ContinuationAction.MINI_GAME to "Mach daraus ein kurzes Quiz.",
        ),
        "fr" to mapOf(
            ContinuationAction.EXPLAIN to "Explique cela plus en détail.",
            ContinuationAction.SHORTER to "Dis-le plus brièvement.",
            ContinuationAction.EXAMPLE to "Donne-moi un exemple concret.",
            ContinuationAction.TO_TASK to "Transforme cela en liste de tâches étape par étape.",
            ContinuationAction.MINI_GAME to "Fais-en un court quiz.",
        ),
        "es" to mapOf(
            ContinuationAction.EXPLAIN to "Explícalo con más detalle.",
            ContinuationAction.SHORTER to "Dilo de forma más breve.",
            ContinuationAction.EXAMPLE to "Dame un ejemplo concreto.",
            ContinuationAction.TO_TASK to "Conviértelo en una lista de tareas paso a paso.",
            ContinuationAction.MINI_GAME to "Haz un quiz corto con esto.",
        ),
        "ar" to mapOf(
            ContinuationAction.EXPLAIN to "اشرح ذلك بمزيد من التفصيل.",
            ContinuationAction.SHORTER to "قل ذلك بإيجاز أكبر.",
            ContinuationAction.EXAMPLE to "أعطني مثالاً ملموساً.",
            ContinuationAction.TO_TASK to "حوّل هذا إلى قائمة مهام خطوة بخطوة.",
            ContinuationAction.MINI_GAME to "اصنع من هذا اختباراً قصيراً.",
        ),
    )

    /**
     * The visible user turn that a continuation adds to the conversation, in the answer language if
     * one is chosen, otherwise in the app's UI language ([uiLanguage], a BCP-47 primary tag).
     */
    fun userText(action: ContinuationAction, language: ResponseLanguage, uiLanguage: String = "tr"): String {
        if (action == ContinuationAction.SAVE_AS_PLANET) return ""
        val tag = language.tag ?: uiLanguage.takeIf { it in TEXTS } ?: "tr"
        return TEXTS.getValue(tag).getValue(action)
    }
}

/** Builds the request history sent to the backend from the local conversation. */
object HistoryBuilder {
    /**
     * Uses only completed turns (failed/cancelled assistant turns are not sent as if they were
     * answers), keeps the most recent messages within the protocol limits.
     */
    fun build(messages: List<Message>): List<ChatMessageDto> {
        val usable = messages.filter {
            it.content.isNotBlank() && (it.role == MessageRole.USER || it.status == MessageStatus.COMPLETE)
        }
        val out = ArrayDeque<ChatMessageDto>()
        var total = 0
        for (m in usable.asReversed()) {
            val content = m.content.take(Limits.MAX_MESSAGE_CHARS)
            if (out.size >= Limits.MAX_MESSAGES || total + content.length > Limits.MAX_TOTAL_CHARS) break
            total += content.length
            out.addFirst(ChatMessageDto(if (m.role == MessageRole.USER) ChatRole.USER else ChatRole.ASSISTANT, content))
        }
        // The API expects the history to start with a user turn.
        while (out.isNotEmpty() && out.first().role != ChatRole.USER) out.removeFirst()
        return out.toList()
    }
}

/** Local title from the first user message — no extra model call (saves free-tier quota). */
object Titles {
    fun fromFirstMessage(text: String, max: Int = 42): String {
        val firstLine = text.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val sentence = firstLine.split(Regex("(?<=[.!?])\\s")).first().trim().trimEnd('.', '!', '?', ':')
        if (sentence.isEmpty()) return ""
        return if (sentence.length <= max) sentence else sentence.take(max - 1).trimEnd() + "…"
    }
}

/** Visual identity of a conversation planet: hue + topic icon, derived without any network call. */
enum class PlanetIcon { GENERAL, CODE, LEARN, PLAN, STORY, IDEA }

data class PlanetLook(val hue: Float, val icon: PlanetIcon)

object PlanetLooks {
    private val keywords = mapOf(
        PlanetIcon.CODE to listOf("kod", "code", "kotlin", "python", "hata", "bug", "fonksiyon", "api", "sql"),
        PlanetIcon.LEARN to listOf("öğren", "nedir", "neden", "nasıl", "açıkla", "learn", "what is", "why"),
        PlanetIcon.PLAN to listOf("plan", "görev", "hedef", "program", "takvim", "todo", "liste"),
        PlanetIcon.STORY to listOf("hikaye", "hikâye", "masal", "karakter", "story", "şiir", "poem"),
        PlanetIcon.IDEA to listOf("fikir", "idea", "beyin fırtınası", "öneri", "isim"),
    )

    fun of(conversation: Conversation, firstUserText: String? = null): PlanetLook {
        val text = (conversation.title + " " + (firstUserText ?: "")).lowercase()
        val icon = keywords.entries.firstOrNull { (_, words) -> words.any { it in text } }?.key ?: PlanetIcon.GENERAL
        val hue = (abs(conversation.orbitSeed % 1000L) / 1000f)
        return PlanetLook(hue, icon)
    }
}

/**
 * "Thought physics": a purely visual metaphor for the *shape* of an answer
 * (crystal for technical/structured, nebula for narrative, constellation for lists).
 * It says nothing about correctness and is never presented as such.
 */
enum class ThoughtShape { PLAIN, CRYSTAL, NEBULA, CONSTELLATION }

object ThoughtShapes {
    fun classify(text: String): ThoughtShape {
        if (text.isBlank()) return ThoughtShape.PLAIN
        val lines = text.lines()
        val codeFences = Regex("```").findAll(text).count()
        val bulletLines = lines.count { it.trimStart().let { l -> l.startsWith("- ") || l.startsWith("* ") || Regex("^\\d+[.)] ").containsMatchIn(l) } }
        val words = text.split(Regex("\\s+")).size
        return when {
            codeFences >= 2 -> ThoughtShape.CRYSTAL
            bulletLines >= 3 -> ThoughtShape.CONSTELLATION
            words > 120 && bulletLines == 0 -> ThoughtShape.NEBULA
            else -> ThoughtShape.PLAIN
        }
    }
}

/** Plain-text / Markdown export of one conversation (user-initiated only). */
object ConversationExport {
    fun markdown(conversation: Conversation, messages: List<Message>): String = buildString {
        append("# ").append(conversation.title.ifBlank { "EfAi" }).append("\n\n")
        for (m in messages) {
            if (m.content.isBlank()) continue
            val who = if (m.role == MessageRole.USER) "Sen" else "EfAi"
            val note = when (m.status) {
                MessageStatus.CANCELLED -> " _(iptal edildi)_"
                MessageStatus.FAILED -> " _(gönderilemedi)_"
                else -> ""
            }
            append("**").append(who).append("**").append(note).append("\n\n").append(m.content.trim()).append("\n\n")
        }
        append("---\nEfAi ile dışa aktarıldı. Yapay zekâ yanıtları hata içerebilir.\n")
    }
}

/** Seasonal tint for "local seasons" (date-based, no location tracking). 0=winter,1=spring,2=summer,3=autumn. */
object Seasons {
    fun forMonth(month1to12: Int): Int = when (month1to12) {
        12, 1, 2 -> 0
        3, 4, 5 -> 1
        6, 7, 8 -> 2
        else -> 3
    }
}
