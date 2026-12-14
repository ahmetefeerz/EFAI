package app.efai.domain.scene

import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PowerMode
import app.efai.domain.model.QualityTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceTieringTest {
    private val t = DeviceTiering

    @Test
    fun gpuFamiliesAreRecognised() {
        assertEquals(GpuClass.HIGH, t.gpuClass("Adreno (TM) 740"))
        assertEquals(GpuClass.HIGH, t.gpuClass("Adreno (TM) 830"))
        assertEquals(GpuClass.MID, t.gpuClass("Adreno (TM) 619"))
        assertEquals(GpuClass.MID, t.gpuClass("Adreno (TM) 710"))
        assertEquals(GpuClass.LOW, t.gpuClass("Adreno (TM) 506"))
        assertEquals(GpuClass.LOW, t.gpuClass("Adreno (TM) 610"))
        assertEquals(GpuClass.HIGH, t.gpuClass("Mali-G78 MP20"))
        assertEquals(GpuClass.HIGH, t.gpuClass("Mali-G715-Immortalis MC11"))
        assertEquals(GpuClass.MID, t.gpuClass("Mali-G57 MC2"))
        assertEquals(GpuClass.MID, t.gpuClass("Mali-G610 MC4"))
        assertEquals(GpuClass.LOW, t.gpuClass("Mali-G52 MC2"))
        assertEquals(GpuClass.LOW, t.gpuClass("Mali-T830"))
        assertEquals(GpuClass.HIGH, t.gpuClass("Samsung Xclipse 940"))
        assertEquals(GpuClass.MID, t.gpuClass("Samsung Xclipse 530"))
        assertEquals(GpuClass.LOW, t.gpuClass("PowerVR Rogue GE8320"))
        assertEquals(GpuClass.MID, t.gpuClass("PowerVR B-Series BXM-8-256"))
        assertEquals(GpuClass.LOW, t.gpuClass("Google SwiftShader"))
        assertEquals(GpuClass.UNKNOWN, t.gpuClass("Android Emulator OpenGL ES Translator (NVIDIA GeForce RTX 4060)"))
        assertEquals(GpuClass.UNKNOWN, t.gpuClass(null))
    }

    @Test
    fun ramCapsAStrongGpu() {
        assertEquals(DeviceClass.HIGH, t.classify(DeviceProfile(ramGb = 7.6, gpuRenderer = "Adreno (TM) 740")))
        assertEquals(DeviceClass.HIGH, t.classify(DeviceProfile(ramGb = 5.6, gpuRenderer = "Adreno (TM) 740")))
        assertEquals(DeviceClass.MID, t.classify(DeviceProfile(ramGb = 3.7, gpuRenderer = "Adreno (TM) 740")))
        assertEquals(DeviceClass.LOW, t.classify(DeviceProfile(ramGb = 2.0, gpuRenderer = "Adreno (TM) 740")))
        assertEquals(DeviceClass.LOW, t.classify(DeviceProfile(ramGb = 8.0, lowRamDevice = true, gpuRenderer = "Adreno (TM) 740")))
    }

    @Test
    fun weakGpuWinsOverLotsOfRam() {
        assertEquals(DeviceClass.LOW, t.classify(DeviceProfile(ramGb = 8.0, gpuRenderer = "Mali-G52 MC2")))
        assertEquals(DeviceClass.MID, t.classify(DeviceProfile(ramGb = 12.0, gpuRenderer = "Mali-G57 MC2")))
    }

    @Test
    fun unknownGpuFallsBackToRamAndNeedsVulkanForHigh() {
        val emu = "Android Emulator OpenGL ES Translator"
        assertEquals(DeviceClass.MID, t.classify(DeviceProfile(ramGb = 8.0, gpuRenderer = emu)))
        assertEquals(DeviceClass.HIGH, t.classify(DeviceProfile(ramGb = 8.0, gpuRenderer = emu, vulkanLevel = 1, vulkanVersion = DeviceTiering.VULKAN_1_1)))
        assertEquals(DeviceClass.HIGH, t.classify(DeviceProfile(ramGb = 6.0, mediaPerformanceClass = 33)))
        assertEquals(DeviceClass.MID, t.classify(DeviceProfile(ramGb = 4.0)))
    }

    @Test
    fun autoNeverStartsOnUltraAndRefreshCapsMatchThePanel() {
        DeviceClass.entries.forEach { assertTrue(t.startTier(it) != QualityTier.ULTRA) }
        assertEquals(60, t.highRefreshCap(60f))
        assertEquals(90, t.highRefreshCap(90f))
        assertEquals(120, t.highRefreshCap(120f))
        assertEquals(60, t.highRefreshCap(75f))
    }

    // ---- governor integration

    private var now = 0L
    private fun feedWork(g: QualityGovernor, workMs: Float, frameMs: Float, durationMs: Long) {
        val end = now + durationMs
        while (now < end) { g.onWorkSample(workMs); g.onFrame(frameMs); now += frameMs.toLong().coerceAtLeast(1) }
    }

    @Test
    fun ultraUsesTheHighRefreshPanelOnlyWhileItKeepsUp() {
        val g = QualityGovernor(DeviceClass.HIGH) { now }
        g.configure(GraphicsProfile.ULTRA, autoAdjust = true, powerMode = PowerMode.BALANCED)
        assertEquals(60, g.settings().maxFps)
        g.onDisplayRefresh(120f)
        assertEquals(120, g.settings().maxFps)
        g.onThermalStatus(ThermalStatus.MODERATE)
        assertEquals(60, g.settings().maxFps)
        g.onThermalStatus(ThermalStatus.NONE)
        // 14 ms of work misses an 8.3 ms budget: the boost is given up, the tier stays ULTRA.
        feedWork(g, 14f, 8f, 4_000)
        assertEquals(60, g.settings().maxFps)
        assertEquals(QualityTier.ULTRA, g.currentTier())
    }

    @Test
    fun highTierNeverBoostsAboveSixty() {
        val g = QualityGovernor(DeviceClass.HIGH) { now }
        g.onDisplayRefresh(120f)
        assertEquals(QualityTier.HIGH, g.currentTier())
        assertEquals(60, g.settings().maxFps)
    }

    @Test
    fun refinedGuessMovesTheStartButNotAfterMeasurements() {
        val g = QualityGovernor(DeviceClass.MID) { now }
        g.refineStart(DeviceClass.HIGH)
        assertEquals(QualityTier.HIGH, g.currentTier())
        g.refineStart(DeviceClass.LOW)
        assertEquals(QualityTier.LOW, g.currentTier())
        // Measurements move it once; later guesses are ignored.
        val h = QualityGovernor(DeviceClass.HIGH) { now }
        feedWork(h, 30f, 30f, 6_000)
        val measured = h.currentTier()
        h.refineStart(DeviceClass.HIGH)
        assertEquals(measured, h.currentTier())
    }
}
