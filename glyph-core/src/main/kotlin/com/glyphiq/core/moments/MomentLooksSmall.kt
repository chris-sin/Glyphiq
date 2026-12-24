package com.glyphiq.core.moments

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.band
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.window
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The wordless [MomentLooks] on a small matrix (13×13). A halo is always the whole edge, one LED
 * wide, with a dark ring inside it: the centrepiece [framed] by it is 7 LEDs wide. A mini one leaves
 * room for more rings, moons and dots.
 */
internal object MomentLooksSmall {
    private const val FULL = MomentFrame.EMBLEM

    // Centrepiece scales: MINI grows by one size with each tap, STILL, MID and STEADY (big) don't.
    private const val STEADY = 0.9
    private const val MID = 0.43
    /** As [MID], but a tap grows it to the big size. */
    private const val FRAMED = 0.46
    private const val MINI = 0.4
    private const val STILL = 0.35

    fun iris(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val p = t % 3200
        val open = min(window(p, 0, 1300), 1 - smooth(window(p, 2500, 3100)))
        val halo = m.flag("halo") // the iris's edge stays, wide open, as the halo; without one it opens past the matrix
        val d = min(1 + 2 * (open * 7).toInt(), if (halo) 13 else 15)
        val size = m.num("size").let { if (it < 1.05) MINI else if (it < 1.4) FRAMED else STEADY }
        // What shows through the iris, a dark ring inside its edge.
        m.framed(c, size, FULL, min(d / 2.0 - 1.6, CLEAR))
        // Closing without a halo, the edge comes up gently: a whole ring at once would be a flash.
        if (d <= 13) c.circle(d, if (halo || p < 2500) FULL else (FULL * window(p, 2500, 2750)).roundToInt())
    }

    fun breathe(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val period = (m.num("breath") * 1000).toLong()
        val b = breathe(t, period)
        val level = (70 + (FULL - 70) * b).roundToInt()
        m.framed(c, FRAMED, level)
        // The stronger the halo, the more of the breath it stays for.
        val halo = m.num("halo")
        if (halo > 0) c.circle(13, (level * ((b - 0.8 + 1.5 * halo) * 3).coerceIn(0.0, 1.0)).roundToInt())
    }

    fun heartbeat(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val period = (60_000 / m.num("bpm")).toLong()
        val p = t % period
        val beat = p.toDouble() / period
        val up = beat in 0.02..0.16 || beat in 0.27..0.41
        m.emblem(c, if (up) STEADY else MID)
        if (!m.flag("echo") || beat < 0.44) return
        // One echo, stepping out to the edge as it fades.
        val v = min((p - 0.44 * period) / 220, (period - p) / 260.0)
        c.circle(if (beat < 0.62) 11 else 13, (FULL * v.coerceIn(0.0, 1.0)).roundToInt())
    }

    fun orbiters(c: MatrixCanvas, t: Long, m: MomentFrame) {
        m.emblem(c, STILL)
        val moons = m.num("moons").toInt()
        val turns = t / 1000.0 * m.num("turn")
        for (i in 0 until moons) {
            // Every other moon on the inner orbit, the other way round.
            val outer = i % 2 == 0
            val orbit = c.path(if (outer) 13 else 9)
            val dir = if (outer) 1 else -1
            val head = orbit.indexAt(dir * turns * (if (outer) 1.0 else 1.3) + i.toDouble() / moons)
            val trail = if (!m.flag("trails")) 0 else if (outer) 3 else 2
            for (k in 0..trail) c.at(orbit, head - dir * k)
        }
    }

    fun sparkle(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val shown = m.emblem(c, STILL)
        val count = (m.num("density") / 2).roundToInt()
        val life = (m.num("twinkle") * 1000).toLong()
        // Not at the corners: a twinkle's arms would touch the centrepiece.
        val spots = c.path(11).filter { (x, y) -> abs(x - c.mid) == 5 || abs(y - c.mid) == 5 }
        for (k in 0 until count) {
            // Each has its own stretch of the circle; every life it moves to a new seeded spot there.
            val offset = (hash01(k, 7) * life).toLong()
            val cycle = ((t + offset) / life).toInt()
            val p = ((t + offset) % life).toDouble() / life
            val (x, y) = if (!shown && k == 0) c.mid to c.mid else spots[((k + 0.6 * hash01(k, cycle)) * spots.size / count).toInt() % spots.size]
            if (p !in 0.12..0.88) continue
            c.light(x, y, FULL)
            // A dot, a four-pointed twinkle, a dot.
            if (count <= 8 && p in 0.35..0.65) for ((dx, dy) in ARMS) c.light(x + dx, y + dy, FULL)
        }
    }

