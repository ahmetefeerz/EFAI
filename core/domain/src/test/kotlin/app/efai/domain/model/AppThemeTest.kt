package app.efai.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppThemeTest {
    @Test
    fun legacyAmbientValuesMapToTheClosestTheme() {
        assertEquals(AppTheme.EVENT_HORIZON, AppTheme.fromLegacyAmbient("DEEP_SPACE"))
        assertEquals(AppTheme.LAVENDER_HAZE, AppTheme.fromLegacyAmbient("VIOLET_MIST"))
        assertEquals(AppTheme.OCEAN_DEPTH, AppTheme.fromLegacyAmbient("GLACIER"))
        assertNull(AppTheme.fromLegacyAmbient(null))
        assertNull(AppTheme.fromLegacyAmbient("SOMETHING_ELSE"))
    }

    @Test
    fun defaultIsTheOriginalLook() {
        assertEquals(AppTheme.EVENT_HORIZON, AppSettings().theme)
        assertEquals(false, AppSettings().themeFollowsSystemDark)
        assertEquals(false, AppTheme.DEFAULT.light)
    }

    @Test
    fun allMandatoryThemesExist() {
        val names = AppTheme.entries.map { it.name }.toSet()
        listOf("GOLDEN_HOUR", "CHERRY_RED", "SNOWFALL", "MIDNIGHT", "ESPRESSO", "OCEAN_DEPTH", "LAVENDER_HAZE", "FOREST")
            .forEach { assert(it in names) { "$it missing" } }
    }
}
