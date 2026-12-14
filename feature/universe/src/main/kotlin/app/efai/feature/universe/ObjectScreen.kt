package app.efai.feature.universe

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ArtColors
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.domain.games.QuizSession
import app.efai.domain.model.LiveObject
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import app.efai.protocol.EfAiJson
import app.efai.protocol.FlashcardDeck
import app.efai.protocol.Idea
import app.efai.protocol.IdeaBoard
import app.efai.protocol.PlanObject
import app.efai.protocol.PlanStep
import app.efai.protocol.QuizObject
import app.efai.protocol.StoryCard
import app.efai.protocol.StructuredValidator
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ObjectViewModel(private val services: EfAiServices, id: String) : ViewModel() {
    val obj = services.objects.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun save(o: LiveObject, json: String) { viewModelScope.launch { runCatching { services.objects.update(o.copy(payloadJson = json)) } } }
}

/** Renders a schema-validated living object with app components. Payloads are data only, never code. */
@Composable
fun ObjectScreen(services: EfAiServices, scene: BlackHoleSceneController, objectId: String, back: () -> Unit, playQuiz: (String) -> Unit) {
    val vm: ObjectViewModel = viewModel(key = objectId) { ObjectViewModel(services, objectId) }
    val o by vm.obj.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT) }
    Column(Modifier.fillMaxSize().background(EfAiColors.veil)) {
        SceneTopBar(o?.title ?: "", onBack = back)
        val obj = o ?: return@Column
        when (obj.kind) {
            LiveObjectKind.PLAN -> PlanView(obj, StructuredValidator.plan(obj.payloadJson)) { vm.save(obj, EfAiJson.encodeToString(PlanObject.serializer(), it)) }
            LiveObjectKind.QUIZ -> QuizView(StructuredValidator.quiz(obj.payloadJson), onPlayAsGame = { playQuiz(obj.id) })
            LiveObjectKind.FLASHCARDS -> CardsView(StructuredValidator.flashcards(obj.payloadJson))
            LiveObjectKind.IDEAS -> IdeasView(obj, StructuredValidator.ideas(obj.payloadJson)) { vm.save(obj, EfAiJson.encodeToString(IdeaBoard.serializer(), it)) }
            LiveObjectKind.STORY -> StoryView(StructuredValidator.story(obj.payloadJson))
        }
    }
}

@Composable
private fun PlanView(o: LiveObject, plan: PlanObject, save: (PlanObject) -> Unit) {
    val steps = remember(o.id, o.updatedAt) { mutableStateListOf<PlanStep>().apply { addAll(plan.steps) } }
    var newStep by rememberSaveable { mutableStateOf("") }
    fun commit() = save(plan.copy(steps = steps.toList()))
    val done = steps.count { it.done }
    Column(Modifier.fillMaxSize()) {
        GlassPanel(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(stringResource(R.string.plan_progress, done, steps.size), style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { if (steps.isEmpty()) 0f else done / steps.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = EfAiColors.success)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(steps) { i, s ->
                GlassPanel(Modifier.fillMaxWidth(), padding = 6.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = s.done, onCheckedChange = { steps[i] = s.copy(done = it); commit() })
                        Text(s.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (s.done) EfAiColors.textMuted else EfAiColors.text)
                        IconButton(onClick = { if (steps.size > 1) { steps.removeAt(i); commit() } }) { Icon(Icons.Filled.Delete, stringResource(R.string.action_delete), tint = EfAiColors.textMuted) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newStep, { newStep = it.take(200) }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.plan_add_hint)) }, singleLine = true)
            IconButton(onClick = { if (newStep.isNotBlank() && steps.size < 30) { steps.add(PlanStep(newStep.trim())); newStep = ""; commit() } }) {
                Icon(Icons.Filled.Add, stringResource(R.string.action_add))
            }
        }
    }
}

@Composable
fun QuizView(quiz: QuizObject, onPlayAsGame: (() -> Unit)? = null, onFinished: ((Int, Int) -> Unit)? = null) {
    val session = remember(quiz) { QuizSession(quiz) }
    // QuizSession is plain (UI-free) state; mirror what the screen shows into Compose state so the
    // lazy list items recompose on a tap. (Reading a plain field inside LazyColumn items never updates.)
    var index by remember(quiz) { mutableIntStateOf(0) }
    var selected by remember(quiz) { mutableStateOf<Int?>(null) }
    var finished by remember(quiz) { mutableStateOf(false) }
    fun sync() { index = session.index; selected = session.selected }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (finished) {
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.quiz_result, session.correct, session.total), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.quiz_result_note), color = EfAiColors.textMuted)
                }
            }
            return@LazyColumn
        }
        val q = quiz.questions[index]
        item {
            Text(stringResource(R.string.quiz_progress, index + 1, session.total), color = EfAiColors.textMuted)
            GlassPanel(Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(q.prompt, style = MaterialTheme.typography.titleMedium) }
        }
        itemsIndexed(q.options) { i, opt ->
            val sel = selected
            val color = when {
                sel == null -> EfAiColors.panel
                i == q.answerIndex -> EfAiColors.success.copy(alpha = 0.24f)
                i == sel -> EfAiColors.danger.copy(alpha = 0.24f)
                else -> EfAiColors.panel
            }
            GlassPanel(Modifier.fillMaxWidth().clickable(enabled = sel == null) { session.answer(i); sync() }, color = color, padding = 14.dp) {
                Text(opt, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (selected != null) item {
            Column {
                Text(
                    stringResource(if (selected == q.answerIndex) R.string.quiz_correct else R.string.quiz_wrong),
                    color = if (selected == q.answerIndex) EfAiColors.success else EfAiColors.danger,
                    style = MaterialTheme.typography.titleMedium,
                )
                q.explanation?.let { Text(it, color = EfAiColors.textMuted) }
                Button(onClick = {
                    if (!session.next()) { finished = true; onFinished?.invoke(session.correct, session.total) }
                    sync()
                }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.action_next)) }
            }
        }
        if (onPlayAsGame != null) item { TextButton(onClick = onPlayAsGame) { Text(stringResource(R.string.quiz_play_game)) } }
    }
}