    fun ripple(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val rings = m.num("rings").toInt()
        val period = 900L + 420L * rings + 500
        val p = t % period
        val shown = m.emblem(c, STILL)
        // A ping in the middle, gathering again as the rings fade.
        if (!shown && (p < 350 || p > period - 450)) c.ball(if (p in 90..260) 3 else 1)
        val from = if (shown) 4.0 else 1.0
        for (k in 0 until rings) {
            val q = window(p, 150L + k * 420, 1350L + k * 420)
            if (q <= 0 || q >= 1) continue
            // Whole rings, slowing, thinning and fading as they spread.
            val r = (from + (6.4 - from) * easeOut(q)).roundToInt()
            // Round a centrepiece they start out wide, so they come up slower and stay thinner.
            val v = (FULL * min(1.0, q / (if (shown) 0.5 else 0.25)) * (1 - q).pow(1.4)).roundToInt()
            c.band(2 * r + 1, min((m.num("width") * (if (shown) 0.5 else 0.8 - 0.4 * q)).roundToInt(), r - from.toInt() + 1), v)
        }
    }

    fun glow(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val period = (m.num("glow") * 1000).toLong()
        val v = sin(PI * (t % period) / period).pow(2)
        val level = (FULL * min(1.0, v / 0.4)).roundToInt()
        c.rim(level)
        // Then the glow fills inward, each ring spreading from its four sides, as deep as leaves the middle clear.
        val inner = when (m.num("depth").roundToInt()) {
            1 -> emptyList()
            2 -> listOf((v - 0.4) / 0.9)
            3 -> listOf((v - 0.4) / 0.5)
            else -> listOf((v - 0.35) / 0.3, (v - 0.65) / 0.3)
        }
        for (y in 0 until c.size) for (x in 0 until c.size) {
            val fill = inner.getOrNull(c.surface.depth[y * c.size + x] - 1) ?: continue
            val side = abs(wrap(c.turnsAt(x, y) * 4 + 0.5, 1.0) - 0.5) * 2 // 0 in the middle of a side, 1 at a corner
            if (side < fill * 1.05) c.light(x, y, level)
        }
        val shown = m.emblem(c, STILL, max(level, 100))
        if (!shown && m.flag("core")) {
            c.ball(if (v < 0.7) 1 else if (v < 0.96 || inner.size > 1) 3 else 5, level)
            if (v >= 0.45) for ((dx, dy) in ARMS) c.light(c.mid + dx, c.mid + dy, level)
        }
    }

    fun comet(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val run = (m.num("laps") / 1.5 * 1700).toLong()
        val p = t % (run + 800)
        val q = window(p, 0, run)
        val comets = m.num("comets").toInt()
        if (q < 1) for (k in 0 until comets) c.streak(m.num("laps") * smooth(q) + k.toDouble() / comets, m.num("tail").toDouble(), (FULL * window(p, 0, 250)).roundToInt())
        m.emblem(c, MINI)
        val bloom = window(p, run - 100, run + 700)
        if (m.flag("bloom") && bloom > 0) c.circle(13, (FULL * sin(PI * bloom)).roundToInt())
    }

    fun radar(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val shown = m.emblem(c, STILL)
        val from = if (shown) 4 else 1 // clear of the centrepiece
        val beams = m.num("beams").toInt()
        val turn = t / 1600.0
        // Each beam is one solid wedge, turning in 24 steps so its edges stay clean.
        val at = (turn * 24).toInt() / 24.0
        val wide = m.num("trail") / 2 + 0.02
        for (y in 0 until c.size) for (x in 0 until c.size) {
            if (max(abs(x - c.mid), abs(y - c.mid)) < from) continue
            if ((0 until beams).any { b -> wrap(at + b.toDouble() / beams - c.turnsAt(x, y) + 1e-6, 1.0) < wide }) c.light(x, y, FULL)
        }
        if (m.flag("blips")) for (k in 0 until 4) {
            val since = wrap(turn - (k + 0.7 * hash01(k, 3)) / 4, 1.0) // turns since a beam passed
            val spots = c.path(if (shown || k % 2 == 0) 11 else 7)
            if (since in wide + 0.06..0.5) c.at(spots, spots.indexAt(turn - since))
        }
    }

