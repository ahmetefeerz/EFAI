package app.efai

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import app.efai.core.data.EfAiServices
import app.efai.core.data.crypto.PlainCipherForTests
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.settings.SettingsRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferencesSerializer
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

/**
 * Test application: in-memory Room, pass-through cipher (Robolectric has no AndroidKeyStore),
 * isolated DataStore file, and a scripted mock backend. No real network is used in tests.
 */
class TestEfAiApplication : EfAiApplication() {
    override val ambientMotion: Boolean get() = false

    override fun createServices(): EfAiServices {
        val db = Room.inMemoryDatabaseBuilder(this, EfAiDatabase::class.java).build()
        // Preferences live in an in-memory file system. On Windows a real temp file failed rarely
        // (AccessDeniedException on DataStore's atomic rename while another process, such as an
        // antivirus scan, held the file open); Android's rename never hits that.
        val fs = FakeFileSystem()
        val path = "/efai-test-${System.nanoTime()}.preferences_pb".toPath()
        val storage = OkioStorage(fs, PreferencesSerializer) { path }
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(storage = storage, scope = appScope))
        val http = HttpClient(MockEngine { r -> handler(this, r) }) { expectSuccess = false }
        return EfAiServices(
            this, appScope, "http://test", "test",
            cipherOverride = PlainCipherForTests(), dbOverride = db, httpOverride = http, settingsOverride = settings,
        )
    }

    companion object {
        private val json = headersOf(HttpHeaders.ContentType, "application/json")
        private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")
        val session = """{"token":"t","expiresAtEpochSec":${System.currentTimeMillis() / 1000 + 3600}}"""
        val status = """{"ok":true,"configured":true,"roles":{"fast":true,"deep":true,"structured":true,"fallback":true},"paidRoutingEnabled":false,"serverVersion":"test"}"""

        @Volatile var chatReply: Pair<HttpStatusCode, String> =
            HttpStatusCode.OK to "event: meta\ndata: {\"modelRole\":\"fast\"}\n\nevent: delta\ndata: {\"text\":\"Merhaba, ben EfAi.\"}\n\nevent: done\ndata: {}\n\n"

        val handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { r ->
            when (r.url.encodedPath) {
                "/v1/status" -> respond(status, HttpStatusCode.OK, json)
                "/v1/session" -> respond(session, HttpStatusCode.OK, json)
                "/v1/chat" -> {
                    val (code, body) = chatReply
                    respond(body, code, if (code == HttpStatusCode.OK) sse else json)
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
    }
}
