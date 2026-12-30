package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectCategory.HOLIDAY
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.paintAt
import com.glyphiq.core.ringtone.Festive.rays
import com.glyphiq.core.ringtone.Festive.specks
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.render.mirrored
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lights for the festivals of the lunar calendar: Lunar New Year, Mid-Autumn and Dragon Boat.
 * Glyphiq's own drawings, from the [Festive] kit; a small matrix has its own pictures.
 */
internal object LunarFestivalEffects {

    // ------------------------------------------------------------------ Lunar New Year

    private val LANTERN = mirrored(art("""
        ......####
        ......####
        ...#######
        .####.##.#
        .##.##.#.#
        ##..##.#.#
        ##.##..#.#
        ##.##..#.#
        ##.##..#.#
        ##..##.#.#
        .##.##.#.#
        .####.##.#
        ...#######
        ......####"""))
    private val SMALL_LANTERN = mirrored(art("""
        ...###
        .#####
        ##.#.#
        ##.#.#
        ##.#.#
        .#####
        ...###"""))

    /** One big round lantern on a cord, swinging as a whole, its tassel a little behind. */
    private val lantern = festive(
        "lunar-new-year-lantern", "Red lantern", "Lunar New Year: a round lantern swings on its cord, a long tassel following, its light swelling on the beat",
        HOLIDAY, pct("swing", "Swing", 0.6f), pct("tassel", "Tassel", 0.7f, LOOK),
    ) { g, v ->
        val swing = Spring(0.0, stiffness = 0.07, damping = 0.86);
        { m ->
            swing.target = if (m.clock % 2 == 0) 1.0 else -1.0
            val at = swing.step().coerceIn(-1.3, 1.3) * v["swing"]
            canvas {
                val pic = if (g.compact) SMALL_LANTERN else LANTERN
                val top = if (g.compact) 1 else 3
                // The lower a row hangs, the further it swings.
                fun lean(y: Int) = (at * (if (g.compact) 2.0 else 5.0) * (y + 1) / size).roundToInt()
                val b = beat(m, 0.45)
                val x = lean(top + pic.size / 2)
                for (y in 0 until top) light(mid + lean(y), y, MID)
                paint(pic, mid + x - pic[0].length / 2, top, m, b)
                val foot = top + pic.size
                val long = if (g.compact) 2 + (3 * v["tassel"]).roundToInt() else 3 + (6 * v["tassel"]).roundToInt()
                for (j in 0 until long) {
                    val tx = mid + x + ((lean(foot + j) - x) * 1.5).roundToInt().coerceIn(-(j + 1) / 2, (j + 1) / 2)
                    light(tx, foot + j, b)
                    if (!g.compact) {
                        if (j == 1) rect(tx - 1, foot + j, 3, 1, 255) // the knot
                        if (j > 1) { light(tx - 2, foot + j, MID); light(tx + 2, foot + j, MID); light(tx, foot + j, MID + 60) }
                    } else if (j > 0) { light(tx - 1, foot + j, MID); light(tx + 1, foot + j, MID) }
                }
            }
        }
    }

    private val MIDDLE_LANTERN = mirrored(art("""
        ..##
        .###
        ##.#
        ##.#
        ##.#
        .###
        ..##
        ...o
        ...o"""))
    private val LITTLE_LANTERN = mirrored(art("""
        .##
        ###
        ###
        .##
        ..o"""))

    /** Lanterns strung over a street, carried past; each beat lights the next one along. */
    private val street = festive(
        "lunar-new-year-street", "Lantern street", "Lunar New Year: strings of lanterns pass overhead, a different one lighting up on every beat",
        HOLIDAY, pct("passing", "Passing by", 0.4f), toggle("second", "Second string", true, LOOK),
    ) { g, v ->
        var gone = 0.0;
        { m ->
            gone += g.s(0.05 + 0.3 * v["passing"])
            canvas {
                val pic = if (g.compact) LITTLE_LANTERN else MIDDLE_LANTERN
                val gap = if (g.compact) 7 else 11
                fun string(top: Int, way: Int, shift: Int) {
                    val move = (gone * way).roundToInt() + shift
                    // The cord sags to each lantern and rises between two.
                    for (x in 0 until size) {
                        val u = abs(wrap(x - move - gap / 2.0 + gap / 2.0, gap.toDouble()) - gap / 2.0) / (gap / 2.0) // 0 at a lantern, 1 between two
                        light(x, top - 1 - (u * (if (g.compact) 1.4 else 2.4)).roundToInt(), MID / 2 + 10)
                    }
                    for (k in -8..8) {
                        val x = move.mod(gap) + k * gap + gap / 2
                        if (x < -4 || x > size + 4) continue
                        val which = k - Math.floorDiv(move, gap)
                        val lit = which.mod(3) == m.beats.mod(3)
                        paint(pic, x - pic[0].length / 2, top, m, if (lit) lv(0.4 + 0.6 * m.pulse) else MID)
                    }
                }
                if (g.compact) { string(2, 1, 0); if (v.flag("second")) string(8, -1, 3) }
                else { string(4, 1, 0); if (v.flag("second")) string(15, -1, 5) }
            }
        }
    }

