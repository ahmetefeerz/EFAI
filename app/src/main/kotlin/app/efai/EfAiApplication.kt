package app.efai

import android.app.Application
import app.efai.core.data.EfAiServices
import app.efai.core.scene.DeviceSignals
import app.efai.core.scene.SceneEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Process-wide objects. Heavy work (DB, Keystore, network) is lazy and off the main thread. */
open class EfAiApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var services: EfAiServices private set
    lateinit var scene: SceneEngine private set
    lateinit var coordinator: SceneCoordinator private set
    /**
     * Counts "openings" of the app (a fresh activity, or a return after a long trip to the
     * background). Each one plays the launch cinematic once; 0 means no opening yet.
     */
    val launchRequests = MutableStateFlow(0)
    /** The last opening whose cinematic was started, so a recreated screen does not replay it. */
    @Volatile var handledLaunchId = 0
    /** Uptime at which the app last went to the background, or -1. */
    @Volatile var backgroundSinceMs = -1L

    /** A new opening: the renderer shows black until the cinematic is chosen for it. */
    fun newOpening() {
        scene.prepareOpening()
        introSound.stop()
        backgroundSinceMs = -1L
        launchRequests.value = launchRequests.value + 1
    }
    /** Continuous decorative motion; UI tests turn it off so Compose can reach idle. */
    open val ambientMotion: Boolean get() = true
    val introSound by lazy { IntroSound(this) }

    /** Overridden in tests to inject an in-memory database, plain cipher and mock HTTP engine. */
    protected open fun createServices(): EfAiServices {
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "0"
        return EfAiServices(this, appScope, getString(R.string.efai_backend_url), version)
    }

    override fun onCreate() {
        super.onCreate()
        services = createServices()
        scene = SceneEngine(DeviceSignals.profile(this)).also { e ->
            e.onGpuDetected = { gpu -> DeviceSignals.rememberGpu(this, gpu) }
        }
        coordinator = SceneCoordinator(this, services, scene, appScope).also { it.start() }
        services.voiceReplies.start()
        appScope.launch {
            services.chat.recoverInterrupted()
            services.connection.refresh()
        }
    }
}
