package app.efai.core.data.repo

import app.efai.core.data.crypto.ContentCipher
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.net.BackendClient
import app.efai.core.data.net.ChatErrorKind
import app.efai.core.data.net.ChatException
import app.efai.core.data.net.StreamChunk
import app.efai.core.data.settings.SettingsRepository
import app.efai.domain.chat.ContinuationAction
import app.efai.domain.chat.FollowUpPrompts
import app.efai.domain.chat.HistoryBuilder
import app.efai.domain.chat.ThoughtShape
import app.efai.domain.chat.ThoughtShapes
import app.efai.domain.chat.Titles
import app.efai.domain.model.Conversation
import app.efai.domain.model.ConversationMode
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.model.Message
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.protocol.ChatRequest
import app.efai.protocol.DocumentAttachment
import app.efai.protocol.FlashcardDeck
import app.efai.protocol.IdeaBoard
import app.efai.protocol.Limits
import app.efai.protocol.PlanObject
import app.efai.protocol.QuizObject
import app.efai.protocol.StoryCard
import app.efai.protocol.StructuredValidationException
import app.efai.protocol.StructuredValidator
import app.efai.protocol.TaskKind
import app.efai.protocol.Tier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Lifecycle of one AI request; the app turns these into scene/avatar reactions. */
sealed interface RequestEvent {
    val requestId: String
    val conversationId: String

    data class Started(override val requestId: String, override val conversationId: String, val orbitSeed: Long, val task: TaskKind) : RequestEvent
    data class FirstToken(override val requestId: String, override val conversationId: String) : RequestEvent
    data class Completed(override val requestId: String, override val conversationId: String, val shape: ThoughtShape, val objectId: String?) : RequestEvent
    data class Failed(override val requestId: String, override val conversationId: String, val kind: ChatErrorKind, val retryAfterSec: Long?) : RequestEvent
    data class Cancelled(override val requestId: String, override val conversationId: String) : RequestEvent
}

/**
 * Owns conversations and the request lifecycle. Requests run in the application scope so they
 * survive screen changes; the UI observes Room flows. Never fabricates an answer: failures are
 * stored as FAILED with an error code, cancellations keep partial text marked as cancelled.
 */
