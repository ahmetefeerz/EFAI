package app.efai.feature.chat

import app.efai.protocol.Limits
import app.efai.protocol.ReportReason
import app.efai.protocol.ReportRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.efai.core.data.EfAiServices
import app.efai.core.data.repo.RequestEvent
import app.efai.domain.chat.ContinuationAction
import app.efai.domain.chat.ConversationExport
import app.efai.domain.model.ConnectionState
import app.efai.domain.model.Conversation
import app.efai.domain.model.Message
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import java.util.Locale
import kotlinx.coroutines.flow.first
import app.efai.protocol.Tier
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ChatEffect {
    data class Share(val text: String) : ChatEffect
    data class Toast(val messageRes: Int) : ChatEffect
    data class OpenConversation(val id: String) : ChatEffect
    data class OpenObject(val id: String) : ChatEffect
    data object Closed : ChatEffect
}

@OptIn(FlowPreview::class)
class ChatViewModel(private val services: EfAiServices, val conversationId: String) : ViewModel() {
    private val chat = services.chat

    val conversation: StateFlow<Conversation?> =
        chat.observeConversation(conversationId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val messages: StateFlow<List<Message>> =
        chat.observeMessages(conversationId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val busy: StateFlow<Boolean> =
        chat.active.map { it.containsKey(conversationId) }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val connection: StateFlow<ConnectionState> = services.connection.state

    /** Composer text; initialised from the stored draft and saved back (debounced). */
    val input = MutableStateFlow("")
    private var draftLoaded = false

    private val effects = Channel<ChatEffect>(Channel.BUFFERED)
    val effectFlow = effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            chat.observeConversation(conversationId).filter { it != null }.collect { c ->
                if (!draftLoaded) { draftLoaded = true; if (input.value.isEmpty()) input.value = c!!.draft }
            }
        }
        viewModelScope.launch {
            input.drop(1).debounce(400).collect { if (draftLoaded) chat.setDraft(conversationId, it) }
        }
        viewModelScope.launch {
            chat.events.filter { it.conversationId == conversationId }.collect { e ->
                if (e is RequestEvent.Failed) services.connection.report(e.kind)
                if (e is RequestEvent.Completed) services.connection.refresh()
            }
        }
    }

    val speakingId: StateFlow<String?> = services.speaker.speakingId

    private suspend fun fallbackLanguage(): String =
        services.settings.settings.first().responseLanguage.tag ?: Locale.getDefault().language

    /** Read one answer aloud, or stop it if it is the one playing. */
    fun speak(m: Message) { viewModelScope.launch { services.speaker.toggle(m.id, m.content, fallbackLanguage()) } }
    fun stopSpeaking() = services.speaker.stop()

