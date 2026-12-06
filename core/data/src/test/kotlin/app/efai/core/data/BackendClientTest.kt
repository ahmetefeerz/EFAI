package app.efai.core.data

import app.efai.core.data.net.BackendClient
import app.efai.core.data.net.ChatErrorKind
import app.efai.core.data.net.ChatException
import app.efai.core.data.net.StreamChunk
import app.efai.protocol.ChatMessageDto
import app.efai.protocol.ChatRequest
import app.efai.protocol.ChatRole
import app.efai.protocol.TaskKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BackendClientTest {
    private val req = ChatRequest(listOf(ChatMessageDto(ChatRole.USER, "merhaba")))
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")

    private fun client(handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(io.ktor.client.request.HttpRequestData) -> io.ktor.client.request.HttpResponseData) =
        BackendClient(HttpClient(MockEngine(handler)) { expectSuccess = false }, { "http://test" }, { "install-id-1234567890" }, "test")

    private val session = """{"token":"t1","expiresAtEpochSec":${System.currentTimeMillis() / 1000 + 3600}}"""

    @Test fun streamsDeltasAndDone() = runTest {
        val c = client { r ->
            when (r.url.encodedPath) {
                "/v1/session" -> respond(session, HttpStatusCode.OK, json)
                "/v1/chat" -> {
                    assertEquals("Bearer t1", r.headers[HttpHeaders.Authorization])
                    respond(
                        "event: meta\ndata: {\"modelRole\":\"fast\"}\n\n" +
                            "event: delta\ndata: {\"text\":\"Mer\"}\n\n" +
                            "event: delta\ndata: {\"text\":\"haba\"}\n\n" +
                            "event: done\ndata: {\"finishReason\":\"stop\"}\n\n",
                        HttpStatusCode.OK, sse,
                    )
                }
                else -> error("unexpected ${r.url}")
            }
        }
        val chunks = c.stream(req).toList()
        assertEquals(StreamChunk.Meta("fast"), chunks[0])
        assertEquals("Merhaba", chunks.filterIsInstance<StreamChunk.Delta>().joinToString("") { it.text })
        assertEquals(StreamChunk.Done, chunks.last())
    }

    @Test fun streamErrorEventBecomesTypedException() = runTest {
        val c = client { r ->
            if (r.url.encodedPath == "/v1/session") respond(session, HttpStatusCode.OK, json)
            else respond("event: error\ndata: {\"code\":\"QUOTA_EXHAUSTED\",\"message\":\"x\",\"retryAfterSec\":30}\n\n", HttpStatusCode.OK, sse)
        }
        val e = assertFailsWith<ChatException> { c.stream(req).toList() }
        assertEquals(ChatErrorKind.QUOTA_EXHAUSTED, e.kind)
        assertEquals(30L, e.retryAfterSec)
    }

    @Test fun truncatedStreamIsInterruptedNotSuccess() = runTest {
        val c = client { r ->
            if (r.url.encodedPath == "/v1/session") respond(session, HttpStatusCode.OK, json)
            else respond("event: delta\ndata: {\"text\":\"yarım\"}\n\n", HttpStatusCode.OK, sse)
        }
        val e = assertFailsWith<ChatException> { c.stream(req).toList() }
        assertEquals(ChatErrorKind.INTERRUPTED, e.kind)
    }

    @Test fun httpErrorsMapToKinds() = runTest {
        val c = client { r ->
            if (r.url.encodedPath == "/v1/session") respond(session, HttpStatusCode.OK, json)
            else respond("""{"code":"NOT_CONFIGURED","message":"no key"}""", HttpStatusCode.ServiceUnavailable, json)
        }
        assertEquals(ChatErrorKind.NOT_CONFIGURED, assertFailsWith<ChatException> { c.stream(req).toList() }.kind)
    }

    @Test fun refreshesTokenOnceOn401() = runTest {
        var sessions = 0
        var chats = 0
        val c = client { r ->
            if (r.url.encodedPath == "/v1/session") { sessions++; respond(session, HttpStatusCode.OK, json) }
            else {
                chats++
                if (chats == 1) respond("""{"code":"UNAUTHORIZED","message":"expired"}""", HttpStatusCode.Unauthorized, json)
                else respond("""{"text":"{}","modelRole":"structured"}""", HttpStatusCode.OK, json)
            }
        }
        val r = c.complete(req.copy(task = TaskKind.PLAN))
        assertEquals("structured", r.modelRole)
        assertEquals(2, sessions)
        assertEquals(2, chats)
    }

    @Test fun missingBackendUrlIsReported() = runTest {
        val c = BackendClient(HttpClient(MockEngine { error("no call expected") }), { "" }, { "id" }, "t")
        assertEquals(ChatErrorKind.NO_BACKEND_URL, assertFailsWith<ChatException> { c.status() }.kind)
    }

    @Test fun networkFailureIsOffline() = runTest {
        val c = client { throw java.io.IOException("no route") }
        val e = assertFailsWith<ChatException> { c.status() }
        assertTrue(e.kind == ChatErrorKind.OFFLINE)
    }
}
