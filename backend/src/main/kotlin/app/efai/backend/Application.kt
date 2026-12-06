package app.efai.backend

import app.efai.protocol.ChatRequest
import app.efai.protocol.ChatResponse
import app.efai.protocol.EfAiJson
import app.efai.protocol.ErrorBody
import app.efai.protocol.ErrorCode
import app.efai.protocol.Limits
import app.efai.protocol.ReportRequest
import app.efai.protocol.ReportResponse
import app.efai.protocol.SessionRequest
import app.efai.protocol.SessionResponse
import app.efai.protocol.SpeechRequest
import app.efai.protocol.StatusResponse
import app.efai.protocol.StreamDelta
import app.efai.protocol.StreamDone
import app.efai.protocol.StreamEvents
import app.efai.protocol.StreamMeta
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory
import org.slf4j.event.Level

const val SERVER_VERSION = "1.3.0"
const val REPORTS_PER_HOUR = 20

fun main() {
    val config = ServerConfig.fromEnv()
    val log = LoggerFactory.getLogger("efai")
    log.info("Starting EfAi backend {} with {}", SERVER_VERSION, config)
    if (config.serverSecretIsEphemeral) {
        log.warn("SERVER_SECRET is missing or shorter than 32 chars: using a random per-process secret. Sessions will not survive restarts. Set SERVER_SECRET in production.")
    }
    if (!config.configured) log.warn("GROQ_API_KEY and/or MODELS_* are not set: chat endpoints will answer NOT_CONFIGURED.")
    if (!config.speechConfigured) log.info("AZURE_SPEECH_KEY/AZURE_SPEECH_REGION not set: /v1/speech answers NOT_CONFIGURED; the app uses the phone's voice.")
    embeddedServer(CIO, port = config.port, host = "0.0.0.0") {
        efaiModule(config, GroqUpstream(config), speech = if (config.speechConfigured) AzureSpeech(config) else null)
    }.start(wait = true)
}

class Services(
    val config: ServerConfig,
    val upstream: Upstream,
    val router: ModelRouter,
    val chat: ChatService,
    val tokens: TokenService,
    val userLimiter: RateLimiter,
    val ipLimiter: RateLimiter,
    val sessionLimiter: RateLimiter,
    val daily: DailyQuota,
    val speech: SpeechSynth?,
    val speechLimiter: RateLimiter,
    val speechBudget: CharBudget,
    val reports: ReportInbox,
    val reportLimiter: RateLimiter,
)

