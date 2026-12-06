package app.efai.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * "Living answers": schema-bound objects that an answer can be turned into.
 *
 * The model is asked for JSON in one of these shapes. Output is parsed and then
 * validated/sanitised by [StructuredValidator] on both the backend and the client.
 * Nothing in here is ever executed — these are plain data rendered by app components.
 */
@Serializable
data class PlanObject(
    val title: String,
    val steps: List<PlanStep>,
)

@Serializable
data class PlanStep(
    val text: String,
    val done: Boolean = false,
)

@Serializable
data class QuizObject(
    val title: String,
    val questions: List<QuizQuestion>,
)

@Serializable
data class QuizQuestion(
    val prompt: String,
    val options: List<String>,
    @SerialName("answerIndex") val answerIndex: Int,
    val explanation: String? = null,
)

@Serializable
data class FlashcardDeck(
    val title: String,
    val cards: List<Flashcard>,
)

@Serializable
data class Flashcard(
    val front: String,
    val back: String,
)

@Serializable
data class IdeaBoard(
    val title: String,
    val ideas: List<Idea>,
)

@Serializable
data class Idea(
    val text: String,
    val x: Float = 0f,
    val y: Float = 0f,
)

@Serializable
data class StoryCard(
    val title: String,
    val character: String,
    val setting: String,
    val scene: String,
)

/**
 * A 3D character designed by the model from the user's description. Every field maps onto a fixed
 * set of procedural options; unknown values are rejected or clamped, never interpreted as code.
 */
@Serializable
data class AvatarSpec(
    val name: String,
    /** orb | prism | gyro | lotus */
    val form: String,
    /** Hue in degrees, 0..360. */
    val hue: Float,
    /** matte | glossy | metal | glow */
    val surface: String,
    /** vivid | focused | calm | dim */
    val tone: String,
    /** none | ring | moons | band */
    val detail: String,
    /** drift | breathe | spin */
    val motion: String,
    val summary: String,
)

class StructuredValidationException(message: String) : Exception(message)

object StructuredValidator {
    const val MAX_TITLE = 80
    const val MAX_LINE = 240
    const val MAX_LONG = 1_200

    fun parse(kind: TaskKind, json: String): Any = when (kind) {
        TaskKind.PLAN -> plan(json)
        TaskKind.QUIZ -> quiz(json)
        TaskKind.FLASHCARDS -> flashcards(json)
        TaskKind.IDEAS -> ideas(json)
        TaskKind.STORY -> story(json)
        TaskKind.AVATAR -> avatar(json)
        else -> throw StructuredValidationException("Task $kind is not structured")
    }

    fun plan(json: String): PlanObject {
        val raw = decode<PlanObject>(json)
        val steps = raw.steps.map { PlanStep(clean(it.text, MAX_LINE), it.done) }.filter { it.text.isNotEmpty() }
        require(steps.size in 1..12) { "Plan must have 1-12 steps (was ${steps.size})" }
        return PlanObject(title(raw.title), steps)
    }

    fun quiz(json: String): QuizObject {
        val raw = decode<QuizObject>(json)
        val questions = raw.questions.map { q ->
            val options = q.options.map { clean(it, MAX_LINE) }
            require(options.size in 2..4) { "Each question needs 2-4 options" }
            require(options.all { it.isNotEmpty() }) { "Options must not be empty" }
            require(q.answerIndex in options.indices) { "answerIndex out of range" }
            QuizQuestion(
                prompt = clean(q.prompt, MAX_LINE).also { require(it.isNotEmpty()) { "Empty question" } },
                options = options,
                answerIndex = q.answerIndex,
                explanation = q.explanation?.let { clean(it, MAX_LINE) }?.ifEmpty { null },
            )
        }
        require(questions.size in 1..8) { "Quiz must have 1-8 questions" }
        return QuizObject(title(raw.title), questions)
    }

