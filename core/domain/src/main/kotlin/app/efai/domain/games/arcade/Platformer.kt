package app.efai.domain.games.arcade

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * "Kuasar Yolu" — a side-scrolling platformer in EfAi's space setting. Tile-based levels, double
 * jump, coyote time and jump buffering, moving platforms, crumbling blocks, timed lasers, bounce pads,
 * low-gravity fields, patrol drones (stompable), shards, checkpoints and a goal portal.
 *
 * Units are tiles (1 tile = 1 unit), y grows downward. Physics runs in fixed 120 Hz ticks so it
 * behaves identically on 60/90/120 Hz screens.
 *
 * Map legend: `#` solid, `X` crumbling block, `B` bounce pad (solid), `^` spikes, `L` timed laser,
 * `~` low-gravity field, `*` shard, `C` checkpoint, `G` goal, `P` start, `M` horizontal moving
 * platform, `V` vertical moving platform, `E` patrol drone, `.` empty.
 */
class Platformer(val level: Int) {
    enum class Event { JUMP, DOUBLE_JUMP, LAND, SHARD, CHECKPOINT, BOUNCE, STOMP, DEATH, RESPAWN, GOAL, CRUMBLE }

    class Mover(val vertical: Boolean, val ox: Double, val oy: Double, val range: Double, val speed: Double) {
        var x = ox; var y = oy; var dx = 0.0; var dy = 0.0
        internal var prevX = ox; internal var prevY = oy
        val w = if (vertical) 2.0 else 2.0
        val h = 0.35
    }

    class Drone(var x: Double, val y: Double, var dir: Double) {
        var alive = true
        internal var prevX = x
        val w = 0.8
        val h = 0.6
    }

    private val rows: List<CharArray>
    val width: Int
    val height: Int
    val totalShards: Int
    val movers = ArrayList<Mover>()
    val drones = ArrayList<Drone>()
    private val collected = HashSet<Int>()
    /** Crumble block state: key = tile index, value = seconds since triggered (≥ CRUMBLE_DELAY ⇒ gone). */
    private val crumbling = HashMap<Int, Double>()
    private val clock = FixedStep()
    private val events = ArrayList<Event>()

    // Player (left/top corner of its box).
    var px = 0.0; private set
    var py = 0.0; private set
    var vx = 0.0; private set
    var vy = 0.0; private set
    var facing = 1; private set
    var grounded = false; private set
    var jumpsUsed = 0; private set
    /** > 0 while the player is "dead" and waiting to respawn. */
    var respawnIn = 0.0; private set
    var time = 0.0; private set
    var deaths = 0; private set
    var finished = false; private set
    val shards get() = collected.size
    /** Run-cycle phase for the animation (advances with horizontal travel). */
    var stride = 0.0; private set
    /** Seconds since the last landing, for squash animation. */
    var sinceLand = 1.0; private set

    private var spawnX = 0.0
    private var spawnY = 0.0
    var checkpointCol = -1; private set
    private var coyote = 0.0
    private var buffer = 0.0
    private var riding: Mover? = null

    // Input, set by the UI every frame.
    var left = false
    var right = false
    private var jumpHeld = false

    init {
        val raw = LEVELS[level.coerceIn(0, LEVEL_COUNT - 1)]
        width = raw.maxOf { it.length }
        height = raw.size
        rows = raw.map { it.padEnd(width, '.').toCharArray() }
        var shardCount = 0
        for (r in 0 until height) for (c in 0 until width) {
            when (rows[r][c]) {
                'P' -> { spawnX = c + (1 - PW) / 2; spawnY = r + 1 - PH; rows[r][c] = '.' }
                'M' -> { movers += Mover(false, c.toDouble(), r.toDouble(), 3.0, 1.6); rows[r][c] = '.' }
                'V' -> { movers += Mover(true, c.toDouble(), r.toDouble(), 3.0, 1.3); rows[r][c] = '.' }
                'E' -> { drones += Drone(c + 0.1, r + 0.4, -1.0); rows[r][c] = '.' }
                '*' -> shardCount++
            }
        }
        totalShards = shardCount
        px = spawnX; py = spawnY
    }

    fun tile(c: Int, r: Int): Char = if (r < 0 || r >= height || c < 0 || c >= width) (if (r >= height || r < 0) '.' else '#') else rows[r][c]
    fun isCollected(c: Int, r: Int) = (r * width + c) in collected
    /** 0..1 how far a crumbling block has gone (1 = gone), or 0 if intact. */
    fun crumble(c: Int, r: Int): Double = crumbling[r * width + c]?.let { min(1.0, it / CRUMBLE_DELAY) } ?: 0.0
    fun laserOn(c: Int): Boolean = ((time + c * 0.37) % LASER_PERIOD) < LASER_PERIOD * 0.5
    val stars: Int get() = 1 + (if (shards >= ceil(totalShards * 0.8)) 1 else 0) + (if (deaths <= 1) 1 else 0)
    val score: Int get() = shards * 10 + (if (finished) stars * 100 + max(0, 240 - time.toInt()) else 0)

