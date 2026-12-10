package app.efai.domain.games.arcade

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * "Kütleçekim Sapanı" (Gravity Slingshot): aim once, launch a small probe and let the black hole
 * and the planets bend its path into the beacon. No thrust after launch, so every shot is a
 * puzzle about curved space. Falling into the horizon is shown as a tidal stretch, not a cut.
 *
 * World: x in -0.5..0.5, y in -0.9..0.9 (y down, portrait). Fixed 120 Hz ticks, each split into
 * two symplectic-Euler half steps so close fly-bys stay stable. Planets move on circles as a pure
 * function of level time, so a shot depends only on aim and launch time (deterministic, testable).
 */
class SlingshotGame(val level: Level, val assist: Boolean = false) {

    /** A body on a circle around ([cx], [cy]); [omega] 0 means it stands still. */
    data class Body(
        val cx: Double, val cy: Double, val orbit: Double, val omega: Double, val phase: Double,
        val radius: Double, val gm: Double,
    ) {
        fun x(t: Double) = cx + orbit * cos(omega * t + phase)
        fun y(t: Double) = cy + orbit * sin(omega * t + phase)
    }

    data class Level(
        val holeX: Double, val holeY: Double, val holeGm: Double,
        val padX: Double, val padY: Double,
        val targetX: Double, val targetY: Double,
        val planets: List<Body>,
        /** Two optional shards (x, y pairs); each one collected adds a star. */
        val shards: DoubleArray,
    )

    enum class Phase { AIMING, FLYING, ARRIVED, CAPTURED, CRASHED, LOST }
    enum class Event { LAUNCH, SHARD, ARRIVE, CAPTURE, CRASH, LOST }

    private val clock = FixedStep()

    var phase = Phase.AIMING; private set
    /** Level time: planets keep moving while the player aims. */
    var time = 0.0; private set
    var x = level.padX; private set
    var y = level.padY; private set
    var vx = 0.0; private set
    var vy = 0.0; private set
    var flightTime = 0.0; private set
    /** Seconds since the shot ended (for end animations). */
    var endAge = 0.0; private set
    var shots = 0; private set
    val shardTaken = BooleanArray(level.shards.size / 2)
    val shardsCollected get() = shardTaken.count { it }
    /** Stars for a finished level: 1 for arriving, +1 per shard. */
    val stars get() = if (phase == Phase.ARRIVED) 1 + shardsCollected else 0

    /** Aim in launch-direction angle (radians, screen space) and power 0..1. */
    var aimAngle = -PI / 2; private set
    var aimPower = 0.5; private set

    private val events = ArrayList<Event>()
    fun drainEvents(): List<Event> = if (events.isEmpty()) emptyList() else ArrayList(events).also { events.clear() }

    // Render interpolation between the last two ticks (smooth at 90/120/144 Hz).
    private var prevX = x
    private var prevY = y
    private var prevTime = 0.0
    val alpha get() = clock.fraction()
    val renderX get() = prevX + (x - prevX) * alpha
    val renderY get() = prevY + (y - prevY) * alpha
    val renderTime get() = prevTime + (time - prevTime) * alpha

    fun setAim(angle: Double, power: Double) {
        if (phase != Phase.AIMING) return
        aimAngle = angle
        aimPower = power.coerceIn(0.0, 1.0)
    }

    /** Slingshot input: pulling back by (dx, dy) in world units launches the opposite way. */
    fun setPull(dx: Double, dy: Double) {
        val len = hypot(dx, dy)
        if (len < 1e-4) return
        setAim(atan2(-dy, -dx), len / PULL_FULL)
    }

    fun nudgeAngle(deg: Double) = setAim(aimAngle + deg * PI / 180.0, aimPower)
    fun nudgePower(delta: Double) = setAim(aimAngle, aimPower + delta)

    fun launch() {
        if (phase != Phase.AIMING || aimPower < MIN_POWER) return
        val v = launchSpeed(aimPower)
        vx = cos(aimAngle) * v; vy = sin(aimAngle) * v
        x = level.padX; y = level.padY; prevX = x; prevY = y
        flightTime = 0.0
        shots++
        phase = Phase.FLYING
        events += Event.LAUNCH
    }

    /** Back to aiming after a failed shot (shards reset with the probe). */
    fun retry() {
        if (phase == Phase.AIMING || phase == Phase.ARRIVED) return
        phase = Phase.AIMING
        x = level.padX; y = level.padY; prevX = x; prevY = y; vx = 0.0; vy = 0.0
        endAge = 0.0
        shardTaken.fill(false)
    }

