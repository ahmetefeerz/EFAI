package app.efai.backend

import java.security.SecureRandom
import java.util.Base64

/**
 * All configuration comes from environment variables (or a secret manager that injects them).
 * Nothing secret has a default. Model ids are operator configuration, never compiled in: the
 * operator lists the models that are actually free/available on *their* Groq account.
 */
data class ServerConfig(
    val port: Int = 8080,
    val groqApiKey: String? = null,
    val groqBaseUrl: String = "https://api.groq.com/openai/v1",
    /** HMAC secret for session tokens. Required in production. */
    val serverSecret: ByteArray,
    val serverSecretIsEphemeral: Boolean = false,
    val modelsFast: List<String> = emptyList(),
    val modelsDeep: List<String> = emptyList(),
    val modelsStructured: List<String> = emptyList(),
    val modelsFallback: List<String> = emptyList(),
    /** Optional explicit allowlist; when empty the union of the role lists is the allowlist. */
    val modelAllowlist: Set<String> = emptySet(),
    /** Models the operator marked as paid. Never used unless [allowPaidModels]. */
    val paidModels: Set<String> = emptySet(),
    val allowPaidModels: Boolean = false,
    val ratePerMinute: Int = 20,
    val ipRatePerMinute: Int = 60,
    val dailyRequestsPerUser: Int = 300,
    val sessionsPerIpPerHour: Int = 20,
    val sessionTtlSec: Long = 24 * 3600,
    val upstreamTimeoutMs: Long = 60_000,
    val modelRefreshMinutes: Long = 30,
    val maxBodyBytes: Int = 192 * 1024,
    val maxAnswerTokens: Int = 1_200,
    /** Trust X-Forwarded-For (only behind a reverse proxy you control). */
    val trustForwardedFor: Boolean = false,
    /** Optional natural read-aloud (Azure AI Speech). Both must be set for /v1/speech to work. */
    val azureSpeechKey: String? = null,
    val azureSpeechRegion: String? = null,
    val speechCharsPerUserDay: Int = 4_000,
    val speechDailyChars: Int = 15_000,
    val speechRatePerMinute: Int = 30,
    /** VOICE_<LANG>_<FEMALE|MALE> overrides for voice names. */
    val voiceOverrides: Map<String, String> = emptyMap(),
    /** Keys of extra free providers by catalog name (see [Providers]); Groq's key is [groqApiKey]. */
    val extraProviderKeys: Map<String, String> = emptyMap(),
    val cloudflareAccountId: String? = null,
    /** Allows providers that may train on free-tier prompts (e.g. Gemini). Off by default. */
    val allowTrainingProviders: Boolean = false,
) {
    val providerKeys: Map<String, String> get() = extraProviderKeys + listOfNotNull(groqApiKey?.let { Providers.GROQ to it })
    val configured: Boolean get() = allRoleModels().any { Providers.active(this, Providers.parse(it).provider) }
    val speechConfigured: Boolean get() = !azureSpeechKey.isNullOrBlank() && azureSpeechRegion?.matches(Regex("[a-z0-9]+")) == true

    fun allRoleModels(): Set<String> = (modelsFast + modelsDeep + modelsStructured + modelsFallback).toSet()

    fun effectiveAllowlist(): Set<String> {
        val base = if (modelAllowlist.isNotEmpty()) modelAllowlist else allRoleModels()
        return if (allowPaidModels) base else base - paidModels
    }

    override fun toString(): String =
        "ServerConfig(port=$port, groqKey=${if (groqApiKey.isNullOrBlank()) "missing" else "set"}, " +
            "roles=fast:${modelsFast.size}/deep:${modelsDeep.size}/structured:${modelsStructured.size}/fallback:${modelsFallback.size}, " +
            "paidRouting=$allowPaidModels, speech=${if (speechConfigured) "set" else "off"}, " +
            "providers=${Providers.CATALOG.keys.filter { Providers.active(this, it) }})"

    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig {
            fun list(name: String) = env[name].orEmpty().split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            fun int(name: String, def: Int) = env[name]?.trim()?.toIntOrNull() ?: def
            fun long(name: String, def: Long) = env[name]?.trim()?.toLongOrNull() ?: def
            fun bool(name: String) = env[name]?.trim()?.lowercase() in setOf("1", "true", "yes")

            val secretRaw = env["SERVER_SECRET"]?.trim().orEmpty()
            val ephemeral = secretRaw.length < 32
            val secret = if (!ephemeral) secretRaw.toByteArray() else ByteArray(32).also { SecureRandom().nextBytes(it) }

            return ServerConfig(
                port = int("PORT", 8080),
                groqApiKey = env["GROQ_API_KEY"]?.trim()?.ifEmpty { null },
                groqBaseUrl = env["GROQ_BASE_URL"]?.trim()?.trimEnd('/')?.ifEmpty { null } ?: "https://api.groq.com/openai/v1",
                serverSecret = secret,
                serverSecretIsEphemeral = ephemeral,
                modelsFast = list("MODELS_FAST"),
                modelsDeep = list("MODELS_DEEP"),
                modelsStructured = list("MODELS_STRUCTURED"),
                modelsFallback = list("MODELS_FALLBACK"),
                modelAllowlist = list("MODEL_ALLOWLIST").toSet(),
                paidModels = list("PAID_MODELS").toSet(),
                allowPaidModels = bool("ALLOW_PAID_MODELS"),
                ratePerMinute = int("RATE_PER_MINUTE", 20),
                ipRatePerMinute = int("IP_RATE_PER_MINUTE", 60),
                dailyRequestsPerUser = int("DAILY_REQUESTS_PER_USER", 300),
                sessionsPerIpPerHour = int("SESSIONS_PER_IP_PER_HOUR", 20),
                sessionTtlSec = long("SESSION_TTL_SEC", 24 * 3600),
                upstreamTimeoutMs = long("UPSTREAM_TIMEOUT_MS", 60_000),
                modelRefreshMinutes = long("MODEL_REFRESH_MINUTES", 30),
                maxBodyBytes = int("MAX_BODY_BYTES", 192 * 1024),
                maxAnswerTokens = int("MAX_ANSWER_TOKENS", 1_200),
                trustForwardedFor = bool("TRUST_FORWARDED_FOR"),
                azureSpeechKey = env["AZURE_SPEECH_KEY"]?.trim()?.ifEmpty { null },
                azureSpeechRegion = env["AZURE_SPEECH_REGION"]?.trim()?.lowercase()?.ifEmpty { null },
                speechCharsPerUserDay = int("SPEECH_CHARS_PER_USER_DAY", 4_000),
                speechDailyChars = int("SPEECH_DAILY_CHARS", 15_000),
                speechRatePerMinute = int("SPEECH_RATE_PER_MINUTE", 30),
                voiceOverrides = env.filterKeys { it.startsWith("VOICE_") }.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() },
                extraProviderKeys = Providers.CATALOG.values.filter { it.name != Providers.GROQ }
                    .mapNotNull { p -> env[p.keyEnv]?.trim()?.takeIf { it.isNotEmpty() }?.let { p.name to it } }.toMap(),
                cloudflareAccountId = env["CLOUDFLARE_ACCOUNT_ID"]?.trim()?.ifEmpty { null },
                allowTrainingProviders = bool("ALLOW_TRAINING_PROVIDERS"),
            )
        }

        fun randomSecretBase64(): String = Base64.getEncoder().encodeToString(ByteArray(48).also { SecureRandom().nextBytes(it) })
    }
}
