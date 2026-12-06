package app.efai.domain.scene

import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.model.QualityTier
import app.efai.domain.model.fixedTier

/**
 * Renderer knobs per tier. These are *starting candidates*, not measured guarantees: every value
 * must be validated on real devices and the measured cost recorded in docs/QUALITY_REPORT.md.
 * All tiers keep the same composition: shadow, lensed photon ring, moving disk, star depth,
 * approach and wormhole.
 */
data class QualitySettings(
    val tier: QualityTier,
    /** Fraction of the screen's short side the scene is rendered at before upscaling. */
    val renderScale: Float,
    /** Upper bound on the scene render target's short side in pixels. */
    val maxShortSidePx: Int,
    /** Geodesic integration steps per pixel. */
    val raySteps: Int,
    /** Bloom mip levels (0 = analytic glow folded into the main pass). */
    val bloomLevels: Int,
    /** Instanced dust / filament particles. */
    val particleCount: Int,
    /** Frame-rate cap for this tier. */
    val maxFps: Int,
    /** Octaves of disk turbulence noise. */
    val diskOctaves: Int,
    val chromaticAberration: Boolean,
    /** Background star layers (parallax depth). */
    val starLayers: Int,
    /** SDF march steps for the avatar. */
    val avatarSteps: Int,
) {
    companion object {
        val ULTRA = QualitySettings(QualityTier.ULTRA, 0.85f, 1280, 110, 5, 6000, 60, 4, true, 3, 64)
        val HIGH = QualitySettings(QualityTier.HIGH, 0.72f, 1080, 80, 4, 3500, 60, 3, false, 3, 48)
        val MEDIUM = QualitySettings(QualityTier.MEDIUM, 0.58f, 860, 56, 3, 1600, 45, 2, false, 2, 36)
        val LOW = QualitySettings(QualityTier.LOW, 0.44f, 620, 34, 0, 500, 30, 1, false, 1, 24)

        fun of(tier: QualityTier): QualitySettings = when (tier) {
            QualityTier.ULTRA -> ULTRA
            QualityTier.HIGH -> HIGH
            QualityTier.MEDIUM -> MEDIUM
            QualityTier.LOW -> LOW
        }
    }
}

/** Android PowerManager thermal status values (THERMAL_STATUS_*), kept as ints so the domain stays platform-free. */
object ThermalStatus {
    const val NONE = 0
    const val LIGHT = 1
    const val MODERATE = 2
    const val SEVERE = 3
    const val CRITICAL = 4
}

/** Coarse device capability hint used only to pick AUTO's starting tier. */
enum class DeviceClass { LOW, MID, HIGH }

/**
 * Chooses the running tier. Conservative by design:
 *  - AUTO starts from a device-class guess, steps down on sustained missed frame budget or heat,
 *    and steps up only after a long, cool, comfortable stretch (hysteresis + cooldowns so quality
 *    never visibly oscillates).
 *  - A manually chosen profile is respected; only SEVERE+ thermal status clamps it down, and only
 *    when [autoAdjust] is on. With [autoAdjust] off nothing changes automatically.
 *  - [PowerMode] bounds AUTO's ceiling and caps the frame rate.
 *
 * Not thread-safe: owned by the render thread.
 */
