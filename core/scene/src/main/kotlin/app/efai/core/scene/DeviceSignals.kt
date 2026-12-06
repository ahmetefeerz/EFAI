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
import app.efai.domain.scene.DeviceClass

/** Reads device capability and listens to thermal / battery-saver changes for the quality governor. */
object DeviceSignals {

    fun supportsGles3(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info: ConfigurationInfo = am.deviceConfigurationInfo
        return info.reqGlEsVersion >= 0x30000
    }

    /** Coarse device class from RAM, low-RAM flag and (API 31+) media performance class. */
    fun deviceClass(context: Context): DeviceClass {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (am.isLowRamDevice) return DeviceClass.LOW
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val gb = mem.totalMem / (1024.0 * 1024 * 1024)
        val perfClass = if (Build.VERSION.SDK_INT >= 31) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
        return when {
            perfClass >= 33 || gb >= 7.5 -> DeviceClass.HIGH
            perfClass >= 31 || gb >= 3.5 -> DeviceClass.MID
            else -> DeviceClass.LOW
        }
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
