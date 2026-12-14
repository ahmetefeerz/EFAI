package app.efai.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow
import app.efai.domain.scene.ExplorationMode
import app.efai.domain.scene.PlanetOrbits
import kotlin.math.ln
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import app.efai.core.data.EfAiServices
import app.efai.core.designsystem.ConnectionChip
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.GlassPanel
import app.efai.core.designsystem.LocalEfAiExtras
import app.efai.core.designsystem.R
import app.efai.core.designsystem.voice.VoiceMicButton
import app.efai.core.designsystem.voice.rememberVoiceController
import app.efai.domain.scene.BlackHoleSceneController
import app.efai.domain.scene.Portal
import app.efai.domain.scene.PortalLayout
import app.efai.domain.scene.SceneFocus
import kotlinx.coroutines.launch
import kotlin.math.max
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.text
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

/** Navigation callbacks out of the home screen. */
data class HomeActions(
    val openPortal: (Portal) -> Unit,
    val openConversation: (String) -> Unit,
    val openAvatar: () -> Unit,
    val openSettings: () -> Unit,
    val openConnectionInfo: () -> Unit,
    val cosmicPhoto: () -> Unit,
    /** Planet editor for a conversation (long press on its planet). */
    val editPlanet: (String) -> Unit = {},
)

@Composable
fun portalLabel(p: Portal): String = stringResource(
    when (p) {
        Portal.TALK -> R.string.portal_talk
        Portal.EXPLORE -> R.string.portal_explore
        Portal.CREATE -> R.string.portal_create
        Portal.PLAY -> R.string.portal_play
        Portal.MY_UNIVERSE -> R.string.portal_universe
    },
)

