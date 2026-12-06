package app.efai.domain.games.arcade

import app.efai.domain.scene.SplitMix64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * "Foton Kanadı" — an endless flight. A small probe falls under gravity; each tap gives it a lift
 * impulse. It must slip through plasma gates while the course speeds up. EfAi's own twist: some gaps
 * hold a gravity well that gently pulls the probe toward its centre (and can be ridden), and later
 * gates drift up and down.
 *
 * World units: the view is 1.0 tall (y = 0 top, 1 bottom) and [aspect] wide. Fixed 120 Hz ticks.
 */
class GliderGame(seed: Long, val aspect: Double = 0.5, val assist: Boolean = false) {
    enum class Event { FLAP, PASS, STAR, CRASH }

    class Gate(
        var x: Double,
        val gapCenter: Double,
        val gap: Double,
        val drift: Double,
        val phase: Double,
        val well: Boolean,
        var star: Boolean,
        var passed: Boolean = false,
    )

    private val rng = SplitMix64(seed)
    private val clock = FixedStep()

    val probeX get() = aspect * 0.3
    var y = 0.45; private set
    var vy = 0.0; private set
    var time = 0.0; private set
    var started = false; private set
    var over = false; private set
    var score = 0; private set
    var stars = 0; private set
    /** Seconds since the crash (for the end animation), or 0. */
    var crashAge = 0.0; private set
    val gates = ArrayList<Gate>()
    private val events = ArrayList<Event>()
    private var nextGateX = aspect + 0.25

    val speed get() = (if (assist) 0.36 else 0.42) + min(0.30, score * 0.009)
    private val gravity get() = if (assist) 1.75 else 2.15
    private val lift get() = if (assist) -0.66 else -0.74

    init { while (nextGateX < aspect * 2.5) spawn() }

    /** Gap centre including drift, for drawing and collision. */
    fun gapY(g: Gate) = g.gapCenter + g.drift * sin(time * 1.3 + g.phase)

    // Render interpolation: the simulation advances in fixed ticks, so on 90/144 Hz screens a frame
    // gets 1 or 2 ticks unevenly. Drawing between the last two ticks keeps motion smooth.
    private var prevY = y
    private var prevTime = 0.0
    private var lastDx = 0.0
    /** 0..1 progress from the previous tick to the current one. */
    val alpha get() = clock.fraction()
    val renderY get() = prevY + (y - prevY) * alpha
    val renderTime get() = prevTime + (time - prevTime) * alpha
    /** Add to every gate's x when drawing. */
    val renderShift get() = lastDx * (1 - alpha)
    fun renderGapY(g: Gate) = g.gapCenter + g.drift * sin(renderTime * 1.3 + g.phase)

    fun flap() {
        if (over) return
        started = true
        vy = lift
        events += Event.FLAP
    }

    /** Advances real time [seconds]; physics runs in fixed ticks. */
    fun update(seconds: Double) {
        clock.accumulate(seconds)
        while (clock.consume()) tick(clock.step)
    }

    fun drainEvents(): List<Event> = if (events.isEmpty()) emptyList() else ArrayList(events).also { events.clear() }

    private fun tick(dt: Double) {
        prevY = y; prevTime = time; lastDx = 0.0
        if (over) { crashAge += dt; vy = min(vy + gravity * dt, 1.6); y = min(1.2, y + vy * dt); return }
        if (!started) { time += dt; y = 0.45 + 0.015 * sin(time * 3); return }
        time += dt
        // Gravity wells: a soft pull toward the gap centre while inside one.
        var pull = 0.0
        for (g in gates) if (g.well && abs(g.x - probeX) < GATE_W * 1.6) pull += (gapY(g) - y) * 3.2
        vy = min(vy + (gravity + pull) * dt, 1.3)
        y += vy * dt
        val dx = speed * dt
        lastDx = dx
        for (g in gates) g.x -= dx
        nextGateX -= dx
        while (nextGateX < aspect * 2.5) spawn()
        gates.removeAll { it.x < -GATE_W * 2 }
        for (g in gates) {
            val c = gapY(g)
            if (g.star && abs(g.x - probeX) < R * 2 && abs(c - y) < R * 2.5) { g.star = false; stars++; events += Event.STAR }
            if (!g.passed && g.x + GATE_W / 2 < probeX - R) { g.passed = true; score++; events += Event.PASS }
            if (abs(g.x - probeX) < GATE_W / 2 + R && (y - R < c - g.gap / 2 || y + R > c + g.gap / 2)) crash()
        }
        if (y - R < 0.0 || y + R > 1.0) crash()
    }

    private fun crash() { if (!over) { over = true; vy = -0.2; events += Event.CRASH } }

    private fun spawn() {
        val n = gates.size + score
        val gap = max(if (assist) 0.30 else 0.235, (if (assist) 0.38 else 0.33) - n * 0.0035)
        val margin = gap / 2 + 0.08
        val center = margin + rng.nextFloat() * (1 - 2 * margin)
        val drift = if (n > 12 && rng.nextFloat() < 0.45) min(0.09, (1 - 2 * margin) * 0.25) else 0.0
        val well = n > 5 && rng.nextFloat() < 0.25
        gates += Gate(nextGateX, center, gap, drift, rng.nextFloat() * 2 * PI, well, star = rng.nextFloat() < 0.4)
        nextGateX += max(0.55, 0.78 - n * 0.004)
    }

    companion object {
        const val R = 0.022
        const val GATE_W = 0.09
    }
}
