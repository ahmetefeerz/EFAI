package app.efai.core.data.repo

import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.db.ConversationEntity
import app.efai.core.data.db.LiveObjectEntity
import app.efai.core.data.db.MemoryNoteEntity
import app.efai.core.data.db.MessageEntity
import app.efai.domain.model.Conversation
import app.efai.domain.model.ConversationMode
import app.efai.domain.model.LiveObject
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.model.MemoryNote
import app.efai.domain.model.Message
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.protocol.TaskKind
import app.efai.protocol.Tier

internal inline fun <reified E : Enum<E>> enumOf(name: String, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default

internal fun ConversationEntity.toDomain(c: ContentCipher) = Conversation(
    id = id, title = c.decrypt(title), createdAt = createdAt, updatedAt = updatedAt, pinned = pinned,
    archived = archived, savedAsPlanet = savedAsPlanet, mode = enumOf(mode, ConversationMode.TALK),
    tier = enumOf(tier, Tier.FAST), orbitSeed = orbitSeed, originConversationId = originConversationId,
    originExcerpt = originExcerpt?.let(c::decrypt), draft = c.decrypt(draft),
)

internal fun Conversation.toEntity(c: ContentCipher) = ConversationEntity(
    id = id, title = c.encrypt(title), createdAt = createdAt, updatedAt = updatedAt, pinned = pinned,
    archived = archived, savedAsPlanet = savedAsPlanet, mode = mode.name, tier = tier.name, orbitSeed = orbitSeed,
    originConversationId = originConversationId, originExcerpt = originExcerpt?.let(c::encrypt), draft = c.encrypt(draft),
)

internal fun MessageEntity.toDomain(c: ContentCipher) = Message(
    id = id, conversationId = conversationId, role = enumOf(role, MessageRole.USER), content = c.decrypt(content),
    createdAt = createdAt, status = enumOf(status, MessageStatus.COMPLETE), task = enumOf(task, TaskKind.CHAT),
    modelRole = modelRole, errorCode = errorCode, starred = starred, objectId = objectId,
)

internal fun Message.toEntity(c: ContentCipher) = MessageEntity(
    id = id, conversationId = conversationId, role = role.name, content = c.encrypt(content), createdAt = createdAt,
    status = status.name, task = task.name, modelRole = modelRole, errorCode = errorCode, starred = starred, objectId = objectId,
)

internal fun LiveObjectEntity.toDomain(c: ContentCipher) = LiveObject(
    id = id, kind = enumOf(kind, LiveObjectKind.PLAN), title = c.decrypt(title), payloadJson = c.decrypt(payload),
    conversationId = conversationId, createdAt = createdAt, updatedAt = updatedAt,
)

internal fun LiveObject.toEntity(c: ContentCipher) = LiveObjectEntity(
    id = id, kind = kind.name, title = c.encrypt(title), payload = c.encrypt(payloadJson),
    conversationId = conversationId, createdAt = createdAt, updatedAt = updatedAt,
)

internal fun MemoryNoteEntity.toDomain(c: ContentCipher) = MemoryNote(id, c.decrypt(text), createdAt)