    fun flashcards(json: String): FlashcardDeck {
        val raw = decode<FlashcardDeck>(json)
        val cards = raw.cards.map { Flashcard(clean(it.front, MAX_LINE), clean(it.back, MAX_LINE)) }
            .filter { it.front.isNotEmpty() && it.back.isNotEmpty() }
        require(cards.size in 1..16) { "Deck must have 1-16 cards" }
        return FlashcardDeck(title(raw.title), cards)
    }

    fun ideas(json: String): IdeaBoard {
        val raw = decode<IdeaBoard>(json)
        val ideas = raw.ideas.map { Idea(clean(it.text, MAX_LINE), it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .filter { it.text.isNotEmpty() }
        require(ideas.size in 1..12) { "Board must have 1-12 ideas" }
        return IdeaBoard(title(raw.title), ideas)
    }

    fun story(json: String): StoryCard {
        val raw = decode<StoryCard>(json)
        val card = StoryCard(
            title = title(raw.title),
            character = clean(raw.character, MAX_LINE),
            setting = clean(raw.setting, MAX_LINE),
            scene = clean(raw.scene, MAX_LONG),
        )
        require(card.scene.isNotEmpty()) { "Story scene must not be empty" }
        return card
    }

    val AVATAR_FORMS = listOf("orb", "prism", "gyro", "lotus")
    val AVATAR_SURFACES = listOf("matte", "glossy", "metal", "glow")
    val AVATAR_TONES = listOf("vivid", "focused", "calm", "dim")
    val AVATAR_DETAILS = listOf("none", "ring", "moons", "band")
    val AVATAR_MOTIONS = listOf("drift", "breathe", "spin")

    fun avatar(json: String): AvatarSpec {
        val raw = decode<AvatarSpec>(json)
        fun pick(v: String, allowed: List<String>, field: String): String {
            val k = v.trim().lowercase()
            require(k in allowed) { "Unknown $field '$k'" }
            return k
        }
        require(raw.hue.isFinite()) { "hue must be a number" }
        return AvatarSpec(
            name = clean(raw.name, 24).ifEmpty { "EfAi" },
            form = pick(raw.form, AVATAR_FORMS, "form"),
            hue = ((raw.hue % 360f) + 360f) % 360f,
            surface = pick(raw.surface, AVATAR_SURFACES, "surface"),
            tone = pick(raw.tone, AVATAR_TONES, "tone"),
            detail = pick(raw.detail, AVATAR_DETAILS, "detail"),
            motion = pick(raw.motion, AVATAR_MOTIONS, "motion"),
            summary = clean(raw.summary, MAX_LINE),
        )
    }

    /** Extracts the first top-level JSON object from model output (models sometimes wrap it in prose or fences). */
    fun extractJsonObject(text: String): String {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw StructuredValidationException("No JSON object in output")
        return text.substring(start, end + 1)
    }

    private inline fun <reified T> decode(json: String): T = try {
        EfAiJson.decodeFromString<T>(extractJsonObject(json))
    } catch (e: SerializationException) {
        throw StructuredValidationException("Schema mismatch: ${e.message?.take(120)}")
    } catch (e: IllegalArgumentException) {
        throw StructuredValidationException("Schema mismatch: ${e.message?.take(120)}")
    }

    private fun title(raw: String): String = clean(raw, MAX_TITLE).ifEmpty { "EfAi" }

    /** Strips control characters (keeps newlines/tabs), collapses whitespace runs, trims and caps length. */
    fun clean(raw: String, max: Int): String {
        val sb = StringBuilder(minOf(raw.length, max))
        for (ch in raw) {
            if (ch == '\n' || ch == '\t' || !ch.isISOControl()) sb.append(ch)
        }
        val collapsed = sb.toString().replace(Regex("[ \\t]{2,}"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
        return if (collapsed.length <= max) collapsed else collapsed.take(max - 1).trimEnd() + "…"
    }

    private fun require(condition: Boolean, message: () -> String) {
        if (!condition) throw StructuredValidationException(message())
    }
}
