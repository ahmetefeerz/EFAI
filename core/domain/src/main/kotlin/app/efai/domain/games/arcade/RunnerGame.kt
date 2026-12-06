package app.efai.domain.games.arcade

import app.efai.domain.scene.SplitMix64
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * "Ufuk Koşusu" — a three-lane endless runner through EfAi's universe. Swipe (or buttons) to change
 * lane, jump over low barriers and gaps, slide under beams and drones, dodge walls by changing lane.
 * Energy cells, a shield and a magnet are the pickups. Every 800 m the course enters a new zone
 * (station → neon city → asteroid belt → quantum lab → event horizon) and speed rises smoothly.
 *
 * Units are metres; [dist] is how far the runner has travelled. Fixed 120 Hz ticks. The generator
 * guarantees that every obstacle row leaves at least one lane passable by some move.
 */
class RunnerGame(seed: Long) {
    enum class Kind { LOW_BARRIER, HIGH_BEAM, WALL, DRONE, GAP }
    enum class Pickup { CELL, SHIELD, MAGNET }
    enum class Zone { STATION, CITY, ASTEROIDS, LAB, HORIZON }
    enum class Event { JUMP, SLIDE, LANE, CELL, SHIELD, MAGNET, SHIELD_BREAK, CRASH, ZONE, MISSION }
    enum class MissionType { CELLS, SLIDES, JUMPS, METERS, LANES }

    class Obstacle(val z: Double, var lane: Int, val kind: Kind, val length: Double) {
        var hit = false
        /** Drones drift between two lanes. */
        val homeLane = lane
    }

    class Item(val z: Double, var lane: Int, val kind: Pickup, var height: Double = 0.6) {
        var taken = false
        var x = lane.toDouble()
    }

    class RunMission(val type: MissionType, val target: Int) { var progress = 0; var done = false }

    private val rng = SplitMix64(seed)
    private val clock = FixedStep()
    private val events = ArrayList<Event>()

    var dist = 0.0; private set
    var time = 0.0; private set
    var lane = 0; private set
    /** Smoothly animated lateral position (−1..1). */
    var laneX = 0.0; private set
    /** Height above the track (m). */
    var height = 0.0; private set
    private var vy = 0.0
    var slideLeft = 0.0; private set
    var shieldLeft = 0.0; private set
    var magnetLeft = 0.0; private set
    var over = false; private set
    var cells = 0; private set
    var jumps = 0; private set
    var slides = 0; private set
    var laneChanges = 0; private set
    var zone = Zone.STATION; private set
    var started = false; private set
    val obstacles = ArrayList<Obstacle>()
    val items = ArrayList<Item>()
    val missions: List<RunMission>
    private var nextRowZ = 40.0

    // Render interpolation between the last two fixed ticks (smooth on 90/144 Hz screens).
    private var prevDist = 0.0
    private var prevTime = 0.0
    private var prevHeight = 0.0
    private var prevLaneX = 0.0
    val alpha get() = clock.fraction()
    val rDist get() = prevDist + (dist - prevDist) * alpha
    val rTime get() = prevTime + (time - prevTime) * alpha
    val rHeight get() = prevHeight + (height - prevHeight) * alpha
    val rLaneX get() = prevLaneX + (laneX - prevLaneX) * alpha

    val speed get() = 14.0 + 18.0 * (1 - exp(-dist / 2600.0))
    val sliding get() = slideLeft > 0
    val airborne get() = height > 0.05
    val missionsDone get() = missions.count { it.done }
    val score get() = dist.toInt() + cells * 10 + missionsDone * 250

    init {
        val types = MissionType.entries.shuffledWith(rng).take(3)
        missions = types.map { t ->
            RunMission(t, when (t) {
                MissionType.CELLS -> 30 + rng.nextInt(4) * 10
                MissionType.SLIDES -> 4 + rng.nextInt(4)
                MissionType.JUMPS -> 6 + rng.nextInt(5)
                MissionType.METERS -> 500 + rng.nextInt(4) * 250
                MissionType.LANES -> 15 + rng.nextInt(3) * 5
            })
        }
        while (nextRowZ < VIEW) spawnRow()
    }

    fun start() { started = true }

