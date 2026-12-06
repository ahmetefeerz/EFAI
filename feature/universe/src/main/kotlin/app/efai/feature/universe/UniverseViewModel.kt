package app.efai.feature.universe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.efai.core.data.EfAiServices
import app.efai.domain.chat.PlanetLook
import app.efai.domain.chat.PlanetLooks
import app.efai.domain.model.Conversation
import app.efai.domain.model.LiveObject
import app.efai.domain.model.MemoryNote
import app.efai.domain.model.Message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class UniverseFilter { ALL, PINNED, PLANETS, ARCHIVED }

data class PlanetItem(val conversation: Conversation, val look: PlanetLook)

class UniverseViewModel(private val services: EfAiServices) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(UniverseFilter.ALL)
    private val firstTexts = MutableStateFlow<Map<String, String>>(emptyMap())

    val hideTitles: StateFlow<Boolean> = services.settings.settings.map { it.hideTitlesInMap }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val planets: StateFlow<List<PlanetItem>> = combine(
        services.chat.observeConversations(), query, filter, firstTexts, services.pendingDeletes.pending,
    ) { list, q, f, first, pending ->
        list.filter { c -> c.id !in pending }.filter { c ->
            when (f) {
                UniverseFilter.ALL -> !c.archived
                UniverseFilter.PINNED -> c.pinned && !c.archived
                UniverseFilter.PLANETS -> c.savedAsPlanet && !c.archived
                UniverseFilter.ARCHIVED -> c.archived
            }
        }.filter { c ->
            q.isBlank() || c.title.contains(q, ignoreCase = true) || first[c.id]?.contains(q, ignoreCase = true) == true
        }.map { PlanetItem(it, PlanetLooks.of(it, first[it.id])) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val objects: StateFlow<List<LiveObject>> = services.objects.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val starred: StateFlow<List<Message>> = services.chat.observeStarred()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val memory: StateFlow<List<MemoryNote>> = services.memory.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val memoryEnabled: StateFlow<Boolean> = services.settings.settings.map { it.worldMemoryEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init { refreshTexts() }

    fun refreshTexts() { viewModelScope.launch { firstTexts.value = services.chat.firstUserTexts() } }

    fun rename(id: String, title: String) { viewModelScope.launch { services.chat.rename(id, title) } }
    fun pin(c: Conversation) { viewModelScope.launch { services.chat.setPinned(c.id, !c.pinned) } }
    fun archive(c: Conversation) { viewModelScope.launch { services.chat.setArchived(c.id, !c.archived) } }
    fun planet(c: Conversation) { viewModelScope.launch { services.chat.setSavedAsPlanet(c.id, !c.savedAsPlanet) } }
    /** Hides the conversation now; it is really deleted only when the undo window closes. */
    fun delete(id: String) = services.pendingDeletes.schedule(id)
    fun undoDelete(id: String): Boolean = services.pendingDeletes.undo(id)
    fun unstar(m: Message) { viewModelScope.launch { services.chat.setStarred(m.id, false) } }
    fun deleteObject(id: String) { viewModelScope.launch { services.objects.delete(id) } }
    fun addMemory(text: String) { viewModelScope.launch { services.memory.add(text) } }
    fun deleteMemory(id: String) { viewModelScope.launch { services.memory.delete(id) } }
    fun clearMemory() { viewModelScope.launch { services.memory.clear() } }
    fun setMemoryEnabled(enabled: Boolean) { viewModelScope.launch { services.settings.update { it.copy(worldMemoryEnabled = enabled) } } }
    fun newPlan(title: String, onCreated: (String) -> Unit) {
        viewModelScope.launch { onCreated(services.objects.createEmptyPlan(title).id) }
    }
}
