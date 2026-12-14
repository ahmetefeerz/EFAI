package app.efai.feature.universe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.domain.chat.UndoWindow
import app.efai.domain.scene.PortalLayout
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ArtColors
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.EmptyState
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.R
import app.efai.core.designsystem.SceneTopBar
import app.efai.core.designsystem.SectionTitle
import app.efai.domain.chat.PlanetIcon
import app.efai.domain.model.Conversation
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.SceneFocus
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

data class UniverseActions(
    val back: () -> Unit,
    val openConversation: (String) -> Unit,
    val openObject: (String) -> Unit,
    val editPlanet: (String) -> Unit = {},
)

fun planetColor(hue: Float): Color = Color.hsv((hue * 360f) % 360f, 0.55f, 0.95f)

fun planetIcon(i: PlanetIcon): ImageVector = when (i) {
    PlanetIcon.GENERAL -> Icons.Filled.ChatBubbleOutline
    PlanetIcon.CODE -> Icons.Filled.Code
    PlanetIcon.LEARN -> Icons.Filled.School
    PlanetIcon.PLAN -> Icons.Filled.TaskAlt
    PlanetIcon.STORY -> Icons.Filled.AutoStories
    PlanetIcon.IDEA -> Icons.Filled.Lightbulb
}

fun objectIcon(k: LiveObjectKind): ImageVector = when (k) {
    LiveObjectKind.PLAN -> Icons.Filled.TaskAlt
    LiveObjectKind.QUIZ -> Icons.Filled.Quiz
    LiveObjectKind.FLASHCARDS -> Icons.Filled.Style
    LiveObjectKind.IDEAS -> Icons.Filled.Lightbulb
    LiveObjectKind.STORY -> Icons.Filled.AutoStories
}

@Composable
fun objectKindLabel(k: LiveObjectKind): String = stringResource(
    when (k) {
        LiveObjectKind.PLAN -> R.string.obj_plan
        LiveObjectKind.QUIZ -> R.string.obj_quiz
        LiveObjectKind.FLASHCARDS -> R.string.obj_cards
        LiveObjectKind.IDEAS -> R.string.obj_ideas
        LiveObjectKind.STORY -> R.string.obj_story
    },
)

@Composable
fun UniverseScreen(services: EfAiServices, scene: BlackHoleSceneController, actions: UniverseActions) {
    val vm: UniverseViewModel = viewModel { UniverseViewModel(services) }
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.CONTENT); vm.refreshTexts() }
    val snackbar = remember { SnackbarHostState() }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(EfAiColors.veil)) {
        SceneTopBar(stringResource(R.string.portal_universe), onBack = actions.back)
        PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
            listOf(R.string.uni_tab_planets, R.string.uni_tab_objects, R.string.uni_tab_saved, R.string.uni_tab_memory).forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t), maxLines = 1) })
            }
        }
        when (tab) {
            0 -> PlanetsTab(vm, actions, scene, snackbar)
            1 -> ObjectsTab(vm, actions)
            2 -> SavedTab(vm, actions)
            else -> MemoryTab(vm)
        }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
    }
}