    fun update(seconds: Double) {
        clock.accumulate(seconds)
        while (clock.consume()) tick(clock.step)
    }

    private fun tick(dt: Double) {
        prevX = x; prevY = y; prevTime = time
        time += dt
        if (phase != Phase.FLYING) {
            if (phase != Phase.AIMING) endAge += dt
            return
        }
        flightTime += dt
        val h = dt / 2
        repeat(2) {
            val t = time - dt + h * (it + 1)
            accel(level, x, y, t, acc)
            vx += acc[0] * h; vy += acc[1] * h
            x += vx * h; y += vy * h
        }
        val end = outcome(level, x, y, time, flightTime)
        for (i in shardTaken.indices) {
            if (!shardTaken[i] && hypot(x - level.shards[i * 2], y - level.shards[i * 2 + 1]) < SHARD_R) {
                shardTaken[i] = true; events += Event.SHARD
            }
        }
        if (end != null) {
            phase = end; endAge = 0.0
            events += when (end) {
                Phase.ARRIVED -> Event.ARRIVE
                Phase.CAPTURED -> Event.CAPTURE
                Phase.CRASHED -> Event.CRASH
                else -> Event.LOST
            }
        }
    }

    private val acc = DoubleArray(2)

    /**
     * Fills [out] with (x, y) pairs of the path the current aim would take, one point every
     * [every] ticks, for [seconds] (planets at their real future positions). Returns point count.
     * No allocation: [out] is reused every frame.
     */
    fun preview(out: FloatArray, seconds: Double = if (assist) 3.0 else 0.9, every: Int = 3): Int {
        if (phase != Phase.AIMING) return 0
        val v = launchSpeed(aimPower)
        return trace(level, time, aimAngle, v, seconds, every, out)
    }

