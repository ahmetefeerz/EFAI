package app.efai.backend

/**
 * Free-tier, OpenAI-compatible providers (same catalog as `proxy-vercel/lib/providers.js`).
 * A provider is active only when the operator sets its key; models are chosen per role in
 * MODELS_* as `provider:model` (a bare model id means Groq). Nothing here is a key or a model id.
 */
data class ProviderSpec(
    val name: String,
    val keyEnv: String,
    /** The provider may use free-tier prompts for training: needs ALLOW_TRAINING_PROVIDERS=true. */
    val trainsOnFreePrompts: Boolean = false,
    /** Extra free-tier rule on top of PAID_MODELS (e.g. OpenRouter's ":free" variants). */
    val isFreeModel: (String) -> Boolean = { true },
    val extraHeaders: Map<String, String> = emptyMap(),
    val baseUrl: (ServerConfig) -> String?,
)

data class ModelRef(val provider: String, val model: String)

object Providers {
    const val GROQ = "groq"

    val CATALOG: Map<String, ProviderSpec> = listOf(
        ProviderSpec(GROQ, "GROQ_API_KEY") { it.groqBaseUrl },
        ProviderSpec("gemini", "GEMINI_API_KEY", trainsOnFreePrompts = true) { "https://generativelanguage.googleapis.com/v1beta/openai" },
        ProviderSpec("openrouter", "OPENROUTER_API_KEY", isFreeModel = { it.endsWith(":free") }, extraHeaders = mapOf("X-Title" to "EfAi")) {
            "https://openrouter.ai/api/v1"
        },
        ProviderSpec("nvidia", "NVIDIA_API_KEY") { "https://integrate.api.nvidia.com/v1" },
        ProviderSpec("cloudflare", "CLOUDFLARE_API_TOKEN") { c ->
            c.cloudflareAccountId?.takeIf { it.matches(Regex("[a-f0-9]{32}")) }
                ?.let { "https://api.cloudflare.com/client/v4/accounts/$it/ai/v1" }
        },
    ).associateBy { it.name }

    /** `gemini:gemini-x` → (gemini, gemini-x); a bare id or an unknown prefix is a Groq model id. */
    fun parse(ref: String): ModelRef {
        val i = ref.indexOf(':')
        if (i > 0) {
            val p = ref.substring(0, i)
            if (p in CATALOG) return ModelRef(p, ref.substring(i + 1))
        }
        return ModelRef(GROQ, ref)
    }

    fun active(config: ServerConfig, name: String): Boolean {
        val spec = CATALOG[name] ?: return false
        if (config.providerKeys[name].isNullOrBlank() || spec.baseUrl(config).isNullOrBlank()) return false
        return !spec.trainsOnFreePrompts || config.allowTrainingProviders
    }

    fun isFree(ref: ModelRef): Boolean = CATALOG[ref.provider]?.isFreeModel?.invoke(ref.model) ?: true
}