class ChatRepository(
    private val db: EfAiDatabase,
    private val cipher: ContentCipher,
    private val client: BackendClient,
    private val settings: SettingsRepository,
    private val memory: MemoryRepository,
    private val objects: LiveObjectRepository,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _events = MutableSharedFlow<RequestEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RequestEvent> = _events.asSharedFlow()

    /** conversationId -> requestId of the in-flight request. */
    private val _active = MutableStateFlow<Map<String, String>>(emptyMap())
    val active: StateFlow<Map<String, String>> = _active.asStateFlow()
    private val jobs = ConcurrentHashMap<String, Job>()

    /** Called once at start-up: a process death mid-stream leaves STREAMING rows behind. */
    suspend fun recoverInterrupted() { db.messages().failInterrupted() }

    fun observeConversations(): Flow<List<Conversation>> =
        db.conversations().observeAll().map { l -> l.map { it.toDomain(cipher) } }

    fun observeConversation(id: String): Flow<Conversation?> = db.conversations().observe(id).map { it?.toDomain(cipher) }

    fun observeMessages(conversationId: String): Flow<List<Message>> =
        db.messages().observe(conversationId).map { l -> l.map { it.toDomain(cipher) } }

    fun observeStarred(): Flow<List<Message>> = db.messages().observeStarred().map { l -> l.map { it.toDomain(cipher) } }

    suspend fun firstUserTexts(): Map<String, String> =
        db.messages().firstUserMessages().associate { it.conversationId to cipher.decrypt(it.content) }

    suspend fun createConversation(
        mode: ConversationMode = ConversationMode.TALK,
        tier: Tier? = null,
        originConversationId: String? = null,
        originExcerpt: String? = null,
    ): Conversation {
        val now = clock()
        val c = Conversation(
            id = UUID.randomUUID().toString(),
            title = "",
            createdAt = now,
            updatedAt = now,
            mode = mode,
            tier = tier ?: settings.current().defaultTier,
            orbitSeed = Random.nextLong(),
            originConversationId = originConversationId,
            originExcerpt = originExcerpt?.take(280),
        )
        db.conversations().upsert(c.toEntity(cipher))
        return c
    }

    private suspend fun conversation(id: String): Conversation? = db.conversations().get(id)?.toDomain(cipher)

    private suspend fun save(c: Conversation) = db.conversations().upsert(c.toEntity(cipher))

    suspend fun setDraft(id: String, draft: String) {
        val c = conversation(id) ?: return
        if (c.draft != draft) save(c.copy(draft = draft.take(Limits.MAX_MESSAGE_CHARS)))
    }

    suspend fun rename(id: String, title: String) { conversation(id)?.let { save(it.copy(title = title.trim().take(80))) } }
    suspend fun setPinned(id: String, pinned: Boolean) { conversation(id)?.let { save(it.copy(pinned = pinned)) } }
    suspend fun setArchived(id: String, archived: Boolean) { conversation(id)?.let { save(it.copy(archived = archived)) } }
    suspend fun setSavedAsPlanet(id: String, saved: Boolean) { conversation(id)?.let { save(it.copy(savedAsPlanet = saved)) } }
    suspend fun setTier(id: String, tier: Tier) { conversation(id)?.let { save(it.copy(tier = tier)) } }
    suspend fun setStarred(messageId: String, starred: Boolean) = db.messages().setStarred(messageId, starred)

    /** Permanent delete: conversation, its messages, its living objects and its planet look. */
    suspend fun delete(id: String) {
        cancel(id)
        db.messages().deleteFor(id)
        db.objects().deleteFor(id)
        db.planetLooks().delete(id)
        db.conversations().delete(id)
    }

    suspend fun messagesOnce(id: String): List<Message> = db.messages().list(id).map { it.toDomain(cipher) }
    suspend fun conversationOnce(id: String): Conversation? = conversation(id)

    fun isBusy(conversationId: String) = _active.value.containsKey(conversationId)

    // Attached documents live only in memory for the session (never written to disk or sent
    // anywhere except with this conversation's requests, and only in Fast mode).
    private val _documents = MutableStateFlow<Map<String, DocumentAttachment>>(emptyMap())
    fun document(conversationId: String): Flow<DocumentAttachment?> = _documents.map { it[conversationId] }
    fun attachDocument(conversationId: String, doc: DocumentAttachment) { _documents.update { it + (conversationId to doc) } }
    fun removeDocument(conversationId: String) { _documents.update { it - conversationId } }

    /** Adds the user's turn and starts the request. Returns the request id, or null if nothing was sent. */
    suspend fun send(conversationId: String, text: String, task: TaskKind = TaskKind.CHAT): String? {
        val clean = text.trim().take(Limits.MAX_MESSAGE_CHARS)
        if (clean.isEmpty() || isBusy(conversationId)) return null
        val c = conversation(conversationId) ?: return null
        val now = clock()
        db.messages().insert(
            Message(UUID.randomUUID().toString(), conversationId, MessageRole.USER, clean, now, task = task).toEntity(cipher),
        )
        save(
            c.copy(
                updatedAt = now,
                draft = "",
                title = c.title.ifBlank { Titles.fromFirstMessage(clean) },
            ),
        )
        return start(c, task)
    }

    suspend fun continueWith(conversationId: String, action: ContinuationAction): String? {
        val task = action.task ?: run { setSavedAsPlanet(conversationId, true); return null }
        val lang = settings.current().responseLanguage
        return send(conversationId, FollowUpPrompts.userText(action, lang, java.util.Locale.getDefault().language), task)
    }

    /**
     * Retries the last failed/cancelled answer with the same history (user-initiated only).
     * With [regenerate], the last *finished* text answer is replaced by a new one instead; answers
     * that became an object (plan, cards, game) are never regenerated, so no saved object is orphaned.
     */
    suspend fun retry(conversationId: String, regenerate: Boolean = false): String? {
        if (isBusy(conversationId)) return null
        val c = conversation(conversationId) ?: return null
        val msgs = messagesOnce(conversationId)
        val last = msgs.lastOrNull() ?: return null
        val task: TaskKind
        if (last.role == MessageRole.ASSISTANT) {
            if (last.status == MessageStatus.STREAMING) return null
            if (last.status == MessageStatus.COMPLETE && (!regenerate || last.objectId != null || last.task.structured)) return null
            db.messages().delete(last.id)
            task = msgs.lastOrNull { it.role == MessageRole.USER }?.task ?: TaskKind.CHAT
        } else {
            task = last.task
        }
        return start(c, task)
    }

    fun cancel(conversationId: String) {
        jobs[conversationId]?.cancel(CancellationException("user cancelled"))
    }

    private suspend fun start(c: Conversation, task: TaskKind): String {
        val requestId = UUID.randomUUID().toString()
        val assistantId = UUID.randomUUID().toString()
        val history = HistoryBuilder.build(messagesOnce(c.id))
        val s = settings.current()
        val memoryNotes = if (s.worldMemoryEnabled) memory.texts() else emptyList()
        val request = ChatRequest(
            messages = history,
            tier = c.tier,
            task = task,
            language = s.responseLanguage.tag,
            stream = !task.structured,
            memory = memoryNotes,
            attachment = if (c.tier == Tier.FAST && !task.structured) _documents.value[c.id] else null,
        )
        db.messages().insert(
            Message(assistantId, c.id, MessageRole.ASSISTANT, "", clock() + 1, MessageStatus.STREAMING, task).toEntity(cipher),
        )
        _active.update { it + (c.id to requestId) }
        _events.tryEmit(RequestEvent.Started(requestId, c.id, c.orbitSeed xor requestId.hashCode().toLong(), task))

        val job = scope.launch {
            val text = StringBuilder()
            var modelRole: String? = null
            try {
                if (task.structured) {
                    val r = client.complete(request)
                    modelRole = r.modelRole
                    _events.tryEmit(RequestEvent.FirstToken(requestId, c.id))
                    val (kind, title, summary) = structuredSummary(task, r.text)
                    val obj = objects.create(kind, title, StructuredValidator.extractJsonObject(r.text), c.id)
                    db.messages().update(assistantId, cipher.encrypt(summary), MessageStatus.COMPLETE.name, modelRole, null)
                    db.messages().setObject(assistantId, obj.id)
                    _events.tryEmit(RequestEvent.Completed(requestId, c.id, ThoughtShape.CONSTELLATION, obj.id))
                } else {
                    var lastWrite = 0L
                    var first = true
                    client.stream(request).collect { chunk ->
                        when (chunk) {
                            is StreamChunk.Meta -> modelRole = chunk.modelRole
                            is StreamChunk.Delta -> {
                                if (first) { first = false; _events.tryEmit(RequestEvent.FirstToken(requestId, c.id)) }
                                text.append(chunk.text)
                                val now = clock()
                                if (now - lastWrite > STREAM_WRITE_INTERVAL_MS) {
                                    lastWrite = now
                                    db.messages().update(assistantId, cipher.encrypt(text.toString()), MessageStatus.STREAMING.name, modelRole, null)
                                }
                            }
                            StreamChunk.Done -> Unit
                        }
                    }
                    if (text.isBlank()) throw ChatException(ChatErrorKind.INVALID_RESPONSE)
                    db.messages().update(assistantId, cipher.encrypt(text.toString()), MessageStatus.COMPLETE.name, modelRole, null)
                    _events.tryEmit(RequestEvent.Completed(requestId, c.id, ThoughtShapes.classify(text.toString()), null))
                }
                conversation(c.id)?.let { save(it.copy(updatedAt = clock())) }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    db.messages().update(assistantId, cipher.encrypt(text.toString()), MessageStatus.CANCELLED.name, modelRole, null)
                    _events.tryEmit(RequestEvent.Cancelled(requestId, c.id))
                }
                throw e
            } catch (e: Exception) {
                val ce = when (e) {
                    is ChatException -> e
                    is StructuredValidationException -> ChatException(ChatErrorKind.INVALID_RESPONSE, cause = e)
                    else -> ChatException(ChatErrorKind.UNKNOWN, cause = e)
                }
                db.messages().update(assistantId, cipher.encrypt(text.toString()), MessageStatus.FAILED.name, modelRole, ce.kind.name)
                _events.tryEmit(RequestEvent.Failed(requestId, c.id, ce.kind, ce.retryAfterSec))
            } finally {
                jobs.remove(c.id)
                _active.update { it - c.id }
            }
        }
        jobs[c.id] = job
        return requestId
    }

    /** Readable Markdown summary stored as the assistant message (so exports stay meaningful). */
    private fun structuredSummary(task: TaskKind, raw: String): Triple<LiveObjectKind, String, String> =
        when (val o = StructuredValidator.parse(task, raw)) {
            is PlanObject -> Triple(LiveObjectKind.PLAN, o.title, "**${o.title}**\n\n" + o.steps.joinToString("\n") { "- [ ] ${it.text}" })
            is QuizObject -> Triple(LiveObjectKind.QUIZ, o.title, "**${o.title}**\n\n" + o.questions.mapIndexed { i, q -> "${i + 1}. ${q.prompt}" }.joinToString("\n"))
            is FlashcardDeck -> Triple(LiveObjectKind.FLASHCARDS, o.title, "**${o.title}**\n\n" + o.cards.joinToString("\n") { "- ${it.front}" })
            is IdeaBoard -> Triple(LiveObjectKind.IDEAS, o.title, "**${o.title}**\n\n" + o.ideas.joinToString("\n") { "- ${it.text}" })
            is StoryCard -> Triple(LiveObjectKind.STORY, o.title, "**${o.title}**\n\n${o.character} · ${o.setting}\n\n${o.scene}")
            else -> throw StructuredValidationException("unknown object")
        }

    companion object {
        const val STREAM_WRITE_INTERVAL_MS = 90L
    }
}
