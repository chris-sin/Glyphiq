package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.art
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectCategory.TREND
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.specks
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The popular symbols that are things: see [TrendEffects]. */
internal object TrendThings {

    /** The melting face down to its lower edge, where its drips hang. */
    private val MELTING = TrendKit.half("""
        .........####
        .......######
        ......#######
        .....####--##
        ....#####--##
        ....#####--##
        ...######--##
        ...######--##
        ...##########
        ...##-#######
        ...##--######
        ...###---####
        ....####-----
        ....######---
        .....########
        ......#######
        ........#####""")
    private val SMALL_MELTING = TrendKit.half("""
        ....###
        ..#####
        .###-##
        .###-##
        .######
        .##-###
        .###-##
        .####--
        ..#####""")

    /** A run of melt: its first column and row, its width, its tip's column, how long it hangs at least and at most, and the beat it is on when the music starts. */
    private class Drip(val x: Int, val y: Int, val wide: Int, val tip: Int, val least: Double, val most: Double, val from: Int)
    private val DRIPS = listOf(Drip(4, 14, 3, 5, 3.0, 5.0, 1), Drip(8, 17, 3, 9, 6.0, 8.0, 2), Drip(13, 17, 3, 14, 1.0, 3.0, 0), Drip(18, 14, 3, 19, 6.0, 8.0, 3))
    private val SMALL_DRIPS = listOf(Drip(2, 9, 2, 2, 1.0, 2.0, 1), Drip(5, 9, 2, 5, 2.0, 4.0, 2), Drip(9, 9, 1, 9, 1.0, 3.0, 0))