    /** The dragon's head from the side, mouth shut and open: horns swept back, a big eye, long jaws with teeth. */
    private val DRAGON = listOf(
        art("""
            #..#......
            ##.##.....
            .##.##....
            ..######..
            .########.
            ##..######
            ##..######
            ##########
            .##.#.#.#.
            ..#######."""),
        art("""
            #..#......
            ##.##...#.
            .##.######
            ..########
            .####.#.#.
            ##..#.....
            ##..##....
            ######.#.#
            .#########
            ..#######."""),
    )
    private val SMALL_DRAGON = listOf(
        art("""
            #.#..
            .###.
            ##.##
            #####
            ###.."""),
        art("""
            #.#..
            .####
            ##.##
            ###..
            .####"""),
    )

    /** A dragon dance: a long body carried in waves after the head, which snaps at the pearl on the beat. */
    private val dragon = festive(
        "lunar-new-year-dragon", "Dragon dance", "Lunar New Year: a long dragon weaves in waves after a shining pearl, its jaws opening on the beat",
        HOLIDAY, pct("weave", "Weave", 0.7f), toggle("pearl", "Pearl", true, LOOK),
    ) { g, v ->
        { m ->
            val wave = if (g.compact) 8.0 else 15.0
            val high = (if (g.compact) 3.2 else 7.0) * (0.25 + 0.75 * v["weave"])
            val neck = if (g.compact) 7 else 12
            // The wave runs back along the body, one full one in four beats.
            fun y(x: Double) = g.c + high * sin(TAU * (x - neck) / wave + PI / 2 * m.t) * min(1.0, 0.55 + 0.45 * (neck - x) / neck)
            canvas {
                val b = beat(m, 0.5)
                val thick = if (g.compact) 0.9 else 1.35
                for (py in 0 until size) for (px in 0..neck) {
                    var d = 99.0; var along = 0.0
                    var u = 0.0
                    while (u <= neck) { val dd = hypot(px - u, py - y(u)); if (dd < d) { d = dd; along = u }; u += 0.25 }
                    // The tail thins out, and every few scales the back is notched.
                    val here = thick * (0.45 + 0.55 * min(1.0, along / (neck * 0.4)))
                    if (d > here) continue
                    light(px, py, b)
                }
                // A crest of spines along its back.
                if (!g.compact) for (u in 1..neck step 3) light(u, (y(u.toDouble()) - 3).roundToInt(), b)
                val hy = y(neck.toDouble()).roundToInt()
                val open = if (m.phase < 0.4f) 1 else 0
                val head = (if (g.compact) SMALL_DRAGON else DRAGON)[open]
                val hx = neck
                val top = (hy - head.size / 2).coerceIn(if (g.compact) 1 else 3, size - head.size - (if (g.compact) 1 else 3))
                // Cleared round the head, so it stands out from the body.
                for (r in head.indices) for (c in head[r].indices) if (head[r][c] != '.') cut(hx + c, top + r - 1, 1, 3)
                paint(head, hx, top, m, b)
                if (v.flag("pearl")) {
                    val py = if (g.compact) (top + (if (open == 1) 3 else 2)) else top + 4
                    if (g.compact) light(12, 6, 255) else rect(23, py.coerceIn(9, 14), 2, 2, 255)
                }
            }
        }
    }

    private val LION = mirrored(art("""
        ............#
        ..##.......##
        .####.....###
        .#oo##..###..
        .##o######..#
        ..#########..
        ..##.....####
        .##..###..##o
        .##.##.##.##o
        .##.#...#.##o
        .##.##.##.##o
        .##..###..###
        ..##.....###.
        ...########..
        ..##########."""))
    private val LION_JAW = mirrored(art("""
        ..##########
        ...#########
        ...#.#.#.#.#
        .....#.#.#.#"""))
    private val SMALL_LION = mirrored(art("""
        .#....#
        ###..##
        #######
        ##...##
        ##.#.##
        ##...##
        #######
        .######"""))
    private val SMALL_LION_JAW = mirrored(art("""
        ..#####
        ..#.#.#
        ...#.#."""))