@Composable
private fun PlanetsTab(vm: UniverseViewModel, actions: UniverseActions, scene: BlackHoleSceneController, snackbar: SnackbarHostState) {
    val planets by vm.planets.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val hide by vm.hideTitles.collectAsStateWithLifecycle()
    var mapView by rememberSaveable { mutableStateOf(true) }
    var renameFor by remember { mutableStateOf<Conversation?>(null) }
    // Rows currently being pulled into the black hole (purely visual; data waits in the undo window).
    val consuming = remember { mutableStateMapOf<String, Boolean>() }
    val reducedMotion = LocalEfAiExtras.current.reducedMotion
    val scope = rememberCoroutineScope()
    val deletedMsg = stringResource(R.string.conversation_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    val restoredMsg = stringResource(R.string.conversation_restored)
    fun consumed(id: String) {
        vm.delete(id)
        consuming.remove(id)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = withTimeoutOrNull(UndoWindow.DEFAULT_WINDOW_MS - 400) {
                snackbar.showSnackbar(deletedMsg, actionLabel = undoLabel, duration = SnackbarDuration.Indefinite)
            }
            if (r == SnackbarResult.ActionPerformed && vm.undoDelete(id)) {
                snackbar.showSnackbar(restoredMsg, duration = SnackbarDuration.Short)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { vm.query.value = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text(stringResource(R.string.uni_search)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(selected = mapView, onClick = { mapView = true }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.uni_map)) }
                    SegmentedButton(selected = !mapView, onClick = { mapView = false }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.uni_list)) }
                }
                UniverseFilter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { vm.filter.value = f }, label = {
                        Text(stringResource(when (f) {
                            UniverseFilter.ALL -> R.string.uni_f_all; UniverseFilter.PINNED -> R.string.uni_f_pinned
                            UniverseFilter.PLANETS -> R.string.uni_f_planets; UniverseFilter.ARCHIVED -> R.string.uni_f_archived
                        }))
                    })
                }
            }
        }
        if (planets.isEmpty()) {
            EmptyState(stringResource(R.string.uni_empty_title), stringResource(R.string.uni_empty_body), Modifier.padding(16.dp))
        } else if (mapView) {
            GalaxyMap(planets, hide, actions.openConversation, Modifier.weight(1f).fillMaxWidth())
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(planets, key = { it.conversation.id }) { p ->
                    val id = p.conversation.id
                    ConversationRow(p, onOpen = { actions.openConversation(id) },
                        onRename = { renameFor = p.conversation }, onPin = { vm.pin(p.conversation) },
                        onArchive = { vm.archive(p.conversation) }, onPlanet = { vm.planet(p.conversation) },
                        onEditPlanet = { actions.editPlanet(id) },
                        onDelete = { cx, cy ->
                            if (consuming.put(id, true) == null) scene.onConversationConsumed(p.look.hue, cx, cy)
                        },
                        consuming = consuming[id] == true, reducedMotion = reducedMotion, onConsumed = { consumed(id) })
                }
            }
        }
    }
    renameFor?.let { c ->
        var name by remember(c.id) { mutableStateOf(c.title) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text(stringResource(R.string.action_rename)) },
            text = { OutlinedTextField(name, { name = it.take(80) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(c.id, name); renameFor = null }) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun ConversationRow(
    p: PlanetItem, onOpen: () -> Unit, onRename: () -> Unit, onPin: () -> Unit,
    onArchive: () -> Unit, onPlanet: () -> Unit, onEditPlanet: () -> Unit,
    /** Starts the pull into the hole from the row's centre (viewport fractions). */
    onDelete: (Float, Float) -> Unit,
    consuming: Boolean, reducedMotion: Boolean, onConsumed: () -> Unit,
) {
    val c = p.conversation
    var menu by remember { mutableStateOf(false) }
    // Row centre and the black hole (top centre behind content screens), in root pixels.
    var center by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(Offset(1f, 1f)) }
    val pull = remember { Animatable(0f) }
    LaunchedEffect(consuming) {
        if (!consuming) { pull.snapTo(0f); return@LaunchedEffect }
        pull.animateTo(1f, tween(if (reducedMotion) 180 else 1000, easing = FastOutLinearInEasing))
        onConsumed()
    }
    val hole = Offset(root.x * 0.5f, root.y * PortalLayout.CONTENT_CENTER_Y)
    GlassPanel(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { co ->
                center = co.boundsInRoot().center
                val r = co.findRootCoordinates().size
                root = Offset(r.width.toFloat(), r.height.toFloat())
            }
            .graphicsLayer {
                // Pulled toward the hole: accelerating, shrinking, twisting (reduced motion: a plain fade).
                val t = pull.value
                alpha = 1f - t * t
                if (!reducedMotion) {
                    val e = t * t
                    translationX = (hole.x - center.x) * e
                    translationY = (hole.y - center.y) * e
                    scaleX = 1f - 0.9f * e; scaleY = 1f - 0.9f * t
                    rotationZ = -28f * e
                }
            }
            .clickable(enabled = !consuming, onClick = onOpen),
        padding = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(planetColor(p.look.hue).copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
                Icon(planetIcon(p.look.icon), null, tint = planetColor(p.look.hue))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title.ifBlank { stringResource(R.string.chat_new) }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (c.pinned) Icon(Icons.Filled.PushPin, stringResource(R.string.uni_f_pinned), Modifier.size(14.dp), tint = EfAiColors.gold)
                    if (c.savedAsPlanet) Icon(Icons.Filled.Public, stringResource(R.string.uni_f_planets), Modifier.size(14.dp), tint = EfAiColors.teal)
                    Text(
                        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(c.updatedAt)),
                        style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted,
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(stringResource(if (c.pinned) R.string.action_unpin else R.string.action_pin)) }, leadingIcon = { Icon(Icons.Filled.PushPin, null) }, onClick = { menu = false; onPin() })
                    DropdownMenuItem(text = { Text(stringResource(if (c.savedAsPlanet) R.string.uni_unplanet else R.string.chat_save_planet)) }, leadingIcon = { Icon(Icons.Filled.Public, null) }, onClick = { menu = false; onPlanet() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.planet_edit)) }, leadingIcon = { Icon(Icons.Filled.Palette, null) }, onClick = { menu = false; onEditPlanet() })
                    DropdownMenuItem(
                        text = { Text(stringResource(if (c.archived) R.string.action_unarchive else R.string.action_archive)) },
                        leadingIcon = { Icon(if (c.archived) Icons.Filled.Unarchive else Icons.Filled.Archive, null) }, onClick = { menu = false; onArchive() },
                    )
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = EfAiColors.danger) }, onClick = { menu = false; onDelete(center.x / root.x, center.y / root.y) })
                }
            }
        }
    }
}

