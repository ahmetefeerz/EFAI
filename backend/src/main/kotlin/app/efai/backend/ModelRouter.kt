package app.efai.backend

import app.efai.protocol.TaskKind
import app.efai.protocol.Tier
import java.util.concurrent.ConcurrentHashMap

enum class ModelRole(val wire: String) { FAST("fast"), DEEP("deep"), STRUCTURED("structured"), FALLBACK("fallback") }

data class Candidate(val model: String, val role: ModelRole)

/**
 * Picks an allow-listed model for a request.
 *
 *  - Role lists come from operator config (env), in preference order.
 *  - Only models in the effective allowlist are ever used; paid models are excluded unless the
 *    operator explicitly enabled paid routing.
 *  - Availability is refreshed from the provider's model list (what this account can actually
 *    call). Until the first refresh succeeds, configured models are assumed available.
 *  - Rate-limited models cool down for the provider's retry-after and are skipped meanwhile.
 */
class ModelRouter(private val config: ServerConfig, private val clock: () -> Long = System::currentTimeMillis) {

    @Volatile private var discovered: Set<String>? = null
    private val coolingUntil = ConcurrentHashMap<String, Long>()
    private val unavailable = ConcurrentHashMap.newKeySet<String>()

    fun updateDiscovered(models: Set<String>) {
        discovered = models
        unavailable.retainAll(models) // a model that reappears in the list gets another chance
    }

    /** [model] is a model ref: `provider:model`, or a bare Groq id. */
    fun isUsable(model: String): Boolean {
        if (model !in config.effectiveAllowlist()) return false
        if (model in unavailable) return false
        val ref = Providers.parse(model)
        if (!Providers.active(config, ref.provider)) return false
        if (!config.allowPaidModels && (ref.model in config.paidModels || !Providers.isFree(ref))) return false
        if (ref.provider != Providers.GROQ) return true // discovery lists Groq's models only
        val d = discovered
        return d == null || ref.model in d
    }

    fun markRateLimited(model: String, retryAfterSec: Long?) {
        coolingUntil[model] = clock() + (retryAfterSec ?: DEFAULT_COOLDOWN_SEC).coerceIn(1, 3600) * 1000
    }

    fun markUnavailable(model: String) { unavailable += model }

    fun soonestRetryAfterSec(): Long? {
        val now = clock()
        return coolingUntil.values.filter { it > now }.minOrNull()?.let { ((it - now) / 1000).coerceAtLeast(1) }
    }

    private fun cooling(model: String): Boolean = (coolingUntil[model] ?: 0L) > clock()

    fun rolesFor(tier: Tier, task: TaskKind): List<ModelRole> = when {
        task.structured -> listOf(ModelRole.STRUCTURED, ModelRole.DEEP, ModelRole.FAST, ModelRole.FALLBACK)
        tier == Tier.DEEP -> listOf(ModelRole.DEEP, ModelRole.FAST, ModelRole.FALLBACK)
        else -> listOf(ModelRole.FAST, ModelRole.FALLBACK, ModelRole.DEEP)
    }

    /** Ordered, de-duplicated candidates for this request (usable and not cooling down). */
    fun candidates(tier: Tier, task: TaskKind): List<Candidate> {
        val seen = HashSet<String>()
        val out = ArrayList<Candidate>()
        for (role in rolesFor(tier, task)) {
            for (model in modelsOf(role)) {
                if (isUsable(model) && !cooling(model) && seen.add(model)) out += Candidate(model, role)
            }
        }
        return out
    }

    /** True if every usable model is merely cooling down (as opposed to none being configured). */
    fun allCoolingDown(tier: Tier, task: TaskKind): Boolean =
        rolesFor(tier, task).flatMap { modelsOf(it) }.filter { isUsable(it) }.let { it.isNotEmpty() && it.all(::cooling) }

    fun roleAvailability(): Map<String, Boolean> =
        ModelRole.entries.associate { role -> role.wire to modelsOf(role).any { isUsable(it) } }

    private fun modelsOf(role: ModelRole): List<String> = when (role) {
        ModelRole.FAST -> config.modelsFast
        ModelRole.DEEP -> config.modelsDeep
        ModelRole.STRUCTURED -> config.modelsStructured
        ModelRole.FALLBACK -> config.modelsFallback
    }

    companion object { const val DEFAULT_COOLDOWN_SEC = 20L }
}
