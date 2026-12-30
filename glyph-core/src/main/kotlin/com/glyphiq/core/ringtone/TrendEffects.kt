package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.art
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectCategory.TREND
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.specks
import com.glyphiq.core.ringtone.Festive.swing
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.render.mirrored
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the popular symbols share, on top of the [Festive] kit. */
internal object TrendKit {
    /** A symmetric drawing from its left half: the last LED of each row is the middle column. */
    fun half(rows: String): List<String> = mirrored(art(rows))

    /** Stars streaming past, [dx], [dy] LEDs a frame for the nearest; the further ones are slower and dimmer. */
    class Stream(private val n: Int, private val size: Int) {
        private var gone = 0.0
        fun MatrixCanvas.stars(m: MusicPulse, dx: Double, dy: Double) {
            gone += 1 + 1.5 * m.pulse
            for (i in 0 until n) {
                val near = 0.45 + 0.55 * hash01(i, 7)
                val x = wrap(hash01(i, 5) * size + dx * near * gone, size.toDouble()).toInt()
                val y = wrap(hash01(i, 6) * size + dy * near * gone, size.toDouble()).toInt()
                light(x, y, if (near > 0.75) 170 else MID)
            }
        }
    }

    /** How far a move that starts on the beat and is over after [part] of it has come: 0..1. */
    fun strike(m: MusicPulse, part: Double) = easeOut(m.phase / part)

    /** True inside a four-pointed sparkle of radius [r]. */
    fun inSparkle(dx: Double, dy: Double, r: Double, sharp: Double) = (abs(dx) / r).pow(sharp) + (abs(dy) / r).pow(sharp) <= 1.0
}

/** Popular symbols, each Glyphiq's own drawing: this file, [TrendCreatures], [TrendThings], [SpectacleEffects] and [TRexEffect]. */
internal object TrendEffects {

    // ------------------------------------------------------------------ cats

    private val CAT_HEAD = art("""
        .##.....##.
        .###...###.
        .#########.
        ###########
        ##--###--##
        ##--###--##
        #####-#####
        .###-#-###.
        ..#######..""")
    /** Ears and two eyes: with a nose or a mouth cut out it was a pig. */
    private val SMALL_CAT_HEAD = art("""
        #.....#
        ##...##
        #######
        #-###-#
        #######
        #######
        .#####.""")

    /**
     * A cat in flight, without legs: its body bobs, its head nods after it, its tail wags, and a striped ribbon ripples
     * away behind. One bob a beat, two with "Double time".
     */
    private val cometCat = festive(
        "trend-comet-cat", "Comet cat", "A cat flies across the night sky, bobbing on every beat and trailing a wide rippling ribbon of stripes",
        TREND, count("ribbons", "Stripes", 2, 5, 5, LOOK), toggle("double", "Double time", false, MUSIC),
    ) { g, v ->
        val stream = TrendKit.Stream(12, g.n)
        // A small matrix has room for three.
        val stripes = if (g.compact) (v.int("ribbons") + 1) / 2 else v.int("ribbons")
        val rate = if (v.flag("double")) 2 else 1;
        { m ->
            canvas {
                if (g.compact) return@canvas smallComet(m, stripes, rate)
                with(stream) { stars(m, -0.3, 0.0) }
                val flight = m.t * rate
                val a = TAU * flight
                // Down on the beat, up between.
                val y = 6 - if (cos(a) < 0) 1 else 0
                val b = beat(m, 0.62)
                val coat = lv(0.36 + 0.12 * m.pulse)
                val bodyX = 6
                val bodyW = 12
                val bodyY = y + 2
                val bodyH = 9
                // The ribbon, a shade under the cat: stripes stepping up and down in a wave that runs back along it.
                val thick = 2
                val step = 2
                val top = 8 + (10 - stripes * thick) / 2
                for (px in 0..bodyX - 2) {
                    val wave = Math.floorDiv(px + (flight * 2 * step).toInt(), step).mod(2)
                    for (k in 0 until stripes) for (w in 0 until thick) set(px, top + k * thick + w + wave, if (k % 2 == 0) lv(0.45 + 0.2 * m.pulse) else 0)
                }
                // Tail, body, and the head over both with a dark line round it.
                val wag = if (sin(a) > 0) 1 else 0
                for (k in 0..3) for (e in 0..1) set(bodyX + 1 - k + (if (k == 3) wag else 0), bodyY + 1 - k + e, b)
                for (dy in 0 until bodyH) for (dx in 0 until bodyW) {
                    val edge = dy == 0 || dy == bodyH - 1 || dx == 0 || dx == bodyW - 1 || minOf(dy, bodyH - 1 - dy) + minOf(dx, bodyW - 1 - dx) == 2
                    val corner = minOf(dy, bodyH - 1 - dy) + minOf(dx, bodyW - 1 - dx) < 2
                    if (!corner) set(bodyX + dx, bodyY + dy, if (edge) b else coat)
                }
                for ((dx, dy) in SPECKLES) set(bodyX + dx, bodyY + dy, b)
                val head = CAT_HEAD
                val hx = 13
                // It nods a little after the body.
                val hy = 7 - if (cos(a - 0.9) < 0) 1 else 0
                for (dy in 0 until head.size) for (dx in -1..head[0].length) set(hx + dx, hy + dy, 0)
                for (dx in 1..head[0].length - 2) { set(hx + dx, hy + head.size, 0); set(hx + dx, hy - 1, 0) }
                paint(head, hx, hy, m, b)
            }
        }
    }

