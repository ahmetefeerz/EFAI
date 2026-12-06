package app.efai.core.data.voice

import app.efai.core.data.repo.ChatRepository
import app.efai.core.data.repo.RequestEvent
import app.efai.core.data.settings.SettingsRepository
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.domain.voice.Speech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.Locale

/**
 * Reads finished answers aloud, app-wide: a question asked by voice (from home, a mode screen or
 * a conversation) gets a spoken answer even though the conversation screen opened afterwards.
 * Only while the app is in the foreground.
 */
class VoiceReplies(
    private val chat: ChatRepository,
    private val settings: SettingsRepository,
    private val speaker: Speaker,
    private val scope: CoroutineScope,
) {
    private val voiceTurns = Collections.synchronizedSet(HashSet<String>())
    @Volatile var foreground = true

    /** The next answer in [conversationId] was asked by voice. */
    fun markVoiceTurn(conversationId: String) { voiceTurns += conversationId }

    fun start() {
        scope.launch {
            chat.events.collect { e ->
                when (e) {
                    is RequestEvent.Completed -> {
                        val askedByVoice = voiceTurns.remove(e.conversationId)
                        if (e.objectId != null || !foreground) return@collect
                        val s = settings.settings.first()
                        if (!Speech.shouldSpeak(s.voiceReplies, askedByVoice)) return@collect
                        val m = chat.messagesOnce(e.conversationId).lastOrNull { it.role == MessageRole.ASSISTANT } ?: return@collect
                        if (m.status == MessageStatus.COMPLETE && m.content.isNotBlank()) {
                            speaker.speak(m.id, m.content, s.responseLanguage.tag ?: Locale.getDefault().language)
                        }
                    }
                    is RequestEvent.Failed -> voiceTurns.remove(e.conversationId)
                    is RequestEvent.Cancelled -> voiceTurns.remove(e.conversationId)
                    else -> Unit
                }
            }
        }
    }
}
