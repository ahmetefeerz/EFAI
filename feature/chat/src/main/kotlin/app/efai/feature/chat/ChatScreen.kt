package app.efai.feature.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import java.util.Calendar
import app.efai.core.designsystem.voice.VoiceMicButton
import app.efai.core.designsystem.voice.rememberVoiceController
import java.util.Date
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShortText
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.filled.Flag
import app.efai.protocol.ReportReason
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.data.net.ChatErrorKind
import app.efai.core.designsystem.ActionChip
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.RichText
import app.efai.core.designsystem.copyPlainText
import app.efai.core.designsystem.SceneTopBar
import app.efai.domain.chat.ContinuationAction
import app.efai.domain.model.Message
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import app.efai.protocol.TaskKind
import app.efai.protocol.Tier
import kotlinx.coroutines.launch

data class ChatActions(
    val back: () -> Unit,
    val openConversation: (String) -> Unit,
    val openObject: (String) -> Unit,
    /** Opens the games while the answer is being written (null when games are turned off). */
    val playWhileWaiting: (() -> Unit)? = null,
    /** Planet editor for this conversation. */
    val editPlanet: (String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(services: EfAiServices, scene: BlackHoleSceneController, conversationId: String, actions: ChatActions) {
    val vm: ChatViewModel = viewModel(key = conversationId) { ChatViewModel(services, conversationId) }
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val input by vm.input.collectAsStateWithLifecycle()
    val document by vm.document.collectAsStateWithLifecycle()
    val sceneStatusState = scene.status.collectAsStateWithLifecycle()
    val cinematicActive by remember { derivedStateOf { sceneStatusState.value.state.isActiveCinematic } }
    val context = LocalContext.current
    val res = LocalResources.current
    val clipboard = LocalClipboard.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val listState = rememberLazyListState()
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) scope.launch { vm.attach(app.efai.core.data.DocumentReader.read(context.contentResolver, uri)) } }

    var menu by remember { mutableStateOf(false) }
    var renameOpen by rememberSaveable { mutableStateOf(false) }
    var deleteOpen by rememberSaveable { mutableStateOf(false) }
    var sheetFor by remember { mutableStateOf<Message?>(null) }
    var reportFor by remember { mutableStateOf<Message?>(null) }
    val speakingId by vm.speakingId.collectAsStateWithLifecycle()

    // Voice input: tap the mic, speak, and the question is sent; its answer is read aloud.
    fun toastRes(r: Int) = Toast.makeText(context, r, Toast.LENGTH_SHORT).show()
    val voice = rememberVoiceController(
        languageTag = { vm.recognitionLanguage() },
        onListeningChanged = vm::setListening,
        beforeStart = vm::stopSpeaking,
        onFinal = { heard -> vm.input.value = heard; vm.send(viaVoice = true) },
    )
    val voiceAvailable = voice.available

    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    LaunchedEffect(Unit) {
        vm.effectFlow.collect { e ->
            when (e) {
                is ChatEffect.Share -> context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, e.text), null),
                )
                is ChatEffect.Toast -> Toast.makeText(context, e.messageRes, Toast.LENGTH_SHORT).show()
                is ChatEffect.OpenConversation -> actions.openConversation(e.id)
                is ChatEffect.OpenObject -> actions.openObject(e.id)
                ChatEffect.Closed -> actions.back()
            }
        }
    }
    val lastContent = messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(messages.size, lastContent) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size) }

    // Copies the answer verbatim and only says "copied" if the clipboard really has it.
    fun copy(text: String) {
        scope.launch { toastRes(if (clipboard.copyPlainText("EfAi", text)) R.string.chat_copied else R.string.copy_failed) }
    }
    fun share(text: String) {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    Column(Modifier.fillMaxSize().background(Color(0x99030510))) {
        SceneTopBar(
            title = conversation?.title?.ifBlank { null } ?: stringResource(R.string.chat_new),
            onBack = actions.back,
        ) {
            val tier = conversation?.tier ?: Tier.FAST
            FilterChip(
                selected = tier == Tier.DEEP,
                onClick = { vm.setTier(if (tier == Tier.DEEP) Tier.FAST else Tier.DEEP) },
                label = { Text(stringResource(if (tier == Tier.DEEP) R.string.tier_deep else R.string.tier_fast)) },
                leadingIcon = { Icon(if (tier == Tier.DEEP) Icons.Filled.Psychology else Icons.Filled.Bolt, null, Modifier.size(18.dp)) },
            )
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; renameOpen = true })
                    DropdownMenuItem(
                        text = { Text(stringResource(if (conversation?.pinned == true) R.string.action_unpin else R.string.action_pin)) },
                        leadingIcon = { Icon(Icons.Filled.PushPin, null) }, onClick = { menu = false; vm.togglePin() },
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.chat_save_planet)) }, leadingIcon = { Icon(Icons.Filled.Public, null) }, onClick = { menu = false; vm.continueWith(ContinuationAction.SAVE_AS_PLANET) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.planet_edit)) }, leadingIcon = { Icon(Icons.Filled.Palette, null) }, onClick = { menu = false; actions.editPlanet(conversationId) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_export)) }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menu = false; vm.shareConversation() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = EfAiColors.danger) }, onClick = { menu = false; deleteOpen = true })
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = EfAiColors.gold, trackColor = Color.Transparent)
        if (busy && actions.playWhileWaiting != null) {
            // The request keeps running in the app scope; a banner says when the answer is in.
            TextButton(onClick = actions.playWhileWaiting, modifier = Modifier.align(Alignment.End).padding(end = 8.dp)) {
                Text(stringResource(R.string.chat_play_while_waiting))
            }
        }
        if (cinematicActive) {
            TextButton(onClick = scene::skipCinematic, modifier = Modifier.align(Alignment.End).padding(end = 8.dp)) {
                Text(stringResource(R.string.chat_skip_transition))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversation?.originExcerpt?.let { excerpt ->
                        GlassPanel(
                            Modifier.fillMaxWidth().clickable(enabled = conversation?.originConversationId != null) {
                                conversation?.originConversationId?.let(actions.openConversation)
                            },
                            padding = 12.dp,
                        ) {
                            Text(stringResource(R.string.chat_seed_origin), style = MaterialTheme.typography.labelMedium, color = EfAiColors.gold)
                            Text("“$excerpt”", style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                        }
                    }
                    if (messages.isEmpty()) {
                        Text(
                            stringResource(R.string.chat_disclaimer),
                            style = MaterialTheme.typography.bodySmall,
                            color = EfAiColors.textMuted,
                            modifier = Modifier.padding(4.dp),
                        )
                    }
                }
            }
            itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                val prev = messages.getOrNull(i - 1)
                val newDay = prev == null || !sameDay(prev.createdAt, m.createdAt)
                val grouped = !newDay && prev?.role == m.role
                Column(Modifier.fillMaxWidth().padding(top = if (grouped) 3.dp else 10.dp)) {
                    if (newDay) DaySeparator(m.createdAt)
                    if (m.role == MessageRole.USER) {
                        UserBubble(
                            m = m,
                            answered = messages.getOrNull(i + 1)?.let { it.role == MessageRole.ASSISTANT && it.status == MessageStatus.COMPLETE } == true,
                            onLongPress = { copy(m.content) },
                        )
                    } else {
                        AssistantBubble(
                            m = m,
                            showAvatar = !grouped,
                            isLast = m.id == messages.lastOrNull()?.id,
                            busy = busy,
                            speaking = speakingId == m.id,
                            onSpeak = { vm.speak(m) },
                            onCopy = { copy(m.content) },
                            onShare = { share(m.content) },
                            onReport = { reportFor = m },
                            onRetry = vm::retry,
                            onRegenerate = vm::regenerate,
                            onLongPress = { sheetFor = m },
                            onOpenObject = { m.objectId?.let(actions.openObject) },
                            onContinue = vm::continueWith,
                        )
                    }
                }
            }
        }

        // Attached document (Fast mode only).
        val tierNow = conversation?.tier ?: Tier.FAST
        document?.let { doc ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(10.dp)).background(EfAiColors.panelRaised).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Description, null, tint = EfAiColors.gold, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(doc.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(stringResource(R.string.doc_chip_hint, doc.text.length), style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted)
                }
                IconButton(onClick = vm::removeDocument) { Icon(Icons.Filled.Close, stringResource(R.string.doc_remove)) }
            }
        }
        // Composer: a pill field with attach, and one round button that is the mic while the
        // field is empty, send once there is text, and stop while an answer is coming.
        val listening = voice.listening
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            val pill = RoundedCornerShape(26.dp)
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .clip(pill)
                    .background(EfAiColors.panelSolid)
                    .border(1.dp, if (listening != null) EfAiColors.gold else EfAiColors.outline, pill),
                verticalAlignment = Alignment.Bottom,
            ) {
                when {
                    listening != null -> IconButton(onClick = { voice.cancel() }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Filled.Close, stringResource(R.string.voice_cancel), tint = EfAiColors.textMuted)
                    }
                    tierNow == Tier.FAST -> IconButton(onClick = { picker.launch(app.efai.core.data.DocumentReader.MIME_TYPES) }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Filled.AttachFile, stringResource(R.string.doc_attach), tint = EfAiColors.textMuted)
                    }
                    else -> Spacer(Modifier.width(16.dp))
                }
                if (listening != null) {
                    Text(
                        listening.partial.ifBlank { stringResource(R.string.voice_listening) },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (listening.partial.isBlank()) EfAiColors.gold else EfAiColors.text,
                        modifier = Modifier.weight(1f).padding(top = 14.dp, bottom = 14.dp, end = 16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                } else {
                    TextField(
                        value = input,
                        onValueChange = { vm.input.value = it },
                        placeholder = { Text(stringResource(R.string.chat_hint)) },
                        modifier = Modifier.weight(1f).onFocusChanged { vm.composerFocused(it.isFocused) },
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = EfAiColors.gold,
                        ),
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            val round = Modifier.size(52.dp)
            when {
                busy -> FilledIconButton(
                    onClick = vm::cancel,
                    modifier = round,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.panelRaised, contentColor = EfAiColors.text),
                ) { Icon(Icons.Filled.Stop, stringResource(R.string.action_stop)) }
                listening != null || (input.isBlank() && voiceAvailable) -> VoiceMicButton(voice, round)
                else -> FilledIconButton(
                    onClick = { vm.send() },
                    enabled = input.isNotBlank(),
                    modifier = round,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.gold, contentColor = Color(0xFF15120C)),
                ) { Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.action_send)) }
            }
        }
    }

    sheetFor?.let { m ->
        ModalBottomSheet(onDismissRequest = { sheetFor = null }, containerColor = EfAiColors.panelSolid) {
            Text(stringResource(R.string.quick_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            @Composable
            fun item(icon: ImageVector, label: Int, onClick: () -> Unit) = ListItem(
                headlineContent = { Text(stringResource(label)) },
                leadingContent = { Icon(icon, null, tint = EfAiColors.gold) },
                colors = colors,
                modifier = Modifier.clickable { sheetFor = null; onClick() },
            )
            val disabled = busy
            if (!disabled) {
                item(Icons.Filled.TaskAlt, R.string.quick_task) { vm.continueWith(ContinuationAction.TO_TASK) }
                item(Icons.Filled.SportsEsports, R.string.quick_game) { vm.continueWith(ContinuationAction.MINI_GAME) }
                item(Icons.Filled.Style, R.string.quick_cards) { vm.convert(TaskKind.FLASHCARDS, res.getString(R.string.prompt_flashcards)) }
                item(Icons.Filled.Lightbulb, R.string.quick_ideas) { vm.convert(TaskKind.IDEAS, res.getString(R.string.prompt_ideas)) }
                item(Icons.Filled.AutoStories, R.string.quick_story) { vm.convert(TaskKind.STORY, res.getString(R.string.prompt_story)) }
            }
            item(Icons.AutoMirrored.Filled.VolumeUp, if (speakingId == m.id) R.string.voice_stop_reading else R.string.voice_read_aloud) { vm.speak(m) }
            item(Icons.Filled.Share, R.string.action_share) { share(m.content) }
            item(if (m.starred) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, if (m.starred) R.string.chat_unsave_answer else R.string.chat_save_answer) { vm.toggleStar(m) }
            item(Icons.Filled.Public, R.string.chat_save_planet) { vm.continueWith(ContinuationAction.SAVE_AS_PLANET) }
            item(Icons.Filled.AccountTree, R.string.quick_seed) { vm.seedFrom(m) }
            item(Icons.Filled.Memory, R.string.quick_memory) { vm.rememberNote(m.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()) }
            item(Icons.Filled.ContentCopy, R.string.action_copy) { copy(m.content) }
            if (m.content.isNotEmpty()) item(Icons.Filled.Flag, R.string.report_answer) { reportFor = m }
            Spacer(Modifier.navigationBarsPadding().padding(8.dp))
        }
    }

    reportFor?.let { m ->
        ReportDialog(
            onDismiss = { reportFor = null },
            onSend = { reason, note, includeAnswer ->
                reportFor = null
                vm.report(m, reason, note, includeAnswer) { ok -> toastRes(if (ok) R.string.report_sent else R.string.report_failed) }
            },
        )
    }

    if (renameOpen) {
        var name by rememberSaveable { mutableStateOf(conversation?.title.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(80) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(name); renameOpen = false }) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renameOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(stringResource(R.string.delete_conversation_title)) },
            text = { Text(stringResource(R.string.delete_conversation_body)) },
            confirmButton = { TextButton(onClick = { deleteOpen = false; vm.delete() }) { Text(stringResource(R.string.action_delete), color = EfAiColors.danger) } },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

@Composable
private fun timeOf(ms: Long): String {
    val context = LocalContext.current
    return remember(ms) { android.text.format.DateFormat.getTimeFormat(context).format(Date(ms)) }
}

/** "Today" / "Yesterday" / date pill between days, like a messaging app. */
@Composable
private fun DaySeparator(ms: Long) {
    val now = System.currentTimeMillis()
    val label = when {
        sameDay(ms, now) -> stringResource(R.string.chat_today)
        sameDay(ms, now - 86_400_000L) -> stringResource(R.string.chat_yesterday)
        else -> remember(ms) { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(Date(ms)) }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = EfAiColors.textMuted,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xCC0B1020)).padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun bubbleMax(): androidx.compose.ui.unit.Dp {
    val w = LocalConfiguration.current.screenWidthDp
    return (w * 0.82f).dp.coerceAtMost(560.dp)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserBubble(m: Message, answered: Boolean, onLongPress: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(
            Modifier
                .widthIn(max = bubbleMax())
                .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                .background(EfAiColors.userBubble)
                .combinedClickable(onClick = {}, onLongClick = onLongPress, onLongClickLabel = stringResource(R.string.action_copy))
                .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(m.content, style = MaterialTheme.typography.bodyLarge, color = EfAiColors.text, modifier = Modifier.align(Alignment.Start))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(timeOf(m.createdAt), style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted)
                Spacer(Modifier.width(4.dp))
                // Delivered ✓, answered ✓✓ (gold), like read receipts.
                Icon(
                    if (answered) Icons.Filled.DoneAll else Icons.Filled.Done,
                    null,
                    tint = if (answered) EfAiColors.gold else EfAiColors.textMuted,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

/** EfAi's little face in the chat: a dark core with a golden accretion ring. */
@Composable
private fun EfAiDot() {
    Box(
        Modifier
            .padding(top = 2.dp)
            .size(28.dp)
            .clip(CircleShape)
            .background(Color(0xFF020306))
            .border(2.dp, Brush.sweepGradient(listOf(EfAiColors.gold, Color(0xFFE07A4F), Color(0xFF7FB5FF), EfAiColors.gold)), CircleShape),
    )
}

@Composable
private fun TypingDots() {
    val label = stringResource(R.string.chat_thinking)
    val t = rememberInfiniteTransition(label = "typing")
    val phase by t.animateFloat(0f, 3f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "phase")
    Row(
        Modifier.padding(vertical = 6.dp).semantics { contentDescription = label; liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(3) { i ->
            val d = ((phase - i + 3f) % 3f)
            val a = if (d < 1f) 0.35f + 0.65f * (1f - kotlin.math.abs(d - 0.5f) * 2f) else 0.35f
            Box(Modifier.size(8.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(EfAiColors.text))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AssistantBubble(
    m: Message,
    showAvatar: Boolean,
    isLast: Boolean,
    busy: Boolean,
    speaking: Boolean,
    onSpeak: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onReport: () -> Unit,
    onRetry: () -> Unit,
    onRegenerate: () -> Unit,
    onLongPress: () -> Unit,
    onOpenObject: () -> Unit,
    onContinue: (ContinuationAction) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        if (showAvatar) EfAiDot() else Spacer(Modifier.width(28.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Column(
                Modifier
                    .widthIn(max = bubbleMax())
                    .clip(RoundedCornerShape(if (showAvatar) 4.dp else 18.dp, 18.dp, 18.dp, 18.dp))
                    .background(EfAiColors.assistantBubble)
                    .border(1.dp, EfAiColors.outline.copy(alpha = 0.5f), RoundedCornerShape(if (showAvatar) 4.dp else 18.dp, 18.dp, 18.dp, 18.dp))
                    .combinedClickable(onClick = {}, onLongClick = onLongPress, onLongClickLabel = stringResource(R.string.quick_title))
                    .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
            ) {
                when {
                    m.status == MessageStatus.STREAMING && m.content.isEmpty() ->
                        if (m.task.structured) Text(stringResource(R.string.chat_building_object), color = EfAiColors.textMuted) else TypingDots()
                    m.content.isNotEmpty() -> RichText(m.content)
                }
                if (m.status == MessageStatus.CANCELLED) {
                    Text(stringResource(R.string.chat_cancelled), style = MaterialTheme.typography.labelMedium, color = EfAiColors.textMuted, modifier = Modifier.padding(top = 6.dp))
                }
                if (m.status == MessageStatus.FAILED) {
                    Text(
                        errorText(m.errorCode),
                        style = MaterialTheme.typography.bodyMedium,
                        color = EfAiColors.danger,
                        modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (m.objectId != null) {
                    TextButton(onClick = onOpenObject) {
                        Icon(Icons.Filled.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chat_open_object))
                    }
                }
                if (m.status != MessageStatus.STREAMING || m.content.isNotEmpty()) {
                    Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                        if (m.starred) Icon(Icons.Filled.Bookmark, null, tint = EfAiColors.gold, modifier = Modifier.size(13.dp).padding(end = 2.dp))
                        if (speaking) Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = EfAiColors.gold, modifier = Modifier.size(14.dp).padding(end = 2.dp))
                        val role = m.modelRole?.let { stringResource(if (it == "deep") R.string.tier_deep else R.string.tier_fast) + " · " }.orEmpty()
                        Text(role + timeOf(m.createdAt), style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted)
                    }
                }
            }
            // Only the newest answer carries quick actions; older ones use long-press, like a chat app.
            if (isLast && m.status != MessageStatus.STREAMING) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (m.content.isNotEmpty()) {
                        IconButton(onClick = onSpeak) {
                            Icon(
                                if (speaking) Icons.Filled.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                stringResource(if (speaking) R.string.voice_stop_reading else R.string.voice_read_aloud),
                                tint = if (speaking) EfAiColors.gold else EfAiColors.textMuted,
                            )
                        }
                        IconButton(onClick = onCopy) { Icon(Icons.Filled.ContentCopy, stringResource(R.string.action_copy), tint = EfAiColors.textMuted) }
                        IconButton(onClick = onShare) { Icon(Icons.Filled.Share, stringResource(R.string.action_share), tint = EfAiColors.textMuted) }
                        IconButton(onClick = onReport) { Icon(Icons.Filled.Flag, stringResource(R.string.report_answer), tint = EfAiColors.textMuted) }
                        if (!busy && m.status == MessageStatus.COMPLETE && m.objectId == null && !m.task.structured) {
                            IconButton(onClick = onRegenerate) { Icon(Icons.Filled.Refresh, stringResource(R.string.action_regenerate), tint = EfAiColors.textMuted) }
                        }
                    }
                    if (!busy && (m.status == MessageStatus.FAILED || m.status == MessageStatus.CANCELLED)) {
                        TextButton(onClick = onRetry) {
                            Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }
            if (isLast && !busy && m.status == MessageStatus.COMPLETE && m.objectId == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ActionChip(stringResource(R.string.cont_explain), Icons.Filled.HelpOutline, { onContinue(ContinuationAction.EXPLAIN) })
                    ActionChip(stringResource(R.string.cont_shorter), Icons.Filled.ShortText, { onContinue(ContinuationAction.SHORTER) })
                    ActionChip(stringResource(R.string.cont_example), Icons.Filled.FormatListBulleted, { onContinue(ContinuationAction.EXAMPLE) })
                    ActionChip(stringResource(R.string.cont_task), Icons.Filled.TaskAlt, { onContinue(ContinuationAction.TO_TASK) })
                    ActionChip(stringResource(R.string.cont_game), Icons.Filled.SportsEsports, { onContinue(ContinuationAction.MINI_GAME) })
                    ActionChip(stringResource(R.string.cont_planet), Icons.Filled.Public, { onContinue(ContinuationAction.SAVE_AS_PLANET) })
                }
            }
        }
    }
}

@Composable
fun errorText(code: String?): String {
    val kind = ChatErrorKind.entries.firstOrNull { it.name == code } ?: ChatErrorKind.UNKNOWN
    return stringResource(
        when (kind) {
            ChatErrorKind.OFFLINE -> R.string.err_offline
            ChatErrorKind.NOT_CONFIGURED -> R.string.err_not_configured
            ChatErrorKind.NO_BACKEND_URL -> R.string.err_no_backend
            ChatErrorKind.RATE_LIMITED -> R.string.err_rate_limited
            ChatErrorKind.QUOTA_EXHAUSTED -> R.string.err_quota
            ChatErrorKind.SERVER_UNAVAILABLE -> R.string.err_server
            ChatErrorKind.TIMEOUT -> R.string.err_timeout
            ChatErrorKind.UNAUTHORIZED -> R.string.err_unauthorized
            ChatErrorKind.BAD_REQUEST -> R.string.err_bad_request
            ChatErrorKind.INVALID_RESPONSE -> R.string.err_invalid
            ChatErrorKind.INTERRUPTED -> R.string.err_interrupted
            ChatErrorKind.UNKNOWN -> R.string.err_unknown
        },
    )
}

/** In-app report of an AI answer (Play AI-generated content policy). Nothing is sent until "Send". */
@Composable
private fun ReportDialog(onDismiss: () -> Unit, onSend: (ReportReason, String, Boolean) -> Unit) {
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var includeAnswer by rememberSaveable { mutableStateOf(true) }
    val labels = listOf(
        ReportReason.OFFENSIVE to R.string.report_reason_offensive,
        ReportReason.HARMFUL to R.string.report_reason_harmful,
        ReportReason.SEXUAL to R.string.report_reason_sexual,
        ReportReason.MISLEADING to R.string.report_reason_misleading,
        ReportReason.OTHER to R.string.report_reason_other,
    )
    val canSend = reason != null && (reason != ReportReason.OTHER || note.isNotBlank() || includeAnswer)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.report_body), style = MaterialTheme.typography.bodyMedium, color = EfAiColors.textMuted)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.selectableGroup()) {
                    labels.forEach { (r, label) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = reason == r, onClick = { reason = r }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = reason == r, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(label))
                        }
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(app.efai.protocol.Limits.MAX_REPORT_NOTE_CHARS) },
                    label = { Text(stringResource(R.string.report_note_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = includeAnswer, onValueChange = { includeAnswer = it }, role = Role.Checkbox),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = includeAnswer, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.report_include_answer))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { reason?.let { onSend(it, note, includeAnswer) } }, enabled = canSend) {
                Text(stringResource(R.string.report_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
