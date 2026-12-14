package app.efai.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.SectionTitle
import app.efai.core.designsystem.voice.VoiceMicButton
import app.efai.core.designsystem.voice.rememberVoiceController
import app.efai.domain.model.ConnectionState
import app.efai.domain.model.Conversation
import app.efai.domain.model.ConversationMode
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import app.efai.protocol.TaskKind
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ModeViewModel(private val services: EfAiServices, val mode: ConversationMode) : ViewModel() {
    val recent = services.chat.observeConversations()
        .map { l -> l.filter { it.mode == mode && !it.archived }.take(if (mode == ConversationMode.TALK) 30 else 8) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<Conversation>())

    fun start(prompt: String, task: TaskKind, viaVoice: Boolean = false, onOpen: (String) -> Unit) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            val c = services.chat.createConversation(mode)
            if (services.connection.state.value == ConnectionState.OFFLINE) services.chat.setDraft(c.id, prompt)
            else {
                services.speaker.stop()
                if (viaVoice) services.voiceReplies.markVoiceTurn(c.id)
                services.chat.send(c.id, prompt, task)
            }
            onOpen(c.id)
        }
    }
}

private data class Template(val label: Int, val icon: ImageVector, val task: TaskKind, val prefix: Int?)

private val createTemplates = listOf(
    Template(R.string.create_writing, Icons.Filled.Edit, TaskKind.CHAT, R.string.create_writing_prefix),
    Template(R.string.create_plan, Icons.Filled.TaskAlt, TaskKind.PLAN, null),
    Template(R.string.create_ideas, Icons.Filled.Lightbulb, TaskKind.IDEAS, null),
    Template(R.string.create_code, Icons.Filled.Code, TaskKind.CHAT, R.string.create_code_prefix),
    Template(R.string.create_story, Icons.Filled.AutoStories, TaskKind.STORY, null),
    Template(R.string.create_cards, Icons.Filled.Style, TaskKind.FLASHCARDS, null),
)

/** "Keşfet" and "Üret" entry points: guided starts that open a normal conversation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModeLaunchScreen(
    services: EfAiServices,
    scene: BlackHoleSceneController,
    mode: ConversationMode,
    back: () -> Unit,
    openConversation: (String) -> Unit,
) {
    val vm: ModeViewModel = viewModel(key = mode.name) { ModeViewModel(services, mode) }
    val recent by vm.recent.collectAsStateWithLifecycle()
    val res = LocalResources.current
    var text by rememberSaveable { mutableStateOf("") }
    var templateIndex by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }

    val explore = mode == ConversationMode.EXPLORE
    val create = mode == ConversationMode.CREATE
    val suggestions = if (explore) listOf(
        R.string.explore_s1, R.string.explore_s2, R.string.explore_s3, R.string.explore_s4, R.string.explore_s5,
    ) else emptyList()

    fun go(viaVoice: Boolean = false) {
        val t = createTemplates[templateIndex]
        val prompt = if (!create) text else (t.prefix?.let { res.getString(it) + " " } ?: "") + text
        vm.start(prompt.trim(), if (!create) TaskKind.CHAT else t.task, viaVoice) { text = ""; openConversation(it) }
    }
    val voice = rememberVoiceController(
        languageTag = { services.recognitionLanguage() },
        onListeningChanged = { services.presence.listening.value = it },
        beforeStart = { services.speaker.stop() },
        onFinal = { heard -> text = heard; go(viaVoice = true) },
    )
    val listening = voice.listening

    Column(Modifier.fillMaxSize().background(EfAiColors.veil)) {
        SceneTopBar(
            stringResource(when (mode) { ConversationMode.EXPLORE -> R.string.portal_explore; ConversationMode.CREATE -> R.string.portal_create; ConversationMode.TALK -> R.string.portal_talk }),
            onBack = back,
        )
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(when (mode) { ConversationMode.EXPLORE -> R.string.explore_intro; ConversationMode.CREATE -> R.string.create_intro; ConversationMode.TALK -> R.string.talk_intro }),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (create) {
                        Spacer(Modifier.padding(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            createTemplates.forEachIndexed { i, t ->
                                FilterChip(
                                    selected = i == templateIndex,
                                    onClick = { templateIndex = i },
                                    label = { Text(stringResource(t.label)) },
                                    leadingIcon = { Icon(t.icon, null) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EfAiColors.accentContainer, selectedLabelColor = EfAiColors.onAccentContainer),
                                )
                            }
                        }
                    }
                }
            }
            if (explore) {
                item { SectionTitle(stringResource(R.string.explore_suggestions)) }
                items(suggestions) { s ->
                    val label = stringResource(s)
                    GlassPanel(Modifier.fillMaxWidth().clickable { text = label }, padding = 14.dp) {
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.mode_recent)) }
                items(recent, key = { it.id }) { c ->
                    GlassPanel(Modifier.fillMaxWidth().clickable { openConversation(c.id) }, padding = 14.dp) {
                        Text(c.title.ifBlank { stringResource(R.string.chat_new) }, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = listening?.partial ?: text,
                onValueChange = { if (listening == null) text = it },
                readOnly = listening != null,
                placeholder = {
                    if (listening != null) Text(stringResource(R.string.voice_listening), color = EfAiColors.gold)
                    else Text(stringResource(when (mode) { ConversationMode.EXPLORE -> R.string.explore_hint; ConversationMode.CREATE -> R.string.create_hint; ConversationMode.TALK -> R.string.chat_hint }))
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = EfAiColors.panelSolid, unfocusedContainerColor = EfAiColors.panel,
                    focusedBorderColor = EfAiColors.gold, unfocusedBorderColor = EfAiColors.outline,
                ),
            )
            Spacer(Modifier.width(8.dp))
            // Like a messaging app: the mic while the field is empty, "Start" once there is text.
            if ((text.isBlank() || listening != null) && voice.available) {
                VoiceMicButton(voice)
            } else {
                Button(
                    onClick = { go() },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = EfAiColors.accent, contentColor = EfAiColors.onAccent),
                ) { Text(stringResource(R.string.action_start)) }
            }
        }
    }
}
