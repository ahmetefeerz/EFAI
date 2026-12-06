package app.efai.core.scene

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.PI

/**
 * Phone-tilt parallax input. Reads the game rotation vector (gyro + accelerometer, no compass, so
 * no magnetic drift) and publishes a small, normalised tilt to [SceneEngine.tiltX]/[SceneEngine.tiltY].
 *
 * The neutral pose follows the user slowly (a few seconds), so any comfortable holding angle,
 * lying down included, becomes "centre" and the camera settles back when the phone is held still.
 * Registered only while the scene is running and the feature is allowed; nothing is stored or sent.
 */
internal class MotionTilt(context: Context, private val engine: SceneEngine) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private var registered = false
    private val rot = FloatArray(9)
    private val angles = FloatArray(3)
    private var basePitch = 0f
    private var baseRoll = 0f
    private var lastNs = 0L

    val available get() = sensor != null

    fun setActive(active: Boolean) {
        val s = sensor ?: return
        if (active == registered) return
        registered = active
        if (active) {
            lastNs = 0L
            sm?.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME)
        } else {
            sm?.unregisterListener(this)
            engine.tiltX = 0f; engine.tiltY = 0f
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, angles)
        val pitch = angles[1]
        val roll = angles[2]
        if (lastNs == 0L) { basePitch = pitch; baseRoll = roll; lastNs = e.timestamp; return }
        val dt = ((e.timestamp - lastNs) / 1e9f).coerceIn(0f, 0.2f)
        lastNs = e.timestamp
        // Slowly re-centre (time constant ~3 s).
        val a = dt / (3f + dt)
        basePitch += (pitch - basePitch) * a
        baseRoll += wrap(roll - baseRoll) * a
        engine.tiltX = (wrap(roll - baseRoll) / MAX_TILT).coerceIn(-1f, 1f)
        engine.tiltY = ((pitch - basePitch) / MAX_TILT).coerceIn(-1f, 1f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun wrap(a: Float): Float {
        var x = a
        while (x > PI) x -= (2 * PI).toFloat()
        while (x < -PI) x += (2 * PI).toFloat()
        return x
    }

    private companion object {
        /** ~20° of tilt gives the full effect. */
        const val MAX_TILT = 0.35f
    }
}
