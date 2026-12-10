package app.efai.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.efai.core.data.crypto.PlainCipherForTests
import app.efai.core.data.db.EfAiDatabase
import app.efai.core.data.net.BackendClient
import app.efai.core.data.repo.ChatRepository
import app.efai.core.data.repo.DataControls
import app.efai.core.data.repo.LiveObjectRepository
import app.efai.core.data.repo.MemoryRepository
import app.efai.core.data.repo.RequestEvent
import app.efai.core.data.settings.SettingsRepository
import app.efai.domain.chat.ContinuationAction
import app.efai.domain.model.LiveObjectKind
import app.efai.domain.model.MessageRole
import app.efai.domain.model.MessageStatus
import app.efai.protocol.ChatRequest
import app.efai.protocol.EfAiJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatRepositoryTest {
    private lateinit var db: EfAiDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var settings: SettingsRepository
    private val cipher = PlainCipherForTests()
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")
    private val session = """{"token":"t","expiresAtEpochSec":${System.currentTimeMillis() / 1000 + 3600}}"""
    @Volatile private var chatHandler: suspend (String) -> Pair<HttpStatusCode, String> = { HttpStatusCode.OK to "" }
    @Volatile private var lastRequest: ChatRequest? = null
    private var gate: CompletableDeferred<Unit>? = null

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, EfAiDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val f = File.createTempFile("efai", ".preferences_pb").also { it.delete() }
        settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { f })
    }

    @After fun tearDown() { scope.cancel(); db.close() }

    private fun repo(): ChatRepository {
        val http = HttpClient(MockEngine { r ->
            if (r.url.encodedPath == "/v1/session") return@MockEngine respond(session, HttpStatusCode.OK, json)
            val body = String(r.body.toByteArray())
            lastRequest = EfAiJson.decodeFromString(ChatRequest.serializer(), body)
            gate?.await()
            val (status, text) = chatHandler(body)
            respond(text, status, if (lastRequest!!.stream) sse else json)
        }) { expectSuccess = false }
        val client = BackendClient(http, { "http://test" }, { "install-id-1234567890" }, "t")
        val memory = MemoryRepository(db, cipher)
        return ChatRepository(db, cipher, client, settings, memory, LiveObjectRepository(db, cipher), scope)
    }

    private suspend fun ChatRepository.awaitIdle(id: String) = withTimeout(10_000) { active.first { !it.containsKey(id) } }

    @Test fun streamingAnswerIsStoredComplete() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.OK to "event: meta\ndata: {\"modelRole\":\"fast\"}\n\nevent: delta\ndata: {\"text\":\"Selam!\"}\n\nevent: done\ndata: {}\n\n" }
        val r = repo()
        val c = r.createConversation()
        val events = mutableListOf<RequestEvent>()
        val collector = scope.launchCollect(r, events)
        assertNotNull(r.send(c.id, "Merhaba EfAi"))
        r.awaitIdle(c.id)
        val msgs = r.messagesOnce(c.id)
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), msgs.map { it.role })
        assertEquals("Selam!", msgs[1].content)
        assertEquals(MessageStatus.COMPLETE, msgs[1].status)
        assertEquals("fast", msgs[1].modelRole)
        assertEquals("Merhaba EfAi", r.conversationOnce(c.id)!!.title)
        Thread.sleep(100)
        assertTrue(events.first() is RequestEvent.Started)
        assertTrue(events.any { it is RequestEvent.FirstToken })
        assertTrue(events.last() is RequestEvent.Completed)
        collector.cancel()
    }

    @Test fun failureIsStoredAsFailedNeverAsAnswer() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.TooManyRequests to """{"code":"QUOTA_EXHAUSTED","message":"q"}""" }
        val r = repo()
        val c = r.createConversation()
        r.send(c.id, "soru")
        r.awaitIdle(c.id)
        val a = r.messagesOnce(c.id).last()
        assertEquals(MessageStatus.FAILED, a.status)
        assertEquals("QUOTA_EXHAUSTED", a.errorCode)
        assertEquals("", a.content)
    }

    @Test fun retryReplacesFailedAnswer() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.ServiceUnavailable to """{"code":"UPSTREAM_UNAVAILABLE","message":"x"}""" }
        val r = repo()
        val c = r.createConversation()
        r.send(c.id, "soru")
        r.awaitIdle(c.id)
        chatHandler = { HttpStatusCode.OK to "event: delta\ndata: {\"text\":\"tamam\"}\n\nevent: done\ndata: {}\n\n" }
        assertNotNull(r.retry(c.id))
        r.awaitIdle(c.id)
        val msgs = r.messagesOnce(c.id)
        assertEquals(2, msgs.size)
        assertEquals("tamam", msgs.last().content)
        assertEquals(MessageStatus.COMPLETE, msgs.last().status)
    }

    @Test fun regenerateReplacesOnlyAFinishedTextAnswerWhenAsked() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.OK to "event: delta\ndata: {\"text\":\"ilk\"}\n\nevent: done\ndata: {}\n\n" }
        val r = repo()
        val c = r.createConversation()
        r.send(c.id, "soru")
        r.awaitIdle(c.id)
        // A plain retry never throws away a finished answer.
        assertEquals(null, r.retry(c.id))
        chatHandler = { HttpStatusCode.OK to "event: delta\ndata: {\"text\":\"ikinci\"}\n\nevent: done\ndata: {}\n\n" }
        assertNotNull(r.retry(c.id, regenerate = true))
        r.awaitIdle(c.id)
        val msgs = r.messagesOnce(c.id)
        assertEquals(listOf("soru", "ikinci"), msgs.map { it.content })
        assertEquals(MessageStatus.COMPLETE, msgs.last().status)
    }

    @Test fun cancelKeepsPartialMarkedCancelled() = runBlocking<Unit> {
        gate = CompletableDeferred()
        chatHandler = { HttpStatusCode.OK to "event: delta\ndata: {\"text\":\"x\"}\n\nevent: done\ndata: {}\n\n" }
        val r = repo()
        val c = r.createConversation()
        r.send(c.id, "uzun bir soru")
        withTimeout(5_000) { r.active.first { it.containsKey(c.id) } }
        Thread.sleep(200)
        r.cancel(c.id)
        r.awaitIdle(c.id)
        assertEquals(MessageStatus.CANCELLED, r.messagesOnce(c.id).last().status)
        gate!!.complete(Unit)
        Unit
    }

    @Test fun structuredTaskCreatesValidatedLiveObject() = runBlocking<Unit> {
        val plan = """{"title":"Kotlin öğren","steps":[{"text":"Temel sözdizimi"},{"text":"Coroutines"}]}"""
        chatHandler = { HttpStatusCode.OK to EfAiJson.encodeToString(app.efai.protocol.ChatResponse.serializer(), app.efai.protocol.ChatResponse(plan, "structured")) }
        val r = repo()
        val c = r.createConversation()
        r.send(c.id, "Kotlin öğrenmek istiyorum")
        r.awaitIdle(c.id)
        chatHandler = { HttpStatusCode.OK to EfAiJson.encodeToString(app.efai.protocol.ChatResponse.serializer(), app.efai.protocol.ChatResponse(plan, "structured")) }
        // Plain chat answer first is fine either way; now turn it into a task planet.
        r.continueWith(c.id, ContinuationAction.TO_TASK)
        r.awaitIdle(c.id)
        assertEquals(false, lastRequest!!.stream)
        val last = r.messagesOnce(c.id).last()
        assertNotNull(last.objectId)
        val obj = LiveObjectRepository(db, cipher).observe(last.objectId!!).first()
        assertEquals(LiveObjectKind.PLAN, obj!!.kind)
        assertEquals("Kotlin öğren", obj.title)
    }

    @Test fun invalidStructuredOutputIsRejected() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.OK to """{"text":"bu json değil","modelRole":"structured"}""" }
        val r = repo()
        val c = r.createConversation()
        r.send(c.id, "plan", app.efai.protocol.TaskKind.PLAN)
        r.awaitIdle(c.id)
        val last = r.messagesOnce(c.id).last()
        assertEquals(MessageStatus.FAILED, last.status)
        assertEquals("INVALID_RESPONSE", last.errorCode)
        assertNull(last.objectId)
        Unit
    }

    @Test fun memoryIsSentOnlyWhenEnabled() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.OK to "event: delta\ndata: {\"text\":\"ok\"}\n\nevent: done\ndata: {}\n\n" }
        val r = repo()
        MemoryRepository(db, cipher).add("Örnekleri Kotlin ile ver")
        val c = r.createConversation()
        r.send(c.id, "bir"); r.awaitIdle(c.id)
        assertTrue(lastRequest!!.memory.isEmpty())
        settings.update { it.copy(worldMemoryEnabled = true) }
        r.send(c.id, "iki"); r.awaitIdle(c.id)
        assertEquals(listOf("Örnekleri Kotlin ile ver"), lastRequest!!.memory)
    }

    @Test fun deleteAndDeleteAllRemoveEverything() = runBlocking<Unit> {
        chatHandler = { HttpStatusCode.OK to "event: delta\ndata: {\"text\":\"ok\"}\n\nevent: done\ndata: {}\n\n" }
        val r = repo()
        val a = r.createConversation(); val b = r.createConversation()
        r.send(a.id, "x"); r.awaitIdle(a.id)
        r.send(b.id, "y"); r.awaitIdle(b.id)
        r.delete(a.id)
        assertNull(r.conversationOnce(a.id))
        assertTrue(r.messagesOnce(a.id).isEmpty())
        val export = DataControls(db, cipher, settings).exportAll()
        assertTrue("y" in export)
        DataControls(db, cipher, settings).deleteAllContent()
        assertTrue(r.observeConversations().first().isEmpty())
    }

    @Test fun settingsRoundTrip() = runBlocking<Unit> {
        settings.update { it.copy(graphicsProfile = app.efai.domain.model.GraphicsProfile.LOW, avatar = it.avatar.copy(hue = 0.2f)) }
        val s = settings.current()
        assertEquals(app.efai.domain.model.GraphicsProfile.LOW, s.graphicsProfile)
        assertEquals(0.2f, s.avatar.hue)
        val id1 = settings.installId(); val id2 = settings.installId()
        assertEquals(id1, id2)
        settings.reset()
        assertEquals(app.efai.domain.model.GraphicsProfile.AUTO, settings.current().graphicsProfile)
        assertEquals(id1, settings.installId())
        Unit
    }

    private fun CoroutineScope.launchCollect(r: ChatRepository, into: MutableList<RequestEvent>) =
        this.launch { r.events.collect { synchronized(into) { into += it } } }
}
