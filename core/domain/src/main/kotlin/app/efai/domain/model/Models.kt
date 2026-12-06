package app.efai.domain.model

import app.efai.protocol.TaskKind
import app.efai.protocol.Tier

enum class MessageRole { USER, ASSISTANT }

enum class MessageStatus {
    /** Fully received (assistant) or sent (user). */
    COMPLETE,
    /** Assistant text still streaming in. */
    STREAMING,
    /** The request failed; [Message.errorCode] says why. Never shown as a real answer. */
    FAILED,
    /** The user cancelled; any partial text is kept and marked as such. */
    CANCELLED,
}

/** Conversation "mode": which area of the universe it was started from. */
enum class ConversationMode { TALK, EXPLORE, CREATE }

data class Conversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val savedAsPlanet: Boolean = false,
    val mode: ConversationMode = ConversationMode.TALK,
    val tier: Tier = Tier.FAST,
    /** Deterministic seed for this conversation's orbit / planet look. */
    val orbitSeed: Long,
    /** "Conversation seed" origin: the conversation and message this one branched from. */
    val originConversationId: String? = null,
    val originExcerpt: String? = null,
    val draft: String = "",
)

data class Message(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val createdAt: Long,
    val status: MessageStatus = MessageStatus.COMPLETE,
    val task: TaskKind = TaskKind.CHAT,
    val modelRole: String? = null,
    val errorCode: String? = null,
    /** "Save answer": the user starred this message. */
    val starred: Boolean = false,
    /** Living object (plan, quiz, ...) produced from this answer, if any. */
    val objectId: String? = null,
)

enum class LiveObjectKind { PLAN, QUIZ, FLASHCARDS, IDEAS, STORY }

fun LiveObjectKind.toTask(): TaskKind = when (this) {
    LiveObjectKind.PLAN -> TaskKind.PLAN
    LiveObjectKind.QUIZ -> TaskKind.QUIZ
    LiveObjectKind.FLASHCARDS -> TaskKind.FLASHCARDS
    LiveObjectKind.IDEAS -> TaskKind.IDEAS
    LiveObjectKind.STORY -> TaskKind.STORY
}

/** A schema-validated "living answer" (task planet, quiz, idea board, ...). [payloadJson] is validated JSON. */
data class LiveObject(
    val id: String,
    val kind: LiveObjectKind,
    val title: String,
    val payloadJson: String,
    val conversationId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A note the user explicitly chose to keep in "world memory". Never collected silently. */
data class MemoryNote(
    val id: String,
    val text: String,
    val createdAt: Long,
)

/** Connection state shown honestly in the UI. */
enum class ConnectionState {
    UNKNOWN,
    NOT_CONFIGURED,
    OFFLINE,
    CONNECTED,
    LIMITED,
    QUOTA_EXHAUSTED,
    SERVER_UNAVAILABLE,
}