@Composable
private fun CardsView(deck: FlashcardDeck) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    val reduced = LocalEfAiExtras.current.reducedMotion
    val rot by animateFloatAsState(if (flipped) 180f else 0f, label = "flip")
    val card = deck.cards[index.coerceIn(0, deck.cards.lastIndex)]
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.cards_progress, index + 1, deck.cards.size), color = EfAiColors.textMuted)
        Spacer(Modifier.height(12.dp))
        val angle = if (reduced) (if (flipped) 180f else 0f) else rot
        GlassPanel(
            Modifier.fillMaxWidth().widthIn(max = 520.dp).height(260.dp)
                .graphicsLayer { rotationY = angle; cameraDistance = 12f * density }
                .clickable(onClickLabel = stringResource(R.string.cards_flip)) { flipped = !flipped },
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = if (angle > 90f) 180f else 0f }, contentAlignment = Alignment.Center) {
                Text(if (angle > 90f) card.back else card.front, style = MaterialTheme.typography.titleLarge)
            }
        }
        Text(stringResource(R.string.cards_tap_hint), color = EfAiColors.textMuted, modifier = Modifier.padding(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { index = (index - 1).coerceAtLeast(0); flipped = false }, enabled = index > 0) { Text(stringResource(R.string.action_previous)) }
            Button(onClick = { index = (index + 1).coerceAtMost(deck.cards.lastIndex); flipped = false }, enabled = index < deck.cards.lastIndex) { Text(stringResource(R.string.action_next)) }
        }
    }
}

/** Idea board: drag ideas around (accessible alternative: custom actions to move). */
@Composable
private fun IdeasView(o: LiveObject, board: IdeaBoard, save: (IdeaBoard) -> Unit) {
    val ideas = remember(o.id) { mutableStateListOf<Idea>().apply { addAll(board.ideas) } }
    var newIdea by rememberSaveable { mutableStateOf("") }
    fun commit() = save(board.copy(ideas = ideas.toList()))
    val palette = listOf(ArtColors.gold, ArtColors.teal, ArtColors.violet, ArtColors.coral, ArtColors.amber)
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
            ideas.forEachIndexed { i, idea ->
                val moveLeft = stringResource(R.string.ideas_move_left); val moveRight = stringResource(R.string.ideas_move_right)
                val moveUp = stringResource(R.string.ideas_move_up); val moveDown = stringResource(R.string.ideas_move_down)
                fun move(dx: Float, dy: Float) { ideas[i] = idea.copy(x = (idea.x + dx).coerceIn(0f, 1f), y = (idea.y + dy).coerceIn(0f, 1f)); commit() }
                Box(
                    Modifier
                        .offset { IntOffset((idea.x * (w - 300f)).roundToInt(), (idea.y * (h - 160f)).roundToInt()) }
                        .widthIn(max = 160.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette[i % palette.size].copy(alpha = 0.22f))
                        .pointerInput(idea) {
                            detectDragGestures(onDragEnd = { commit() }) { change, d ->
                                change.consume()
                                val cur = ideas[i]
                                ideas[i] = cur.copy(x = (cur.x + d.x / (w - 300f)).coerceIn(0f, 1f), y = (cur.y + d.y / (h - 160f)).coerceIn(0f, 1f))
                            }
                        }
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(moveLeft) { move(-0.1f, 0f); true },
                                CustomAccessibilityAction(moveRight) { move(0.1f, 0f); true },
                                CustomAccessibilityAction(moveUp) { move(0f, -0.1f); true },
                                CustomAccessibilityAction(moveDown) { move(0f, 0.1f); true },
                            )
                        }
                        .padding(10.dp),
                ) { Text(idea.text, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newIdea, { newIdea = it.take(140) }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.ideas_add_hint)) }, singleLine = true)
            IconButton(onClick = {
                if (newIdea.isNotBlank() && ideas.size < 24) { ideas.add(Idea(newIdea.trim(), 0.4f, 0.4f)); newIdea = ""; commit() }
            }) { Icon(Icons.Filled.Add, stringResource(R.string.action_add)) }
        }
    }
}

@Composable
private fun StoryView(card: StoryCard) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.story_character), style = MaterialTheme.typography.labelLarge, color = EfAiColors.gold)
                Text(card.character, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.story_setting), style = MaterialTheme.typography.labelLarge, color = EfAiColors.teal)
                Text(card.setting, style = MaterialTheme.typography.bodyLarge)
            }
        }
        item { GlassPanel(Modifier.fillMaxWidth()) { Text(card.scene, style = MaterialTheme.typography.bodyLarge) } }
        item { Spacer(Modifier.width(1.dp).navigationBarsPadding()) }
    }
}