fun Application.efaiModule(
    config: ServerConfig,
    upstream: Upstream,
    clock: () -> Long = System::currentTimeMillis,
    backoffBaseMs: Long = 250,
    refreshModels: Boolean = true,
    speech: SpeechSynth? = null,
): Services {
    val router = ModelRouter(config, clock)
    val s = Services(
        config = config,
        upstream = upstream,
        router = router,
        chat = ChatService(upstream, router, config, backoffBaseMs),
        tokens = TokenService(config.serverSecret, config.sessionTtlSec, clock),
        userLimiter = RateLimiter.perMinute(config.ratePerMinute, clock),
        ipLimiter = RateLimiter.perMinute(config.ipRatePerMinute, clock),
        sessionLimiter = RateLimiter.perHour(config.sessionsPerIpPerHour, clock),
        daily = DailyQuota(config.dailyRequestsPerUser, clock),
        speech = speech,
        speechLimiter = RateLimiter.perMinute(config.speechRatePerMinute, clock),
        speechBudget = CharBudget(config.speechCharsPerUserDay, config.speechDailyChars, clock),
        reports = ReportInbox(clock = clock),
        reportLimiter = RateLimiter.perHour(REPORTS_PER_HOUR, clock),
    )
    val log = LoggerFactory.getLogger("efai")

    install(ContentNegotiation) { json(EfAiJson) }
    install(CallLogging) {
        level = Level.INFO
        // Method, path, status, duration only. Never headers (tokens) or bodies (prompts).
        format { call -> "${call.request.httpMethod.value} ${call.request.path()} -> ${call.response.status()?.value}" }
    }
    install(StatusPages) {
        exception<SerializationException> { call, _ -> call.error(HttpStatusCode.BadRequest, ErrorCode.BAD_REQUEST, "Malformed request") }
        exception<IllegalArgumentException> { call, e -> call.error(HttpStatusCode.BadRequest, ErrorCode.BAD_REQUEST, e.message ?: "Invalid request") }
        exception<Throwable> { call, e ->
            log.error("Unhandled {}", e::class.simpleName)
            call.error(HttpStatusCode.InternalServerError, ErrorCode.INTERNAL, "Internal error")
        }
    }

    if (refreshModels && config.configured) {
        launch {
            while (true) {
                runCatching { upstream.listModels() }
                    .onSuccess { router.updateDiscovered(it); log.info("Model list refreshed: {} usable of {} visible", it.count(router::isUsable), it.size) }
                    .onFailure { log.warn("Model list refresh failed ({})", it::class.simpleName) }
                s.userLimiter.prune(); s.ipLimiter.prune(); s.sessionLimiter.prune(); s.daily.prune(); s.speechLimiter.prune(); s.speechBudget.prune(); s.reportLimiter.prune()
                delay(config.modelRefreshMinutes.coerceAtLeast(1) * 60_000)
            }
        }
    }

    routing {
        get("/health") { call.respondText("ok") }

        get("/v1/status") {
            call.respond(StatusResponse(
                ok = true,
                configured = config.configured,
                roles = router.roleAvailability(),
                paidRoutingEnabled = config.allowPaidModels,
                serverVersion = SERVER_VERSION,
                speech = config.configured && s.speech != null,
            ))
        }

        post("/v1/session") {
            val ip = call.clientIp(config)
            val wait = s.sessionLimiter.tryAcquire(ip)
            if (wait > 0) return@post call.error(HttpStatusCode.TooManyRequests, ErrorCode.RATE_LIMITED, "Too many sessions", wait)
            val body = call.boundedText(config) ?: return@post
            val req = EfAiJson.decodeFromString(SessionRequest.serializer(), body)
            require(req.installId.length in 16..Limits.MAX_INSTALL_ID_CHARS) { "Invalid install id" }
            val (token, exp) = s.tokens.issue(req.installId)
            call.respond(SessionResponse(token, exp))
        }

        post("/v1/speech") { call.speak(s) }

        // In-app report of an AI answer (Play AI-generated content policy). Logged without content.
        post("/v1/report") {
            val subject = call.authorize(s) ?: return@post
            val wait = s.reportLimiter.tryAcquire(subject)
            if (wait > 0) return@post call.error(HttpStatusCode.TooManyRequests, ErrorCode.RATE_LIMITED, "Too many reports", wait)
            val body = call.boundedText(config) ?: return@post
            val req = EfAiJson.decodeFromString(ReportRequest.serializer(), body)
            Limits.validate(req)?.let { return@post call.error(HttpStatusCode.BadRequest, ErrorCode.BAD_REQUEST, it) }
            val stored = s.reports.add(subject, req)
            log.info("report id={} reason={} noteChars={} answerChars={}", stored.id, stored.reason, stored.note.length, stored.answer?.length ?: 0)
            call.respond(ReportResponse(stored.id))
        }

        post("/v1/chat") {
            val subject = call.authorize(s) ?: return@post
            val body = call.boundedText(config) ?: return@post
            val req = EfAiJson.decodeFromString(ChatRequest.serializer(), body)
            validate(req)?.let { return@post call.error(HttpStatusCode.BadRequest, ErrorCode.BAD_REQUEST, it) }
            if (!config.configured) return@post call.error(HttpStatusCode.ServiceUnavailable, ErrorCode.NOT_CONFIGURED, "The server has no AI provider configured")
            if (!s.daily.tryConsume(subject)) return@post call.error(HttpStatusCode.TooManyRequests, ErrorCode.RATE_LIMITED, "Daily limit reached", 3600)

            if (req.stream && !req.task.structured) {
                call.response.header(HttpHeaders.CacheControl, "no-cache")
                call.response.header("X-Accel-Buffering", "no")
                call.respondTextWriter(ContentType.Text.EventStream) {
                    s.chat.stream(req).collect { ev ->
                        when (ev) {
                            is ChatEvent.Meta -> sse(StreamEvents.META, EfAiJson.encodeToString(StreamMeta.serializer(), StreamMeta(ev.modelRole)))
                            is ChatEvent.Delta -> sse(StreamEvents.DELTA, EfAiJson.encodeToString(StreamDelta.serializer(), StreamDelta(ev.text)))
                            ChatEvent.Done -> sse(StreamEvents.DONE, EfAiJson.encodeToString(StreamDone.serializer(), StreamDone("stop")))
                            is ChatEvent.Failed -> sse(StreamEvents.ERROR, EfAiJson.encodeToString(ErrorBody.serializer(), ev.error))
                        }
                        flush()
                    }
                }
            } else {
                try {
                    val (text, role) = s.chat.complete(req)
                    call.respondText(EfAiJson.encodeToString(ChatResponse.serializer(), ChatResponse(text, role)), ContentType.Application.Json)
                } catch (f: ChatFailure) {
                    call.error(statusFor(f.error.code), f.error.code, f.error.message, f.error.retryAfterSec)
                }
            }
        }
    }
    return s
}

