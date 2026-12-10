package app.efai.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.efai.core.data.EfAiServices
import app.efai.domain.model.ConnectionState
import app.efai.domain.model.ConversationMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import app.efai.domain.scene.PlanetOrbits
import app.efai.domain.scene.ScenePlanet
import app.efai.domain.scene.toScenePlanet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** One conversation planet on the home screen: what to open, what (if anything) to print, how to draw it. */
data class HomePlanet(val conversationId: String, val label: String?, val scene: ScenePlanet)

class HomeViewModel(private val services: EfAiServices) : ViewModel() {

    val connection: StateFlow<ConnectionState> = services.connection.state

    val settings = services.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Conversation planets of the home scene, in the stable order the renderer keeps. A label is
     * shown only for a planet the user named, or with conversation titles allowed in the map.
     */
    val planets: StateFlow<List<HomePlanet>> = combine(
        services.planets.observePlanets(),
        services.settings.settings.map { it.hideTitlesInMap }.distinctUntilChanged(),
    ) { list, hideTitles ->
        PlanetOrbits.select(list).map { p ->
            HomePlanet(p.conversationId, p.appearance.name ?: if (hideTitles) null else p.title.ifBlank { null }, p.toScenePlanet())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** "Silent companionship" focus timer: remaining seconds, or null when not running. */
    private val _focusRemaining = MutableStateFlow<Int?>(null)
    val focusRemaining: StateFlow<Int?> = _focusRemaining.asStateFlow()
    private val _focusFinished = MutableStateFlow(false)
    val focusFinished: StateFlow<Boolean> = _focusFinished.asStateFlow()
    private var focusJob: Job? = null

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    /** Creates a conversation, sends the first message, and reports the new id. Offline: nothing is sent. */
    fun ask(text: String, viaVoice: Boolean = false, onStarted: (conversationId: String) -> Unit) {
        if (text.isBlank() || _sending.value) return
        _sending.value = true
        viewModelScope.launch {
            try {
                val c = services.chat.createConversation(ConversationMode.TALK)
                if (connection.value == ConnectionState.OFFLINE) {
                    services.chat.setDraft(c.id, text)
                } else {
                    services.speaker.stop()
                    if (viaVoice) services.voiceReplies.markVoiceTurn(c.id)
                    services.chat.send(c.id, text)
                }
                onStarted(c.id)
            } finally {
                _sending.value = false
            }
        }
    }

    fun startFocus(minutes: Int) {
        focusJob?.cancel()
        _focusFinished.value = false
        focusJob = viewModelScope.launch {
            var left = minutes * 60
            while (isActive && left > 0) {
                _focusRemaining.value = left
                delay(1_000)
                left--
            }
            _focusRemaining.value = null
            _focusFinished.value = true
        }
    }

    fun stopFocus() { focusJob?.cancel(); _focusRemaining.value = null }
    fun dismissFocusFinished() { _focusFinished.value = false }
    fun refreshConnection() = services.connection.refresh()
    fun composerFocused(focused: Boolean) { services.presence.composerFocused.value = focused }
    fun touched() { services.presence.lastTouchMs.value = System.currentTimeMillis() }
}
