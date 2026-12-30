package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.t
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** An effect with one drawing, on whole LEDs, for every matrix ([WholeLeds]). */
internal fun wholeEffect(
    id: String, title: String, description: String, category: EffectCategory,
    sync: SyncDefaults, look: LookDefaults, vararg own: EffectParam, turn: Turn = Turn.STILL, draw: FieldDraw,
) = fieldEffect(id, title, description, category, sync, look, *own, small = draw, turn = turn, make = draw)

/**
 * Drawings that serve every matrix as they are: whole LEDs, dark LEDs between the parts, [MID] as the
 * one shade. Only their measures differ between a big matrix and a small one.
 */
internal object WholeLeds {
    private const val MID = 100

    // ------------------------------------------------------------------ the sun

    /** Rows above the horizon cut out of the sun, thinner and further apart going up. */
    private val STRIPES = listOf(listOf(1, 2), listOf(4), listOf(7), listOf(11))
    private val SMALL_STRIPES = listOf(listOf(1), listOf(3), listOf(5))

    /** A sun setting behind [horizon], [sunk] LEDs lower, its lower half in stripes: the [bass] fills the top one. */
    private fun MatrixCanvas.sunset(horizon: Int, sunk: Int, bass: Int, level: Int) {
        val compact = surface.compact
        if (compact) ball(9, level, cy = horizon - 3 + sunk) else ball(19, level, cy = horizon - 5 + sunk)
        cut(0, horizon, size, size - horizon)
        val stripes = if (compact) SMALL_STRIPES else STRIPES
        for (rows in stripes.take(stripes.size - bass)) for (up in rows) cut(0, horizon - up, size)
    }

    /** The striped sun over a grid rolling in: rails fanning out, a line or more passing on each beat. */
    val synthwave: FieldDraw = { g, v ->
        val compact = g.compact
        val horizon = if (compact) 8 + ((v["horizon"] - 2) * 0.4).roundToInt() else 13 + v.int("horizon")
        val depth = g.last - horizon
        val rails = if (compact) v.int("lines").coerceAtMost(5) else v.int("lines")
        val lines = if (!compact) 3 else if (v.int("lines") > 6) 2 else 1
        val dip = Spring(stiffness = 0.15, damping = 0.75)
        val sunk = Steady()
        val bass = Steady();
        { m ->
            if (m.hit) dip.kick((if (compact) 2.4 else 4.0) * v["dip"])
            canvas {
                sunset(horizon, sunk.of(dip.step()).coerceIn(0, if (compact) 1 else 2), bass.of(m.bass.toDouble()).coerceIn(0, 1), beat(m))
                for (i in 0 until rails) {
                    val k = i - (rails - 1) / 2.0
                    val from = k * if (compact) 2 else 3
                    line((mid + from).roundToInt(), horizon + 1, (mid + from + k * (depth - 1) * if (compact) 1.0 else 0.7).roundToInt(), g.last, MID)
                }
                rect(0, horizon, size, 1, beat(m))
                for (k in 0 until lines) {
                    // Slow far away, fast up close.
                    val y = horizon + (((m.phase + k.toDouble()) / lines).pow(1.5) * (depth + 1)).toInt()
                    if (y > horizon + 1) rect(0, y, size, 1, beat(m))
                }
            }
        }
    }

    /** The car from behind: '#' its body, 'o' its lights, '-' dark glass. */
    private val CAR = art("""
        .....#######.....
        ....#-------#....
        ...#---------#...
        ..#############..
        #################
        #ooooo-----ooooo#
        #ooooo-----ooooo#
        #################
        ..###.......###..""")
    private val SMALL_CAR = art("""
        ..#####..
        .#-----#.
        #########
        #oo---oo#
        #########
        .##...##.""")