    fun move(dir: Int) {
        if (over) return
        started = true
        val n = (lane + dir).coerceIn(-1, 1)
        if (n != lane) { lane = n; laneChanges++; events += Event.LANE; bump(MissionType.LANES, 1) }
    }

    fun jump() {
        if (over) return
        started = true
        if (!airborne) {
            vy = JUMP_V; slideLeft = 0.0; jumps++; events += Event.JUMP; bump(MissionType.JUMPS, 1)
        }
    }

    fun slide() {
        if (over) return
        started = true
        if (airborne) vy = -16.0 // fast drop into a slide
        if (slideLeft <= 0) { slides++; events += Event.SLIDE; bump(MissionType.SLIDES, 1) }
        slideLeft = SLIDE_TIME
    }

    fun update(seconds: Double) {
        clock.accumulate(seconds)
        while (clock.consume()) tick(clock.step)
    }

    fun drainEvents(): List<Event> = if (events.isEmpty()) emptyList() else ArrayList(events).also { events.clear() }

    private fun tick(dt: Double) {
        prevDist = dist; prevTime = time; prevHeight = height; prevLaneX = laneX
        laneX += (lane - laneX) * min(1.0, dt * 14)
        if (over || !started) { time += dt; return }
        time += dt
        val before = dist
        dist += speed * dt
        if (dist.toInt() / 50 != before.toInt() / 50) bump(MissionType.METERS, 0)
        val z = Zone.entries[(dist / ZONE_LENGTH).toInt() % Zone.entries.size]
        if (z != zone) { zone = z; events += Event.ZONE }

        if (airborne || vy > 0) {
            vy -= GRAVITY * dt
            height = max(0.0, height + vy * dt)
            if (height == 0.0) vy = 0.0
        }
        if (slideLeft > 0 && !airborne) slideLeft -= dt
        shieldLeft = max(0.0, shieldLeft - dt)
        magnetLeft = max(0.0, magnetLeft - dt)

        // Drones sway towards a neighbouring lane.
        for (o in obstacles) if (o.kind == Kind.DRONE) {
            val other = if (o.homeLane == 1) 0 else if (o.homeLane == -1) 0 else 1
            o.lane = if (((time + o.z) % 2.4) < 1.2) o.homeLane else other
        }

        // Collisions: obstacles whose span crosses the runner (at z = dist).
        for (o in obstacles) {
            if (o.hit || o.lane != lane) continue
            if (dist + 0.4 < o.z || dist - 0.4 > o.z + o.length) continue
            val clear = when (o.kind) {
                Kind.LOW_BARRIER -> height > 0.75
                Kind.GAP -> height > 0.15
                Kind.HIGH_BEAM, Kind.DRONE -> sliding && height < 0.4
                Kind.WALL -> false
            }
            if (!clear) {
                o.hit = true
                if (shieldLeft > 0) { shieldLeft = 0.0; events += Event.SHIELD_BREAK }
                else { over = true; events += Event.CRASH; return }
            }
        }
        // Pickups (the magnet pulls cells from every lane).
        for (it in items) {
            if (it.taken) continue
            if (magnetLeft > 0 && it.kind == Pickup.CELL && abs(it.z - dist) < 14) {
                it.x += (laneX - it.x) * min(1.0, dt * 10)
                it.height += (height + 0.6 - it.height) * min(1.0, dt * 10)
            }
            if (abs(it.z - dist) < 0.9 && abs(it.x - laneX) < 0.45 && abs(it.height - (height + 0.6)) < 1.1) {
                it.taken = true
                when (it.kind) {
                    Pickup.CELL -> { cells++; events += Event.CELL; bump(MissionType.CELLS, 1) }
                    Pickup.SHIELD -> { shieldLeft = 10.0; events += Event.SHIELD }
                    Pickup.MAGNET -> { magnetLeft = 8.0; events += Event.MAGNET }
                }
            }
        }
        obstacles.removeAll { it.z + it.length < dist - 6 }
        items.removeAll { it.z < dist - 6 }
        while (nextRowZ < dist + VIEW) spawnRow()
    }