    // Render interpolation between the last two fixed ticks (smooth on 90/144 Hz screens).
    // Declared after init so they start at the spawn point.
    private var prevPx = px
    private var prevPy = py
    private var prevTime = 0.0
    val alpha get() = clock.fraction()
    val rPx get() = prevPx + (px - prevPx) * alpha
    val rPy get() = prevPy + (py - prevPy) * alpha
    val rTime get() = prevTime + (time - prevTime) * alpha
    fun rX(m: Mover) = m.prevX + (m.x - m.prevX) * alpha
    fun rY(m: Mover) = m.prevY + (m.y - m.prevY) * alpha
    fun rX(d: Drone) = d.prevX + (d.x - d.prevX) * alpha

    fun jump(pressed: Boolean) {
        if (pressed && !jumpHeld) buffer = JUMP_BUFFER
        jumpHeld = pressed
    }

    fun update(seconds: Double) {
        clock.accumulate(seconds)
        while (clock.consume()) tick(clock.step)
    }

    fun drainEvents(): List<Event> = if (events.isEmpty()) emptyList() else ArrayList(events).also { events.clear() }

    private fun solid(c: Int, r: Int): Boolean {
        val t = tile(c, r)
        return t == '#' || t == 'B' || (t == 'X' && crumble(c, r) < 1.0)
    }

    private fun tick(dt: Double) {
        prevPx = px; prevPy = py; prevTime = time
        for (m in movers) { m.prevX = m.x; m.prevY = m.y }
        for (d in drones) d.prevX = d.x
        if (finished) return
        time += dt
        // World: crumbling blocks, movers, drones.
        val it = crumbling.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.setValue(e.value + dt)
            if (e.value > CRUMBLE_DELAY + CRUMBLE_RESPAWN) {
                val c = e.key % width; val r = e.key / width
                if (!overlaps(c.toDouble(), r.toDouble(), 1.0, 1.0)) it.remove()
            }
        }
        for (m in movers) {
            val t = time * m.speed / m.range
            val off = (1 - kotlin.math.cos(t * Math.PI)) / 2 * m.range
            val nx = if (m.vertical) m.ox else m.ox + off
            val ny = if (m.vertical) m.oy - off else m.oy
            m.dx = nx - m.x; m.dy = ny - m.y; m.x = nx; m.y = ny
        }
        for (d in drones) if (d.alive) {
            val nx = d.x + d.dir * DRONE_SPEED * dt
            val front = if (d.dir > 0) floor(nx + d.w).toInt() else floor(nx).toInt()
            val row = floor(d.y + d.h / 2).toInt()
            val floorRow = floor(d.y + d.h + 0.6).toInt()
            if (solid(front, row) || !solid(front, floorRow)) d.dir = -d.dir else d.x = nx
        }

        if (respawnIn > 0) {
            respawnIn -= dt
            if (respawnIn <= 0) {
                px = spawnX; py = spawnY; vx = 0.0; vy = 0.0; jumpsUsed = 0; riding = null
                prevPx = px; prevPy = py // teleport: no smear across the level
                events += Event.RESPAWN
            }
            return
        }

        // Ride a moving platform.
        riding?.let { px += it.dx; py += it.dy }

        // Horizontal control with acceleration (snappy on ground, a bit floatier in the air).
        val dir = (if (right) 1 else 0) - (if (left) 1 else 0)
        if (dir != 0) facing = dir
        val target = dir * RUN
        val accel = if (grounded) 70.0 else 45.0
        vx = if (abs(target - vx) <= accel * dt) target else vx + sign(target - vx) * accel * dt

        // Gravity (reduced inside low-gravity fields).
        val lowG = tile(floor(px + PW / 2).toInt(), floor(py + PH / 2).toInt()) == '~'
        vy = min(vy + GRAVITY * (if (lowG) 0.42 else 1.0) * dt, MAX_FALL)

        // Jump: buffered press + coyote time; second press in the air = double jump.
        coyote -= dt; buffer -= dt
        if (buffer > 0) {
            if (grounded || coyote > 0) {
                vy = JUMP; jumpsUsed = 1; buffer = 0.0; coyote = 0.0; grounded = false; riding = null
                events += Event.JUMP
            } else if (jumpsUsed < 2) {
                vy = DOUBLE_JUMP; jumpsUsed = 2; buffer = 0.0
                events += Event.DOUBLE_JUMP
            }
        }
        if (!jumpHeld && vy < -5.0) vy = -5.0 // variable jump height