    /** The popular dripping smiley: a round lit face with long uneven runs creeping down from its lower edge. */
    private val meltingSmile = festive(
        "trend-melting-smile", "Melting smile", "A smiley that melts with the music: its long drips creep further down on every beat, then break off and fall",
        TREND, pct("drips", "Drips", 0.7f), count("lets", "Beats per drip", 3, 8, 4),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.65)
                val face = if (g.compact) SMALL_MELTING else MELTING
                val far = 0.3 + v["drips"]
                val n = v.int("lets")
                paint(face, 0, 0, m, b)
                for (d in if (g.compact) SMALL_DRIPS else DRIPS) {
                    // It creeps down, a push on each beat; on its last one the end breaks off and falls. It never draws back up.
                    val turn = (m.clock + d.from * n / 4) % n
                    val stub = (d.least * far).roundToInt().coerceAtLeast(1)
                    val most = (d.most * far).roundToInt().coerceAtLeast(stub + 1)
                    val out = if (turn < n - 1) (turn + TrendKit.strike(m, 0.6)) / (n - 1) else 0.0
                    val long = (stub + (most - stub) * out).roundToInt()
                    if (long > 1) rect(d.x, d.y, d.wide, long - 1, b)
                    light(d.tip, d.y + long - 1, b)
                    // The drop: clear of the drip at once, then falling faster and faster.
                    if (turn == n - 1) {
                        val y = d.y + stub + 1 + (m.phase * m.phase * g.n * 0.6).roundToInt()
                        light(d.tip, y, b)
                        if (g.compact || abs(d.tip - mid) > 5) light(d.tip, y + 1, b) else rect(d.tip - 1, y + 1, 3, 2, b)
                    }
                }
            }
        }
    }

    /** A smiley painted on a wall by hand: the ring in one sweep that misses its own start, then the eyes and the mouth. */
    private val PAINT_RING = art("""
        .........#######.........
        ........##########.......
        ................####.....
        .......####.......###....
        .....#######.......###...
        ....####............###..
        ...###...............##..
        ...##................##..
        ..##..................##.
        ..##..................##.
        ..##..................##.
        ..##..................##.
        ..##..................##.
        ..##..................##.
        ..##.................##..
        ...##................##..
        ...###..............##...
        ....###...........####...
        .....#####......####.....
        .......############......
        ..........######.........""")
    private val PAINT_FACE = art("""
        .........................
        .........................
        .........................
        .........................
        .........................
        .........................
        .........................
        ........##.....##........
        .......###.....###.......
        .......###.....###.......
        .......##.......##.......
        .........................
        .........................
        ......##.........##......
        ......###.......###......
        .......###########.......
        .........#######.........""")
    /** The same sweep for a small matrix: it starts at the top and comes back inside its own start, a dark row between. Never a closed circle. */
    private val SMALL_PAINT_RING = art("""
        ....#####....
        ........###..
        ..####....##.
        .#.........#.
        .#..........#
        #...........#
        #...........#
        #...........#
        #...........#
        .#.........#.
        .##.......##.
        ...#######...
        .............""")
    private val SMALL_PAINT_FACE = art("""
        .............
        .............
        .............
        .............
        ...##...##...
        ...##...##...
        .............
        ...#.....#...
        ....#...#....
        .....###.....""")

    /** A run of wet paint: where it starts, how many LEDs wide and long, the beat after painting it starts on and the beats it takes per LED. */
    private class Run(val x: Int, val y: Int, val wide: Int, val long: Int, val from: Double, val pace: Double, val over: Float = 0f)
    private val RUNS = listOf(
        Run(7, 11, 1, 1, 0.8, 1.0), Run(17, 11, 1, 1, 5.5, 1.0),
        Run(7, 20, 1, 3, 0.4, 2.0), Run(17, 20, 1, 2, 3.0, 2.6), Run(12, 21, 2, 4, 1.0, 1.7),
    )

    /** For a small matrix, one LED each and only off the foot of the ring: from the eyes they would join the mouth. The last comes only with more runs than usual. */
    private val SMALL_RUNS = listOf(Run(4, 12, 1, 1, 0.4, 2.0), Run(7, 12, 1, 1, 3.0, 2.6), Run(8, 12, 1, 1, 1.0, 2.6, over = 0.8f))

    /** A face smeared on the wall in wet paint: stroke by stroke on the beats, then it runs. */
    private val bloodSmile = festive(
        "trend-blood-smile", "Blood smile", "A smile smeared on a wall by hand: painted stroke by stroke on the beats, then the wet paint trickles down",
        TREND, pct("runs", "Runs", 0.7f), pct("shine", "Wet shine", 0.6f, MUSIC), toggle("repaint", "Painted again", true),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 1 - 0.75 * v["shine"])
                val at = m.clock % 16 + m.phase.toDouble()
                val ring = if (g.compact) SMALL_PAINT_RING else PAINT_RING
                val face = if (g.compact) SMALL_PAINT_FACE else PAINT_FACE
                val cy = if (g.compact) 5.5 else 10.6
                val inside = if (g.compact) 2..2 else 3..4
                // Beat by beat: the ring clockwise from the top, one eye, the other, the mouth from left to right.
                val done = if (v.flag("repaint")) at else 16.0
                for ((y, row) in ring.withIndex()) for (x in row.indices) if (row[x] == '#') {
                    var turn = wrap(atan2(y - cy, x - g.c) / (2 * PI) + 1 / 3.0, 1.0)
                    if (y in inside && turn < 0.12) turn += 1 // the end of the sweep, inside its start
                    if (turn / 1.1 <= done) light(x, y, b)
                }
                for ((y, row) in face.withIndex()) for (x in row.indices) if (row[x] == '#') {
                    val from = if (y >= mid) 2.0 + x.toDouble() / size else if (x < mid) 1.0 else 1.5
                    if (from <= done) light(x, y, b)
                }
                // The paint runs, each streak at its own pace, and dries up before the next time.
                val dry = lv(b / 255.0 * (16 - at).coerceAtMost(1.0))
                for (r in if (g.compact) SMALL_RUNS else RUNS) if (v["runs"] >= r.over) {
                    val most = (r.long * v["runs"] / 0.7).roundToInt().coerceAtMost(if (r.y > mid) size else r.long)
                    val wet = at - 3 - r.from
                    val long = if (wet < 0) 0 else (wet / r.pace * v["runs"] / 0.7 + 1).toInt().coerceAtMost(most)
                    for (k in 0 until long) rect(r.x, r.y + k, if (k == 3) 1 else r.wide, 1, dry)
                }
            }
        }
    }

    private val CACTUS = art("""
        ..###..
        .#####.
        #######
        #######
        ##-#-##
        ##-#-##
        #######
        #-###-#
        ##---##
        #######
        ##+####
        ####+##
        #+#####
        ###+###
        #####+#
        ##+####
        #######""")
    private val SMALL_CACTUS = art("""
        .###.
        #####
        #-#-#
        #####
        ##-##
        #####
        #####
        #####""")

    /** A cactus in a pot that can't stand still. */
    private val cactus = festive(
        "trend-cactus", "Dancing cactus", "A cactus in a pot dances: it sways to the other side on every beat and waves its arms",
        TREND, pct("sway", "Sway", 0.7f, MUSIC), pct("arms", "Arms", 0.7f, MUSIC), toggle("flower", "Flower", true, LOOK), toggle("face", "Face", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.4)
                // It throws itself over on the beat and holds the pose.
                val over = (if (m.clock % 2 == 0) 1 else -1) * (2 * TrendKit.strike(m, 0.45) - 1)
                val lean = over * v["sway"] * if (g.compact) 1.4 else 4.6
                val art = if (g.compact) SMALL_CACTUS else CACTUS
                val top = if (g.compact) 2 else 3
                val foot = top + art.size
                val face = if (g.compact) 5 else 9
                // It bends at the foot; the head, face and all, moves as one.
                fun out(y: Int) = ((foot - maxOf(y, top + face)).toDouble() / (art.size - face) * lean).roundToInt()
                val left = mid - art[0].length / 2
                art.forEachIndexed { dy, row -> for (dx in row.indices) when (row[dx]) {
                    '#' -> light(left + dx + out(top + dy), top + dy, b)
                    '-' -> light(left + dx + out(top + dy), top + dy, if (v.flag("face")) 0 else b)
                    '+' -> light(left + dx + out(top + dy), top + dy, b / 3) // spines
                } }
                // Arms bent up at the elbow, one higher than the other, taking turns to stretch.
                for (side in listOf(-1, 1)) {
                    val lift = ((1 + over * side) / 2 * v["arms"] * if (g.compact) 1.6 else 5.0).roundToInt()
                    val y = foot - if (g.compact) (if (side < 0) 2 else 4) else if (side < 0) 5 else 7
                    val from = mid + side * (if (g.compact) 3 else 4) + out(y)
                    val long = if (g.compact) 3 else 4
                    val hand = y - (if (g.compact) 2 else 3) - lift
                    for (w in 0..if (g.compact) 0 else 1) {
                        for (k in 0 until long) light(from + side * k, y - w, b)
                        for (yy in hand..y) light(from + side * (long - 1 - w), yy, b)
                    }
                }
                if (v.flag("flower")) {
                    val fx = mid + out(top); val fy = top - 1
                    val petal = lv(0.35 + 0.65 * m.pulse)
                    light(fx, fy, petal)
                    if (!g.compact) for (dx in -1..1) { light(fx + dx, fy, petal); light(fx + dx, fy - 1, petal) }
                }
                val rim = lv(0.35 + 0.25 * m.pulse)
                for (y in foot until g.n) {
                    val half = if (y == foot) (if (g.compact) 3 else 6) else if (g.compact) 2 else 4
                    if (y == foot + 1 && !g.compact) for (dx in -6..6) set(mid + dx, y, rim) else for (dx in -half..half) set(mid + dx, y, rim)
                }
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(meltingSmile, bloodSmile, cactus)
}
