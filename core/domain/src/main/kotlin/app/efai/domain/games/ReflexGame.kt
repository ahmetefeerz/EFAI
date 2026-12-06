package app.efai.domain.games

import app.efai.domain.scene.SplitMix64
import kotlin.math.PI
import kotlin.math.abs

/**
 * "Foton Yakala" — a timing game. A photon circles the photon ring; tap when it is inside the
 * highlighted arc. Time-based (not frame-based), so it plays identically at any frame rate.
 *
 * Assist mode widens the arc and slows the photon; [relaxed] removes the miss limit entirely
 * so the game can be played without time pressure.
 */
class ReflexGame(
    seed: Long,
    private val assist: Boolean = false,
    private val relaxed: Boolean = false,
) {
    enum class Outcome { HIT, MISS, IGNORED }

    private val rng = SplitMix64(seed)

    var score = 0; private set
    var misses = 0; private set
    var streak = 0; private set
    var over = false; private set

    /** Photon angular speed, rad/s. */
    var speed = if (assist) 1.6f else 2.4f; private set
    /** Target arc centre / half-width, radians. */
    var targetCenter = newTarget(0f); private set
    var targetHalfWidth = if (assist) 0.55f else 0.36f; private set

    private var angleAtLastChange = 0f
    private var timeAtLastChangeMs = 0L
    private var started = false

    fun start(nowMs: Long) {
        started = true
        timeAtLastChangeMs = nowMs
        angleAtLastChange = 0f
    }

    fun angleAt(nowMs: Long): Float {
        if (!started) return 0f
        val dt = (nowMs - timeAtLastChangeMs) / 1000f
        return wrap(angleAtLastChange + speed * dt)
    }

    fun tap(nowMs: Long): Outcome {
        if (!started || over) return Outcome.IGNORED
        val a = angleAt(nowMs)
        val hit = angularDistance(a, targetCenter) <= targetHalfWidth
        // Re-anchor the photon so speed changes never make it jump.
        angleAtLastChange = a
        timeAtLastChangeMs = nowMs
        return if (hit) {
            score += 1 + streak / 3
            streak++
            speed = (speed * 1.06f).coerceAtMost(if (assist) 3.2f else 5.5f)
            targetHalfWidth = (targetHalfWidth * 0.97f).coerceAtLeast(if (assist) 0.35f else 0.17f)
            targetCenter = newTarget(a)
            Outcome.HIT
        } else {
            misses++
            streak = 0
            if (!relaxed && misses >= MAX_MISSES) over = true
            Outcome.MISS
        }
    }

    /** New target at least a quarter turn away from the photon so it is never an instant hit. */
    private fun newTarget(from: Float): Float = wrap(from + (PI / 2).toFloat() + rng.nextFloat() * PI.toFloat())

    companion object {
        const val MAX_MISSES = 3
        private val TWO_PI = (2 * PI).toFloat()
        fun wrap(a: Float): Float { var x = a % TWO_PI; if (x < 0) x += TWO_PI; return x }
        fun angularDistance(a: Float, b: Float): Float { val d = abs(wrap(a) - wrap(b)); return minOf(d, TWO_PI - d) }
    }
}