    /** The mask of a dancing lion from the front: horn, ears, great ringed eyes that blink, and a mouth that claps on the beat. */
    private val lion = festive(
        "lunar-new-year-lion", "Lion mask", "Lunar New Year: a festival lion's mask shakes, blinks its great eyes and claps its mouth open on the beat",
        HOLIDAY, pct("mouth", "Mouth", 0.7f, MUSIC), toggle("blink", "Blinks", true), pct("shake", "Shakes", 0.5f),
    ) { g, v ->
        { m ->
            val x = (cos(PI * m.t) * v["shake"] * (if (g.compact) 1.2 else 2.0)).roundToInt()
            canvas {
                val b = beat(m, 0.5)
                val pic = if (g.compact) SMALL_LION else LION
                val left = mid + x - pic[0].length / 2
                val top = if (g.compact) 0 else 1
                paint(pic, left, top, m, b)
                // Shut for a moment before every fourth beat.
                if (v.flag("blink") && m.clock % 4 == 3 && m.phase > 0.55f) for (s in intArrayOf(-1, 1)) {
                    if (g.compact) { rect(mid + x + s * 3 - 1, top + 3, 3, 3, b); cut(mid + x + s * 3 - 1, top + 4, 3, 1) }
                    else { rect(mid + x + s * 6 - 2, top + 6, 5, 7, b); cut(mid + x + s * 6 - 3, top + 9, 7, 1) }
                }
                val open = ((if (g.compact) 2.4 else 5.0) * v["mouth"] * m.pulse).roundToInt()
                val jaw = if (g.compact) SMALL_LION_JAW else LION_JAW
                val jy = top + pic.size + open 
                if (!g.compact && open > 1) { // teeth and tongue in the open mouth
                    for (dx in -7..7 step 2) light(mid + x + dx, top + pic.size, MID + 60)
                    rect(mid + x - 3, jy - 1, 7, 1, MID)
                }
                paint(jaw, mid + x - jaw[0].length / 2, jy, m, b)
            }
        }
    }

    /** A string of firecrackers, lit at the foot: every beat blows the lowest pair, and a fresh string drops when they are gone. */
    private val firecrackers = festive(
        "lunar-new-year-firecrackers", "Firecrackers", "Lunar New Year: a string of firecrackers goes off from the bottom up, a pair bursting on every beat",
        HOLIDAY, count("string", "Pairs", 3, 5, 5), pct("sparks", "Sparks", 0.6f),
    ) { g, v ->
        val sparks = Particles(if (g.compact) 24 else 90)
        var fallen = 0
        var hang = 0.0;
        { m ->
            val pairs = if (g.compact) v.int("string") - 1 else v.int("string")
            val step = if (g.compact) 3 else 4
            val gone = m.beats.mod(pairs) // the last pair goes off as the fresh string drops
            if (gone == 0) { if (fallen != 0) hang = -g.n * 0.8 }
            hang = min(0.0, hang * 0.86 + 0.05)
            fallen = gone
            val foot = (pairs - gone) * step + (if (g.compact) 1 else 2)
            val bang = (if (gone == 0) 0 else foot) + 1.0
            if (m.hit) for (k in 0 until ((if (g.compact) 5 else 14) + v["sparks"] * (if (g.compact) 10 else 34)).toInt()) {
                val a = TAU * hash01(k, m.beats)
                val sp = g.s(0.2 + 0.5 * hash01(m.beats, k))
                sparks.spawn(g.c, bang, cos(a) * sp, sin(a) * sp, tag = k)
            }
            sparks.step(0.055, g.s(0.02))
            canvas {
                val b = beat(m, 0.28)
                val y0 = hang.roundToInt()
                if (foot + y0 > 0) rect(mid, 0, 1, foot + y0, MID)
                for (k in 0 until pairs - gone) {
                    val y = y0 + k * step + (if (g.compact) 1 else 2)
                    for (s in intArrayOf(-1, 1)) {
                        if (g.compact) { light(mid + s, y, MID); line(mid + s * 2, y, mid + s * 3, y + 1, b); line(mid + s * 3, y, mid + s * 4, y + 1, b) }
                        else {
                            light(mid + s, y, MID)
                            for (d in 0..4) rect(mid + s * (2 + d), y + d - 1, 1, 2, if (d == 0) MID else b)
                        }
                    }
                }
                specks(sparks, 255, fat = !g.compact)
                // The bang: rays round where the pair was, gone before the next.
                if (m.beats > 0 && m.phase < 0.3f && m.pulse > 0.3f) {
                    val r = (if (g.compact) 1.5 else 3.0) + m.phase * g.s(14.0)
                    rays(g.c, bang, 8, r, r + (if (g.compact) 0.0 else 2.0), 255, turn = PI / 8)
                } else light(mid, foot + y0, 255) // the fuse
            }
        }
    }

