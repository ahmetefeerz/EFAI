package app.efai.core.data.repo

import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.db.MemoryNoteEntity
import app.efai.domain.model.LiveObject
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.model.MemoryNote
import app.efai.protocol.EfAiJson
import app.efai.protocol.Limits
import app.efai.protocol.PlanObject
import app.efai.protocol.StructuredValidator
import app.efai.protocol.TaskKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** Living answers: plans, quizzes, flashcards, idea boards and story cards. */
class LiveObjectRepository(private val db: EfAiDatabase, private val cipher: ContentCipher, private val clock: () -> Long = System::currentTimeMillis) {

    fun observeAll(): Flow<List<LiveObject>> = db.objects().observeAll().map { l -> l.map { it.toDomain(cipher) } }
    fun observe(id: String): Flow<LiveObject?> = db.objects().observe(id).map { it?.toDomain(cipher) }

    /** Stores [payloadJson] only after it passes the shared schema validator. */
    suspend fun create(kind: LiveObjectKind, title: String, payloadJson: String, conversationId: String?): LiveObject {
        StructuredValidator.parse(kind.task(), payloadJson)
        val now = clock()
        val o = LiveObject(UUID.randomUUID().toString(), kind, title.take(80), payloadJson, conversationId, now, now)
        db.objects().upsert(o.toEntity(cipher))
        return o
    }

    /** Saves an edited object (e.g. ticked plan steps, moved ideas) after re-validation. */
    suspend fun update(o: LiveObject) {
        StructuredValidator.parse(o.kind.task(), o.payloadJson)
        db.objects().upsert(o.copy(updatedAt = clock()).toEntity(cipher))
    }

    suspend fun delete(id: String) = db.objects().delete(id)

    /** A blank, user-made plan (works offline). */
    suspend fun createEmptyPlan(title: String): LiveObject {
        val plan = PlanObject(title.take(80).ifBlank { "Plan" }, listOf(app.efai.protocol.PlanStep("…")))
        return create(LiveObjectKind.PLAN, plan.title, EfAiJson.encodeToString(PlanObject.serializer(), plan), null)
    }

    private fun LiveObjectKind.task(): TaskKind = when (this) {
        LiveObjectKind.PLAN -> TaskKind.PLAN; LiveObjectKind.QUIZ -> TaskKind.QUIZ
        LiveObjectKind.FLASHCARDS -> TaskKind.FLASHCARDS; LiveObjectKind.IDEAS -> TaskKind.IDEAS
        LiveObjectKind.STORY -> TaskKind.STORY
    }
}

/** "World memory": notes the user explicitly saves; visible, editable and resettable. */
class MemoryRepository(private val db: EfAiDatabase, private val cipher: ContentCipher, private val clock: () -> Long = System::currentTimeMillis) {
    fun observeAll(): Flow<List<MemoryNote>> = db.memory().observeAll().map { l -> l.map { it.toDomain(cipher) } }

    suspend fun add(text: String): Boolean {
        val clean = text.trim().take(Limits.MAX_MEMORY_CHARS)
        if (clean.isEmpty()) return false
        if (db.memory().all().size >= Limits.MAX_MEMORY_ITEMS) return false
        db.memory().insert(MemoryNoteEntity(UUID.randomUUID().toString(), cipher.encrypt(clean), clock()))
        return true
    }

    suspend fun delete(id: String) = db.memory().delete(id)
    suspend fun clear() = db.memory().deleteAll()
    suspend fun texts(): List<String> = db.memory().all().map { cipher.decrypt(it.text) }.take(Limits.MAX_MEMORY_ITEMS)
}
