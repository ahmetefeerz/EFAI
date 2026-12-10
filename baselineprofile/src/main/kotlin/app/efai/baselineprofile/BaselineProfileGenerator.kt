package app.efai.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the code EfAi runs on its hot paths so it ships precompiled: cold start, the home scene,
 * the chat screen and the first seconds of each game (where JIT stalls were measured).
 * Labels are the English UI strings; run on an emulator/device with English locale.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    private val pkg = "com.ahmetefe.efai"
    private val games = listOf("Photon Wing", "Horizon Run", "Quasar Path", "Gravity Slingshot", "Catch the Photon", "Star Out")

    @Test
    fun generate() = rule.collect(packageName = pkg, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        val d = device
        d.wait(Until.hasObject(By.text("Skip")), 6_000)
        d.findObject(By.text("Skip"))?.click()
        d.wait(Until.hasObject(By.desc("Menu (all areas)")), 15_000)
        d.waitForIdle()
        Thread.sleep(3_000) // home scene frames

        // Chat: one short question exercises the chat screen, streaming and Markdown rendering.
        // Compose text fields ignore UiObject2.setText, so the text goes in through the shell's
        // input (a real key stream), then the IME is closed and the send button pressed.
        d.findObject(By.clazz("android.widget.EditText"))?.let { field ->
            field.click()
            Thread.sleep(800)
            d.executeShellCommand("input text What%sis%sa%sneutron%sstar?%sTwo%ssentences.")
            Thread.sleep(500)
            if (!d.hasObject(By.desc("Send"))) d.pressBack() // IME open over the button
            d.wait(Until.hasObject(By.desc("Send")), 3_000)
            d.findObject(By.desc("Send"))?.click()
            // The answer's action row appears when it is complete (or the error row if offline).
            d.wait(Until.hasObject(By.desc("Copy")), 30_000)
            Thread.sleep(1_500)
            d.findObject(By.scrollable(true))?.scroll(Direction.UP, 1f)
            backTo(d, By.desc("Menu (all areas)"))
        }

        // Exploration mode: zoom in past the threshold, look around, leave with one tap.
        repeat(3) { d.findObject(By.desc("Zoom in"))?.click(); Thread.sleep(300) }
        d.wait(Until.hasObject(By.text("Exit exploration")), 5_000)
        Thread.sleep(1_500)
        d.swipe(d.displayWidth / 3, d.displayHeight / 2, d.displayWidth * 2 / 3, d.displayHeight / 2, 30)
        Thread.sleep(800)
        d.findObject(By.text("Exit exploration"))?.click()
        d.wait(Until.hasObject(By.desc("Menu (all areas)")), 5_000)
        Thread.sleep(1_500)

        // Planet editor: long-press a conversation planet (the chat above created one).
        d.findObject(By.descStartsWith("Conversation planet"))?.let { planet ->
            planet.longClick()
            d.wait(Until.hasObject(By.text("Planet editor")), 5_000)
            Thread.sleep(1_000)
            d.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 1f)
            Thread.sleep(800)
            backTo(d, By.desc("Menu (all areas)"))
        }

        // Conversation list (Talk) and settings: the other screens every session passes through.
        d.findObject(By.desc("Menu (all areas)"))?.click()
        d.wait(Until.hasObject(By.text("Talk")), 5_000)
        d.findObject(By.text("Talk"))?.click()
        Thread.sleep(2_000)
        backTo(d, By.desc("Menu (all areas)"))
        d.findObject(By.desc("Settings"))?.click()
        Thread.sleep(1_500)
        d.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 1f)
        Thread.sleep(800)
        backTo(d, By.desc("Menu (all areas)"))

        // Games hub, then each game for a few seconds.
        d.findObject(By.desc("Menu (all areas)"))?.click()
        d.wait(Until.hasObject(By.text("Play")), 5_000)
        d.findObject(By.text("Play"))?.click()
        d.wait(Until.hasObject(By.text("ARCADE")), 5_000)
        for (game in games) openGame(d, game)
    }

    private fun backTo(d: UiDevice, selector: androidx.test.uiautomator.BySelector) = backUntil(d) { d.hasObject(selector) }

    private fun backUntil(d: UiDevice, done: () -> Boolean) {
        var n = 0
        while (!done() && n++ < 5) { d.pressBack(); Thread.sleep(600) }
    }

    /** The games hub: its top bar says "Play" and has a back button (the home menu has neither). */
    private fun onHub(d: UiDevice) = d.hasObject(By.text("Play")) && d.hasObject(By.desc("Back")) && d.hasObject(By.scrollable(true))

    private fun openGame(d: UiDevice, name: String) {
        // Game titles are the cards' exact text; mission lines only mention them in brackets.
        var target = d.findObject(By.text(name))
        var tries = 0
        while (target == null && tries++ < 5) {
            d.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.6f)
            target = d.findObject(By.text(name))
        }
        target?.click() ?: return
        Thread.sleep(1_500)
        // A few taps start and play the game for a moment.
        repeat(8) { d.click(d.displayWidth / 2, d.displayHeight * 2 / 3); Thread.sleep(450) }
        Thread.sleep(1_500)
        backUntil(d) { onHub(d) }
        // Back at the top of the list for the next search.
        repeat(3) { d.findObject(By.scrollable(true))?.scroll(Direction.UP, 1f) }
    }
}