    companion object {
        const val PULL_FULL = 0.32
        const val MIN_POWER = 0.08
        const val HORIZON = 0.055
        const val TARGET_R = 0.06
        const val SHARD_R = 0.05
        const val PROBE_R = 0.014
        const val MAX_FLIGHT = 8.0
        private const val SOFT2 = 0.0004
        private const val STEP = 1.0 / 120.0

        fun launchSpeed(power: Double) = 0.25 + 1.05 * power.coerceIn(0.0, 1.0)

        fun accel(l: Level, x: Double, y: Double, t: Double, out: DoubleArray) {
            var ax = 0.0; var ay = 0.0
            fun pull(bx: Double, by: Double, gm: Double) {
                val dx = bx - x; val dy = by - y
                val r2 = dx * dx + dy * dy + SOFT2
                val inv = gm / (r2 * sqrt(r2))
                ax += dx * inv; ay += dy * inv
            }
            pull(l.holeX, l.holeY, l.holeGm)
            for (p in l.planets) pull(p.x(t), p.y(t), p.gm)
            out[0] = ax; out[1] = ay
        }

        /** How a flight at ([x], [y]) ends right now, or null if it continues. */
        fun outcome(l: Level, x: Double, y: Double, t: Double, flight: Double): Phase? = when {
            hypot(x - l.holeX, y - l.holeY) < HORIZON -> Phase.CAPTURED
            l.planets.any { hypot(x - it.x(t), y - it.y(t)) < it.radius + PROBE_R } -> Phase.CRASHED
            hypot(x - l.targetX, y - l.targetY) < TARGET_R -> Phase.ARRIVED
            x < -0.8 || x > 0.8 || y < -1.2 || y > 1.2 || flight > MAX_FLIGHT -> Phase.LOST
            else -> null
        }

        /** Same integrator as the game; writes points into [out]; stops at the first ending. */
        fun trace(l: Level, t0: Double, angle: Double, speed: Double, seconds: Double, every: Int, out: FloatArray): Int {
            var x = l.padX; var y = l.padY
            var vx = cos(angle) * speed; var vy = sin(angle) * speed
            val a = DoubleArray(2)
            var t = t0; var n = 0; var tick = 0
            val ticks = (seconds / STEP).toInt()
            val h = STEP / 2
            while (tick < ticks && n * 2 + 1 < out.size) {
                repeat(2) {
                    accel(l, x, y, t + h * (it + 1), a)
                    vx += a[0] * h; vy += a[1] * h
                    x += vx * h; y += vy * h
                }
                t += STEP; tick++
                if (tick % every == 0) { out[n * 2] = x.toFloat(); out[n * 2 + 1] = y.toFloat(); n++ }
                if (outcome(l, x, y, t, tick * STEP) != null) break
            }
            return n
        }

        /** Full flight simulation (for the level solver / tests). */
        fun simulate(l: Level, t0: Double, angle: Double, power: Double): Phase {
            var x = l.padX; var y = l.padY
            val sp = launchSpeed(power)
            var vx = cos(angle) * sp; var vy = sin(angle) * sp
            val a = DoubleArray(2)
            var t = t0; var flight = 0.0
            val h = STEP / 2
            while (true) {
                repeat(2) {
                    accel(l, x, y, t + h * (it + 1), a)
                    vx += a[0] * h; vy += a[1] * h
                    x += vx * h; y += vy * h
                }
                t += STEP; flight += STEP
                outcome(l, x, y, t, flight)?.let { return it }
            }
        }

        /** A winning (angle, power) for launching at level time [t0], or null (coarse search). */
        fun solve(l: Level, t0: Double = 0.0): Pair<Double, Double>? {
            for (pi in 4..40) {
                val p = pi / 40.0
                for (ai in 0 until 180) {
                    val ang = ai * 2 * PI / 180
                    if (simulate(l, t0, ang, p) == Phase.ARRIVED) return ang to p
                }
            }
            return null
        }

        private fun planet(cx: Double, cy: Double, orbit: Double, omega: Double, phase: Double, r: Double, gm: Double) =
            Body(cx, cy, orbit, omega, phase, r, gm)

        /** Hand-made levels, each verified solvable by a unit test with the same physics. */
        val LEVELS: List<Level> = listOf(
            // 1. The hole sits on the straight line: curve around it.
            Level(0.0, 0.0, 0.020, 0.28, 0.72, -0.28, -0.7, emptyList(), doubleArrayOf(-0.021, 0.193, -0.218, -0.318)),
            // 2. Same height on both sides: swing over the top of the hole.
            Level(0.0, 0.74, 0.030, -0.34, 0.68, 0.34, 0.68, emptyList(), doubleArrayOf(-0.101, 0.609, 0.141, 0.619)),
            // 3. A heavy planet blocks the lane; thread between it and the hole.
            Level(-0.12, -0.05, 0.030, 0.0, 0.75, 0.05, -0.72,
                listOf(planet(0.18, 0.0, 0.0, 0.0, 0.0, 0.07, 0.012)), doubleArrayOf(0.036, 0.188, 0.032, -0.353)),
            // 4. One planet orbits the hole: time the shot.
            Level(0.0, 0.0, 0.030, -0.3, 0.75, 0.3, -0.72,
                listOf(planet(0.0, 0.0, 0.34, 0.9, 0.0, 0.055, 0.008)), doubleArrayOf(-0.31, 0.093, -0.022, -0.464)),
            // 5. Target tucked behind the hole: use the hole's pull to come around.
            Level(0.0, -0.05, 0.035, 0.0, 0.75, 0.0, -0.6, emptyList(), doubleArrayOf(-0.07, 0.238, -0.057, -0.241)),
            // 6. Two moons in opposite directions.
            Level(0.0, 0.0, 0.028, 0.3, 0.75, -0.32, -0.74,
                listOf(planet(0.0, 0.0, 0.26, 1.1, 0.0, 0.05, 0.006), planet(0.0, 0.0, 0.48, -0.7, 2.0, 0.06, 0.009)),
                doubleArrayOf(-0.053, 0.207, -0.231, -0.335)),
            // 7. A gas giant and the hole: a double bend.
            Level(0.15, 0.25, 0.030, -0.32, 0.78, 0.3, -0.75,
                listOf(planet(-0.15, -0.3, 0.0, 0.0, 0.0, 0.09, 0.02)), doubleArrayOf(-0.11, 0.174, 0.118, -0.352)),
            // 8. The heavy core: a strong hole, a fast inner moon and a far target.
            Level(0.0, 0.0, 0.050, -0.36, 0.78, 0.36, -0.8,
                listOf(planet(0.0, 0.0, 0.22, 1.4, 1.0, 0.045, 0.006), planet(0.25, -0.45, 0.0, 0.0, 0.0, 0.06, 0.01)),
                doubleArrayOf(0.179, 0.365, 0.43, -0.286)),
        )
        val LEVEL_COUNT get() = LEVELS.size
    }
}