    /**
     * Reports an AI answer to the operator. Only the reason, the optional note and (if the user
     * leaves it on) this one answer are sent. [done] receives true when the server stored it.
     */
    fun report(m: Message, reason: ReportReason, note: String, includeAnswer: Boolean, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val req = ReportRequest(
                reason = reason,
                note = note.trim().take(Limits.MAX_REPORT_NOTE_CHARS),
                answer = if (includeAnswer) m.content.take(Limits.MAX_REPORT_ANSWER_CHARS) else null,
                modelRole = m.modelRole?.take(16),
                language = fallbackLanguage().takeIf { it in Limits.LANGUAGES },
            )
            val ok = Limits.validate(req) == null && runCatching { services.client.report(req) }.isSuccess
            done(ok)
        }
    }

    suspend fun recognitionLanguage(): String = services.recognitionLanguage()
    fun setListening(on: Boolean) { services.presence.listening.value = on }

    fun send(viaVoice: Boolean = false) {
        val text = input.value
        if (text.isBlank() || busy.value) return
        services.speaker.stop()
        if (connection.value == ConnectionState.OFFLINE) {
            viewModelScope.launch { chat.setDraft(conversationId, text) }
            effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.chat_offline_draft_kept))
            return
        }
        input.value = ""
        if (viaVoice) services.voiceReplies.markVoiceTurn(conversationId)
        viewModelScope.launch {
            chat.setDraft(conversationId, "")
            if (chat.send(conversationId, text) == null) input.value = text
        }
    }

    fun cancel() = chat.cancel(conversationId)
    fun retry() { viewModelScope.launch { chat.retry(conversationId) } }
    fun regenerate() { viewModelScope.launch { chat.retry(conversationId, regenerate = true) } }

    fun continueWith(action: ContinuationAction) {
        viewModelScope.launch {
            chat.continueWith(conversationId, action)
            if (action == ContinuationAction.SAVE_AS_PLANET) effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.chat_saved_planet))
        }
    }

    val document = chat.document(conversationId).stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    fun setTier(tier: Tier) {
        // Documents are a Fast-mode feature; switching to Deep with one attached is refused with a reason.
        if (tier == Tier.DEEP && document.value != null) { effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.doc_fast_only)); return }
        viewModelScope.launch { chat.setTier(conversationId, tier) }
    }

    fun attach(result: app.efai.core.data.DocumentReadResult) {
        when (result) {
            is app.efai.core.data.DocumentReadResult.Ok -> {
                if (conversation.value?.tier == Tier.DEEP) { effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.doc_fast_only)); return }
                chat.attachDocument(conversationId, result.doc)
                effects.trySend(ChatEffect.Toast(if (result.truncated) app.efai.core.designsystem.R.string.doc_truncated else app.efai.core.designsystem.R.string.doc_attached))
            }
            app.efai.core.data.DocumentReadResult.Unsupported -> effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.doc_unsupported))
            app.efai.core.data.DocumentReadResult.Empty -> effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.doc_empty))
            app.efai.core.data.DocumentReadResult.Failed -> effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.doc_failed))
        }
    }

    fun removeDocument() = chat.removeDocument(conversationId)
    fun toggleStar(m: Message) {
        viewModelScope.launch {
            chat.setStarred(m.id, !m.starred)
            if (!m.starred) effects.trySend(ChatEffect.Toast(app.efai.core.designsystem.R.string.chat_answer_saved))
        }
    }

    fun shareConversation() {
        viewModelScope.launch {
            val c = conversation.value ?: return@launch
            effects.trySend(ChatEffect.Share(ConversationExport.markdown(c, chat.messagesOnce(conversationId))))
        }
    }

    fun rename(title: String) { viewModelScope.launch { chat.rename(conversationId, title) } }
    fun togglePin() { viewModelScope.launch { conversation.value?.let { chat.setPinned(it.id, !it.pinned) } } }

    fun delete() {
        viewModelScope.launch {
            chat.delete(conversationId)
            effects.trySend(ChatEffect.Closed)
        }
    }

    /** "Conversation seed": start a new branch from a selected answer excerpt, keeping the link to its origin. */
    fun seedFrom(m: Message) {
        viewModelScope.launch {
            val c = conversation.value ?: return@launch
            val excerpt = m.content.lineSequence().firstOrNull { it.isNotBlank() }?.take(200).orEmpty()
            val branch = chat.createConversation(c.mode, c.tier, originConversationId = c.id, originExcerpt = excerpt)
            chat.setDraft(branch.id, excerpt)
            effects.trySend(ChatEffect.OpenConversation(branch.id))
        }
    }

    fun rememberNote(text: String) {
        viewModelScope.launch {
            val ok = services.memory.add(text)
            effects.trySend(ChatEffect.Toast(if (ok) app.efai.core.designsystem.R.string.memory_added else app.efai.core.designsystem.R.string.memory_full))
        }
    }

    fun composerFocused(f: Boolean) { services.presence.composerFocused.value = f }

    internal fun servicesChat() = chat

    /** Leaving a conversation that never got a message or draft removes it (no empty planets). */
    override fun onCleared() {
        // Leaving the conversation stops its answer being read aloud.
        if (speakingId.value != null && messages.value.any { it.id == speakingId.value }) services.speaker.stop()
        val empty = messages.value.isEmpty() && input.value.isBlank() && conversation.value?.originExcerpt == null
        if (empty && !chat.isBusy(conversationId)) services.appScope.launch {
            if (chat.messagesOnce(conversationId).isEmpty() && chat.conversationOnce(conversationId)?.draft.isNullOrBlank()) chat.delete(conversationId)
        }
    }
}

/** Converts the conversation's latest answer into a living object via a structured task. */
fun ChatViewModel.convert(task: app.efai.protocol.TaskKind, userText: String) {
    viewModelScope.launch { servicesChat().send(conversationId, userText, task) }
}