/**
 * Conversation galaxy: each conversation is a planet on a golden-angle spiral around a small
 * black hole. Pinch/drag to explore, tap a planet to open. Titles hidden by default for privacy.
 */
@Composable
private fun GalaxyMap(planets: List<PlanetItem>, hideTitles: Boolean, open: (String) -> Unit, modifier: Modifier) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val positions = remember(planets) {
        planets.mapIndexed { i, p ->
            val a = i * 2.39996f + (p.conversation.orbitSeed % 100) / 400f
            val r = 0.16f + 0.075f * sqrt(i + 1f)
            Offset(cos(a) * r, sin(a) * r)
        }
    }
    val hiddenLabel = stringResource(R.string.uni_hidden_planet)
    // The map is a window onto space in every theme: a light theme's veil would wash it out.
    Box(modifier.padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xF205060C))) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(planets) {
                    detectTransformGestures { _, p, z, _ -> scale = (scale * z).coerceIn(0.5f, 3f); pan += p }
                }
                .pointerInput(planets, scale, pan) {
                    detectTapGestures { t ->
                        val c = Offset(size.width / 2f, size.height / 2f) + pan
                        val unit = minOf(size.width, size.height) * scale
                        val hit = positions.indices.minByOrNull { i -> (c + positions[i] * unit - t).getDistance() }
                        if (hit != null && (c + positions[hit] * unit - t).getDistance() < 48.dp.toPx()) open(planets[hit].conversation.id)
                    }
                },
        ) {
            val c = Offset(size.width / 2f, size.height / 2f) + pan
            val unit = minOf(size.width, size.height) * scale
            drawCircle(Brush.radialGradient(listOf(Color(0x55FFB066), Color.Transparent), c, unit * 0.12f), unit * 0.12f, c)
            drawCircle(Color.Black, unit * 0.045f, c)
            drawCircle(Color(0xFFFFD9A0), unit * 0.047f, c, style = Stroke(2f))
            positions.forEachIndexed { i, pos ->
                val p = planets[i]
                val center = c + pos * unit
                val r = (if (p.conversation.savedAsPlanet) 15f else 10f) * scale.coerceIn(0.7f, 1.6f)
                drawCircle(Color.White.copy(alpha = 0.05f), hypot(pos.x, pos.y) * unit, c, style = Stroke(1f))
                drawCircle(Brush.radialGradient(listOf(planetColor(p.look.hue), planetColor(p.look.hue).copy(alpha = 0.2f)), center, r * 1.4f), r, center)
                if (p.conversation.pinned) drawCircle(ArtColors.gold, r + 4f, center, style = Stroke(2f))
            }
        }
        // Accessible overlay labels / targets (screen readers can't use the Canvas).
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp).navigationBarsPadding()) {
            if (!hideTitles) {
                planets.take(6).forEach { p ->
                    Text(
                        "● " + p.conversation.title.ifBlank { stringResource(R.string.chat_new) },
                        color = planetColor(p.look.hue), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(role = Role.Button) { open(p.conversation.id) }.padding(4.dp),
                    )
                }
            } else {
                Text(stringResource(R.string.uni_titles_hidden), style = MaterialTheme.typography.labelMedium, color = EfAiColors.onSceneMuted)
            }
        }
        Box(Modifier.fillMaxSize().semantics { contentDescription = hiddenLabel.format(planets.size) })
    }
}

