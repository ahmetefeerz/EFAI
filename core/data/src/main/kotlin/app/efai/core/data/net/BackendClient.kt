package app.efai.core.data.net

import app.efai.protocol.ChatRequest
import app.efai.protocol.ChatResponse
import app.efai.protocol.EfAiJson
import app.efai.protocol.ErrorBody
import app.efai.protocol.ErrorCode
import app.efai.protocol.ReportRequest
import app.efai.protocol.ReportResponse
import app.efai.protocol.SessionRequest
import app.efai.protocol.SessionResponse
import app.efai.protocol.SpeechRequest
import app.efai.protocol.StatusResponse
import app.efai.protocol.StreamDelta
import app.efai.protocol.StreamEvents
import app.efai.protocol.StreamMeta
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Failure categories the UI can explain honestly. */
enum class ChatErrorKind {
    OFFLINE, NOT_CONFIGURED, NO_BACKEND_URL, RATE_LIMITED, QUOTA_EXHAUSTED, SERVER_UNAVAILABLE,
    TIMEOUT, UNAUTHORIZED, BAD_REQUEST, INVALID_RESPONSE, INTERRUPTED, UNKNOWN,
}

class ChatException(val kind: ChatErrorKind, val retryAfterSec: Long? = null, cause: Throwable? = null) :
    Exception(kind.name, cause)

sealed interface StreamChunk {
    data class Meta(val modelRole: String) : StreamChunk
    data class Delta(val text: String) : StreamChunk
    data object Done : StreamChunk
}

/**
 * Talks to the EfAi backend (never to Groq directly — the client has no provider key).
 * Session tokens are short-lived HMAC tokens obtained anonymously with a random install id.
 */