class QualityGovernor(
    deviceClass: DeviceClass,
    private val clock: () -> Long,
) {
    var profile: GraphicsProfile = GraphicsProfile.AUTO
        private set
    var autoAdjust: Boolean = true
        private set
    var powerMode: PowerMode = PowerMode.BALANCED
        private set

    private var autoTier: QualityTier = when (deviceClass) {
        DeviceClass.HIGH -> QualityTier.HIGH
        DeviceClass.MID -> QualityTier.MEDIUM
        DeviceClass.LOW -> QualityTier.LOW
    }
    private var thermal = ThermalStatus.NONE
    private var batterySaver = false

    private val window = FloatArray(WINDOW)
    private var count = 0
    private var head = 0
    private var overBudgetSinceMs = -1L
    private var comfortableSinceMs = -1L
    private var lastChangeMs = Long.MIN_VALUE / 2

    /** Fine-grained render-scale multiplier for MEDIUM/LOW ("dynamic resolution"), 0.8..1. */
    var dynamicScale: Float = 1f
        private set

    fun configure(profile: GraphicsProfile, autoAdjust: Boolean, powerMode: PowerMode) {
        val changed = profile != this.profile || powerMode != this.powerMode
        this.profile = profile
        this.autoAdjust = autoAdjust
        this.powerMode = powerMode
        if (changed) resetWindow()
        autoTier = minOf(autoTier, ceiling()) { a, b -> b.ordinal - a.ordinal }
    }

    fun onThermalStatus(status: Int) { thermal = status }
    fun onBatterySaver(enabled: Boolean) { batterySaver = enabled }

    /** The tier the renderer should use right now. */
    fun currentTier(): QualityTier {
        val fixed = profile.fixedTier()
        if (fixed != null) {
            if (autoAdjust && thermal >= ThermalStatus.SEVERE) return lower(fixed, if (thermal >= ThermalStatus.CRITICAL) 2 else 1)
            return fixed
        }
        return autoTier
    }

    fun settings(): QualitySettings {
        val base = QualitySettings.of(currentTier())
        val fpsCap = when {
            powerMode == PowerMode.BATTERY_SAVER || batterySaver -> 30
            else -> base.maxFps
        }
        val scale = base.renderScale * (if (base.tier == QualityTier.MEDIUM || base.tier == QualityTier.LOW) dynamicScale else 1f)
        return base.copy(maxFps = minOf(base.maxFps, fpsCap), renderScale = scale)
    }

    /**
     * Sampled render *work* (frame start until the GPU finished), in milliseconds. With a frame-rate
     * cap the interval between frames always equals the budget, so headroom can only be seen here.
     * When enough work samples exist they decide both upgrades and downgrades.
     */
    fun onWorkSample(workMs: Float) {
        work[workHead] = workMs
        workHead = (workHead + 1) % WORK_WINDOW
        if (workCount < WORK_WINDOW) workCount++
    }

    /** Feed the interval between presented frames, in milliseconds. */
    fun onFrame(frameMs: Float) {
        window[head] = frameMs
        head = (head + 1) % WINDOW
        if (count < WINDOW) count++
        if (count < MIN_SAMPLES) return

        val budget = 1000f / settings().maxFps
        val p90 = percentile90()
        val now = clock()
        // Measured render work decides both directions when available: the presented interval is
        // quantised by the display (a 45 FPS cap shows as 33 ms on 60 Hz) and says nothing about
        // headroom. Without work samples (no GPU timing) fall back to the interval.
        val load = if (workCount >= MIN_WORK_SAMPLES) workPercentile90() else p90
        val comfortP90 = load

        if (load > budget * OVER_FACTOR) {
            comfortableSinceMs = -1L
            if (overBudgetSinceMs < 0) overBudgetSinceMs = now
        } else {
            overBudgetSinceMs = -1L
            if (comfortP90 < budget * COMFORT_FACTOR) {
                if (comfortableSinceMs < 0) comfortableSinceMs = now
            } else {
                comfortableSinceMs = -1L
            }
        }

        // Dynamic resolution reacts faster and more gently than tier changes.
        if (load > budget * OVER_FACTOR) dynamicScale = (dynamicScale - 0.02f).coerceAtLeast(0.8f)
        else if (comfortP90 < budget * COMFORT_FACTOR) dynamicScale = (dynamicScale + 0.005f).coerceAtMost(1f)

        if (profile != GraphicsProfile.AUTO || !autoAdjust) return
        if (now - lastChangeMs < COOLDOWN_MS) return

        val hot = thermal >= ThermalStatus.MODERATE
        if (hot || (overBudgetSinceMs >= 0 && now - overBudgetSinceMs >= DOWNGRADE_AFTER_MS)) {
            stepAuto(-1, now)
        } else if (
            comfortableSinceMs >= 0 && now - comfortableSinceMs >= UPGRADE_AFTER_MS &&
            thermal <= ThermalStatus.LIGHT && !batterySaver
        ) {
            stepAuto(+1, now)
        }
    }

    private fun stepAuto(dir: Int, now: Long) {
        val target = if (dir < 0) lower(autoTier, 1) else higher(autoTier)
        val clamped = if (target.ordinal < ceiling().ordinal) ceiling() else target
        if (clamped != autoTier) {
            autoTier = clamped
            lastChangeMs = now
            resetWindow()
        }
    }

    /** Highest tier AUTO may use given the power mode (ordinal: ULTRA=0 ... LOW=3). */
    private fun ceiling(): QualityTier = when {
        powerMode == PowerMode.BATTERY_SAVER || batterySaver -> QualityTier.MEDIUM
        powerMode == PowerMode.HIGH_QUALITY -> QualityTier.ULTRA
        else -> QualityTier.HIGH
    }

    private fun lower(t: QualityTier, steps: Int): QualityTier =
        QualityTier.entries[(t.ordinal + steps).coerceAtMost(QualityTier.entries.size - 1)]

    private fun higher(t: QualityTier): QualityTier = QualityTier.entries[(t.ordinal - 1).coerceAtLeast(0)]

    private fun resetWindow() {
        count = 0; head = 0; overBudgetSinceMs = -1L; comfortableSinceMs = -1L
        workCount = 0; workHead = 0
    }

    private val work = FloatArray(WORK_WINDOW)
    private var workCount = 0
    private var workHead = 0
    private val workSortBuf = FloatArray(WORK_WINDOW)
    private fun workPercentile90(): Float {
        System.arraycopy(work, 0, workSortBuf, 0, workCount)
        java.util.Arrays.sort(workSortBuf, 0, workCount)
        return workSortBuf[((workCount - 1) * 0.9f).toInt()]
    }

    private val sortBuf = FloatArray(WINDOW)
    private fun percentile90(): Float {
        System.arraycopy(window, 0, sortBuf, 0, count)
        java.util.Arrays.sort(sortBuf, 0, count)
        return sortBuf[((count - 1) * 0.9f).toInt()]
    }

    companion object {
        const val WINDOW = 120
        const val MIN_SAMPLES = 45
        const val OVER_FACTOR = 1.15f
        const val COMFORT_FACTOR = 0.62f
        const val DOWNGRADE_AFTER_MS = 3_000L
        const val UPGRADE_AFTER_MS = 25_000L
        const val COOLDOWN_MS = 8_000L
        const val WORK_WINDOW = 24
        const val MIN_WORK_SAMPLES = 6
    }
}

private inline fun <T> minOf(a: T, b: T, cmp: (T, T) -> Int): T = if (cmp(a, b) <= 0) a else b