    fun dots(c: MatrixCanvas, t: Long, m: MomentFrame) {
        // Counts that sit evenly on the edge's 36 LEDs.
        val count = m.num("count").let { if (it < 8) 6 else if (it < 10) 9 else if (it < 14) 12 else 18 }
        val edge = c.path(13)
        val gap = edge.size / count
        val head = (t / 1200.0 * count).toInt()
        val trail = m.num("trail").toInt()
        for (i in 0 until count) {
            val behind = (head - i).mod(count)
            c.at(edge, i * gap, if (behind <= trail) FULL else m.shade(50))
            // The one in front is longer.
            if (behind == 0 && gap > 2) for (k in listOf(-1, 1)) c.at(edge, i * gap + k)
        }
        m.emblem(c, MINI)
    }

    fun wave(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val shown = m.emblem(c, STILL, cy = 3)
        val base = if (shown) 9 else c.mid
        val waves = 0.5 + 0.5 * m.num("waves")
        val amp = m.num("height") * (if (shown) 0.6 else 0.95) * (0.35 + 0.65 * m.pulse())
        var last = base
        for (x in 0 until c.size) {
            val y = base + (amp * sin(PI * (x + 0.5) / c.size) * sin(2 * PI * waves * x / c.size - t / 300.0)).roundToInt()
            // One unbroken line: a steep step is filled in, half on each column.
            val half = (y + last) / 2
            if (x > 0) for (yy in min(last, half)..max(last, half)) if (yy != y) c.light(x - 1, yy, FULL)
            for (yy in min(y, half)..max(y, half)) if (yy != half || y == half || y == last) c.light(x, yy, FULL)
            last = y
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The centrepiece in the middle (or at row [cy]); false when there is none. */
    private fun MomentFrame.emblem(c: MatrixCanvas, scale: Double, level: Int = FULL, cy: Int = c.mid): Boolean {
        emblem?.draw(c, c.center, cy.toDouble(), scale, level) ?: return false
        return true
    }

    /** The centrepiece, only within [r] of the middle: grown or leaning, it never touches the halo. */
    private fun MomentFrame.framed(c: MatrixCanvas, scale: Double, level: Int, r: Double = CLEAR) {
        val scratch = MatrixCanvas(c.surface)
        emblem(scratch, scale, level)
        for (y in 0 until c.size) for (x in 0 until c.size) if (hypot(x - c.center, y - c.center) <= r) c.light(x, y, scratch.get(x, y))
    }

    /** A comet on the edge: a round head at [turns] and a tail [tail] turns long. */
    private fun MatrixCanvas.streak(turns: Double, tail: Double, level: Int) {
        val edge = path(13)
        val at = edge.indexAt(turns)
        val n = max(1, (tail * edge.size).roundToInt())
        for (k in 0..n) at(edge, at - k, (level * (1 - k / (n + 1.0)).pow(1.5)).roundToInt())
        val (x, y) = path(11).let { it[it.indexAt(turns)] }
        ball(3, level, x, y)
    }

    private fun MatrixCanvas.at(path: List<Pair<Int, Int>>, i: Int, level: Int = FULL) = path[i.mod(path.size)].let { (x, y) -> light(x, y, level) }

    private fun List<Pair<Int, Int>>.indexAt(turns: Double) = (wrap(turns, 1.0) * size).roundToInt() % size

    /** The LEDs of the circle [d] LEDs across, clockwise from the top. */
    private fun MatrixCanvas.path(d: Int): List<Pair<Int, Int>> = paths.getOrPut(size to d) {
        val c = MatrixCanvas(MatrixSurface(size)).apply { circle(d) }
        (0 until size * size).map { it % size to it / size }.filter { (x, y) -> c.get(x, y) > 0 }.sortedBy { (x, y) -> c.turnsAt(x, y) }
    }

    private val paths = java.util.concurrent.ConcurrentHashMap<Pair<Int, Int>, List<Pair<Int, Int>>>()

    private val ARMS = listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0)

    /** How far from the middle a centrepiece may reach inside a halo. */
    private const val CLEAR = 4.6
}