class BackendClient(
    private val http: HttpClient,
    private val baseUrl: suspend () -> String,
    private val installId: suspend () -> String,
    private val clientVersion: String,
) {
    private val tokenLock = Mutex()
    @Volatile private var token: String? = null
    @Volatile private var tokenExpiresAtSec: Long = 0
    @Volatile private var tokenForUrl: String? = null

    private suspend fun base(): String {
        val b = baseUrl().trim().trimEnd('/')
        if (b.isEmpty()) throw ChatException(ChatErrorKind.NO_BACKEND_URL)
        return b
    }

    suspend fun status(): StatusResponse = guard {
        val r = http.get("${base()}/v1/status")
        if (!r.status.isSuccess()) throw r.toException()
        EfAiJson.decodeFromString(StatusResponse.serializer(), r.bodyAsText())
    }

    private suspend fun sessionToken(forceRefresh: Boolean = false): String = tokenLock.withLock {
        val b = base()
        val now = System.currentTimeMillis() / 1000
        val cached = token
        if (!forceRefresh && cached != null && tokenForUrl == b && tokenExpiresAtSec - now > 60) return cached
        val r = http.post("$b/v1/session") {
            contentType(ContentType.Application.Json)
            setBody(EfAiJson.encodeToString(SessionRequest.serializer(), SessionRequest(installId(), clientVersion)))
        }
        if (!r.status.isSuccess()) throw r.toException()
        val s = EfAiJson.decodeFromString(SessionResponse.serializer(), r.bodyAsText())
        token = s.token; tokenExpiresAtSec = s.expiresAtEpochSec; tokenForUrl = b
        s.token
    }

    /** Non-streaming request (structured tasks). */
    suspend fun complete(request: ChatRequest): ChatResponse = guard {
        val body = EfAiJson.encodeToString(ChatRequest.serializer(), request.copy(stream = false))
        var attempt = 0
        while (true) {
            val t = sessionToken(forceRefresh = attempt > 0)
            val r = http.post("${base()}/v1/chat") {
                header(HttpHeaders.Authorization, "Bearer $t")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (r.status.value == 401 && attempt == 0) { attempt++; continue }
            if (!r.status.isSuccess()) throw r.toException()
            return@guard try {
                EfAiJson.decodeFromString(ChatResponse.serializer(), r.bodyAsText())
            } catch (e: Exception) {
                throw ChatException(ChatErrorKind.INVALID_RESPONSE, cause = e)
            }
        }
        @Suppress("UNREACHABLE_CODE") error("unreachable")
    }

    /** Sends a user's report about an AI answer; returns the server's report id. */
    suspend fun report(request: ReportRequest): String = guard {
        val body = EfAiJson.encodeToString(ReportRequest.serializer(), request)
        var attempt = 0
        while (true) {
            val t = sessionToken(forceRefresh = attempt > 0)
            val r = http.post("${base()}/v1/report") {
                header(HttpHeaders.Authorization, "Bearer $t")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (r.status.value == 401 && attempt == 0) { attempt++; continue }
            if (!r.status.isSuccess()) throw r.toException()
            return@guard try {
                EfAiJson.decodeFromString(ReportResponse.serializer(), r.bodyAsText()).id
            } catch (e: Exception) {
                throw ChatException(ChatErrorKind.INVALID_RESPONSE, cause = e)
            }
        }
        @Suppress("UNREACHABLE_CODE") error("unreachable")
    }

    /** Natural read-aloud: returns MP3 bytes for [request] (server-side neural voice). */
    suspend fun speech(request: SpeechRequest): ByteArray = guard {
        val body = EfAiJson.encodeToString(SpeechRequest.serializer(), request)
        var attempt = 0
        while (true) {
            val t = sessionToken(forceRefresh = attempt > 0)
            val r = http.post("${base()}/v1/speech") {
                header(HttpHeaders.Authorization, "Bearer $t")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (r.status.value == 401 && attempt == 0) { attempt++; continue }
            if (!r.status.isSuccess()) throw r.toException()
            val bytes = r.readRawBytes()
            if (bytes.isEmpty()) throw ChatException(ChatErrorKind.INVALID_RESPONSE)
            return@guard bytes
        }
        @Suppress("UNREACHABLE_CODE") error("unreachable")
    }

    /** Streaming chat over server-sent events. Cancellation of the collector closes the connection. */
    fun stream(request: ChatRequest): Flow<StreamChunk> = flow {
        val body = EfAiJson.encodeToString(ChatRequest.serializer(), request.copy(stream = true))
        var attempt = 0
        while (true) {
            val t = guard { sessionToken(forceRefresh = attempt > 0) }
            var retry = false
            guard {
                http.prepareRequest {
                    method = HttpMethod.Post
                    url("${base()}/v1/chat")
                    header(HttpHeaders.Authorization, "Bearer $t")
                    header(HttpHeaders.Accept, "text/event-stream")
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }.execute { r ->
                    if (r.status.value == 401 && attempt == 0) { retry = true; return@execute }
                    if (!r.status.isSuccess()) throw r.toException()
                    val ch = r.bodyAsChannel()
                    var event: String? = null
                    val data = StringBuilder()
                    var finished = false
                    while (!finished) {
                        val line = ch.readUTF8Line() ?: break
                        when {
                            line.startsWith("event:") -> event = line.substringAfter(':').trim()
                            line.startsWith("data:") -> { if (data.isNotEmpty()) data.append('\n'); data.append(line.substringAfter(':').removePrefix(" ")) }
                            line.isEmpty() -> {
                                val payload = data.toString(); data.clear()
                                when (event) {
                                    StreamEvents.META -> emit(StreamChunk.Meta(EfAiJson.decodeFromString(StreamMeta.serializer(), payload).modelRole))
                                    StreamEvents.DELTA -> emit(StreamChunk.Delta(EfAiJson.decodeFromString(StreamDelta.serializer(), payload).text))
                                    StreamEvents.DONE -> { emit(StreamChunk.Done); finished = true }
                                    StreamEvents.ERROR -> {
                                        val err = runCatching { EfAiJson.decodeFromString(ErrorBody.serializer(), payload) }.getOrNull()
                                        throw ChatException(err?.code.toKind(), err?.retryAfterSec)
                                    }
                                }
                                event = null
                            }
                        }
                    }
                    if (!finished) throw ChatException(ChatErrorKind.INTERRUPTED)
                }
            }
            if (retry) { attempt++; continue }
            break
        }
    }

    private suspend fun HttpResponse.toException(): ChatException {
        val err = runCatching { EfAiJson.decodeFromString(ErrorBody.serializer(), bodyAsText()) }.getOrNull()
        val retryAfter = err?.retryAfterSec ?: headers[HttpHeaders.RetryAfter]?.toLongOrNull()
        val kind = when {
            err != null -> err.code.toKind()
            status.value == 401 -> ChatErrorKind.UNAUTHORIZED
            status.value == 429 -> ChatErrorKind.RATE_LIMITED
            status.value >= 500 -> ChatErrorKind.SERVER_UNAVAILABLE
            else -> ChatErrorKind.UNKNOWN
        }
        return ChatException(kind, retryAfter)
    }

    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ChatException) {
        throw e
    } catch (e: io.ktor.client.plugins.HttpRequestTimeoutException) {
        throw ChatException(ChatErrorKind.TIMEOUT, cause = e)
    } catch (e: java.net.SocketTimeoutException) {
        throw ChatException(ChatErrorKind.TIMEOUT, cause = e)
    } catch (e: IOException) {
        throw ChatException(ChatErrorKind.OFFLINE, cause = e)
    } catch (e: kotlinx.serialization.SerializationException) {
        throw ChatException(ChatErrorKind.INVALID_RESPONSE, cause = e)
    } catch (e: IllegalArgumentException) {
        throw ChatException(ChatErrorKind.NO_BACKEND_URL, cause = e)
    }

    companion object {
        fun defaultHttpClient(): HttpClient = HttpClient(io.ktor.client.engine.okhttp.OkHttp) {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 60_000
                requestTimeoutMillis = 120_000
            }
        }
    }
}

internal fun ErrorCode?.toKind(): ChatErrorKind = when (this) {
    ErrorCode.RATE_LIMITED -> ChatErrorKind.RATE_LIMITED
    ErrorCode.QUOTA_EXHAUSTED -> ChatErrorKind.QUOTA_EXHAUSTED
    ErrorCode.NOT_CONFIGURED -> ChatErrorKind.NOT_CONFIGURED
    ErrorCode.NO_MODEL_AVAILABLE, ErrorCode.UPSTREAM_UNAVAILABLE, ErrorCode.UPSTREAM_AUTH, ErrorCode.INTERNAL -> ChatErrorKind.SERVER_UNAVAILABLE
    ErrorCode.TIMEOUT -> ChatErrorKind.TIMEOUT
    ErrorCode.UNAUTHORIZED -> ChatErrorKind.UNAUTHORIZED
    ErrorCode.BAD_REQUEST, ErrorCode.PAYLOAD_TOO_LARGE -> ChatErrorKind.BAD_REQUEST
    null -> ChatErrorKind.UNKNOWN
}
