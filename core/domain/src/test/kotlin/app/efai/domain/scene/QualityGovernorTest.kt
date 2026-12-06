package app.efai.domain.scene

import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.model.QualityTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QualityGovernorTest {
    private var now = 0L
    private fun gov(dc: DeviceClass = DeviceClass.MID) = QualityGovernor(dc) { now }

    private fun feed(g: QualityGovernor, frameMs: Float, durationMs: Long) {
        val end = now + durationMs
        while (now < end) { g.onFrame(frameMs); now += frameMs.toLong().coerceAtLeast(1) }
    }

    @Test
    fun autoStartsFromDeviceClass() {
        assertEquals(QualityTier.HIGH, gov(DeviceClass.HIGH).currentTier())
        assertEquals(QualityTier.LOW, gov(DeviceClass.LOW).currentTier())
    }

    @Test
    fun sustainedSlowFramesStepDownOnce() {
        val g = gov(DeviceClass.HIGH)
        feed(g, 30f, 5_000) // way over a 16.6 ms budget: 45 samples to warm up, then 3 s sustained
        assertEquals(QualityTier.MEDIUM, g.currentTier())
    }

    @Test
    fun cooldownPreventsRapidDoubleDowngrade() {
        val g = gov(DeviceClass.HIGH)
        feed(g, 40f, 6_000)
        assertEquals(QualityTier.MEDIUM, g.currentTier())
    }

    @Test
    fun upgradeNeedsLongComfortableStretch() {
        val g = gov(DeviceClass.MID)
        feed(g, 5f, 10_000)
        assertEquals(QualityTier.MEDIUM, g.currentTier())
        feed(g, 5f, 30_000)
        assertEquals(QualityTier.HIGH, g.currentTier())
    }

    /**
     * Regression (seen on the emulator): with a frame-rate cap, the interval between frames always
     * equals the budget, so judging comfort by interval alone never upgrades. Comfort must come from
     * the measured render work.
     */
    @Test
    fun vsyncPacedFramesWithLowWorkStillUpgrade() {
        val g = gov(DeviceClass.LOW)
        val end = now + 60_000
        var i = 0
        while (now < end) {
            // Paced at 30 FPS even after the upgrade: a 45 FPS cap rounds down to 30 on a 60 Hz panel.
            // That must not be mistaken for missed frames (it caused LOW <-> MEDIUM oscillation).
            g.onFrame(33.3f)
            if (i++ % 20 == 0) g.onWorkSample(6f) // the actual render work is small
            now += 33
        }
        // Climbs (up to the BALANCED ceiling, HIGH) and never falls back to LOW.
        assertEquals(QualityTier.HIGH, g.currentTier())
    }

    @Test
    fun heavyWorkStepsDownEvenWhenPacingLooksFine() {
        val g = gov(DeviceClass.MID)
        val end = now + 10_000
        var i = 0
        while (now < end) {
            g.onFrame(22.2f)                      // presented on schedule for MEDIUM's cap...
            if (i++ % 20 == 0) g.onWorkSample(30f) // ...but the GPU work blows the 22 ms budget
            now += 22
        }
        assertEquals(QualityTier.LOW, g.currentTier())
    }

    @Test
    fun heavyWorkBlocksUpgradeEvenWhenPacingLooksFine() {
        val g = gov(DeviceClass.LOW)
        val end = now + 60_000
        var i = 0
        while (now < end) {
            g.onFrame(33.3f)
            if (i++ % 20 == 0) g.onWorkSample(28f)
            now += 33
        }
        assertEquals(QualityTier.LOW, g.currentTier())
    }

    @Test
    fun balancedModeNeverAutoPicksUltra() {
        val g = gov(DeviceClass.HIGH)
        feed(g, 4f, 120_000)
        assertEquals(QualityTier.HIGH, g.currentTier())
        g.configure(GraphicsProfile.AUTO, true, PowerMode.HIGH_QUALITY)
        feed(g, 4f, 60_000)
        assertEquals(QualityTier.ULTRA, g.currentTier())
    }

    @Test
    fun heatStepsAutoDown() {
        val g = gov(DeviceClass.HIGH)
        g.onThermalStatus(ThermalStatus.MODERATE)
        feed(g, 8f, 2_000)
        assertEquals(QualityTier.MEDIUM, g.currentTier())
    }

    @Test
    fun manualProfileIsRespectedUnlessSevereHeat() {
        val g = gov()
        g.configure(GraphicsProfile.ULTRA, autoAdjust = true, powerMode = PowerMode.BALANCED)
        feed(g, 50f, 10_000)
        assertEquals(QualityTier.ULTRA, g.currentTier())
        g.onThermalStatus(ThermalStatus.SEVERE)
        assertEquals(QualityTier.HIGH, g.currentTier())
        g.configure(GraphicsProfile.ULTRA, autoAdjust = false, powerMode = PowerMode.BALANCED)
        assertEquals(QualityTier.ULTRA, g.currentTier())
    }

    @Test
    fun batterySaverCapsFrameRateAndCeiling() {
        val g = gov(DeviceClass.HIGH)
        g.configure(GraphicsProfile.AUTO, true, PowerMode.BATTERY_SAVER)
        assertEquals(QualityTier.MEDIUM, g.currentTier())
        assertEquals(30, g.settings().maxFps)
    }

    @Test
    fun everyTierKeepsTheCoreSceneFeatures() {
        for (t in QualityTier.entries) {
            val q = QualitySettings.of(t)
            assertTrue(q.raySteps >= 24, "$t needs enough steps for the lensed ring")
            assertTrue(q.particleCount > 0)
            assertTrue(q.maxFps >= 30)
        }
    }
}