    private fun bump(type: MissionType, add: Int) {
        for (m in missions) if (m.type == type && !m.done) {
            m.progress = if (type == MissionType.METERS) dist.toInt() else m.progress + add
            if (m.progress >= m.target) { m.progress = m.target; m.done = true; events += Event.MISSION }
        }
    }

    /** One row of obstacles (plus cells), always leaving a passable lane. */
    private fun spawnRow() {
        val z = nextRowZ
        val tier = min(4, (z / 500).toInt())
        val lanes = intArrayOf(-1, 0, 1)
        when (rng.nextInt(if (tier == 0) 4 else 7)) {
            0, 1 -> { // single obstacle
                val l = lanes[rng.nextInt(3)]
                obstacles += Obstacle(z, l, pick(tier), lengthOf(Kind.LOW_BARRIER))
                cellLine(z - 6, lanes.filter { it != l }[rng.nextInt(2)], 5)
            }
            2 -> { // two walls, one open lane with cells
                val open = lanes[rng.nextInt(3)]
                for (l in lanes) if (l != open) obstacles += Obstacle(z, l, Kind.WALL, 1.2)
                cellLine(z - 8, open, 6)
            }
            3 -> { // full barrier row — jump (or full beam row — slide)
                val k = if (rng.nextFloat() < 0.5) Kind.LOW_BARRIER else Kind.HIGH_BEAM
                for (l in lanes) obstacles += Obstacle(z, l, k, lengthOf(k))
                cellArc(z, lanes[rng.nextInt(3)], k == Kind.LOW_BARRIER)
            }
            4 -> { // wall + mixed, the third lane needs a move
                val wallLane = lanes[rng.nextInt(3)]
                val others = lanes.filter { it != wallLane }
                obstacles += Obstacle(z, wallLane, Kind.WALL, 1.2)
                obstacles += Obstacle(z, others[0], if (rng.nextFloat() < 0.5) Kind.LOW_BARRIER else Kind.HIGH_BEAM, 1.0)
                if (rng.nextFloat() < 0.5) obstacles += Obstacle(z, others[1], Kind.GAP, 3.0)
            }
            5 -> { // drone
                val l = lanes[rng.nextInt(3)]
                obstacles += Obstacle(z, l, Kind.DRONE, 1.0)
                cellLine(z + 3, l, 4)
            }
            else -> { // gap across two lanes
                val keep = lanes[rng.nextInt(3)]
                for (l in lanes) if (l != keep) obstacles += Obstacle(z, l, Kind.GAP, 3.5)
                cellLine(z - 4, keep, 6)
            }
        }
        if (rng.nextFloat() < 0.06) items += Item(z + 7, lanes[rng.nextInt(3)], if (rng.nextFloat() < 0.5) Pickup.SHIELD else Pickup.MAGNET, 0.8)
        nextRowZ += max(11.0, 20.0 - tier * 2.0) + rng.nextFloat() * 6
    }

    private fun pick(tier: Int): Kind = when (rng.nextInt(if (tier == 0) 2 else 4)) {
        0 -> Kind.LOW_BARRIER
        1 -> Kind.HIGH_BEAM
        2 -> Kind.WALL
        else -> Kind.GAP
    }

    private fun lengthOf(k: Kind) = when (k) { Kind.GAP -> 3.0; Kind.WALL -> 1.2; else -> 0.8 }

    private fun cellLine(z: Double, lane: Int, n: Int) { for (i in 0 until n) items += Item(z + i * 1.6, lane, Pickup.CELL) }

    private fun cellArc(z: Double, lane: Int, high: Boolean) {
        for (i in 0 until 5) {
            val t = (i - 2) / 2.0
            items += Item(z - 3 + i * 1.5, lane, Pickup.CELL, if (high) 0.6 + 1.3 * (1 - t * t) else 0.35)
        }
    }

    private fun <T> List<T>.shuffledWith(r: SplitMix64): List<T> {
        val a = toMutableList()
        for (i in a.indices.reversed()) { val j = r.nextInt(i + 1); val t = a[i]; a[i] = a[j]; a[j] = t }
        return a
    }

    companion object {
        const val VIEW = 120.0
        const val ZONE_LENGTH = 800.0
        const val GRAVITY = 30.0
        const val JUMP_V = 10.8
        const val SLIDE_TIME = 0.75
    }
}