private suspend fun ApplicationCall.speak(s: Services) {
    val token = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
    val subject = token?.let(s.tokens::verify)
        ?: return error(HttpStatusCode.Unauthorized, ErrorCode.UNAUTHORIZED, "Session missing or expired")
    val wait = s.speechLimiter.tryAcquire(subject)
    if (wait > 0) return error(HttpStatusCode.TooManyRequests, ErrorCode.RATE_LIMITED, "Too many requests", wait)
    val body = boundedText(s.config) ?: return
    val req = EfAiJson.decodeFromString(SpeechRequest.serializer(), body)
    Limits.validate(req)?.let { return error(HttpStatusCode.BadRequest, ErrorCode.BAD_REQUEST, it) }
    val synth = s.speech ?: return error(HttpStatusCode.ServiceUnavailable, ErrorCode.NOT_CONFIGURED, "Natural voice is not configured on this server")
    if (!s.speechBudget.tryConsume(subject, req.text.length)) {
        return error(HttpStatusCode.TooManyRequests, ErrorCode.QUOTA_EXHAUSTED, "Daily natural-voice limit reached", 3600)
    }
    val voice = Voices.forLanguage(req.language, req.voice, s.config.voiceOverrides)!!
    val audio = try {
        synth.synthesize(req.text, voice)
    } catch (e: UpstreamException) {
        LoggerFactory.getLogger("efai").info("speech status={}", e.status)
        return when {
            e.status == 429 -> error(HttpStatusCode.TooManyRequests, ErrorCode.QUOTA_EXHAUSTED, "The voice service is busy. Try again shortly.", 30)
            e.status == 401 || e.status == 403 -> error(HttpStatusCode.ServiceUnavailable, ErrorCode.UPSTREAM_AUTH, "The server could not authenticate with the voice service.")
            e.timeout -> error(HttpStatusCode.GatewayTimeout, ErrorCode.TIMEOUT, "The voice service timed out.")
            else -> error(HttpStatusCode.ServiceUnavailable, ErrorCode.UPSTREAM_UNAVAILABLE, "The voice service is temporarily unavailable.")
        }
    }
    response.header(HttpHeaders.CacheControl, "no-store")
    respondBytes(audio, ContentType.Audio.MPEG)
}

private fun java.io.Writer.sse(event: String, data: String) {
    write("event: "); write(event); write("\n")
    write("data: "); write(data); write("\n\n")
}

internal fun validate(req: ChatRequest): String? = Limits.validate(req)

private fun statusFor(code: ErrorCode): HttpStatusCode = when (code) {
    ErrorCode.QUOTA_EXHAUSTED, ErrorCode.RATE_LIMITED -> HttpStatusCode.TooManyRequests
    ErrorCode.BAD_REQUEST -> HttpStatusCode.BadRequest
    ErrorCode.PAYLOAD_TOO_LARGE -> HttpStatusCode.PayloadTooLarge
    ErrorCode.UNAUTHORIZED -> HttpStatusCode.Unauthorized
    ErrorCode.TIMEOUT -> HttpStatusCode.GatewayTimeout
    ErrorCode.NOT_CONFIGURED, ErrorCode.NO_MODEL_AVAILABLE, ErrorCode.UPSTREAM_AUTH, ErrorCode.UPSTREAM_UNAVAILABLE -> HttpStatusCode.ServiceUnavailable
    ErrorCode.INTERNAL -> HttpStatusCode.InternalServerError
}

internal suspend fun ApplicationCall.error(status: HttpStatusCode, code: ErrorCode, message: String, retryAfterSec: Long? = null) {
    if (retryAfterSec != null) response.header(HttpHeaders.RetryAfter, retryAfterSec.toString())
    // Written explicitly as JSON: content negotiation would answer 406 to clients that accept
    // only text/event-stream, hiding the real error (e.g. NOT_CONFIGURED) from the app.
    respondText(EfAiJson.encodeToString(ErrorBody.serializer(), ErrorBody(code, message, retryAfterSec)), ContentType.Application.Json, status)
}

private fun ApplicationCall.clientIp(config: ServerConfig): String =
    if (config.trustForwardedFor) request.headers["X-Forwarded-For"]?.substringBefore(',')?.trim()?.ifEmpty { null } ?: request.origin.remoteHost
    else request.origin.remoteHost

/** Verifies the bearer token and applies per-user and per-IP rate limits. */
private suspend fun ApplicationCall.authorize(s: Services): String? {
    val token = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
    val subject = token?.let(s.tokens::verify)
    if (subject == null) { error(HttpStatusCode.Unauthorized, ErrorCode.UNAUTHORIZED, "Session missing or expired"); return null }
    val ipWait = s.ipLimiter.tryAcquire(clientIp(s.config))
    val userWait = if (ipWait == 0L) s.userLimiter.tryAcquire(subject) else 0L
    val wait = maxOf(ipWait, userWait)
    if (wait > 0) { error(HttpStatusCode.TooManyRequests, ErrorCode.RATE_LIMITED, "Too many requests", wait); return null }
    return subject
}

/** Reads the body with a hard size cap (rejects early on Content-Length, and again after reading). */
private suspend fun ApplicationCall.boundedText(config: ServerConfig): String? {
    val declared = request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    if (declared != null && declared > config.maxBodyBytes) {
        error(HttpStatusCode.PayloadTooLarge, ErrorCode.PAYLOAD_TOO_LARGE, "Request too large"); return null
    }
    val text = receiveText()
    if (text.toByteArray().size > config.maxBodyBytes) {
        error(HttpStatusCode.PayloadTooLarge, ErrorCode.PAYLOAD_TOO_LARGE, "Request too large"); return null
    }
    return text
}
