package app.efai.backend

import app.efai.protocol.EfAiJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class UpstreamMessage(val role: String, val content: String)

/** An upstream (provider) failure. [status] is the HTTP status, or 0 for network/timeout errors. */
class UpstreamException(
    val status: Int,
    val retryAfterSec: Long? = null,
    message: String,
    val timeout: Boolean = false,
) : Exception(message)

/** The provider boundary. Groq today; another OpenAI-compatible provider later without touching the router. */
interface Upstream {
    suspend fun listModels(): Set<String>
    suspend fun complete(model: String, messages: List<UpstreamMessage>, jsonMode: Boolean, maxTokens: Int): String
    /** Emits text deltas. Throws [UpstreamException] before or during the stream. */
    fun stream(model: String, messages: List<UpstreamMessage>, maxTokens: Int): Flow<String>
}

@Serializable
private data class CompletionRequest(
    val model: String,
    val messages: List<UpstreamMessage>,
    val stream: Boolean,
    val temperature: Double = 0.7,
    @kotlinx.serialization.SerialName("max_tokens") val maxTokens: Int,
    @kotlinx.serialization.SerialName("response_format") val responseFormat: ResponseFormat? = null,
)

@Serializable
private data class ResponseFormat(val type: String)

/**
 * OpenAI-compatible client for Groq and the other free providers in [Providers]. A model ref
 * (`provider:model`, bare = Groq) picks the base URL and key. Keys live only here and are never logged.
 */
class GroqUpstream(private val config: ServerConfig, private val client: HttpClient = defaultClient(config)) : Upstream {

    override suspend fun listModels(): Set<String> {
        val resp = client.get("${config.groqBaseUrl}/models") { bearerAuth(key(Providers.GROQ)) }
        if (!resp.status.isSuccess()) throw toException(resp)
        val root = EfAiJson.parseToJsonElement(resp.bodyAsText()).jsonObject
        return root["data"]?.jsonArray.orEmpty().mapNotNull { el ->
            val obj = el.jsonObject
            val active = obj["active"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true
            if (active) obj["id"]?.jsonPrimitive?.contentOrNull else null
        }.toSet()
    }

    override suspend fun complete(model: String, messages: List<UpstreamMessage>, jsonMode: Boolean, maxTokens: Int): String {
        val resp = try {
            val ref = Providers.parse(model)
            client.post("${baseUrl(ref)}/chat/completions") {
                bearerAuth(key(ref.provider))
                headers(ref)
                contentType(ContentType.Application.Json)
                setBody(EfAiJson.encodeToString(CompletionRequest.serializer(), CompletionRequest(
                    model = ref.model, messages = messages, stream = false, maxTokens = maxTokens,
                    temperature = if (jsonMode) 0.4 else 0.7,
                    responseFormat = if (jsonMode) ResponseFormat("json_object") else null,
                )))
            }
        } catch (e: UpstreamException) { throw e } catch (e: Exception) { throw networkException(e) }
        if (!resp.status.isSuccess()) throw toException(resp)
        val root = EfAiJson.parseToJsonElement(resp.bodyAsText()).jsonObject
        return extractMessageContent(root) ?: throw UpstreamException(502, null, "Empty completion")
    }

    override fun stream(model: String, messages: List<UpstreamMessage>, maxTokens: Int): Flow<String> = flow {
        try {
            val ref = Providers.parse(model)
            client.preparePost("${baseUrl(ref)}/chat/completions") {
                bearerAuth(key(ref.provider))
                headers(ref)
                contentType(ContentType.Application.Json)
                timeout { requestTimeoutMillis = config.upstreamTimeoutMs * 3 }
                setBody(EfAiJson.encodeToString(CompletionRequest.serializer(), CompletionRequest(
                    model = ref.model, messages = messages, stream = true, maxTokens = maxTokens,
                )))
            }.execute { resp ->
                if (!resp.status.isSuccess()) throw toException(resp)
                val channel = resp.bodyAsChannel()
                while (true) {
                    val line = channel.readUTF8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    val obj = runCatching { EfAiJson.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                    obj["error"]?.let { throw UpstreamException(502, null, "Stream error") }
                    val delta = obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject
                        ?.get("content")?.jsonPrimitive?.contentOrNull
                    if (!delta.isNullOrEmpty()) emit(delta)
                }
            }
        } catch (e: UpstreamException) { throw e } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            throw networkException(e)
        }
    }

    private fun key(provider: String): String =
        config.providerKeys[provider]?.takeIf { it.isNotBlank() } ?: throw UpstreamException(401, null, "No provider key configured")

    private fun baseUrl(ref: ModelRef): String =
        Providers.CATALOG[ref.provider]?.baseUrl?.invoke(config)?.trimEnd('/') ?: throw UpstreamException(401, null, "Provider not configured")

    private fun io.ktor.client.request.HttpRequestBuilder.headers(ref: ModelRef) {
        Providers.CATALOG[ref.provider]?.extraHeaders?.forEach { (k, v) -> header(k, v) }
    }

    private suspend fun toException(resp: HttpResponse): UpstreamException {
        // Read (and discard) the body so the connection is released; never log it — it may echo prompts.
        runCatching { resp.bodyAsText() }
        val retry = resp.headers["retry-after"]?.trim()?.toDoubleOrNull()?.let { kotlin.math.ceil(it).toLong() }
        return UpstreamException(resp.status.value, retry, "Upstream HTTP ${resp.status.value}")
    }

    private fun networkException(e: Exception): UpstreamException {
        val isTimeout = e::class.simpleName?.contains("Timeout", ignoreCase = true) == true
        return UpstreamException(0, null, if (isTimeout) "Upstream timeout" else "Upstream network error", timeout = isTimeout)
    }

    companion object {
        fun defaultClient(config: ServerConfig) = HttpClient(CIO) {
            install(HttpTimeout) {
                requestTimeoutMillis = config.upstreamTimeoutMs
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 30_000
            }
            expectSuccess = false
        }

        fun extractMessageContent(root: JsonObject): String? =
            root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}

internal fun HttpStatusCode.isRetryable() = value >= 500 || value == 408