@Composable
private fun ObjectsTab(vm: UniverseViewModel, actions: UniverseActions) {
    val objects by vm.objects.collectAsStateWithLifecycle()
    var newPlan by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            TextButton(onClick = { newPlan = true }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.uni_new_plan)) }
        }
        if (objects.isEmpty()) item { EmptyState(stringResource(R.string.uni_objects_empty_title), stringResource(R.string.uni_objects_empty_body)) }
        items(objects, key = { it.id }) { o ->
            GlassPanel(Modifier.fillMaxWidth().clickable { actions.openObject(o.id) }, padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(objectIcon(o.kind), null, tint = EfAiColors.gold)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(objectKindLabel(o.kind), style = MaterialTheme.typography.labelSmall, color = EfAiColors.textMuted)
                    }
                    IconButton(onClick = { vm.deleteObject(o.id) }) { Icon(Icons.Filled.Delete, stringResource(R.string.action_delete), tint = EfAiColors.textMuted) }
                }
            }
        }
    }
    if (newPlan) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newPlan = false },
            title = { Text(stringResource(R.string.uni_new_plan)) },
            text = { OutlinedTextField(title, { title = it.take(80) }, singleLine = true, placeholder = { Text(stringResource(R.string.uni_plan_title_hint)) }) },
            confirmButton = { TextButton(onClick = { newPlan = false; vm.newPlan(title, actions.openObject) }) { Text(stringResource(R.string.action_create)) } },
            dismissButton = { TextButton(onClick = { newPlan = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun SavedTab(vm: UniverseViewModel, actions: UniverseActions) {
    val starred by vm.starred.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (starred.isEmpty()) item { EmptyState(stringResource(R.string.uni_saved_empty_title), stringResource(R.string.uni_saved_empty_body)) }
        items(starred, key = { it.id }) { m ->
            GlassPanel(Modifier.fillMaxWidth().clickable { actions.openConversation(m.conversationId) }, padding = 12.dp) {
                Text(m.content, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { vm.unstar(m) }) { Icon(Icons.Filled.Bookmark, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.chat_unsave_answer)) }
                }
            }
        }
    }
}

@Composable
private fun MemoryTab(vm: UniverseViewModel) {
    val notes by vm.memory.collectAsStateWithLifecycle()
    val enabled by vm.memoryEnabled.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            GlassPanel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.memory_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.memory_body), style = MaterialTheme.typography.bodySmall, color = EfAiColors.textMuted)
                    }
                    Switch(checked = enabled, onCheckedChange = vm::setMemoryEnabled)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it.take(300) }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.memory_hint)) }, maxLines = 3)
                IconButton(onClick = { vm.addMemory(text); text = "" }, enabled = text.isNotBlank()) { Icon(Icons.Filled.Add, stringResource(R.string.action_add)) }
            }
        }
        items(notes, key = { it.id }) { n ->
            GlassPanel(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    IconButton(onClick = { vm.deleteMemory(n.id) }) { Icon(Icons.Filled.Delete, stringResource(R.string.action_delete), tint = EfAiColors.textMuted) }
                }
            }
        }
        if (notes.isNotEmpty()) item {
            TextButton(onClick = { clear = true }) { Text(stringResource(R.string.memory_clear), color = EfAiColors.danger) }
        }
        item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
    }
    if (clear) AlertDialog(
        onDismissRequest = { clear = false },
        title = { Text(stringResource(R.string.memory_clear)) },
        text = { Text(stringResource(R.string.memory_clear_body)) },
        confirmButton = { TextButton(onClick = { vm.clearMemory(); clear = false }) { Text(stringResource(R.string.action_delete), color = EfAiColors.danger) } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}