        // Move X, resolve.
        px += vx * dt
        resolveX()
        // Move Y, resolve.
        val prevBottom = py + PH
        py += vy * dt
        val wasGrounded = grounded
        grounded = false
        resolveY()
        // One-way moving platforms.
        if (!grounded && vy >= 0) for (m in movers) {
            val top = m.y
            if (px + PW > m.x + 0.05 && px < m.x + m.w - 0.05 && prevBottom <= top + 0.05 + abs(m.dy) && py + PH >= top) {
                py = top - PH; vy = 0.0; grounded = true; riding = m; break
            }
        }
        if (!grounded) riding = null else if (riding != null && (px + PW <= riding!!.x || px >= riding!!.x + riding!!.w)) riding = null
        if (grounded) {
            if (!wasGrounded) { events += Event.LAND; sinceLand = 0.0 }
            coyote = COYOTE; jumpsUsed = 0
        }
        sinceLand += dt
        stride += abs(vx) * dt

        interact()
        if (py > height + 1.5) die()
    }

    private fun resolveX() {
        val top = floor(py + 0.01).toInt(); val bottom = floor(py + PH - 0.01).toInt()
        if (vx > 0) {
            val c = floor(px + PW).toInt()
            for (r in top..bottom) if (solid(c, r)) { px = c - PW; vx = 0.0; return }
        } else if (vx < 0) {
            val c = floor(px).toInt()
            for (r in top..bottom) if (solid(c, r)) { px = c + 1.0; vx = 0.0; return }
        }
    }

    private fun resolveY() {
        val l = floor(px + 0.01).toInt(); val rr = floor(px + PW - 0.01).toInt()
        if (vy > 0) {
            val r = floor(py + PH).toInt()
            for (c in l..rr) if (solid(c, r)) {
                py = r - PH; vy = 0.0; grounded = true
                // Standing on special blocks.
                for (cc in l..rr) when (tile(cc, r)) {
                    'B' -> { vy = BOUNCE; grounded = false; jumpsUsed = 1; events += Event.BOUNCE }
                    'X' -> { val k = r * width + cc; if (k !in crumbling) { crumbling[k] = 0.0; events += Event.CRUMBLE } }
                }
                return
            }
        } else if (vy < 0) {
            val r = floor(py).toInt()
            for (c in l..rr) if (solid(c, r)) { py = r + 1.0; vy = 0.0; return }
        }
    }

    private fun interact() {
        val c0 = floor(px).toInt(); val c1 = floor(px + PW).toInt()
        val r0 = floor(py).toInt(); val r1 = floor(py + PH).toInt()
        for (r in r0..r1) for (c in c0..c1) {
            when (tile(c, r)) {
                '*' -> { val k = r * width + c; if (k !in collected && overlaps(c + 0.2, r + 0.2, 0.6, 0.6)) { collected += k; events += Event.SHARD } }
                '^' -> if (overlaps(c + 0.15, r + 0.5, 0.7, 0.5)) { die(); return }
                'L' -> if (laserOn(c) && overlaps(c + 0.38, r.toDouble(), 0.24, 1.0)) { die(); return }
                'C' -> if (checkpointCol != c && overlaps(c + 0.3, r.toDouble(), 0.4, 1.0)) {
                    checkpointCol = c; spawnX = c + (1 - PW) / 2; spawnY = r + 1 - PH; events += Event.CHECKPOINT
                }
                'G' -> if (overlaps(c + 0.2, r.toDouble(), 0.6, 1.0)) { finished = true; events += Event.GOAL; return }
            }
        }
        for (d in drones) if (d.alive && overlaps(d.x, d.y, d.w, d.h)) {
            if (vy > 0 && py + PH - d.y < 0.35) { d.alive = false; vy = -9.0; jumpsUsed = 1; events += Event.STOMP }
            else { die(); return }
        }
    }

    private fun overlaps(x: Double, y: Double, w: Double, h: Double) = px < x + w && px + PW > x && py < y + h && py + PH > y

    private fun die() {
        if (respawnIn > 0 || finished) return
        deaths++; respawnIn = 0.7; vx = 0.0; vy = 0.0
        events += Event.DEATH
    }

    companion object {
        const val PW = 0.7
        const val PH = 0.92
        const val GRAVITY = 38.0
        const val JUMP = -13.0
        const val DOUBLE_JUMP = -11.0
        const val BOUNCE = -19.5
        const val RUN = 6.5
        const val MAX_FALL = 18.0
        const val COYOTE = 0.1
        const val JUMP_BUFFER = 0.12
        const val CRUMBLE_DELAY = 0.45
        const val CRUMBLE_RESPAWN = 3.0
        const val LASER_PERIOD = 2.4
        const val DRONE_SPEED = 2.2

        /**
         * Six hand-made levels, each introducing one mechanic and then mixing it with the earlier ones.
         * Rows are padded to the widest row; anything below the last row is a pit.
         */
        val LEVELS: List<List<String>> = listOf(
            // 1 — Kalkış: running, jumping, the double jump over a tall wall.
            listOf(
                "................................................................................",
                "................................................................................",
                "................................................................................",
                "......................................................*.*.......................",
                "....................................*.................#####.....................",
                "...............*.*.................###.......................................G..",
                "..............#####..............................#.....................#.....##.",
                "..................................................#.........*.*........#.....##.",
                "....................*.............C...............#.......#######.....#......##.",
                ".P...*..*...................*.....................#...................#......##.",
                "##############...##########...##########...##########.....######....##########..",
                "##############...##########...##########...##########.....######....##########..",
            ),
            // 2 — Dikenler ve Kırılgan Taşlar: spikes and crumbling blocks.
            listOf(
                "............................................................................................",
                "............................................................................................",
                "............................................................................................",
                "............................................................................................",
                "............................................................................................",
                "....................*..*...................................*.*..............................",
                "..................#######...........**....................#####.............................",
                "..............................*....XXXX...*...................................*...........G.",
                ".............................XXXX........XXXX............................*...XXX........####",
                ".P....*..*..^^^...................................C....^^.......^^^.....XXX......XX.....####",
                "############################....................#######################.............########",
                "############################....................#######################.............########",
            ),
            // 3 — Yörünge Raylari: horizontal and vertical moving platforms over the void.
            listOf(
                "..........................................................................................",
                "..........................................................................................",
                "..........................................................................................",
                "..........................................................................................",
                "......................................................................*.*.................",
                "....................................................................#######...............",
                "................*.*.*........**...........................................................",
                "............................####...................*.....*..............................G.",
                "......................................................................................####",
                ".P...*..*......M..........C.......M.............M.....M...........V........M......*...####",
                "############..........##########...........###...............###...............###########",
                "############..........##########...........###...............###...............###########",
            ),
            // 4 — Düşük Çekim: bounce pads and low-gravity fields.
            listOf(
                "........................................................................................",
                ".........................~~~~~~~~.............~~~~~~~~~~~~~.............................",
                ".........................~*~*~*~~.............~~~~~~~~~~~~~......**.....................",
                ".....................*...~~~~~~~~.............~~~~*~~~*~~~~.....####....................",
                ".........................~~~~~~~~.............~~~~~~~~~~~~~...........................G.",
                "...............*.........~~~~~~~~.............~~~~~~~~~~~~~.........................####",
                "..............###........~~~~~~~~.............~~~~~~~~~~~~~.........................####",
                ".........................~~~~~~~~............#~~~~~~~~~~~~~..................#......####",
                "...........................................###~~~~~~~~~~~~~..................#......####",
                ".P...*...*...........................C.....###...............................#..*...####",
                "##############.....#B#######.....######################.......#B#########.....#B########",
                "##############.....#########.....######################.......###########.....##########",
            ),
            // 5 — Lazer Koridoru: timed lasers and patrol drones (jump on them).
            listOf(
                "............................................................................................",
                "............................................................................................",
                "............................................................................................",
                "..........................................................*.*...............................",
                ".......................................................#######..............................",
                "..............L......L.................*.*.....................................L....L.......",
                "..............L......L..............########...................................L....L.....G.",
                "..............L......L.......................................*.*...............L....L....###",
                "..............L......L......................................#####..............L....L....###",
                ".P....*.......L...*..L.......E..................E...C.....E.................E..L..*.L....###",
                "##################################....##############################.....###################",
                "##################################....##############################.....###################",
            ),
            // 6 — Olay Ufku: everything together, ending at the black-hole portal.
            listOf(
                "........................................................................................................",
                "...............................................................*.*......................................",
                ".............................................................~~~~~~~~~..........................*.......",
                ".............................................................~~~~~~~~~........................XXX.......",
                "...............*.*...........................................~~~~~~~~~..................................",
                "..............XXXXX...............................C.....................................L.......L.......",
                "...........................*.*.............XXXXX####..........................**........L.......L.....G.",
                ".........................#######..........................................XXXXXXX.......L.......L....###",
                "........................................................................................L...*...L....###",
                ".P...............^^^.........E..........V...............^^^.......M...................E.L.......L....###",
                "######....############################..............B#########....................######################",
                "######....############################..............##########....................######################",
            ),
        )
        val LEVEL_COUNT = LEVELS.size
    }
}