    private val COIN = mirrored(art("""
        ...##
        .####
        .####
        ###..
        ###..
        ###..
        .####
        .####
        ...##"""))
    private val SMALL_COIN = mirrored(art("""
        .##
        ###
        ##-
        ###
        .##"""))

    /** A red envelope: on the beat a lucky coin, round with a square hole, jumps out of it and drops back. */
    private val envelope = festive(
        "lunar-new-year-envelope", "Red envelope", "Lunar New Year: a lucky coin with a square hole jumps out of a red envelope on every beat",
        HOLIDAY, pct("jump", "Coin jump", 0.8f), toggle("shine", "Shine", true, LOOK),
    ) { g, v ->
        val up = Spring(0.0, stiffness = 0.3, damping = 0.6)
        var out = 0.0;
        { m ->
            // Thrown up by the beat, then sinking slowly back until the next.
            up.target = if (m.pulse > 0.3f) 1.0 else 0.0
            out = max(up.step().coerceIn(0.0, 1.15) * v["jump"], out - 0.035 * v["jump"])
            canvas {
                val b = beat(m, 0.35)
                val coin = if (g.compact) SMALL_COIN else COIN
                val top = if (g.compact) 5 else 11
                val cy = if (g.compact) 5 - (out * 3.4).roundToInt() else 13 - (out * 9.0).roundToInt()
                if (v.flag("shine") && out > 0.6) {
                    if (g.compact) for (s in intArrayOf(-1, 1)) { light(mid + s * 4, 1, b); light(mid + s * 5, 3, b) }
                    else for (s in intArrayOf(-1, 1)) { line(12 + s * 6, 6, 12 + s * 8, 7, b); line(12 + s * 6, 3, 12 + s * 7, 2, b) }
                }
                paintAt(coin, mid, cy, m, beat(m, 0.5))
                // The envelope in front of it: an outline, its flap folded in a V, a seal where it closes.
                val w = if (g.compact) 9 else 15
                val h = if (g.compact) 7 else 12
                val x = mid - w / 2
                cut(x, top, w, h)
                rect(x, top, w, h, b, filled = false)
                if (g.compact) { for (d in 0..3) { light(x + 1 + d, top + d, b); light(x + w - 2 - d, top + d, b) } }
                else {
                    for (d in 0..6) { light(x + d, top + (d * 5) / 7 + 1, b); light(x + w - 1 - d, top + (d * 5) / 7 + 1, b) }
                    ball(3, 255, mid, top + 6)
                    rect(x + 2, top + h - 3, w - 4, 1, MID)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Mid-Autumn

    /** A mooncake from above: a scalloped edge and a pressed flower; its petals light in turn, and the beat cuts a slice to show the yolk. */
    private val mooncake = festive(
        "mid-autumn-mooncake", "Mooncake", "Mid-Autumn: a round mooncake with a scalloped edge, the flower pressed into it opening on the beat, a slice pulled out to show the yolk",
        HOLIDAY, toggle("slice", "Slice", true), count("petals", "Petals", 6, 8, 8),
    ) { g, v ->
        val pull = Spring(0.0, stiffness = 0.1, damping = 0.76);
        { m ->
            // Two beats whole, two beats cut.
            pull.target = if (v.flag("slice") && m.clock % 4 >= 2) 1.0 else 0.0
            val out = pull.step().coerceIn(0.0, 1.1)
            val n = if (g.compact) 8 else 12
            val petals = v.int("petals")
            val turn = -PI / 2 + PI / petals
            canvas {
                val b = beat(m, 0.5)
                val edge = lv(0.45 + 0.35 * m.pulse)
                fun cake(dx: Double, dy: Double): Int {
                    val d = hypot(dx, dy); val a = kotlin.math.atan2(dy, dx)
                    if (g.compact) {
                        val rim = 5.9 + 0.55 * cos(n * a)
                        if (d > rim) return 0
                        if (d > 4.2) return edge
                        if (d < 1.1) return if (d < 0.5) 255 else MID
                        // Six petals, or a ring of eight dots: never spokes on the upright and level lines, which would make a cross.
                        val ax = abs(dx).roundToInt(); val ay = abs(dy).roundToInt()
                        val lit = if (petals == 6) (ax == 0 && ay in 2..3) || (ax == 2 && ay == 1) || (ax == 3 && ay == 2) else (ax == 3 && ay == 1) || (ax == 1 && ay == 3) || (petals == 8 && ax == 2 && ay == 2)
                        return if (lit) b else 0
                    }
                    val rim = 11.6 + 0.8 * cos(n * a)
                    if (d > rim) return 0
                    if (d > 9.3) return if (d > rim - 0.9) MID else edge
                    if (d < 1.6) return 255
                    val open = 0.85 + 0.15 * m.pulse
                    val near = abs(wrap(a - turn, TAU / petals) - PI / petals) / (PI / petals) // 0 along a petal, 1 between two
                    val long = 8.0 * open * (1 - 0.42 * near * near)
                    if (d < 2.6 || d > long || near > 0.72) return 0
                    return if (near < 0.2 && d < 6) MID else b
                }
                val sliceA = -PI / 4
                val half = PI / 6
                for (y in 0 until size) for (x in 0 until size) {
                    val dx = x - g.c; val dy = y - g.c
                    val a = kotlin.math.atan2(dy, dx)
                    if (out > 0.15 && abs(a - sliceA) < half && hypot(dx, dy) > 0.5) {
                        // Inside the cut: the dark filling and the round yolk in it.
                        val yolk = hypot(dx - g.s(4.6), dy + g.s(4.6)) <= g.s(2.4)
                        light(x, y, if (yolk && out > 0.5) 255 else 0)
                    } else light(x, y, cake(dx, dy))
                }
            }
        }
    }

    /** A rabbit from the side, sitting up: long ears, a round cheek, a tuft of tail. */
    private val RABBIT = art("""
        ....##..##...
        ....##..##...
        ....##.##....
        ....##.##....
        .....####....
        ....######...
        ...###..###..
        ...###..####.
        ...#########.
        ....######...
        ..#######....
        .########....
        .#########...
        ##########...
        ##########...
        .##########..""")
    /** The rabbit's face alone, nearly as tall as the matrix; its ears stand, or one flops over. */
    private val SMALL_RABBIT = TrendKit.half("""
        ...####
        ..#####
        ..##-##
        ..##-##
        ..####-
        ..#####
        ...####""")
    private val SMALL_EARS_UP = art("""
        ....#...#....
        ...##...##...
        ...##...##...
        ...##...##...
        ...##...##...""")
    private val SMALL_EAR_DOWN = art("""
        ....#........
        ...##........
        ...##...####.
        ...##...##.#.
        ...##...##...""")

    /** The rabbit in the full moon, pounding with its pestle on every beat. */
    private val rabbit = festive(
        "mid-autumn-rabbit", "Moon rabbit", "Mid-Autumn: a rabbit in the full moon pounds its mortar on every beat",
        HOLIDAY, pct("pound", "Pounding", 0.8f), pct("moon", "Moonlight", 0.5f, LOOK),
    ) { g, v ->
        val arm = Spring(0.0, stiffness = 0.22, damping = 0.66);
        { m ->
            // Lifted between beats, down hard on each.
            arm.target = if (m.phase in 0.3f..0.85f) 1.0 else 0.0
            val lift = (arm.step().coerceIn(0.0, 1.1) * v["pound"] * 5.0).roundToInt()
            if (g.compact) canvas {
                // The ear flops on every other beat; moonlight is how bright the face stays between them.
                val b = beat(m, 0.3 + 0.6 * v["moon"])
                paint(if (m.beats % 2 == 1 && m.phase < v["pound"]) SMALL_EAR_DOWN else SMALL_EARS_UP, 0, 0, m, b)
                paint(SMALL_RABBIT, 0, 5, m, b)
            } else canvas {
                ball(size, (10 + 90 * v["moon"]).roundToInt())
                val b = beat(m, 0.6)
                // Drawn lit on the dim moon, a dark line round it.
                fun lit(rows: List<String>, x: Int, y: Int, b: Int) {
                    for (r in rows.indices) for (c in rows[r].indices) if (rows[r][c] == '#') { cut(x + c - 1, y + r, 3, 1); cut(x + c, y + r - 1, 1, 3) }
                    for (r in rows.indices) for (c in rows[r].indices) if (rows[r][c] == '#') light(x + c, y + r, b)
                }
                lit(RABBIT, 2, 4, b)
                lit(MORTAR, 15, 15, b)
                lit(List(7) { ".#." } + List(3) { "###" }, 17, 5 - lift, 255)
                // Its paws, round the pestle.
                val hold = 9 - lift
                line(11, 14, 14, hold + 1, b); line(11, 15, 14, hold + 2, b); rect(15, hold, 5, 2, b)
            }
        }
    }

    private val MORTAR = art("""
        #.....#
        #.....#
        #######
        .#####.
        ..###..
        .#####.""")
    private val SMALL_MORTAR = art("""
        #.#
        ###
        .#.""")

    private val SKY = mirrored(art("""
        ..####
        .#####
        ###.##
        ###.##
        ###.##
        ###.##
        ###.##
        .##.##
        .##.##
        .##.##
        ..####"""))
    private val SMALL_SKY = mirrored(art("""
        ..##
        .###
        ####
        ####
        .###
        .###"""))
    private val FAR_SKY = art("""
        .##.
        ####
        ####
        .##.""")

    /** Paper sky lanterns let go into the night, the fire under each glowing up through the paper on the beat. */
    private val skyLanterns = festive(
        "mid-autumn-sky-lanterns", "Sky lanterns", "Mid-Autumn: paper sky lanterns rise into the night, the flame under each one flaring on the beat",
        HOLIDAY, count("lanterns", "Lanterns", 1, 4, 3), pct("rise", "Rise", 0.4f),
    ) { g, v ->
        var up = 0.0;
        { m ->
            up += g.s(0.05 + 0.2 * v["rise"]) * (0.6 + 0.8 * m.pulse)
            canvas {
                val n = v.int("lanterns")
                // Far ones first: smaller and slower.
                for (k in n - 1 downTo 1) {
                    val h = g.n + 6.0
                    val y = (h - wrap(up * (0.75 - k * 0.12) + k * h * 0.37, h) - 4).roundToInt()
                    val x = (g.n * doubleArrayOf(0.0, 0.16, 0.84, 0.3)[k] + sin(m.t * PI / 4 + k) * g.s(0.8)).roundToInt()
                    if (g.compact) { rect(x - 1, y, 2, 2, MID); light(x - 1, y + 2, beat(m, 0.4)) }
                    else { paint(FAR_SKY, x - 2, y, m, MID); rect(x - 1, y + 3, 2, 1, beat(m, 0.4)); }
                }
                val pic = if (g.compact) SMALL_SKY else SKY
                val h = g.n + pic.size + 1.0
                val y = (h - wrap(up + h * 0.55, h) - pic.size - 2).roundToInt()
                val x = (g.c + sin(m.t * PI / 4) * g.s(2.0)).roundToInt() - pic[0].length / 2
                val glow = 0.3 + 0.7 * m.pulse
                pic.forEachIndexed { r, row ->
                    // Brightest over the flame; the fire climbs the paper on the beat.
                    val near = (r + 1.0) / pic.size
                    val lit = near > 1 - (0.25 + 0.6 * glow)
                    row.forEachIndexed { c, ch ->
                        if (ch != '#') return@forEachIndexed
                        cut(x + c, y + r)
                        light(x + c, y + r, if (lit) lv(0.35 + 0.65 * glow) else MID)
                    }
                }
                val f = y + pic.size
                val fx = x + pic[0].length / 2
                if (g.compact) { cut(fx - 2, f, 5, 1); light(fx, f + 1, 255) }
                else { cut(fx - 4, f, 9, 1); rect(fx - 1, f + 1, 3, 1, 255); light(fx, f, 255); if (m.phase < 0.4f) light(fx, f + 2, 255) }
            }
        }
    }

    // ------------------------------------------------------------------ Dragon Boat

    private val BOW = art("""
        #.#.....
        .##.#...
        ..#####.
        .##.####
        .#######
        .###....
        ..#####.""")

    /** A long boat with a dragon's head and tail: the crew dig in together on the beat, the drummer beating time. */
    private val boat = festive(
        "dragon-boat-race", "Dragon boat", "Dragon Boat: a long boat with a dragon's head surges ahead, every paddle digging in on the beat",
        HOLIDAY, count("crew", "Paddlers", 2, 4, 3), pct("waves", "Waves", 0.6f),
    ) { g, v ->
        var gone = 0.0;
        { m ->
            gone += g.s(0.12 + 0.35 * m.pulse)
            // In the water on the beat, swung forward again between.
            val reach = cos(TAU * m.phase) // 1 in the water .. -1 lifted
            canvas {
                val b = beat(m, 0.5)
                if (g.compact) {
                    rect(2, 8, 8, 1, b); rect(3, 9, 7, 1, b)
                    // Its head up at the bow, its tail curling at the stern.
                    line(10, 8, 10, 5, b); light(11, 4, b); light(11, 5, b); light(12, 5, b); light(10, 4, b); light(10, 3, b); light(11, 7, 0)
                    light(1, 7, b); light(0, 6, b); light(0, 5, b)
                    val n = v.int("crew")
                    for (k in 0 until n) {
                        val x = 8 - k * 2 - (if (n == 2) k else 0)
                        light(x, 5, 255); light(x, 6, 0); light(x, 7, MID)
                        val px = x - (if (reach > 0) 1 else 0)
                        if (reach > 0) light(px, 10, 255)
                    }
                    val water = 11
                    for (x in 0 until size) if (wrap(x + gone, 4.0) < 0.6 + 2.2 * v["waves"]) light(x, water, MID)
                    return@canvas
                }
                // The hull, long and low, sweeping up to its stern.
                for (x in 1..20) {
                    val lift = if (x < 6) (6 - x) * (6 - x) / 5 else 0
                    rect(x, 14 - lift, 1, if (x < 3) 2 else 4, b)
                    if (x in 5..18) rect(x, 15, 1, 1, 0)
                }
                // The dragon's neck and head at the bow.
                rect(19, 9, 2, 6, b); light(18, 13, b); light(18, 17, b)
                paint(BOW, 17, 4, m, b)
                val n = v.int("crew")
                val lean = if (reach > 0) 0 else 1
                for (k in 0 until n) {
                    val x = 14 - k * (if (n == 2) 6 else if (n == 3) 4 else 3)
                    rect(x + lean, 10, 2, 2, b)
                    rect(x, 13, 2, 1, b)
                    // The blade: a stroke through the water on the beat, out of it between two.
                    if (reach > 0) { line(x + 1, 18, x - 1, 20, 255); light(x, 20, 255) }
                }
                for (row in 0..1) for (x in 0 until size) {
                    val u = wrap(x + gone * (1 - row * 0.3) + row * 3, 6.0)
                    if (u < 1.0 + 3.2 * v["waves"]) light(x, 20 + row * 2, MID)
                }
            }
        }
    }

    /** The boat from above, driving up the light: crew two by two, all their paddles sweeping back together on the beat. */
    private val stroke = festive(
        "dragon-boat-stroke", "Paddle stroke", "Dragon Boat: the long boat from above, both rows of paddles sweeping back together on every beat as the water streams past",
        HOLIDAY, pct("sweep", "Sweep", 0.7f), pct("wake", "Wake", 0.6f, LOOK),
    ) { g, v ->
        var gone = 0.0;
        { m ->
            gone += g.s(0.1 + 0.5 * m.pulse)
            canvas {
                val b = beat(m, 0.5)
                // The water: dashes streaming back past the boat, each in a lane of its own.
                val lanes = if (g.compact) intArrayOf(1, 11, 3, 9) else intArrayOf(1, 23, 4, 20, 7, 17)
                for (k in 0 until (lanes.size * v["wake"]).roundToInt()) {
                    val y = wrap(gone + k * g.s(9.0), g.n + 4.0).roundToInt() - 2
                    rect(lanes[k], y, 1, if (g.compact) 2 else 4, MID / 2 + 20)
                }
                // Swung back by the beat, then forward again for the next.
                val swing = cos(TAU * m.phase) * v["sweep"]
                val rows = if (g.compact) intArrayOf(3, 6, 9) else intArrayOf(7, 11, 15, 19)
                for (y in rows) for (s in intArrayOf(-1, 1)) {
                    if (g.compact) {
                        val end = y + (swing * 1.6).roundToInt()
                        light(mid + s * 2, y, b); light(mid + s * 3, if (end == y) y else y + (if (end > y) 1 else -1), b); light(mid + s * 4, end, 255)
                    } else {
                        val end = y + (swing * 4).roundToInt()
                        line(mid + s * 4, y, mid + s * 8, end, b); rect(mid + s * 8 - (if (s < 0) 1 else 0), end, 2, 2, 255)
                    }
                }
                // The hull: slim, pointed at both ends, the crew a dot each.
                for (y in 0 until size) {
                    val u = abs(y - g.c) / g.r
                    val half = if (g.compact) (if (u < 0.75) 1 else if (u < 0.9) 0 else -1) else if (u > 0.97) -1 else (3.4 * kotlin.math.sqrt(1 - (u / 0.97) * (u / 0.97))).roundToInt()
                    for (dx in -half..half) set(mid + dx, y, if (g.compact) (if (dx == 0 && y in rows) 0 else b) else if (abs(dx) == half || half < 2) b else 0)
                }
                if (!g.compact) {
                    for (y in rows) for (s in intArrayOf(-1, 1)) light(mid + s, y, 255)
                    // The dragon's horns at the bow.
                    for (s in intArrayOf(-1, 1)) { light(mid + s * 2, 2, b); light(mid + s * 3, 1, b); light(mid + s * 3, 3, b) }
                }
            }
        }
    }

    /** Skin and barrel; r is the dark line between them, s a stud. */
    private val SMALL_DRUM = TrendKit.half("""
        ...####
        ..#####
        ...rrrr
        ..#####
        ..#s#s#
        ..#####
        ...####
        ...####""")

    /** A big barrel drum struck by two sticks in turn, the skin ringing. */
    private val drum = festive(
        "dragon-boat-drum", "Boat drum", "Dragon Boat: the drum that keeps the paddlers in time, two sticks striking it by turns on the beat",
        HOLIDAY, pct("ring", "Skin rings", 0.7f), toggle("studs", "Studs", true, LOOK),
    ) { g, v ->
        val down = Spring(0.0, stiffness = 0.3, damping = 0.62);
        { m ->
            down.target = if (m.phase < 0.18f || m.phase > 0.9f) 1.0 else 0.0
            val hit = down.step().coerceIn(0.0, 1.0)
            val turn = if ((m.t + 0.1).toInt() % 2 == 0) -1 else 1
            if (g.compact) canvas {
                val b = beat(m, 0.6)
                SMALL_DRUM.forEachIndexed { y, row -> row.forEachIndexed { x, ch -> when (ch) {
                    '#' -> light(x, 5 + y, b)
                    's' -> if (!v.flag("studs")) light(x, 5 + y, b)
                    'r' -> light(x, 5 + y, lv(0.45 * v["ring"] * m.pulse)) // the skin's edge rings after the stroke
                } } }
                // One stick is on the skin, the other raised; they change on every beat.
                for (s in intArrayOf(-1, 1)) for (k in 0..3) light(mid + s * (4 - k), k + if (s == turn) 1 else -1, 255)
            } else canvas {
                val b = beat(m, 0.45)
                val rx = 10.3
                val ry = 3.4
                val cy = 9.0
                val foot = 22
                for (y in 0 until size) for (x in 0 until size) {
                    val dx = x - g.c; val dy = y - cy
                    val d = hypot(dx / rx, dy / ry)
                    if (d <= 1) {
                        val inner = hypot(abs(dx) + 1, 0.0).let { hypot(it / rx, dy / ry) > 1 } || hypot(dx / rx, (abs(dy) + 1) / ry) > 1
                        // A ring running out over the skin from the stroke.
                        val ripple = m.phase * 1.6
                        val wide = 0.13 + 0.1 * v["ring"]
                        val ring = v["ring"] > 0.05f && m.pulse > 0.15f && abs(d - ripple) < wide
                        light(x, y, if (inner) b else if (ring) lv(0.3 + 0.7 * v["ring"] * m.pulse) else 0)
                    } else if (dy > 0 && y <= foot) {
                        // The barrel: bulging sides, drawn in below.
                        val u = (y - cy) / (foot - cy)
                        val half = rx * (1.0 + 0.1 * sin(PI * u)) - 0.22 * rx * u * u
                        val low = foot - 0.5 - (dx / rx) * (dx / rx) * ry * 0.9
                        if (abs(dx) <= half && y <= low + 0.2) {
                            val stud = v.flag("studs") && abs(y - (cy + ry * kotlin.math.sqrt(max(0.0, 1 - dx * dx / rx / rx)) + 2.2)) < 0.5 && (x - mid) % 2 == 0
                            val gap = y == (cy + ry * kotlin.math.sqrt(max(0.0, 1 - dx * dx / rx / rx)) + 0.8).roundToInt()
                            val side = abs(dx) + 1 > half || y + 1 > low + 0.2
                            light(x, y, if (stud) 255 else if (gap) 0 else if (side) b else MID / 2 + 14)
                        }
                    }
                }
                for (s in intArrayOf(-1, 1)) {
                    // The stick whose turn it is comes down; the other waits, raised.
                    val low = if (s == turn) hit else 0.0
                    val ty = (2 + low * 7).roundToInt()
                    line(mid + s * 9, (ty - 3).coerceAtLeast(3), mid + s * 4, ty, 255)
                    ball(3, 255, mid + s * 3, ty)
                }
            }
        }
    }

    /** By the calendar, from Lunar New Year to Mid-Autumn. */
    val all: List<RingtoneEffect> = listOf(
        lantern, street, dragon, lion, firecrackers, envelope,
        boat, stroke, drum,
        mooncake, rabbit, skyLanterns,
    )
}
