package app.efai

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.ktor.http.HttpStatusCode
import app.efai.domain.model.AvatarFamily
import app.efai.domain.model.GraphicsProfile
import app.efai.domain.model.PlanetSizeMode
import app.efai.domain.model.PlanetSurface
import kotlinx.coroutines.runBlocking
import org.junit.Before
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Critical user flows on Robolectric (JVM). The GL scene is unavailable here, so these runs also
 * exercise the 2D fallback path — chat must work without the 3D renderer.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = TestEfAiApplication::class, qualifiers = "tr-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CriticalFlowsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<TestEfAiApplication>()

    @Before fun onlineNetwork() {
        // Robolectric reports no network capabilities by default; tests run "online" against the mock backend.
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        app.services.connection.refresh()
        resetBackend()
    }

    fun resetBackend() {
        TestEfAiApplication.chatReply = HttpStatusCode.OK to
            "event: meta\ndata: {\"modelRole\":\"fast\"}\n\nevent: delta\ndata: {\"text\":\"Merhaba, ben EfAi.\"}\n\nevent: done\ndata: {}\n\n"
    }

    /** Polls a suspend condition while letting the UI and background coroutines run. */
    private fun eventually(timeoutMs: Long = 5_000, condition: suspend () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            rule.waitForIdle()
            if (runBlocking { condition() }) return
            Thread.sleep(50)
        }
        println("STATE: " + runBlocking { app.services.settings.current() })
        println("TREE: " + rule.onRoot(useUnmergedTree = false).printToString(maxDepth = 40))
        throw AssertionError("condition not met in $timeoutMs ms")
    }

    private fun skipOnboarding() {
        rule.waitUntilAtLeastOneExists(hasText("Atla"), 10_000)
        rule.onNodeWithText("Atla").performClick()
        rule.waitUntilAtLeastOneExists(hasText("EfAi'ye bir şey sor…"), 10_000)
    }

    @Test fun firstLaunchShowsSkippableOnboardingThenHome() {
        rule.waitUntilAtLeastOneExists(hasText("EfAi'ye hoş geldin"), 10_000)
        skipOnboarding()
        rule.onAllNodesWithText("Benim Evrenim").onFirst().assertExists()
        rule.onNodeWithContentDescription("Menü (tüm alanlar)").assertExists()
        runBlocking { check(app.services.settings.current().onboardingDone) }
    }

    @Test fun askFromHomeStreamsAnswerIntoChat() {
        skipOnboarding()
        rule.onNodeWithText("EfAi'ye bir şey sor…").performTextInput("Kara delik nedir?")
        rule.onNodeWithContentDescription("Gönder").performClick()
        try { rule.waitUntilAtLeastOneExists(hasText("Merhaba, ben EfAi."), 15_000) } catch (e: Throwable) {
            println("TREE: " + rule.onRoot(useUnmergedTree = true).printToString(maxDepth = 60)); throw e
        }
        rule.onNodeWithText("Kara delik nedir?").assertExists()
        // Continuation chips appear under the finished answer.
        rule.waitUntilAtLeastOneExists(hasText("Daha kısa"), 5_000)
    }

    /** "Copy code" puts exactly the code on the clipboard: no fences, no language label, nothing changed. */
    @Test fun codeBlockCopyIsVerbatim() {
        val first = "fun main() {\n\tval s = \"çğıöşü 🚀\"  \n\n    println(s)\n}"
        val second = "SELECT 1;"
        val answer = "İşte kod:\n\n```kotlin\n$first\n```\n\nve:\n```sql\n$second\n```"
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", "\\t")
        TestEfAiApplication.chatReply = HttpStatusCode.OK to
            "event: meta\ndata: {\"modelRole\":\"fast\"}\n\nevent: delta\ndata: {\"text\":\"${esc(answer)}\"}\n\nevent: done\ndata: {}\n\n"
        skipOnboarding()
        rule.onNodeWithText("EfAi'ye bir şey sor…").performTextInput("Kod yaz")
        rule.onNodeWithContentDescription("Gönder").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Kodu kopyala"), 15_000)
        rule.onNodeWithText("kotlin").assertExists()
        val cm = app.getSystemService(android.content.ClipboardManager::class.java)
        rule.onAllNodesWithText("Kodu kopyala")[1].performClick()
        rule.waitUntilAtLeastOneExists(hasText("Kod kopyalandı"), 5_000)
        kotlin.test.assertEquals(second, cm.primaryClip!!.getItemAt(0).text.toString())
        rule.onAllNodesWithText("Kodu kopyala").onFirst().performClick()
        rule.waitUntil(5_000) { cm.primaryClip?.getItemAt(0)?.text?.toString() == first }
    }

    @Test fun serverErrorIsShownHonestlyWithRetry() {
        TestEfAiApplication.chatReply = HttpStatusCode.ServiceUnavailable to """{"code":"NOT_CONFIGURED","message":"no key"}"""
        skipOnboarding()
        rule.onNodeWithText("EfAi'ye bir şey sor…").performTextInput("Merhaba")
        rule.onNodeWithContentDescription("Gönder").performClick()
        rule.waitUntilAtLeastOneExists(hasText("yapay zekâ sağlayıcısı henüz ayarlanmamış", substring = true), 15_000)
        rule.onNodeWithText("Tekrar dene").assertExists()
        // Retry after the server is fixed produces a real answer.
        resetBackend()
        rule.onNodeWithText("Tekrar dene").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Merhaba, ben EfAi."), 15_000)
    }

    @Test fun deleteConversationPermanently() {
        skipOnboarding()
        rule.onNodeWithText("EfAi'ye bir şey sor…").performTextInput("Silinecek konuşma")
        rule.onNodeWithContentDescription("Gönder").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Merhaba, ben EfAi."), 15_000)
        rule.onNodeWithContentDescription("Diğer seçenekler").performClick()
        rule.onNodeWithText("Kalıcı olarak sil").performClick()
        rule.onAllNodesWithText("Kalıcı olarak sil").onFirst().performClick()
        rule.waitUntilAtLeastOneExists(hasText("EfAi'ye bir şey sor…"), 10_000)
        runBlocking {
            rule.waitUntil(5_000) { runBlocking { app.services.db.conversations().all().isEmpty() } }
        }
    }

    /** Chat menu → planet editor: manual size and surface are saved and survive re-reading from the database. */
    @Test fun planetEditorPersistsManualSizeAndSurface() {
        skipOnboarding()
        rule.onNodeWithText("EfAi'ye bir şey sor…").performTextInput("Gezegenim olsun")
        rule.onNodeWithContentDescription("Gönder").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Merhaba, ben EfAi."), 15_000)
        rule.onNodeWithContentDescription("Diğer seçenekler").performClick()
        rule.onNodeWithText("Gezegeni düzenle").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Gezegen düzenleyici"), 10_000)
        rule.onNodeWithText("Elle").performClick()
        rule.onNodeWithText("Lav").performScrollTo().performClick()
        eventually {
            val id = app.services.db.conversations().all().single().id
            val look = app.services.planets.appearance(id)
            look.sizeMode == PlanetSizeMode.MANUAL &&
                look.surface == PlanetSurface.LAVA
        }
    }

    @Test fun gamesCanBeDisabledInSettingsAndPuzzleIsPlayable() {
        skipOnboarding()
        rule.onNodeWithContentDescription("Menü (tüm alanlar)").performClick()
        rule.onAllNodesWithText("Oyna").onFirst().performClick()
        // The hub now lists daily missions and arcade games first; the classic puzzle is further down.
        rule.waitUntilAtLeastOneExists(hasText("Ufuk Koşusu"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Yıldız Söndür"))
        rule.onNodeWithText("Yıldız Söndür").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Yeni bulmaca"), 5_000)
        rule.onNodeWithText("İpucu").performClick()
        rule.onAllNodes(hasContentDescription("Satır 1, sütun 1")).onFirst().performClick()
        rule.onNodeWithText("Hamle 1", substring = true).assertExists()

        runBlocking { app.services.settings.update { it.copy(gamesEnabled = false) } }
        rule.onNodeWithContentDescription("Geri").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Oyunlar kapalı"), 5_000)
    }

    @Test fun reflexGameStartsOffline() {
        skipOnboarding()
        rule.onNodeWithContentDescription("Menü (tüm alanlar)").performClick()
        rule.onAllNodesWithText("Oyna").onFirst().performClick()
        // Arcade games come first; the classic reflex game is further down the list.
        rule.waitUntilAtLeastOneExists(hasText("Ufuk Koşusu"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Foton Yakala"))
        rule.onNodeWithText("Foton Yakala").performClick()
        // The game runs an endless frame loop; drive the clock manually so Compose can go idle.
        rule.waitUntilAtLeastOneExists(hasText("Başla"), 5_000)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Başla").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Skor 0", substring = true).assertExists()
    }

    @Test fun settingsPersistGraphicsProfile() {
        skipOnboarding()
        rule.onNodeWithContentDescription("Ayarlar").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Grafik profili"), 5_000)
        rule.onNodeWithText("Düşük").performScrollTo().performClick()
        eventually { app.services.settings.current().graphicsProfile == GraphicsProfile.LOW }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Tüm verileri sil"))
        rule.onNodeWithText("Tüm verileri sil").assertExists()
    }

    @Test fun avatarEditorChangesApplyImmediately() {
        skipOnboarding()
        rule.onNodeWithContentDescription("Karakter").performClick()
        // The character is optional and hidden by default: show it to reveal the form options.
        rule.waitUntilAtLeastOneExists(androidx.compose.ui.test.isToggleable(), 5_000)
        rule.onAllNodes(androidx.compose.ui.test.isToggleable())[0].performScrollTo().performClick()
        eventually { app.services.settings.current().avatar.visible }
        rule.waitUntilAtLeastOneExists(hasText("Prizma"), 5_000)
        rule.onNodeWithText("Prizma").performScrollTo().performClick()
        eventually { app.services.settings.current().avatar.family == AvatarFamily.PRISM }
    }
}