fun portalIcon(p: Portal): ImageVector = when (p) {
    Portal.TALK -> Icons.Filled.ChatBubbleOutline
    Portal.EXPLORE -> Icons.Filled.Explore
    Portal.CREATE -> Icons.Outlined.EditNote
    Portal.PLAY -> Icons.Filled.SportsEsports
    Portal.MY_UNIVERSE -> Icons.Filled.Public
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(services: EfAiServices, scene: BlackHoleSceneController, actions: HomeActions) {
    val vm: HomeViewModel = viewModel { HomeViewModel(services) }
    val connection by vm.connection.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    val focusLeft by vm.focusRemaining.collectAsStateWithLifecycle()
    val focusFinished by vm.focusFinished.collectAsStateWithLifecycle()
    val reducedMotion = LocalEfAiExtras.current.reducedMotion
    val scope = rememberCoroutineScope()

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var focusDialog by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) { scene.setFocus(SceneFocus.HOME); vm.refreshConnection() }

    // Conversation planets: the renderer draws them, the overlay below makes them touchable.
    val planets by vm.planets.collectAsStateWithLifecycle()
    LaunchedEffect(planets) { scene.setConversationPlanets(planets.map { it.scene }) }
    val exploration by remember(scene) { scene.status.map { it.exploration }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(ExplorationMode.ORBIT)
    // In exploration only the black hole remains: planets, labels and controls step aside (kept, not removed).
    val orbitUi by animateFloatAsState(
        if (exploration == ExplorationMode.ORBIT) 1f else 0f,
        tween(if (reducedMotion) 120 else 380), label = "orbitUi",
    )
    val showOrbitUi = orbitUi > 0.01f

    // The renderer projects the planets with its real camera; read that projection once per frame
    // into a plain array. Only the layout/draw phases read [bodyTick]; composition changes only
    // when the set of visible planets changes (so TalkBack and touch follow what is on screen).
    val bodies = remember { FloatArray(PortalLayout.count * PortalLayout.STRIDE) }
    val planetProj = remember { FloatArray(PlanetOrbits.MAX_SHOWN * PortalLayout.STRIDE) }
    var bodyTick by remember { mutableIntStateOf(0) }
    var visibleMask by remember { mutableIntStateOf(0) }
    var planetMask by remember { mutableIntStateOf(0) }
    // Only while the renderer is drawing (no frames are spent here in the static fallback or tests).
    val sceneRunning by remember(scene) { scene.status.map { it.running && !it.fallback }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)
    val window = LocalWindowInfo.current.containerSize
    LaunchedEffect(sceneRunning, window) {
        if (!sceneRunning) {
            // No renderer (static fallback): planets at their rest positions, still fully usable.
            PortalLayout.restProjection(window.width.toFloat() / window.height.coerceAtLeast(1), bodies)
            bodyTick++
            var mask = 0
            for (i in 0 until PortalLayout.count) if (bodies[i * PortalLayout.STRIDE + PortalLayout.VIS] > 0.5f) mask = mask or (1 shl i)
            visibleMask = mask
            return@LaunchedEffect
        }
        var last = -1L
        var lastPlanets = -1L
        while (true) {
            withFrameNanos { }
            val v = scene.readBodies(bodies)
            val pv = scene.readPlanets(planetProj)
            if ((v != last && v != 0L) || (pv != lastPlanets && pv != 0L)) {
                last = v
                lastPlanets = pv
                bodyTick++
                var mask = 0
                for (i in 0 until PortalLayout.count) if (bodies[i * PortalLayout.STRIDE + PortalLayout.VIS] > 0.5f) mask = mask or (1 shl i)
                if (mask != visibleMask) visibleMask = mask
                var pm = 0
                for (j in 0 until PlanetOrbits.MAX_SHOWN) if (planetProj[j * PortalLayout.STRIDE + PortalLayout.VIS] > 0.5f) pm = pm or (1 shl j)
                if (pm != planetMask) planetMask = pm
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val density = LocalDensity.current

        // Gesture layer: one finger looks around (the view eases back to the black hole a few
        // seconds after release; double tap recentres at once; while exploring it circles the hole),
        // two fingers zoom the camera toward the hole (with a short glide), tap touches the scene.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var pinching = false
                        var dragging = false
                        var dragged = Offset.Zero
                        var lastZoomAt = 0L
                        var zoomVelocity = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            if (event.changes.count { it.pressed } >= 2) {
                                val z = event.calculateZoom()
                                if (z.isFinite() && z > 0f && z != 1f) {
                                    pinching = true
                                    scene.zoomBy(z)
                                    val at = event.changes.first().uptimeMillis
                                    if (lastZoomAt != 0L) {
                                        val sec = (at - lastZoomAt).coerceIn(1L, 100L) / 1000f
                                        zoomVelocity = 0.6f * zoomVelocity + 0.4f * (ln(z) / sec)
                                    }
                                    lastZoomAt = at
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (!pinching) {
                                val pan = event.calculatePan()
                                if (!dragging) { dragged += pan; if (dragged.getDistance() > slop) dragging = true }
                                if (dragging) {
                                    scene.look(pan.x / w * LOOK_YAW_PER_WIDTH, pan.y / h * LOOK_PITCH_PER_HEIGHT)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                        if (dragging) scene.releaseLook()
                        if (pinching) scene.endZoom(zoomVelocity)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { scene.recenterLook() },
                        onTap = { o -> scene.onTouch(o.x / w, o.y / h); vm.touched() },
                    )
                }
        )

        // Planets: accessible touch targets and labels placed exactly on the rendered planets.
        // Only planets actually in view (not behind the camera, the hole or the screen edge) exist.
        val targetPx = with(density) { PLANET_TARGET.toPx() }
        val gapPx = with(density) { 4.dp.toPx() }
        if (showOrbitUi) for (portal in Portal.entries) {
            val i = PortalLayout.indexOf(portal)
            if (visibleMask and (1 shl i) == 0) continue
            val o = i * PortalLayout.STRIDE
            val label = portalLabel(portal)
            Box(
                Modifier
                    .offset {
                        bodyTick
                        IntOffset((bodies[o + PortalLayout.X] * w - targetPx / 2).roundToInt(), (bodies[o + PortalLayout.Y] * h - targetPx / 2).roundToInt())
                    }
                    .size(PLANET_TARGET)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = label, onClick = { actions.openPortal(portal) })
                    .semantics { this.text = AnnotatedString(label) },
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
                color = EfAiColors.onScene,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier
                    .width(PLANET_LABEL_WIDTH)
                    .offset {
                        bodyTick
                        val lw = PLANET_LABEL_WIDTH.roundToPx()
                        val x = (bodies[o + PortalLayout.X] * w - lw / 2f).coerceIn(0f, (w - lw).coerceAtLeast(0f))
                        val below = bodies[o + PortalLayout.R] * h
                        IntOffset(x.roundToInt(), (bodies[o + PortalLayout.Y] * h + max(below, targetPx / 2) + gapPx).roundToInt())
                    }
                    .graphicsLayer { bodyTick; alpha = (0.55f + 0.45f * bodies[o + PortalLayout.VIS].coerceIn(0f, 1f)) * orbitUi }
                    .clearAndSetSemantics { },
            )
        }

        // Conversation planets: tap opens the conversation, long press opens its planet editor.
        if (showOrbitUi) planets.forEachIndexed { j, planet ->
            if (j >= PlanetOrbits.MAX_SHOWN || planetMask and (1 shl j) == 0) return@forEachIndexed
            val o = j * PortalLayout.STRIDE
            val desc = planet.label?.let { stringResource(R.string.planet_conv_label, it) } ?: stringResource(R.string.planet_conv_unnamed)
            val openLabel = stringResource(R.string.action_open)
            val editLabel = stringResource(R.string.planet_edit)
            Box(
                Modifier
                    .offset {
                        bodyTick
                        IntOffset((planetProj[o + PortalLayout.X] * w - targetPx / 2).roundToInt(), (planetProj[o + PortalLayout.Y] * h - targetPx / 2).roundToInt())
                    }
                    .size(PLANET_TARGET)
                    .clip(CircleShape)
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = openLabel,
                        onLongClickLabel = editLabel,
                        onLongClick = { actions.editPlanet(planet.conversationId) },
                        onClick = { actions.openConversation(planet.conversationId) },
                    )
                    .semantics {
                        contentDescription = desc
                        customActions = listOf(CustomAccessibilityAction(editLabel) { actions.editPlanet(planet.conversationId); true })
                    },
            )
            val label = planet.label
            if (label != null) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = EfAiColors.onScene.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(PLANET_LABEL_WIDTH)
                        .offset {
                            bodyTick
                            val lw = PLANET_LABEL_WIDTH.roundToPx()
                            val x = (planetProj[o + PortalLayout.X] * w - lw / 2f).coerceIn(0f, (w - lw).coerceAtLeast(0f))
                            val below = planetProj[o + PortalLayout.R] * h
                            IntOffset(x.roundToInt(), (planetProj[o + PortalLayout.Y] * h + below + gapPx).roundToInt())
                        }
                        .graphicsLayer { bodyTick; alpha = planetProj[o + PortalLayout.VIS].coerceIn(0f, 1f) * orbitUi }
                        .clearAndSetSemantics { },
                )
            }
        }

        // Exploration: a small mode chip (one tap exits and resets the camera) and the zoom control.
        if (exploration == ExplorationMode.EXPLORING) {
            ExplorationChip(
                onExit = { scene.exitExploration() },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 10.dp),
            )
        }
        if (sceneRunning && exploration != ExplorationMode.HORIZON_ENTRY) {
            ZoomControl(
                onZoomIn = { scene.zoomStep(true) },
                onZoomOut = { scene.zoomStep(false) },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 76.dp, end = 12.dp)
                    .graphicsLayer { alpha = if (exploration == ExplorationMode.EXPLORING) 1f else 0.7f },
            )
        }

        // Top bar.
        if (showOrbitUi) Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).graphicsLayer { alpha = orbitUi },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CharacterButton(settings?.avatar, onClick = actions.openAvatar)
            Spacer(Modifier.weight(1f))
            ConnectionChip(connection, onClick = actions.openConnectionInfo)
            Spacer(Modifier.weight(1f))
            FilledIconButton(
                onClick = actions.openSettings,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.panel, contentColor = EfAiColors.text),
            ) { Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.home_settings)) }
        }

        // Bottom: focus timer chip, menu, composer.
        if (showOrbitUi) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp)
                .graphicsLayer { alpha = orbitUi },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            focusLeft?.let { left ->
                GlassPanel(Modifier.padding(bottom = 10.dp), padding = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, null, tint = EfAiColors.teal)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.focus_running, left / 60, left % 60), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = vm::stopFocus) { Text(stringResource(R.string.focus_stop)) }
                    }
                }
            }
            val voice = rememberVoiceController(
                languageTag = { services.recognitionLanguage() },
                onListeningChanged = { services.presence.listening.value = it },
                beforeStart = { services.speaker.stop() },
                onFinal = { heard -> vm.ask(heard, viaVoice = true) { id -> text = ""; actions.openConversation(id) } },
            )
            val listening = voice.listening
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.widthIn(max = 640.dp)) {
                FilledIconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.panel, contentColor = EfAiColors.text),
                ) { Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.home_menu)) }
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = listening?.partial ?: text,
                    onValueChange = { if (listening == null) text = it },
                    readOnly = listening != null,
                    placeholder = {
                        if (listening != null) Text(stringResource(R.string.voice_listening), color = EfAiColors.gold)
                        else Text(stringResource(R.string.home_composer_hint))
                    },
                    modifier = Modifier.weight(1f).onFocusChanged { vm.composerFocused(it.isFocused) },
                    shape = RoundedCornerShape(14.dp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.ask(text) { id -> text = ""; actions.openConversation(id) } }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = EfAiColors.panelSolid,
                        unfocusedContainerColor = EfAiColors.panel,
                        focusedBorderColor = EfAiColors.gold,
                        unfocusedBorderColor = EfAiColors.outline,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                if ((text.isBlank() || listening != null) && voice.available && !sending) {
                    VoiceMicButton(voice)
                } else {
                    FilledIconButton(
                        onClick = { vm.ask(text) { id -> text = ""; actions.openConversation(id) } },
                        enabled = text.isNotBlank() && !sending,
                        modifier = Modifier.size(52.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.accent, contentColor = EfAiColors.onAccent),
                    ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.action_send)) }
                }
            }
        }
    }

    if (menuOpen) {
        ModalBottomSheet(onDismissRequest = { menuOpen = false }, containerColor = EfAiColors.panelSolid) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                app.efai.core.designsystem.EfAiMark(32.dp)
                Text(
                    stringResource(R.string.home_menu_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
            val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
            for (p in Portal.entries) {
                ListItem(
                    headlineContent = { Text(portalLabel(p)) },
                    supportingContent = { Text(stringResource(portalDescription(p)), color = EfAiColors.textMuted) },
                    leadingContent = { Icon(portalIcon(p), null, tint = EfAiColors.gold) },
                    colors = itemColors,
                    modifier = Modifier.clickable { menuOpen = false; actions.openPortal(p) },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.focus_title)) },
                supportingContent = { Text(stringResource(R.string.focus_desc), color = EfAiColors.textMuted) },
                leadingContent = { Icon(Icons.Filled.Timer, null, tint = EfAiColors.teal) },
                colors = itemColors,
                modifier = Modifier.clickable { menuOpen = false; focusDialog = true },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.photo_title)) },
                supportingContent = { Text(stringResource(R.string.photo_desc), color = EfAiColors.textMuted) },
                leadingContent = { Icon(Icons.Filled.CameraAlt, null, tint = EfAiColors.textMuted) },
                colors = itemColors,
                modifier = Modifier.clickable { menuOpen = false; actions.cosmicPhoto() },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.home_avatar)) },
                leadingContent = { Icon(Icons.Outlined.PersonOutline, null, tint = EfAiColors.gold) },
                colors = itemColors,
                modifier = Modifier.clickable { menuOpen = false; actions.openAvatar() },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.home_settings)) },
                leadingContent = { Icon(Icons.Filled.Settings, null, tint = EfAiColors.text) },
                colors = itemColors,
                modifier = Modifier.clickable { menuOpen = false; actions.openSettings() }.navigationBarsPadding(),
            )
        }
    }

    if (focusDialog) {
        AlertDialog(
            onDismissRequest = { focusDialog = false },
            title = { Text(stringResource(R.string.focus_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.focus_dialog_body))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in listOf(5, 15, 25, 45)) {
                            TextButton(onClick = { focusDialog = false; vm.startFocus(m) }) {
                                Text(stringResource(R.string.focus_minutes, m))
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { focusDialog = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (focusFinished) {
        AlertDialog(
            onDismissRequest = vm::dismissFocusFinished,
            title = { Text(stringResource(R.string.focus_done_title)) },
            text = { Text(stringResource(R.string.focus_done_body)) },
            confirmButton = { TextButton(onClick = vm::dismissFocusFinished) { Text(stringResource(R.string.action_ok)) } },
        )
    }
}

/** A full-width drag turns the view ~70°; a full-height drag tilts it ~45° (pitch is clamped). */
private const val LOOK_YAW_PER_WIDTH = 1.25f
private const val LOOK_PITCH_PER_HEIGHT = 0.8f
private val PLANET_TARGET = 64.dp
private val PLANET_LABEL_WIDTH = 112.dp

/**
 * Top-left entry to the character editor: a thin champagne ring with the character's initial
 * (or a neutral person glyph), instead of a cartoon face.
 */
@Composable
private fun CharacterButton(avatar: app.efai.domain.model.AvatarConfig?, onClick: () -> Unit) {
    val label = stringResource(R.string.home_avatar)
    val initial = avatar?.takeIf { it.visible }?.name?.trim()?.firstOrNull()?.uppercaseChar()
    Box(
        Modifier
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(EfAiColors.panel)
            .border(1.dp, EfAiColors.gold.copy(alpha = 0.55f), androidx.compose.foundation.shape.CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (initial != null) {
            Text(initial.toString(), style = MaterialTheme.typography.titleMedium, color = EfAiColors.gold)
        } else {
            Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = EfAiColors.gold, modifier = Modifier.size(22.dp))
        }
    }
}

fun portalDescription(p: Portal): Int = when (p) {
    Portal.TALK -> R.string.portal_talk_desc
    Portal.EXPLORE -> R.string.portal_explore_desc
    Portal.CREATE -> R.string.portal_create_desc
    Portal.PLAY -> R.string.portal_play_desc
    Portal.MY_UNIVERSE -> R.string.portal_universe_desc
}

/** "Exploration mode" chip: says where the user is and leaves with one tap (camera back home). */
@Composable
private fun ExplorationChip(onExit: () -> Unit, modifier: Modifier = Modifier) {
    GlassPanel(modifier, padding = 6.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Explore, null, tint = EfAiColors.gold, modifier = Modifier.padding(start = 6.dp).size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.explore_mode),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onExit) {
                    Icon(Icons.Filled.Close, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.explore_exit))
                }
            }
            Text(
                stringResource(R.string.explore_zoom_hint),
                style = MaterialTheme.typography.labelSmall,
                color = EfAiColors.textMuted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
    }
}

/** Minimal zoom control: the accessible alternative to the pinch. */
@Composable
private fun ZoomControl(onZoomIn: () -> Unit, onZoomOut: () -> Unit, modifier: Modifier = Modifier) {
    val colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.panel, contentColor = EfAiColors.text)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledIconButton(onClick = onZoomIn, colors = colors, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.zoom_in))
        }
        FilledIconButton(onClick = onZoomOut, colors = colors, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.zoom_out))
        }
    }
}