    /** On a small matrix the cat is its face, before straight stripes that are always whole; light runs back along them. */
    private fun MatrixCanvas.smallComet(m: MusicPulse, stripes: Int, rate: Int) {
        val b = beat(m, 0.7)
        val run = (m.t * rate * 4).toInt().mod(4)
        for (k in 0 until stripes) for (x in 0..3) light(x, mid - (stripes - 1) + 2 * k, if (3 - x == run) b else b * 6 / 10)
        paint(SMALL_CAT_HEAD, 5, 3 - if (cos(TAU * m.t * rate) < 0) 1 else 0, m, b)
    }
    private val SPECKLES = listOf(2 to 2, 4 to 5, 2 to 6)

    // ------------------------------------------------------------------ skull

    private val SKULL = TrendKit.half("""
        ....#####
        ..#######
        .########
        #########
        #########
        #########
        ##---####
        #-----###
        #-----###
        #-----##-
        ##---##--
        .######--
        ..#######
        ...######
        ...#-##-#""")
    private val JAW = TrendKit.half("""
        ...#-##-#
        ..#######
        ..#######
        ...######
        ....#####""")
    private val SMALL_SKULL = TrendKit.half("""
        ...###
        .#####
        ######
        ######
        #---##
        #---##
        ##--#-
        .####-
        ..####""")
    private val SMALL_JAW = TrendKit.half("""
        ..#-#-
        ...###""")

