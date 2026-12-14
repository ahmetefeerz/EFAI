package app.efai

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.efai.core.data.repo.RequestEvent
import app.efai.core.designsystem.EfAiColors
import kotlinx.coroutines.flow.map
import app.efai.core.designsystem.EfAiTheme
import app.efai.core.designsystem.R
import app.efai.core.scene.BlackHoleScene
import app.efai.domain.model.ConversationMode
import app.efai.domain.model.reducedMotionActive
import app.efai.domain.scene.IntroPhase
import app.efai.domain.scene.IntroPolicy
import app.efai.domain.scene.IntroVariant
import app.efai.domain.scene.Portal
import app.efai.domain.model.CinematicMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.efai.feature.avatar.AvatarEditorScreen
import app.efai.feature.avatar.CharacterStudioScreen
import app.efai.feature.avatar.OnboardingScreen
import app.efai.feature.chat.ChatActions
import app.efai.feature.chat.ChatScreen
import app.efai.feature.chat.ModeLaunchScreen
import app.efai.feature.games.GamesActions
import app.efai.feature.games.GamesHubScreen
import app.efai.feature.games.PuzzleGameScreen
import app.efai.feature.games.GliderScreen
import app.efai.feature.games.PlatformerScreen
import app.efai.feature.games.RunnerScreen
import app.efai.feature.games.SlingshotScreen
import app.efai.feature.games.QuestGameScreen
import app.efai.feature.games.ReflexGameScreen
import app.efai.feature.home.HomeActions
import app.efai.feature.home.HomeScreen
import app.efai.feature.settings.ConnectionScreen
import app.efai.feature.settings.InfoScreen
import app.efai.feature.settings.SettingsActions
import app.efai.feature.settings.SettingsScreen
import app.efai.feature.settings.ThemeScreen
import app.efai.feature.universe.ObjectScreen
import app.efai.feature.universe.UniverseActions
import app.efai.feature.universe.UniverseScreen
import app.efai.feature.universe.PlanetEditorScreen

private val TRAVEL_PHASES = setOf(
    IntroPhase.DEEP_SPACE, IntroPhase.EMERGENCE, IntroPhase.LENSING, IntroPhase.VORTEX, IntroPhase.EVENT_HORIZON,
)

object Routes {
    const val HOME = "home"
    const val ONBOARDING = "onboarding"
    const val CHAT = "chat/{id}"
    const val EXPLORE = "explore"
    const val CREATE = "create"
    const val UNIVERSE = "universe"
    const val OBJECT = "object/{id}"
    const val GAMES = "games"
    const val GAME = "game/{id}"
    const val AVATAR = "avatar"
    const val STUDIO = "studio"
    const val SETTINGS = "settings"
    const val CONNECTION = "connection"
    const val PRIVACY = "privacy"
    const val LICENSES = "licenses"
    const val THEME = "theme"
    const val PLANET = "planet/{id}"
    fun planet(id: String) = "planet/$id"
    fun chat(id: String) = "chat/$id"
    fun obj(id: String) = "object/$id"
    fun game(id: String) = "game/$id"
}

