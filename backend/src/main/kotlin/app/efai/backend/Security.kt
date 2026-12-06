package app.efai.backend

import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Anonymous session tokens. The app has no accounts: each install gets a short-lived token bound
 * to a hash of its random install id. This is abuse *mitigation* (per-install rate limits), not
 * strong identity — see docs/ARCHITECTURE.md "Distribution model".
 *
 * Format: base64url("v1|subject|expEpochSec") + "." + base64url(HMAC-SHA256)
 */
class TokenService(private val secret: ByteArray, private val ttlSec: Long, private val clock: () -> Long = System::currentTimeMillis) {

    fun issue(installId: String): Pair<String, Long> {
        val exp = clock() / 1000 + ttlSec
        val payload = "v1|${subjectOf(installId)}|$exp"
        val p = b64(payload.toByteArray())
        return "$p.${b64(hmac(p.toByteArray()))}" to exp
    }

    /** Returns the subject if the token is authentic and unexpired, else null. */
    fun verify(token: String): String? {
        val dot = token.indexOf('.')
        if (dot <= 0 || dot == token.length - 1 || token.length > 512) return null
        val p = token.substring(0, dot)
        val sig = runCatching { Base64.getUrlDecoder().decode(token.substring(dot + 1)) }.getOrNull() ?: return null
        if (!MessageDigest.isEqual(sig, hmac(p.toByteArray()))) return null
        val parts = runCatching { String(Base64.getUrlDecoder().decode(p)).split('|') }.getOrNull() ?: return null
        if (parts.size != 3 || parts[0] != "v1") return null
        val exp = parts[2].toLongOrNull() ?: return null
        if (exp < clock() / 1000) return null
        return parts[1]
    }

    private fun hmac(data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }.doFinal(data)

    private fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    companion object {
        fun subjectOf(installId: String): String =
            MessageDigest.getInstance("SHA-256").digest(installId.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }
}

/** Token-bucket rate limiter keyed by an arbitrary string (subject, IP, ...). In-memory, per instance. */
class RateLimiter(
    private val capacity: Int,
    private val refillPerMs: Double,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Bucket(var tokens: Double, var last: Long)
    private val buckets = ConcurrentHashMap<String, Bucket>()

    /** Returns 0 when allowed, otherwise the seconds until a token is available. */
    fun tryAcquire(key: String): Long {
        val now = clock()
        val b = buckets.computeIfAbsent(key) { Bucket(capacity.toDouble(), now) }
        synchronized(b) {
            b.tokens = minOf(capacity.toDouble(), b.tokens + (now - b.last) * refillPerMs)
            b.last = now
            if (b.tokens >= 1.0) { b.tokens -= 1.0; return 0 }
            return kotlin.math.ceil((1.0 - b.tokens) / refillPerMs / 1000.0).toLong().coerceAtLeast(1)
        }
    }

    /** Drops idle buckets so memory stays bounded. */
    fun prune(idleMs: Long = 3_600_000) {
        val now = clock()
        buckets.entries.removeIf { now - it.value.last > idleMs }
    }

    companion object {
        fun perMinute(n: Int, clock: () -> Long = System::currentTimeMillis) = RateLimiter(n, n / 60_000.0, clock)
        fun perHour(n: Int, clock: () -> Long = System::currentTimeMillis) = RateLimiter(n, n / 3_600_000.0, clock)
    }
}

/** Fixed daily request counter per subject (UTC day). */
class DailyQuota(private val limit: Int, private val clock: () -> Long = System::currentTimeMillis) {
    private val counts = ConcurrentHashMap<String, Pair<Long, Int>>()

    fun tryConsume(subject: String): Boolean {
        val day = clock() / 86_400_000
        var allowed = false
        counts.compute(subject) { _, cur ->
            val (d, n) = if (cur == null || cur.first != day) day to 0 else cur
            if (n < limit) { allowed = true; d to n + 1 } else d to n
        }
        return allowed
    }

    fun prune() {
        val day = clock() / 86_400_000
        counts.entries.removeIf { it.value.first != day }
    }
}