    /** A low car driving into the striped sun: its tail lights flare on the beat. */
    val sunsetDrive: FieldDraw = { g, v ->
        val car = if (g.compact) SMALL_CAR else CAR
        val horizon = if (g.compact) 8 else 17
        val top = if (g.compact) 6 else 14
        val road = v.flag("road")
        val hop = Spring(stiffness = 0.2, damping = 0.7)
        val lift = Steady()
        val side = Steady()
        val bass = Steady();
        { m ->
            if (m.hit) hop.kick((if (g.compact) 1.2 else 1.8) * v["bounce"])
            canvas {
                // A small sun keeps its stripe: the car hides the others.
                sunset(horizon, 0, if (g.compact) 0 else bass.of(m.bass.toDouble()).coerceIn(0, 1), beat(m))
                if (g.compact) cut(0, horizon - 2, size) // only its ends would show beside the roof
                if (road) rect(0, horizon, size, 1, MID)
                val x0 = mid - car[0].length / 2 + side.of(v["sway"] * (if (g.compact) 1.3 else 3.0) * sin(m.frame * TAU / 300))
                val y0 = top - lift.of(hop.step()).coerceIn(0, if (g.compact) 1 else 2)
                fun each(at: (x: Int, y: Int, c: Char) -> Unit) = car.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c != '.') at(x0 + x, y0 + y, c) } }
                // Dark all round, so it stands clear of the sun.
                each { x, y, _ -> cut(x - 1, y - 1, 3, 3) }
                each { x, y, c -> light(x, y, when (c) { 'o' -> lv(0.6 + 0.4 * m.pulse); '-' -> 0; else -> MID }) }
            }
        }
    }

    // ------------------------------------------------------------------ the city

    /** Widths of the towers for each Buildings setting from 3, a dark column between two. */
    private val TOWNS = listOf(listOf(7, 9, 7), listOf(5, 7, 5, 5), listOf(5, 3, 5, 3, 5), listOf(3, 3, 5, 3, 3, 3))
    private val SMALL_TOWNS = listOf(listOf(3, 5, 3), listOf(2, 3, 3, 2), listOf(3, 3, 1, 3), listOf(1, 3, 1, 3, 1))
    /** How tall each tower is: low on the right, under the moon. */
    private val TALL = doubleArrayOf(0.7, 1.0, 0.6, 0.45, 0.55, 0.35)
    private val MOON = art("""
        ..###..
        .###...
        ###....
        ###....
        ###...#
        .#####.
        ..###..""")
    private val SMALL_MOON = art("""
        .##
        ##.
        ##.
        .##""")

    /** Dim towers under the moon; the music lights their windows, floor by floor. A train passes below. [fewest]: where the Buildings setting starts. */
    fun nightCity(fewest: Int): FieldDraw = { g, v ->
        val compact = g.compact
        val widths = (if (compact) SMALL_TOWNS else TOWNS)[(v.int("buildings") - fewest).coerceIn(0, 3)]
        val floor = g.last - (if (compact) 1 else 3) - if (v.flag("train")) 2 else 0
        val steady = List(widths.size) { Steady() }
        var train = 100.0;
        { m ->
            canvas {
                if (v.flag("moon")) if (compact) sprite(SMALL_MOON, 8, 1, 190) else sprite(MOON, 14, 2, 190)
                var x = (size - widths.sum() - widths.size + 1) / 2
                widths.forEachIndexed { b, w ->
                    val tall = (TALL[b] * if (compact) 7 else 14).roundToInt()
                    val top = floor - tall + 1
                    rect(x, top, w, tall, lv(0.3 + 0.2 * m.pulse))
                    if (TALL[b] == 1.0) rect(x + w / 2, top - 2, 1, 2, lv(0.4 + 0.6 * m.pulse))
                    val floors = tall / 2
                    val lit = steady[b].of(floors * bandAt(m.bands, b / (widths.size - 1.0)).toDouble()).coerceIn(1, floors)
                    for (k in 0 until floors) for (wx in x + (if (w > 2) 1 else 0) until x + max(1, w - 1) step 2) {
                        val on = k < lit && hash01(wx * 31 + k, m.frame / 20) >= 0.4 * m.treble
                        if (on) light(wx, floor - 1 - 2 * k, beat(m)) else cut(wx, floor - 1 - 2 * k)
                    }
                    x += w + 1
                }
                if (v.flag("train")) {
                    val long = if (compact) 3 else 5
                    if (m.hit && m.beats % 4 == 0 && train > size) train = -3.0 * (long + 1)
                    if (train <= size) train += if (compact) 0.25 else 0.5
                    for (k in 0 until 3) rect(floor(train).toInt() + k * (long + 1), floor + 2, long, if (compact) 1 else 2)
                }
            }
        }
    }

    // ------------------------------------------------------------------ fireworks

    /** A firework bursting at ([x], [y]) once its [age] reaches 0: [rays] sparks out to [reach]. */
    private class Shell(val x: Double, val y: Double, val reach: Double, val rays: Int, val turn: Double, val seed: Int, var age: Int, val lasts: Int)

    /** The sparks of [s] with their [tail]s: they shoot out, slow down, then sink and go out. */
    private fun MatrixCanvas.burst(s: Shell, tail: Double, treble: Float) {
        if (s.age < 0) return
        val out = s.reach * easeOut(s.age / (s.lasts * 0.55))
        val fade = ((s.lasts - s.age) / (s.lasts * 0.4)).coerceIn(0.0, 1.0)
        val sink = s.reach * 0.25 * (s.age.toDouble() / s.lasts).pow(3)
        val long = (tail * s.reach * (1 - s.age.toDouble() / s.lasts)).roundToInt()
        for (i in 0 until s.rays) {
            val a = s.turn + TAU * i / s.rays
            // Crackling out late in the burst, more with the treble.
            val gone = s.age > s.lasts / 2 && hash01(i + s.seed, s.age / 4) < 0.25 + 0.35 * treble
            for (k in long downTo if (gone) 1 else 0) if (out >= k) {
                light((s.x + cos(a) * (out - k)).roundToInt(), (s.y + sin(a) * (out - k) + sink).roundToInt(), lv(if (k == 0) fade else 0.45 * fade))
            }
        }
    }

    /** Fireworks whose shells [launch] adds on every hit. */
    private fun show(launch: (Grid, EffectValues, MusicPulse) -> List<Shell>): FieldDraw = { g, v ->
        val shells = ArrayList<Shell>();
        { m ->
            if (m.hit || m.frame == 0) shells += launch(g, v, m)
            shells.removeAll { ++it.age >= it.lasts }
            canvas { for (s in shells) burst(s, 0.7 * v["trail"], m.treble) }
        }
    }

    /** One big flower a beat, as wide as the matrix, with a second one inside it. */
    val chrysanthemum: FieldDraw = show { g, v, m ->
        val rays = v.int("rays").let { if (g.compact) it / 2 else it }
        val x = g.c + (hash01(m.beats, 5) - 0.5) * g.s(5.0)
        val y = g.c + (hash01(m.beats, 6) - 0.7) * g.s(4.0)
        val reach = g.r * (0.75 + 0.25 * m.energy)
        val lasts = 34
        listOfNotNull(
            Shell(x, y, reach, rays, 0.0, m.beats, 0, lasts),
            if (v.flag("inner")) Shell(x, y, reach * 0.55, rays / 2, TAU / rays / 2, m.beats + 50, 0, lasts) else null,
        )
    }

    /** Small bursts all over the sky, a few on each beat. */
    val finale: FieldDraw = show { g, v, m ->
        List(v.int("bursts")) { i ->
            val n = m.beats * 5 + i
            val a = n * 2.4 // the golden angle: never where the last one was
            val r = g.r * (0.35 + 0.35 * hash01(n, 8))
            Shell(g.c + cos(a) * r, g.c + sin(a) * r, if (g.compact) 3.0 else 5.0 + 2.5 * hash01(n, 9), if (g.compact) 8 else 12, if (g.compact) 0.0 else TAU / 24 * (n % 2), n, -2 * i, 30)
        }
    }

    // ------------------------------------------------------------------ warp

    /**
     * The whole sky rushing past, a wave of streaks on every beat: every other ray sets off on the
     * beat, fast, long and bright, the rest follow half a beat later, short and dim. [swirl] winds
     * the rays round, and they turn.
     */
    fun hyperspace(swirl: Boolean): FieldDraw = { g, v ->
        val rays = v.int("rays").let { if (g.compact) it / 2 else it } / 2 * 2
        val wind = if (swirl) 0.5 + 1.9 * v["swirl"] else 0.0
        val far = g.r + 0.6
        val jump = v["jump"]
        var turned = 0.0;
        { m ->
            if (swirl) turned += v.spinRate * (0.004 + 0.012 * m.energy + 0.03 * m.pulse * jump)
            val beat = m.t
            canvas {
                for (k in 0 until rays) {
                    val main = k % 2 == 0
                    // How far through its flight this ray's streak is; no two set off quite together.
                    val t = beat - (if (main) 0.0 else 0.5) - 0.1 * hash01(k, 3)
                    val flight = wrap(t, 1.0)
                    val n = floor(t).toInt()
                    if (!main && hash01(k, n) < 0.35) continue
                    val from = far * (0.18 + 0.2 * hash01(k, 4 + n))
                    val long = far * (0.25 + 0.7 * v["streak"]) * (if (main) 0.7 + 0.6 * jump else 0.55)
                    // Off the mark at once, then coasting out of sight.
                    val push = if (main) flight.pow(0.75 - 0.4 * jump) else flight
                    val head = from + (far + long - from) * push
                    val level = if (main) 0.35 + 0.65 * m.pulse else 0.3 + 0.2 * m.energy
                    val a = turned + TAU * k / rays
                    var r = max(from, head - long)
                    while (r <= minOf(head, far)) {
                        val at = a + wind * r / g.r
                        val along = 1 - (head - r) / long // 0 at the tail, 1 at the head
                        light((mid + cos(at) * r).roundToInt(), (mid + sin(at) * r).roundToInt(), lv(level * (0.35 + 0.65 * along)))
                        r += 0.4
                    }
                }
                // The point it all comes from flares on the beat.
                ball(if (m.pulse > 0.6f) 3 else 1, lv(0.3 + 0.7 * m.pulse))
            }
        }
    }
}