@Composable
fun EfAiRoot(app: EfAiApplication) {
    val services = app.services
    val scene = app.scene
    val settings by services.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val sysReduced by app.coordinator.systemReducedMotion.collectAsStateWithLifecycle()
    val reduced = settings?.reducedMotionActive(sysReduced) ?: sysReduced
    val context = LocalContext.current
    var photoOpen by remember { mutableStateOf(false) }
    // Only the two fields the root reads: the full status is re-published every second (fps window)
    // and would recompose the whole root with it.
    val sceneStatusState = scene.status.collectAsStateWithLifecycle()
    val sceneGate by remember { derivedStateOf { sceneStatusState.value.let { it.introPhase to it.fallback } } }

    // Launch cinematic: the long one on every opening of the app (tap for the short one). A
    // recreated screen with no new opening plays nothing. The renderer starts the clock on its
    // first real frame.
    val launchId by app.launchRequests.collectAsStateWithLifecycle()
    LaunchedEffect(settings != null, launchId) {
        val s = settings ?: return@LaunchedEffect
        val opening = launchId != 0 && launchId != app.handledLaunchId
        app.handledLaunchId = launchId
        val variant = IntroPolicy.choose(
            opening = opening,
            reducedMotion = reduced,
            cinematicOff = s.cinematicMode == CinematicMode.OFF,
        )
        scene.startIntro(variant)
        if (variant != IntroVariant.NONE && app.introSound.allowed(s.soundEnabled)) {
            launch(Dispatchers.Default) {
                // Start the sound with the picture, not before it.
                val phase = scene.status.first { it.introPhase != IntroPhase.PENDING || it.fallback }.introPhase
                if (phase != IntroPhase.DONE && phase != IntroPhase.REVEAL) app.introSound.play(variant)
            }
        }
    }
    // Never leave the UI hidden if the renderer can't start (no GL, tests): give it a short grace.
    var pendingTimedOut by remember { mutableStateOf(false) }
    LaunchedEffect(launchId) {
        pendingTimedOut = false
        delay(2_500)
        // Renderer still not up (very slow GL start): skip straight to the reveal when it arrives.
        if (scene.status.value.introPhase == IntroPhase.PENDING) scene.skipIntro()
        pendingTimedOut = true
    }
    val (phase, sceneFallback) = sceneGate
    val travelling = phase in TRAVEL_PHASES && !sceneFallback
    val uiHidden = travelling || (phase == IntroPhase.PENDING && !pendingTimedOut && !sceneFallback)
    val uiAlpha = remember { Animatable(if (uiHidden) 0f else 1f) }
    LaunchedEffect(uiHidden) {
        if (uiHidden) uiAlpha.snapTo(0f)
        else uiAlpha.animateTo(1f, tween(if (reduced) 200 else 380, easing = FastOutSlowInEasing))
    }

    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    EfAiTheme(
        theme = settings?.theme,
        night = settings?.themeFollowsSystemDark == true && systemDark,
        reducedMotion = reduced,
        ambientMotion = app.ambientMotion,
    ) {
        Box(Modifier.fillMaxSize()) {
            // The scene is always behind the UI; it pauses itself with the lifecycle.
            BlackHoleScene(scene, Modifier.fillMaxSize())
            val s = settings
            if (s != null) {
                val nav = rememberNavController()
                SystemBarsForRoute(nav)
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        // The home UI emerges out of the hole's darkness with a little depth.
                        alpha = uiAlpha.value
                        val sc = if (reduced) 1f else 0.965f + 0.035f * uiAlpha.value
                        scaleX = sc; scaleY = sc
                    },
                ) {
                    AppNavHost(app, nav, startOnboarding = !s.onboardingDone, onPhoto = { photoOpen = true })
                }
                AnswerReadyBanner(services, nav, Modifier.align(Alignment.TopCenter))
                LaunchedEffect(Unit) { scene.releaseIntro() }
            }
            if (travelling) {
                IntroGestureLayer(
                    app = app,
                    soundEnabled = settings?.soundEnabled == true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (photoOpen) {
            var caption by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { photoOpen = false },
                title = { Text(stringResource(R.string.photo_title)) },
                text = {
                    androidx.compose.foundation.layout.Column {
                        Text(stringResource(R.string.photo_dialog_body))
                        OutlinedTextField(caption, { caption = it.take(60) }, singleLine = true, placeholder = { Text(stringResource(R.string.photo_caption_hint)) })
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        photoOpen = false
                        val cap = caption
                        scene.captureFrame { bmp ->
                            if (bmp != null) CosmicPhoto.share(context, bmp, cap)
                            else Toast.makeText(context, R.string.photo_failed, Toast.LENGTH_SHORT).show()
                        }
                    }) { Text(stringResource(R.string.action_share)) }
                },
                dismissButton = { TextButton(onClick = { photoOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
    }
}

/**
 * Touch layer over the launch cinematic (nothing visible on it):
 * - a single short tap hands the long intro over to the short one;
 * - one-finger drag orbits the camera, two-finger pinch zooms on the hole (with momentum);
 * - a pinch or drag is never read as a tap.
 */
@Composable
private fun IntroGestureLayer(app: EfAiApplication, soundEnabled: Boolean, modifier: Modifier) {
    val scene = app.scene
    val skipLabel = stringResource(R.string.intro_skip)
    fun tap() {
        if (scene.requestShortIntro()) {
            app.introSound.stop()
            if (app.introSound.allowed(soundEnabled)) app.introSound.play(IntroVariant.SHORT)
        } else {
            scene.skipIntro()
        }
    }
    Box(
        modifier
            .semantics {
                contentDescription = skipLabel
                onClick(label = skipLabel) { tap(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    val slop = viewConfiguration.touchSlop
                    var multi = false
                    var dragging = false
                    var inspecting = false
                    var travel = Offset.Zero
                    var lastTime = down.uptimeMillis
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        event.changes.firstOrNull()?.let { lastTime = it.uptimeMillis }
                        if (pressed == 0) break
                        if (pressed > 1) multi = true
                        val pan = event.calculatePan()
                        val zoom = event.calculateZoom()
                        if (!multi) {
                            travel += pan
                            if (!dragging && travel.getDistance() > slop) dragging = true
                            event.changes.firstOrNull { it.id == down.id && it.pressed }
                                ?.let { velocity.addPosition(it.uptimeMillis, it.position) }
                        }
                        if (multi || dragging) {
                            if (!inspecting) inspecting = scene.beginInspect()
                            if (inspecting) scene.onInspectGesture(pan.x / w, pan.y / h, if (multi) zoom else 1f)
                            event.changes.forEach { it.consume() }
                        }
                    }
                    when {
                        !multi && !dragging && lastTime - down.uptimeMillis < TAP_MAX_MS -> tap()
                        inspecting && !multi -> {
                            val v = velocity.calculateVelocity()
                            scene.onInspectFling(v.x / w, v.y / h)
                        }
                    }
                }
            },
    )
}

private const val TAP_MAX_MS = 400L

/**
 * While the user plays during a request, a finished answer shows a small banner over the game
 * (announced politely to TalkBack). It never pauses or covers the game controls, and goes away
 * by itself; tapping it opens the conversation.
 */
@Composable
private fun AnswerReadyBanner(services: app.efai.core.data.EfAiServices, nav: NavHostController, modifier: Modifier) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val inGames = route == Routes.GAMES || route == Routes.GAME
    val currentInGames by rememberUpdatedState(inGames)
    var ready by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        services.chat.events.collect { e -> if (e is RequestEvent.Completed && currentInGames) ready = e.conversationId }
    }
    LaunchedEffect(ready) { if (ready != null) { delay(10_000); ready = null } }
    LaunchedEffect(inGames) { if (!inGames) ready = null }
    val id = ready ?: return
    androidx.compose.material3.Surface(
        onClick = {
            ready = null
            // Came from that chat ("play while you wait"): go back to it instead of stacking a copy.
            val open = runCatching { nav.getBackStackEntry(Routes.CHAT) }.getOrNull()
            if (open?.arguments?.getString("id") == id) nav.popBackStack(open.destination.id, inclusive = false)
            else nav.navigate(Routes.chat(id))
        },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = EfAiColors.panelRaised,
        modifier = modifier.statusBarsPadding().padding(top = 56.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            stringResource(R.string.chat_answer_ready),
            color = EfAiColors.gold,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun AppNavHost(app: EfAiApplication, nav: NavHostController, startOnboarding: Boolean, onPhoto: () -> Unit) {
    val services = app.services
    val scene = app.scene
    val context = LocalContext.current
    val back: () -> Unit = { if (!nav.popBackStack()) nav.navigate(Routes.HOME) }

    NavHost(nav, startDestination = if (startOnboarding) Routes.ONBOARDING else Routes.HOME) {
        sceneComposable(Routes.ONBOARDING) {
            OnboardingScreen(services, scene) {
                nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
            }
        }
        sceneComposable(Routes.HOME) {
            LaunchedEffect(Unit) { scene.returnHome() }
            HomeScreen(
                services, scene,
                HomeActions(
                    openPortal = { p ->
                        nav.navigate(
                            when (p) {
                                Portal.TALK -> "talk"
                                Portal.EXPLORE -> Routes.EXPLORE
                                Portal.CREATE -> Routes.CREATE
                                Portal.PLAY -> Routes.GAMES
                                Portal.MY_UNIVERSE -> Routes.UNIVERSE
                            },
                        )
                    },
                    openConversation = { nav.navigate(Routes.chat(it)) },
                    openAvatar = { nav.navigate(Routes.AVATAR) },
                    openSettings = { nav.navigate(Routes.SETTINGS) },
                    openConnectionInfo = { nav.navigate(Routes.CONNECTION) },
                    cosmicPhoto = onPhoto,
                    editPlanet = { nav.navigate(Routes.planet(it)) },
                ),
            )
        }
        composable("talk") {
            ModeLaunchScreen(services, scene, ConversationMode.TALK, back) { nav.navigate(Routes.chat(it)) }
        }
        composable(Routes.CHAT) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            LaunchedEffect(id) {
                val c = services.chat.conversationOnce(id)
                if (c != null && !services.chat.isBusy(id)) scene.enterOrbit(c.orbitSeed)
            }
            val gamesOn by remember { services.settings.settings.map { it.gamesEnabled } }.collectAsStateWithLifecycle(initialValue = false)
            ChatScreen(
                services, scene, id,
                ChatActions(
                    back = back,
                    openConversation = { nav.navigate(Routes.chat(it)) },
                    openObject = { nav.navigate(Routes.obj(it)) },
                    playWhileWaiting = if (gamesOn) ({ nav.navigate(Routes.GAMES) }) else null,
                    editPlanet = { nav.navigate(Routes.planet(it)) },
                ),
            )
        }
        composable(Routes.PLANET) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            PlanetEditorScreen(services, scene, id, back)
        }
        composable(Routes.EXPLORE) {
            ModeLaunchScreen(services, scene, ConversationMode.EXPLORE, back) { nav.navigate(Routes.chat(it)) }
        }
        composable(Routes.CREATE) {
            ModeLaunchScreen(services, scene, ConversationMode.CREATE, back) { nav.navigate(Routes.chat(it)) }
        }
        composable(Routes.UNIVERSE) {
            UniverseScreen(services, scene, UniverseActions(back, { nav.navigate(Routes.chat(it)) }, { nav.navigate(Routes.obj(it)) }, { nav.navigate(Routes.planet(it)) }))
        }
        composable(Routes.OBJECT) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            ObjectScreen(services, scene, id, back) { nav.navigate(Routes.game("quest:$it")) }
        }
        composable(Routes.GAMES) {
            GamesHubScreen(services, scene, GamesActions(back, { nav.navigate(Routes.game(it)) }, { nav.navigate(Routes.SETTINGS) }))
        }
        sceneComposable(Routes.GAME) { entry ->
            when (val id = entry.arguments?.getString("id").orEmpty()) {
                "reflex" -> ReflexGameScreen(services, scene, back)
                "puzzle" -> PuzzleGameScreen(services, scene, back)
                "glider" -> GliderScreen(services, scene, back)
                "platformer" -> PlatformerScreen(services, scene, back)
                "runner" -> RunnerScreen(services, scene, back)
                "sling" -> SlingshotScreen(services, scene, back)
                else -> QuestGameScreen(services, scene, id.removePrefix("quest").removePrefix(":").ifBlank { null }, back)
            }
        }
        sceneComposable(Routes.AVATAR) { AvatarEditorScreen(services, scene, back, openStudio = { nav.navigate(Routes.STUDIO) }) }
        sceneComposable(Routes.STUDIO) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            CharacterStudioScreen(services, scene, back) { file, mime -> CosmicPhoto.shareFile(ctx, file, mime) }
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                services, scene,
                SettingsActions(
                    back = back,
                    openConnection = { nav.navigate(Routes.CONNECTION) },
                    openPrivacy = { nav.navigate(Routes.PRIVACY) },
                    openLicenses = { nav.navigate(Routes.LICENSES) },
                    openAvatar = { nav.navigate(Routes.AVATAR) },
                    openTheme = { nav.navigate(Routes.THEME) },
                    shareExport = { CosmicPhoto.shareText(context, it, "efai-export.md") },
                    replayOnboarding = { nav.navigate(Routes.ONBOARDING) },
                    versionName = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty(),
                ),
            )
        }
        composable(Routes.THEME) { ThemeScreen(services, scene, back) }
        composable(Routes.CONNECTION) { ConnectionScreen(services, back) }
        composable(Routes.PRIVACY) { InfoScreen(R.string.set_privacy_map, R.string.privacy_body, back) }
        composable(Routes.LICENSES) { InfoScreen(R.string.set_licenses, R.string.licenses_body, back) }
    }
}


/** Routes drawn straight on the scene (or on game art): always dark, whatever the theme. */
private val SCENE_ROUTES = setOf(Routes.HOME, Routes.ONBOARDING, Routes.AVATAR, Routes.STUDIO, Routes.GAME)

/** Dark status/navigation bar icons on light content screens, light icons on the scene. */
@Composable
private fun SystemBarsForRoute(nav: androidx.navigation.NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val light = app.efai.core.designsystem.EfAiColors.palette.light && entry?.destination?.route !in SCENE_ROUTES
    val view = androidx.compose.ui.platform.LocalView.current
    if (view.isInEditMode) return
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

/** A route drawn on the scene: loose text and icons use the on-scene colour in every theme. */
private fun androidx.navigation.NavGraphBuilder.sceneComposable(
    route: String,
    content: @Composable (androidx.navigation.NavBackStackEntry) -> Unit,
) = composable(route) { entry -> app.efai.core.designsystem.OnScene { content(entry) } }
