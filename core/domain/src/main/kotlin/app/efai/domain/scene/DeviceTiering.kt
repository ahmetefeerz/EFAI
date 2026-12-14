package app.efai.domain.scene

/**
 * What the app knows about the device when it picks AUTO's starting tier. Platform-free so the
 * rules are unit tested; filled by core:scene's DeviceSignals (and the GL renderer string once a
 * context exists).
 */
data class DeviceProfile(
    val ramGb: Double,
    val lowRamDevice: Boolean = false,
    /** Build.VERSION.MEDIA_PERFORMANCE_CLASS (0 when not declared). */
    val mediaPerformanceClass: Int = 0,
    /** GL_RENDERER, e.g. "Adreno (TM) 740", "Mali-G78 MP20"; null until a GL context reported it. */
    val gpuRenderer: String? = null,
    /** FEATURE_VULKAN_HARDWARE_LEVEL (-1 = no Vulkan). */
    val vulkanLevel: Int = -1,
    /** FEATURE_VULKAN_HARDWARE_VERSION packed as (major shl 22) or (minor shl 12); 0 = none. */
    val vulkanVersion: Int = 0,
    val shortSidePx: Int = 1080,
    /** Highest refresh rate the display offers. */
    val maxRefreshHz: Float = 60f,
)

enum class GpuClass { LOW, MID, HIGH, UNKNOWN }

/**
 * Starting-tier heuristics. The running tier is then decided by measured frame work, heat and
 * battery (QualityGovernor), so these only need to avoid a bad first minute:
 *  - a known GPU family decides, capped by RAM (a strong GPU with little memory still starts lower);
 *  - an unknown GPU (emulators, new vendors) falls back to RAM / media performance class, and a
 *    device without Vulkan 1.1 hardware support is not trusted with HIGH;
 *  - software renderers always start LOW. AUTO never starts on ULTRA.
 */
object DeviceTiering {

    fun gpuClass(renderer: String?): GpuClass {
        val r = renderer?.trim()?.lowercase() ?: return GpuClass.UNKNOWN
        if (r.isEmpty()) return GpuClass.UNKNOWN
        if ("swiftshader" in r || "llvmpipe" in r || "software" in r) return GpuClass.LOW
        number(r, Regex("""adreno[^0-9]*(\d{3})"""))?.let { n ->
            val series = n / 100; val sub = n % 100
            return when {
                series >= 9 -> GpuClass.HIGH
                series == 8 -> if (sub >= 29) GpuClass.HIGH else GpuClass.MID
                series == 7 -> if (sub >= 25) GpuClass.HIGH else if (sub >= 10) GpuClass.MID else GpuClass.LOW
                series == 6 -> if (sub >= 40) GpuClass.HIGH else if (sub >= 12) GpuClass.MID else GpuClass.LOW
                series == 5 -> if (sub >= 40) GpuClass.MID else GpuClass.LOW
                else -> GpuClass.LOW
            }
        }
        if ("immortalis" in r) return GpuClass.HIGH
        number(r, Regex("""mali-g(\d+)"""))?.let { n ->
            return when {
                n >= 700 -> GpuClass.HIGH          // G710, G715, G720, G725 ...
                n >= 600 -> GpuClass.MID           // G610, G615, G620
                n >= 76 -> GpuClass.HIGH           // G76, G77, G78
                n >= 57 -> GpuClass.MID            // G57, G68, G71, G72
                else -> GpuClass.LOW               // G31, G51, G52
            }
        }
        if ("mali-t" in r || "mali-4" in r) return GpuClass.LOW
        number(r, Regex("""xclipse[^0-9]*(\d{3})"""))?.let { n -> return if (n >= 900) GpuClass.HIGH else GpuClass.MID }
        if ("powervr" in r) return if ("bxm" in r || "dxt" in r || "cxt" in r) GpuClass.MID else GpuClass.LOW
        if ("maleoon" in r) return GpuClass.MID
        return GpuClass.UNKNOWN
    }

    fun classify(p: DeviceProfile): DeviceClass {
        if (p.lowRamDevice || p.ramGb < 2.5) return DeviceClass.LOW
        val gpu = gpuClass(p.gpuRenderer)
        if (gpu == GpuClass.LOW) return DeviceClass.LOW
        if (gpu == GpuClass.UNKNOWN) {
            val byRam = when {
                p.mediaPerformanceClass >= 33 || p.ramGb >= 7.5 -> DeviceClass.HIGH
                p.mediaPerformanceClass >= 31 || p.ramGb >= 3.5 -> DeviceClass.MID
                else -> DeviceClass.LOW
            }
            val modernVulkan = p.vulkanLevel >= 1 && p.vulkanVersion >= VULKAN_1_1
            return if (byRam == DeviceClass.HIGH && !modernVulkan && p.mediaPerformanceClass < 33) DeviceClass.MID else byRam
        }
        val ramCap = when {
            p.ramGb >= 5.5 -> DeviceClass.HIGH
            p.ramGb >= 3.5 -> DeviceClass.MID
            else -> DeviceClass.LOW
        }
        val byGpu = if (gpu == GpuClass.HIGH) DeviceClass.HIGH else DeviceClass.MID
        return if (byGpu.ordinal <= ramCap.ordinal) byGpu else ramCap
    }

    /** The tier AUTO starts on for a device class (never ULTRA). */
    fun startTier(c: DeviceClass): app.efai.domain.model.QualityTier = when (c) {
        DeviceClass.HIGH -> app.efai.domain.model.QualityTier.HIGH
        DeviceClass.MID -> app.efai.domain.model.QualityTier.MEDIUM
        DeviceClass.LOW -> app.efai.domain.model.QualityTier.LOW
    }

    /**
     * Frame-rate ceiling the display allows above 60: its refresh rate if it is 90 or 120 Hz
     * (the pacer only hits exact divisors of the refresh), else 60.
     */
    fun highRefreshCap(maxRefreshHz: Float): Int = when {
        maxRefreshHz >= 119f -> 120
        maxRefreshHz >= 89f -> 90
        else -> 60
    }

    const val VULKAN_1_1 = (1 shl 22) or (1 shl 12)

    private fun number(s: String, re: Regex): Int? = re.find(s)?.groupValues?.get(1)?.toIntOrNull()
}
