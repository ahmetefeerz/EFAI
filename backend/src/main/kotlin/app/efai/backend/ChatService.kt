package app.efai.backend

import app.efai.protocol.ChatRequest
import app.efai.protocol.ErrorBody
import app.efai.protocol.ErrorCode
import app.efai.protocol.StructuredValidationException
import app.efai.protocol.StructuredValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.slf4j.LoggerFactory
import kotlin.random.Random

sealed interface ChatEvent {
    data class Meta(val modelRole: String) : ChatEvent
    data class Delta(val text: String) : ChatEvent
    data object Done : ChatEvent
    data class Failed(val error: ErrorBody) : ChatEvent
}

class ChatFailure(val error: ErrorBody) : Exception(error.message)

/**
 * Orchestrates a chat request across allow-listed models with a bounded retry policy:
 *  - 429 on a model: cool it down for retry-after and move to the next candidate.
 *  - 5xx / timeout before any output: back off (exponential + jitter) and retry, at most
 *    [MAX_ATTEMPTS] provider calls in total per request.
 *  - Once streaming has produced text, no retry (that would duplicate output); report the error.
 *  - 401/403: operator key problem — stop immediately.
 * Logs carry role/model/status/latency only: never prompts, answers or keys.
 */
class ChatService(
    private val upstream: Upstream,
    private val router: ModelRouter,
    private val config: ServerConfig,
    private val backoffBaseMs: Long = 250,
) {
    private val log = LoggerFactory.getLogger("efai.chat")

    fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
        val messages = Prompts.build(request)
        val candidates = router.candidates(request.tier, request.task)
        if (candidates.isEmpty()) { emit(ChatEvent.Failed(noModel(request))); return@flow }

        var attempts = 0
        var lastError: ErrorBody? = null
        for (candidate in candidates) {
            var retriesOnThisModel = 0
            while (attempts < MAX_ATTEMPTS) {
                attempts++
                val started = System.nanoTime()
                var emittedText = false
                try {
                    upstream.stream(candidate.model, messages, config.maxAnswerTokens).collect { delta ->
                        if (!emittedText) { emittedText = true; emit(ChatEvent.Meta(candidate.role.wire)) }
                        emit(ChatEvent.Delta(delta))
                    }
                    if (!emittedText) throw UpstreamException(502, null, "Empty stream")
                    logCall("stream", candidate, 200, started)
                    emit(ChatEvent.Done)
                    return@flow
                } catch (e: CancellationException) {
                    throw e
                } catch (e: UpstreamException) {
                    logCall("stream", candidate, e.status, started)
                    if (emittedText) { emit(ChatEvent.Failed(mapError(e))); return@flow }
                    lastError = mapError(e)
                    when (decide(e, candidate, retriesOnThisModel)) {
                        Decision.RETRY_SAME -> { retriesOnThisModel++; delay(backoff(attempts)); continue }
                        Decision.NEXT_MODEL -> break
                        Decision.STOP -> { emit(ChatEvent.Failed(lastError)); return@flow }
                    }
                }
            }
            if (attempts >= MAX_ATTEMPTS) break
        }
        emit(ChatEvent.Failed(finalError(request, lastError)))
    }

    /** Non-streaming call. For structured tasks the JSON is validated against the shared schema. */
    suspend fun complete(request: ChatRequest): Pair<String, String> {
        val messages = Prompts.build(request)
        val candidates = router.candidates(request.tier, request.task)
        if (candidates.isEmpty()) throw ChatFailure(noModel(request))

        var attempts = 0
        var lastError: ErrorBody? = null
        for (candidate in candidates) {
            var retriesOnThisModel = 0
            while (attempts < MAX_ATTEMPTS) {
                attempts++
                val started = System.nanoTime()
                try {
                    val text = upstream.complete(candidate.model, messages, request.task.structured, config.maxAnswerTokens)
                    logCall("complete", candidate, 200, started)
                    if (!request.task.structured) return text to candidate.role.wire
                    return try {
                        val obj = StructuredValidator.parse(request.task, text)
                        app.efai.protocol.EfAiJson.encodeToString(serializerFor(obj), obj) to candidate.role.wire
                    } catch (e: StructuredValidationException) {
                        // The model answered but not in shape: count it as a soft failure and try once more.
                        log.info("structured output rejected role={} reason={}", candidate.role.wire, e.message?.take(80))
                        lastError = ErrorBody(ErrorCode.UPSTREAM_UNAVAILABLE, "Model output did not match the expected format")
                        if (retriesOnThisModel++ < 1) continue else break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: UpstreamException) {
                    logCall("complete", candidate, e.status, started)
                    lastError = mapError(e)
                    when (decide(e, candidate, retriesOnThisModel)) {
                        Decision.RETRY_SAME -> { retriesOnThisModel++; delay(backoff(attempts)); continue }
                        Decision.NEXT_MODEL -> break
                        Decision.STOP -> throw ChatFailure(lastError)
                    }
                }
            }
            if (attempts >= MAX_ATTEMPTS) break
        }
        throw ChatFailure(finalError(request, lastError))
    }

    private enum class Decision { RETRY_SAME, NEXT_MODEL, STOP }

    private fun decide(e: UpstreamException, c: Candidate, retriesOnThisModel: Int): Decision = when {
        e.status == 429 -> { router.markRateLimited(c.model, e.retryAfterSec); Decision.NEXT_MODEL }
        e.status == 401 || e.status == 403 -> Decision.STOP
        e.status == 404 -> { router.markUnavailable(c.model); Decision.NEXT_MODEL }
        e.status == 400 || e.status == 413 || e.status == 422 -> Decision.STOP
        retriesOnThisModel < 1 -> Decision.RETRY_SAME // 5xx, timeout, network
        else -> Decision.NEXT_MODEL
    }

    private fun mapError(e: UpstreamException): ErrorBody = when {
        e.status == 429 -> ErrorBody(ErrorCode.QUOTA_EXHAUSTED, "Free-tier limit reached for now", e.retryAfterSec ?: router.soonestRetryAfterSec())
        e.status == 401 || e.status == 403 -> ErrorBody(ErrorCode.UPSTREAM_AUTH, "The server's AI provider key is missing or invalid")
        e.status == 400 || e.status == 422 -> ErrorBody(ErrorCode.BAD_REQUEST, "The AI provider rejected the request")
        e.status == 413 -> ErrorBody(ErrorCode.PAYLOAD_TOO_LARGE, "The conversation is too long")
        e.timeout -> ErrorBody(ErrorCode.TIMEOUT, "The AI provider took too long to respond")
        else -> ErrorBody(ErrorCode.UPSTREAM_UNAVAILABLE, "The AI provider is temporarily unavailable")
    }

    private fun finalError(request: ChatRequest, last: ErrorBody?): ErrorBody =
        if (router.allCoolingDown(request.tier, request.task))
            ErrorBody(ErrorCode.QUOTA_EXHAUSTED, "Free-tier limit reached for now", router.soonestRetryAfterSec())
        else last ?: ErrorBody(ErrorCode.UPSTREAM_UNAVAILABLE, "The AI provider is temporarily unavailable")

    private fun noModel(request: ChatRequest): ErrorBody = when {
        !config.configured -> ErrorBody(ErrorCode.NOT_CONFIGURED, "The server has no AI provider configured")
        router.allCoolingDown(request.tier, request.task) ->
            ErrorBody(ErrorCode.QUOTA_EXHAUSTED, "Free-tier limit reached for now", router.soonestRetryAfterSec())
        else -> ErrorBody(ErrorCode.NO_MODEL_AVAILABLE, "No allowed model is currently available")
    }

    private fun backoff(attempt: Int): Long = backoffBaseMs * (1L shl (attempt - 1).coerceAtMost(4)) + Random.nextLong(0, backoffBaseMs + 1)

    private fun logCall(kind: String, c: Candidate, status: Int, startedNs: Long) {
        log.info("{} role={} model={} status={} latencyMs={}", kind, c.role.wire, c.model, status, (System.nanoTime() - startedNs) / 1_000_000)
    }

    @Suppress("UNCHECKED_CAST")
    private fun serializerFor(obj: Any): kotlinx.serialization.KSerializer<Any> = when (obj) {
        is app.efai.protocol.PlanObject -> app.efai.protocol.PlanObject.serializer()
        is app.efai.protocol.QuizObject -> app.efai.protocol.QuizObject.serializer()
        is app.efai.protocol.FlashcardDeck -> app.efai.protocol.FlashcardDeck.serializer()
        is app.efai.protocol.IdeaBoard -> app.efai.protocol.IdeaBoard.serializer()
        is app.efai.protocol.StoryCard -> app.efai.protocol.StoryCard.serializer()
        is app.efai.protocol.AvatarSpec -> app.efai.protocol.AvatarSpec.serializer()
        else -> error("Unknown structured type")
    } as kotlinx.serialization.KSerializer<Any>

    companion object { const val MAX_ATTEMPTS = 4 }
}
