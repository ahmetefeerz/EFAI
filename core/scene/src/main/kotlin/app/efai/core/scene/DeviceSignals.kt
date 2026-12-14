package app.efai.core.scene

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ConfigurationInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.Display
import app.efai.domain.scene.DeviceClass
import app.efai.domain.scene.DeviceProfile
import app.efai.domain.scene.DeviceTiering

/** Reads device capability and listens to thermal / battery-saver changes for the quality governor. */
object DeviceSignals {

    fun supportsGles3(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info: ConfigurationInfo = am.deviceConfigurationInfo
        return info.reqGlEsVersion >= 0x30000
    }

    private const val PREFS = "efai_device"
    private const val KEY_GPU = "gl_renderer"

    /**
     * Everything AUTO's first guess uses: RAM, low-RAM flag, media performance class, Vulkan
     * hardware level/version, display size and highest refresh rate, and the GPU name the GL
     * renderer reported on an earlier launch (see [rememberGpu]). Read once at start; cheap.
     */
    fun profile(context: Context): DeviceProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val pm = context.packageManager
        // Platform type: may be null (seen under Robolectric); treat as "not declared".
        val features: Array<android.content.pm.FeatureInfo?> = runCatching { pm.systemAvailableFeatures as Array<android.content.pm.FeatureInfo?>? }.getOrNull() ?: emptyArray()
        fun feature(name: String): Int = features.firstOrNull { it?.name == name }?.version ?: -1
        val dm = context.resources.displayMetrics
        val display = runCatching { (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()
        val maxHz = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: display?.refreshRate ?: 60f
        return DeviceProfile(
            ramGb = mem.totalMem / (1024.0 * 1024 * 1024),
            lowRamDevice = am.isLowRamDevice,
            mediaPerformanceClass = if (Build.VERSION.SDK_INT >= 31) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0,
            gpuRenderer = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GPU, null),
            vulkanLevel = feature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL),
            vulkanVersion = feature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION).coerceAtLeast(0),
            shortSidePx = minOf(dm.widthPixels, dm.heightPixels),
            maxRefreshHz = maxHz,
        )
    }

    /** Coarse device class for AUTO's starting tier (see DeviceTiering). */
    fun deviceClass(context: Context): DeviceClass = DeviceTiering.classify(profile(context))

    /** Stores the GL renderer name so the next launch classifies the GPU before any GL exists. */
    fun rememberGpu(context: Context, renderer: String) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString(KEY_GPU, null) != renderer) p.edit().putString(KEY_GPU, renderer).apply()
    }

    /** Registers listeners feeding [engine]; returns an unregister function. */
    fun attach(context: Context, engine: SceneEngine): () -> Unit {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        engine.onBatterySaver(pm.isPowerSaveMode)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) { engine.onBatterySaver(pm.isPowerSaveMode) }
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        var thermal: PowerManager.OnThermalStatusChangedListener? = null
        if (Build.VERSION.SDK_INT >= 29) {
            engine.onThermalStatus(pm.currentThermalStatus)
            thermal = PowerManager.OnThermalStatusChangedListener { engine.onThermalStatus(it) }
            pm.addThermalStatusListener(ContextCompat.getMainExecutor(context), thermal)
        }
        return {
            runCatching { context.unregisterReceiver(receiver) }
            if (Build.VERSION.SDK_INT >= 29 && thermal != null) pm.removeThermalStatusListener(thermal)
        }
    }
}