    /** A skull that laughs: its jaw drops on the beat, on hinges either side of the teeth. */
    private val skull = festive(
        "trend-skull", "Laughing skull", "A skull that cracks up at the music: its jaw drops on every beat and its eyes light up",
        TREND, pct("jaw", "Jaw drop", 0.9f, MUSIC), choice("eyes", "Eyes", listOf("Dark", "Glow", "Hearts"), 1), pct("nod", "Nodding", 0.4f, MUSIC),
    ) { g, v ->
        val top = if (g.compact) SMALL_SKULL else SKULL
        val jaw = if (g.compact) SMALL_JAW else JAW;
        { m ->
            canvas {
                val b = beat(m, 0.55)
                // The head goes back as the jaw drops.
                val nod = (m.pulse * v["nod"] * if (g.compact) 1.5 else 1.8).roundToInt()
                val open = (m.pulse * v["jaw"] * if (g.compact) 2.2 else 4.0).roundToInt()
                val x = mid - top[0].length / 2
                val y = (if (g.compact) 1 else 2) - nod
                val low = y + top.size + open
                for (side in listOf(-1, 1)) for (hy in y + top.size - 2..low) if (open > 0) light(mid + side * if (g.compact) 3 else 6, hy, b)
                paint(jaw, x, low, m, b)
                paint(top, x, y, m, b)
                val eye = lv(m.pulse * 1.1)
                if (eye > if (g.compact) 140 else 20) for (side in listOf(-1, 1)) {
                    val ex = mid + side * if (g.compact) 3 else 5
                    val ey = y + if (g.compact) 5 else 8
                    when (v.int("eyes")) {
                        1 -> if (g.compact) light(ex, ey, eye) else for (dy in -1..1) for (dx in -1..1) if (dx == 0 || dy == 0) light(ex + dx, ey + dy, eye)
                        2 -> if (g.compact) { for (dy in -1..0) for (dx in 0..1) light(ex + side * dx, ey + dy, eye); light(ex, ey + 1, eye) } else {
                            for (dx in listOf(-1, 1)) light(ex + dx, ey - 1, eye)
                            for (dx in -2..2) light(ex + dx, ey, eye)
                            for (dx in -1..1) light(ex + dx, ey + 1, eye)
                            light(ex, ey + 2, eye)
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ the sky

    private val ROCKET = TrendKit.half("""
        ......#
        .....##
        .....##
        ....###
        ....###
        ...####
        ...##--
        ...#-oo
        ...#-oo
        ...##--
        ...####
        ..o####
        .oo####
        ooo####
        ooo####
        oo.####
        o...ooo""")
    private val SMALL_ROCKET = TrendKit.half("""
        ...#
        ..##
        .###
        .##-
        .###
        .###
        o###
        oo##
        o..o""")

    /** A rocket on its way up, dead straight: the stars rush down past it and the bass is in its engine. */
    private val rocket = festive(
        "trend-rocket", "Rocket", "A rocket climbs straight up through the stars, its engine roaring on every beat",
        TREND, pct("flame", "Engine flame", 0.8f, MUSIC), pct("stars", "Stars", 0.6f, LOOK), pct("climb", "Surges up", 0.6f, MUSIC),
    ) { g, v ->
        val art = if (g.compact) SMALL_ROCKET else ROCKET
        val n = (v["stars"] * if (g.compact) 8 else 18).roundToInt()
        var gone = 0.0;
        { m ->
            gone += g.s(0.22) * (1 + 2.2 * m.pulse)
            canvas {
                // Stars to either side, drawn out into streaks as it surges.
                for (i in 0 until n) {
                    val near = 0.5 + 0.5 * hash01(i, 7)
                    val x = (hash01(i, 5) * g.n).toInt(); val y = wrap(hash01(i, 6) * g.n + near * gone, g.n + 4.0).toInt()
                    for (l in 0..(m.pulse * near * g.s(3.4)).roundToInt()) if (abs(x - mid) > if (g.compact) 3 else 5) light(x, y - l, if (l == 0) 170 else MID)
                }
                val lift = (m.pulse * v["climb"] * if (g.compact) 1.2 else 2.4).roundToInt()
                val x = mid - art[0].length / 2
                val y = (if (g.compact) 1 else 3) - lift
                art.forEachIndexed { dy, row -> for (dx in row.indices) if (row[dx] != '.') for (e in -1..1) set(x + dx + e, y + dy, 0) }
                paint(art, x, y, m, beat(m, 0.65))
                // The flame, solid from the nozzle to a flickering point, white hot inside.
                val foot = y + art.size
                val long = (if (g.compact) 2.0 else 3.5) + v["flame"] * (0.35 + 0.65 * m.pulse) * (if (g.compact) 2.5 else 6.5) + 0.5 * sin(m.frame * 0.7)
                val wide = if (g.compact) 1.4 else 2.6
                for (k in 0 until long.roundToInt()) {
                    val u = k / long
                    val half = wide * (1 - u * u) * if (k == 0 && !g.compact) 0.75 else 1.0
                    for (dx in -3..3) if (abs(dx) <= half) set(mid + dx, foot + k, if (abs(dx) <= half - 1.2 || g.compact && dx == 0) 255 else lv(0.42 + 0.3 * m.pulse))
                }
            }
        }
    }

    private val SAUCER = TrendKit.half("""
        ..........###
        ........##ooo
        .......#ooooo
        .......#ooooo
        .......#ooooo
        ....#########
        ..###########
        #############
        .############
        ....#########
        .......######""")
    /** Solid: its outline alone says what it is. */
    private val SMALL_SAUCER = TrendKit.half("""
        .....##
        .....##
        ..#####
        #######
        ..#####""")
    /** Its lamps under the hull: across from the middle, and down from its top. */
    private val LAMPS = listOf(-10 to 9, -7 to 11, 0 to 12, 7 to 11, 10 to 9)

    /** A flying saucer, and nothing else: it hovers, rocks from side to side, and the lamps under it light in turn. */
    private val ufo = festive(
        "trend-ufo", "Flying saucer", "A flying saucer hovers and rocks from side to side, the lamps under it lighting in turn, one on every beat",
        TREND, choice("lamps", "Lamps", listOf("Run round", "All together"), 0, MUSIC), pct("rock", "Rocks", 0.6f, MUSIC), pct("hover", "Hovers", 0.6f),
    ) { g, v ->
        { m ->
            if (g.compact) canvas {
                // Level, one stiff shape: it hovers, and rocks by the light moving from its one side to the other.
                val y = 4 + (sin(m.t * PI / 2) * v["hover"] * 2).roundToInt()
                val b = beat(m, 0.6)
                val tilt = swing(m) * v["rock"]
                paint(SMALL_SAUCER, 0, y, m, b)
                for (dy in SMALL_SAUCER.indices) for (x in 0 until size) if (get(x, y + dy) > 0) set(x, y + dy, (b * (1 - 0.35 * maxOf(0.0, tilt * (x - mid) / mid))).roundToInt())
                // The lamps are brighter LEDs of the hull.
                listOf(2, mid, 10).forEachIndexed { k, x -> if (v.int("lamps") == 1 || m.clock % 3 == k) light(x, y + 3, 255) }
            } else canvas {
                val b = beat(m, 0.5)
                val glass = lv(0.24 + 0.3 * m.pulse)
                val tilt = swing(m) * v["rock"]
                val y = mid - SAUCER.size / 2 + (sin(m.t * PI / 2) * v["hover"] * 2.6).roundToInt()
                // Rocking: each column a little higher or lower than the one before.
                fun drop(dx: Int) = (tilt * dx / mid * 2.6).roundToInt()
                SAUCER.forEachIndexed { dy, row -> for (k in row.indices) if (row[k] != '.') light(k, y + dy + drop(k - mid), if (row[k] == '#') b else glass) }
                val lamps = LAMPS
                lamps.forEachIndexed { k, (dx, dy) ->
                    val lit = v.int("lamps") == 1 || m.clock % lamps.size == k
                    val lamp = if (lit) lv(0.35 + 0.65 * m.pulse) else 60
                    for (w in 0..1) for (h in 0..1) light(mid + dx + w - if (dx > 0) 1 else 0, y + dy + h + drop(dx), lamp)
                }
            }
        }
    }

    private val ALIEN = listOf("""
        ..#......
        ...#.....
        ...#.####
        ..#######
        .########
        .##--####
        ###---###
        ###--####
        #########
        .####-#-#
        ..#######
        ..##..##.
        .##..##..
        ##...#...""", """
        #........
        .##......
        ...#.####
        ..#######
        .########
        .##--####
        ###---###
        ###--####
        #########
        .###-#-#-
        ..#######
        ..##..##.
        ..##...##
        ...#....#""").map { TrendKit.half(it) }
    private val SMALL_ALIEN = listOf("""
        .#...
        ..###
        .####
        #--##
        #-###
        #####
        .#.##
        #..#.""", """
        #....
        .####
        .####
        #--##
        #-###
        #####
        .##.#
        ..#..""").map { TrendKit.half(it) }

    /** A blocky visitor marching a step a beat. */
    private val alien = festive(
        "trend-alien", "Pixel alien", "An alien from an arcade that never was marches from side to side, a step on every beat",
        TREND, count("steps", "Steps each way", 0, 3, 2), toggle("shots", "Shots", true, MUSIC),
    ) { g, v ->
        val steps = v.int("steps");
        { m ->
            canvas {
                val art = (if (g.compact) SMALL_ALIEN else ALIEN)[m.clock % 2]
                val period = (steps * 4).coerceAtLeast(1)
                val k = m.clock % period
                val walk = if (steps == 0) 0 else if (k <= steps) k else if (k <= 3 * steps) 2 * steps - k else k - 4 * steps
                val x = mid - art[0].length / 2 + walk
                val y = if (g.compact) (if (v.flag("shots")) 1 else 3) else if (v.flag("shots")) 3 else 5
                paint(art, x, y, m, beat(m, 0.55))
                if (v.flag("shots")) {
                    // Two bolts drop from its feet on the beat and are gone by the next.
                    val from = y + art.size
                    val fall = (m.phase * g.s(16.0)).toInt()
                    for (side in listOf(-1, 1)) for (l in 0 until if (g.compact) 2 else 4)
                        light(mid + walk + side * if (g.compact) 3 else 5, from + fall - l, if (from + fall - l >= from) 230 else 0)
                }
            }
        }
    }

    /** Sparkles for a small matrix: a little one shut and open, a big one shut and open. */
    private val SPARKS = listOf("""
        ..#..
        .###.
        #####
        .###.
        ..#..""", """
        ...#...
        ...#...
        ..###..
        #######
        ..###..
        ...#...
        ...#...""", """
        ....#....
        ....#....
        ...###...
        ..#####..
        #########
        ..#####..
        ...###...
        ....#....
        ....#....""", """
        .....#.....
        .....#.....
        ....###....
        ....###....
        ..#######..
        ###########
        ..#######..
        ....###....
        ....###....
        .....#.....
        .....#.....""").map { art(it) }

    /** Three sparkles that bloom in turn. */
    private val sparkles = festive(
        "trend-sparkles", "Sparkles", "Three sparkles that open wide in turn, one on every beat",
        TREND, choice("order", "Who shines", listOf("In turn", "All together"), 0, MUSIC), pct("bloom", "Bloom", 0.7f, MUSIC), toggle("dust", "Glitter dust", true, LOOK),
    ) { g, v ->
        // Middle x and y of each.
        val at = if (g.compact) listOf(4 to 7, 9 to 3, 9 to 10) else listOf(9 to 13, 19 to 6, 18 to 20);
        { m ->
            canvas {
                at.forEachIndexed { i, (cx, cy) ->
                    val on = v.int("order") == 1 || m.clock % 3 == i
                    val up = if (on) m.pulse.toDouble() else 0.0
                    val open = up * v["bloom"]
                    val b = lv(0.42 + 0.58 * up)
                    if (g.compact) icon(SPARKS[(if (i == 0) 2 else 0) + if (open > 0.25) 1 else 0], cx, cy, b)
                    else {
                        val r = if (i == 0) 7 + 3.5 * open else 4 + 2.5 * open
                        for (y in 0 until g.n) for (x in 0 until g.n) if (TrendKit.inSparkle((x - cx).toDouble(), (y - cy).toDouble(), r, if (i == 0) 0.62 else 0.74)) light(x, y, b)
                    }
                }
                if (v.flag("dust")) for (k in 0 until if (g.compact) 5 else 14) {
                    // Each grain swells and fades once in four beats, then lights somewhere else.
                    val life = m.t / 4 + hash01(k, 1)
                    val round = life.toInt()
                    val x = (hash01(k, round) * g.n).toInt(); val y = (hash01(round, k + 40) * g.n).toInt()
                    light(x, y, lv(0.45 * sin(PI * (life - round))))
                }
            }
        }
    }

    /**
     * Fire with several tongues, [half] LEDs to each side of the middle and [tall] high from [foot] up:
     * every tongue ends in a point and sways by itself.
     */
    private fun MatrixCanvas.blaze(m: MusicPulse, foot: Int, half: Double, tall: Double, tongues: Int, b: Int) {
        val c = center
        for (x in 0 until size) {
            val off = (x - c) / half
            if (abs(off) > 1) continue
            var top = 0.0
            for (k in 0 until tongues) {
                val at = if (tongues == 1) 0.0 else -0.62 + 1.24 * k / (tongues - 1)
                val high = (1 - 0.75 * abs(at)) * (1 + 0.12 * sin(m.frame * 0.11 + k * 2.1))
                val sway = 0.10 * sin(m.frame * 0.07 + k * 1.7)
                val wide = if (abs(at) < 0.1) (if (size < 21) 0.85 else 0.66) else 0.46
                top = maxOf(top, high * (1 - abs(off - at - sway) / wide).coerceAtLeast(0.0).pow(0.75))
            }
            // Round below, so it sits in the circle like a flame and not like grass.
            val low = (1 - kotlin.math.sqrt((1 - off * off).coerceAtLeast(0.0))) * half * 1.05
            for (y in (foot - tall * maxOf(top, 0.14)).roundToInt()..(foot - low).roundToInt()) light(x, y, b)
        }
    }

    /** A flame for a small matrix: its second and fourth rows only when it leaps, 'a' to 'd' the side tongues in the order they join. */
    private val SMALL_FIRE = art("""
        .....#...
        ....##...
        ....###..
        ....###..
        .c.####..
        .a.####.d
        .a#####.b
        .######bb
        ####o####
        ###ooo###
        ###ooo###
        .##ooo##.
        ..#####..""")

    /** One big flame. */
    private val fire = festive(
        "trend-fire", "On fire", "A big flame that leaps up on every beat, sparks flying off its tip",
        TREND, pct("leap", "Leap", 0.7f, MUSIC), pct("sparks", "Sparks", 0.6f, LOOK), count("tongues", "Tongues", 1, 5, 3),
    ) { g, v ->
        val sparks = Particles(if (g.compact) 8 else 26)
        val tongues = v.int("tongues");
        { m ->
            if (hash01(m.frame, 9) < v["sparks"] * (0.06 + 0.4 * m.pulse) * (if (g.compact) 0.5 else 1.0))
                sparks.spawn(g.c + (hash01(m.frame, 2) - 0.5) * g.s(9.0), g.s(12.0), (hash01(m.frame, 3) - 0.5) * g.s(0.12), -g.s(0.2 + 0.12 * hash01(m.frame, 4)))
            sparks.step(0.022)
            canvas {
                val up = m.pulse * v["leap"]
                if (g.compact) {
                    // Whole pictures here: its tip licks over to the other side twice a beat, and it grows on the beat.
                    specks(sparks, 170)
                    val b = beat(m, 0.5)
                    val flip = (m.t * 2).toInt() % 2 == 1
                    val rows = SMALL_FIRE.filterIndexed { i, _ -> i != 1 && i != 3 || up > if (i == 1) 0.45 else 0.2 }
                        .map { row -> row.map { c -> if (c in 'a'..'d') (if (c - 'a' + 2 <= tongues) '#' else '.') else c }.joinToString("") }
                    paint(rows, 2, g.n - rows.size, m, b, flip = flip)
                    return@canvas
                }
                val foot = g.n - if (g.compact) 2 else 3
                specks(sparks, 200)
                blaze(m, foot, if (g.compact) 4.7 else 9.6, g.s(16.5 + 5.5 * up), tongues, lv(0.3 + 0.25 * m.pulse))
                blaze(m, foot, g.s(6.2), g.s(8.0 + 5.0 * up), tongues, beat(m, 0.75))
            }
        }
    }

    /** One LED of a strike: [along] says when the leader gets there (0 at the sky, 1 at the ground). */
    private class Spark(val x: Int, val y: Int, val along: Double, val main: Boolean)

    /** A strike of its own for every beat: a jagged way down, turning sharply from side to side, with forks off it. */
    private fun strike(seed: Int, n: Int, forks: Int): List<Spark> {
        val out = ArrayList<Spark>()
        fun way(x0: Double, y0: Double, x1: Double, y1: Double, rough: Double, salt: Int): List<Pair<Double, Double>> {
            // Straight runs that turn sharply to the other side each time: no curve anywhere.
            val long = kotlin.math.hypot(x1 - x0, y1 - y0)
            val runs = (long / if (n < 21) 2.9 else 3.7).roundToInt().coerceAtLeast(2)
            val first = if (hash01(seed + salt, 90) < 0.5) 0 else 1
            return (0..runs).map { k ->
                val u = if (k == 0 || k == runs) k / runs.toDouble() else (k + 0.6 * (hash01(seed + salt, 50 + k) - 0.5)) / runs
                val off = if (k == 0 || k == runs) 0.0 else (if ((k + first) % 2 == 0) 1 else -1) * (0.55 + 0.45 * hash01(seed + salt, k)) * rough
                x0 + (x1 - x0) * u - (y1 - y0) / long * off to y0 + (y1 - y0) * u + (x1 - x0) / long * off
            }
        }
        fun lay(pts: List<Pair<Double, Double>>, from: Double, to: Double, main: Boolean) = pts.zipWithNext().forEachIndexed { i, (a, b) ->
            val steps = maxOf(abs(b.first - a.first), abs(b.second - a.second)).roundToInt().coerceAtLeast(1)
            for (q in 0..steps) {
                val u = q / steps.toDouble()
                out += Spark((a.first + (b.first - a.first) * u).roundToInt(), (a.second + (b.second - a.second) * u).roundToInt(), from + (to - from) * (i + u) / (pts.size - 1), main)
            }
        }
        val c = (n - 1) / 2.0
        val side = if (hash01(seed, 1) < 0.5) -1 else 1
        val trunk = way(c + side * n * 0.22 * hash01(seed, 2), 0.0, c - side * n * 0.25 * hash01(seed, 3), n - 1.0, if (n < 21) 1.7 else 2.9, 11)
        lay(trunk, 0.0, 1.0, true)
        for (f in 0 until forks) {
            val at = ((0.18 + 0.6 * (f + 0.6 * hash01(seed, 20 + f)) / forks) * (trunk.size - 1)).roundToInt().coerceIn(1, trunk.size - 2)
            val (x, y) = trunk[at]
            val way = if (hash01(seed, 40 + f) < 0.5) 1 else -1
            val long = n * (0.34 + 0.2 * hash01(seed, 30 + f))
            val from = at / (trunk.size - 1.0)
            lay(way(x, y, x + way * long * 0.62, y + long * 0.9, if (n < 21) 0.6 else 1.3, 40 + 9 * f), from, from + 0.4, false)
        }
        return out
    }

    /**
     * Real lightning, never the same twice: a faint leader feels its way down before the beat, the whole channel
     * blazes on it, flickers as the later strokes run down it, and glows out.
     */
    private val lightning = festive(
        "trend-lightning", "Lightning", "Lightning strikes on every beat, a new one each time: it feels its way down, blazes, forks and flickers out",
        TREND, count("forks", "Forks", 0, 5, 3), pct("aura", "Lights up the sky", 0.4f, LOOK), toggle("flicker", "Flickers", true, MUSIC), toggle("leader", "Feels its way down", true),
        fadeMs = 420f,
    ) { g, v ->
        var id = -1
        var now = emptyList<Spark>(); var next = emptyList<Spark>()
        // Room for half as many on a small matrix: with more, they make a stick figure.
        val forks = if (g.compact) (v.int("forks") + 1) / 2 else v.int("forks");
        { m ->
            if (m.clock != id) { now = if (m.clock == id + 1 && id >= 0) next else strike(m.clock, g.n, forks); next = strike(m.clock + 1, g.n, forks); id = m.clock }
            canvas {
                // Two later strokes down the same channel, a dark moment before each.
                val dip = v.flag("flicker") && (m.phase in 0.10f..0.17f || m.phase in 0.27f..0.34f)
                // Out before the next one feels its way down: two at once are a tangle.
                val power = m.pulse * (if (dip) 0.25 else 1.0) * ((0.62 - m.phase) / 0.2).coerceIn(0.0, 1.0)
                if (power > 0.04) {
                    // The channel is two LEDs wide while it blazes.
                    val fat = !g.compact && power > 0.45
                    for (s in now) {
                        val glow = lv(v["aura"] * power * (if (s.main) 0.55 else 0.3))
                        for (dy in -1..1) for (dx in -1..1) if (dx == 0 || dy == 0) light(s.x + dx, s.y + dy, glow)
                    }
                    for (s in now) { val b = lv(power * if (s.main) 1.15 else 0.6); light(s.x, s.y, b); if (fat && s.main) light(s.x + 1, s.y, b) }
                }
                val down = (m.phase - 0.62) / 0.36
                if (v.flag("leader") && down > 0) for (s in next) if (s.along <= down) light(s.x, s.y, if (s.along > down - 0.12) 210 else if (s.main) 110 else 80)
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(cometCat, skull, rocket, ufo, alien, sparkles, fire, lightning, TRexEffect.tRex) + SpectacleEffects.all + TrendCreatures.all + TrendThings.all
}
