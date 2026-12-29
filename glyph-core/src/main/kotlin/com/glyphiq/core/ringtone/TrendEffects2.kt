package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.ringtone.EffectCategory.TREND
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.hop
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.specks
import com.glyphiq.core.ringtone.Festive.swing
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The popular symbols that live, or nearly: see [TrendEffects]. */
internal object TrendCreatures {

    /** Wings up, spread and down, as wide as the matrix: three rows of feathers, ',' the dim line between two. The heart goes on top. */
    private val WINGS = listOf("""
        ...ooo.......
        ..ooooo......
        ..oooooo.....
        ...,,ooo.....
        .ooooo,o.....
        .ooooooo.....
        ..,,oooo.....
        ..oooo,o.....
        ...ooooo.....
        ....oooo.....
        .............
        .............""", """
        .............
        .............
        .oooo........
        oooooooo.....
        .ooooooo.....
        ..,,oooo.....
        .oooo,oo.....
        ..oooooo.....
        ...,,ooo.....
        ...ooooo.....
        ....ooo......
        .............""", """
        .............
        .............
        .............
        ...ooooo.....
        .ooooooo.....
        oooooooo.....
        ooo,oooo.....
        ooo,oo,o.....
        ooo,oo,o.....
        .oo,oo,o.....
        .oo,oo.......
        ..o.o........""").map { TrendKit.half(it) }
    private val SMALL_WINGS = listOf("""
        .......
        .oo....
        .ooo...
        .oooo..
        ...oo..
        ....o..""", """
        .......
        .......
        .......
        ooooo..
        oooo...
        .ooo...
        ..oo...""", """
        .......
        .......
        .......
        ..ooo..
        .oooo..
        oooo...
        oo.....
        .o.....""").map { TrendKit.half(it) }
    private val SMALL_HEART = art("""
        ##.##
        #####
        #####
        .###.
        ..#..""")
    private val HEARTS = listOf(art("""
        .##...##.
        ####.####
        #########
        #########
        .#######.
        ..#####..
        ...###...
        ....#...."""), art("""
        ..##...##..
        .####.####.
        ###########
        ###########
        ###########
        .#########.
        ..#######..
        ...#####...
        ....###....
        .....#....."""))

    /** A heart on wings, beating both. */
    private val wingedHeart = festive(
        "trend-winged-heart", "Winged heart", "A heart that beats its wings: they sweep down on every beat and lift it",
        TREND, pct("beat", "Heartbeat", 0.7f, MUSIC), pct("lift", "Lift", 0.6f, MUSIC), toggle("wings", "Wings", true),
    ) { g, v ->
        { m ->
            canvas {
                // Down on the beat, then up through the middle for the next.
                val pose = if (m.phase < 0.32f) 2 else if (m.phase < 0.46f || m.phase > 0.92f) 1 else 0
                val y = 1 - (sin(PI * m.phase) * v["lift"] * if (g.compact) 2.0 else 3.4).roundToInt() + if (g.compact) 0 else 6
                if (v.flag("wings")) paint((if (g.compact) SMALL_WINGS else WINGS)[pose], 0, y, m).also {
                    // Wings a shade under the heart, so it stands out from them.
                    val w = lv((if (g.compact) 0.26 else 0.40) + 0.2 * m.pulse)
                    for (py in 0 until g.n) for (px in 0 until g.n) if (get(px, py) == MID) set(px, py, w)
                    if (!g.compact) WINGS[pose].forEachIndexed { dy, row -> for (dx in row.indices) if (row[dx] == ',') light(dx, y + dy, 50) }
                }
                val big = m.pulse * v["beat"] > 0.4
                val heart = if (g.compact) (if (big) SmallSprites.MID_HEART else SMALL_HEART) else HEARTS[if (big) 1 else 0]
                val hx = mid - heart[0].length / 2
                val hy = y + 3 - if (big) 1 else 0
                paint(heart, hx, hy, m, beat(m, 0.75 - 0.35 * v["beat"]))
            }
        }
    }

    private val BUTTERFLY = TrendKit.half("""
        .........#..
        ..........#.
        .#####....#.
        #######....#
        ##---###...#
        ##----###..#
        ##----####-#
        .##---####-#
        ..########-#
        ....######-#
        ...#######-#
        ..##--####-#
        ..##---###-#
        ..##---##..#
        ...#####...#
        ....###....#""")
    private val SMALL_BUTTERFLY = TrendKit.half("""
        ....#..
        .##..#.
        .####.#
        ##o##.#
        .#o####
        ..#####
        ..#####
        .####.#
        .#o##.#
        .###...
        ..#....""")

    /** A butterfly in the middle, wings open on the beat. */
    private val butterfly = festive(
        "trend-butterfly", "Butterfly", "A butterfly throws its wings open on every beat and folds them in between",
        TREND, pct("fold", "How far it folds", 0.8f), pct("lift", "Lifts as it beats", 0.4f),
    ) { g, v ->
        val art = if (g.compact) SMALL_BUTTERFLY else BUTTERFLY;
        { m ->
            canvas {
                val shut = (0.5 - 0.5 * cos(TAU * m.phase)) * v["fold"]
                val oy = (hop(m) * v["lift"] * if (g.compact) 1.4 else 3.0).roundToInt()
                val b = beat(m, 0.55)
                // A few fixed poses: wings that narrow bit by bit shimmer all over.
                val open = if (g.compact) 1 - 0.26 * (shut * 1.8).roundToInt() else OPEN[(shut * 3).roundToInt()]
                val y = (if (g.compact) 1 else 4) - oy
                art.forEachIndexed { dy, row -> for (dx in -mid..mid) {
                    val c = row.length / 2
                    // The body and the feelers keep their width; only the wings fold.
                    val from = if (abs(dx) <= 1 || dy < 2 && !g.compact) dx else (dx / open).roundToInt()
                    when (row.getOrNull(c + from)) { '#' -> light(mid + dx, y + dy, b); 'o' -> light(mid + dx, y + dy, MID) }
                } }
            }
        }
    }

    /** How wide the big butterfly's wings are in each pose: never so far shut that they stop being wings. */
    private val OPEN = listOf(1.0, 0.8, 0.62, 0.45)

    /** A ringed planet with a moon that runs round its ring. */
    private val planet = festive(
        "trend-planet", "Ringed planet", "A planet and its ring: a moon runs round it, a quarter of the way on every beat",
        TREND, count("moons", "Moons", 0, 3, 1), p("tilt", "Tilt", -1f, 1f, 0.55f), pct("bands", "Cloud bands", 0.6f, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val lean = -v["tilt"] * 0.6
                val ca = cos(lean); val sa = sin(lean)
                val b = beat(m, 0.5)
                val globe = 6.6
                val wide = 11.6
                val flat = 0.30
                if (!g.compact) for (k in 0 until 12) light((hash01(k, 3) * g.n).toInt(), (hash01(k, 4) * g.n).toInt(), lv(0.2 + 0.25 * (0.5 + 0.5 * sin(m.t * PI / 2 + k * 2.4))))
                if (g.compact) {
                    // The planet a shade under its ring, so the ring can cross it without cutting it in two.
                    val dim = lv(0.32 + 0.16 * m.pulse)
                    val ring = lv(0.66 + 0.12 * m.pulse)
                    for (y in 0 until g.n) for (x in 0 until g.n) if (hypot(x - g.c, y - g.c) <= 3.3)
                        light(x, y, if (y == mid - 2) (dim * (1 - 0.7 * v["bands"])).roundToInt() else dim)
                    for (dx in -6..6) { val (front, back) = smallRing(dx, v["tilt"]); if (abs(dx) > 3) set(mid + dx, back, ring); set(mid + dx, front, ring) }
                } else for (y in 0 until g.n) for (x in 0 until g.n) {
                    val dx = x - g.c; val dy = y - g.c
                    val u = dx * ca + dy * sa; val w = -dx * sa + dy * ca
                    val d = hypot(dx, dy)
                    val e = hypot(u, w / flat)
                    val ring = e in wide - 2.2..wide + 0.4
                    val gap = e in wide - 4.6..wide + 1.6
                    when {
                        d <= globe && w > 0 && ring -> set(x, y, lv(0.3 + 0.3 * m.pulse))
                        d <= globe && w > 0 && gap -> set(x, y, 0)
                        d <= globe -> set(x, y, if (floor((w + 20) / 2.6).toInt() % 2 == 0) b else (b * (1 - 0.75 * v["bands"])).roundToInt())
                        ring -> set(x, y, lv(0.3 + 0.3 * m.pulse))
                        d <= globe + 1 -> set(x, y, 0)
                    }
                }
                val at = (m.clock + TrendKit.strike(m, 0.8)) * PI / 2
                for (k in 0 until v.int("moons")) {
                    val a = at + TAU * k / v.int("moons")
                    if (g.compact) {
                        // A bright bead on the ring, gone behind the planet.
                        val dx = (cos(a) * 6).roundToInt(); val (front, back) = smallRing(dx, v["tilt"])
                        if (sin(a) >= 0) set(mid + dx, front, 255) else if (abs(dx) > 3) set(mid + dx, back, 255)
                        continue
                    }
                    val u = cos(a) * (wide - 0.6); val w = sin(a) * (wide - 0.6) * flat
                    val x = g.c + u * ca - w * sa; val y = g.c + u * sa + w * ca
                    if (w < 0 && hypot(x - g.c, y - g.c) < globe + 0.5) continue // behind the planet
                    ball(3, 255, x.roundToInt(), y.roundToInt())
                }
            }
        }
    }

    /**
     * The small planet's ring [dx] LEDs from the middle: the rows of its near and its far side, which meet at its tips.
     * It always lies level, as a slanted one falls into steps: [tilt] opens it instead, seen from above or from below.
     */
    private fun MatrixCanvas.smallRing(dx: Int, tilt: Float): Pair<Int, Int> {
        val open = (tilt * 2).roundToInt().let { it.coerceIn(abs(dx) - 6, 6 - abs(dx)) }
        return mid + open to mid - open
    }

    /** Standing and squashed. The cap is the mid shade and its spots are lit, as on the real one: dark spots read as eyes. */
    private val SMALL_MUSHROOM = listOf(art("""
        ....ooo....
        ..oo##ooo..
        .ooo##oooo.
        .oooooo##o.
        ##ooooo##oo
        ##ooooooooo
        ....###....
        ....###....
        ....###....
        ....###....
        ...#####..."""), art("""
        ...ooooo...
        .oo##ooooo.
        ooo##oo##oo
        ##ooooo##oo
        ##ooooooooo
        ....###....
        ....###....
        ...#####..."""))

    /** A toadstool that squashes under the beat. */
    private val mushroom = festive(
        "trend-mushroom", "Mushroom", "A spotted toadstool: every beat squashes it flat and it springs back up",
        TREND, pct("squash", "Squash", 0.7f, MUSIC), toggle("spots", "Spots", true, LOOK), pct("spores", "Spores", 0f, LOOK),
    ) { g, v ->
        val spores = Particles(if (g.compact) 10 else 34);
        { m ->
            if (m.hit) for (k in 0 until (v["spores"] * if (g.compact) 5 else 16).roundToInt()) {
                val side = if (k % 2 == 0) -1 else 1
                spores.spawn(g.c + side * g.s(5.0 + 5 * hash01(m.beats, k)), g.s(17.0), side * g.s(0.05 + 0.1 * hash01(k, m.beats)), g.s(0.02 + 0.05 * hash01(k, 7)))
            }
            spores.step(0.015, 0.0, 0.985)
            canvas {
                specks(spores, 170)
                val cap = lv(0.36 + 0.16 * m.pulse)
                val b = beat(m, 0.7)
                val low = m.pulse * v["squash"]
                if (g.compact) {
                    val art = SMALL_MUSHROOM[if (low > 0.32) 1 else 0]
                    val x = mid - 5; val y = 12 - art.size
                    art.forEachIndexed { dy, row -> for (dx in row.indices) when (row[dx]) {
                        'o' -> set(x + dx, y + dy, cap)
                        '#' -> set(x + dx, y + dy, if (v.flag("spots") || dy >= art.size - (if (art.size > 8) 5 else 3)) b else cap)
                    } }
                } else {
                    val foot = g.n - 3
                    val rim = (14 + 3.4 * low).roundToInt()
                    val tall = 12.0 - 3.2 * low
                    val half = 10.4 + 1.4 * low
                    for (y in 0 until g.n) for (x in 0 until g.n) {
                        val dx = x - g.c; val up = (rim - y) / tall
                        // A dome whose brim curls in under it.
                        if (up in -0.17..1.0 && (if (up >= 0) Math.pow(abs(dx) / half, 2.3) + up * up < 0.98 else abs(dx) < half - 1.2 + up * 12)) {
                            val spot = v.flag("spots") && SPOTS.any { (sx, sy, r) -> hypot((dx - sx * half) / (1 - 0.35 * abs(sx)), (up - sy) * tall) < r }
                            light(x, y, if (spot) b else cap)
                        }
                        // Gills in the shade of the cap, then the stem, fuller at its foot.
                        val s = y - rim
                        if (s in 3..3 && abs(dx) <= half - 5) light(x, y, 45)
                        if (s >= 3 && y <= foot && abs(dx) <= 2.4 + 1.8 * Math.pow((y - rim - 3.0) / (foot - rim - 2.0), 2.0) + low) light(x, y, b)
                    }
                }
            }
        }
    }

    /** Spots on the big mushroom: across and up the cap (parts of its size), and their size in LEDs. No two alike, so they never make a face. */
    private val SPOTS = listOf(Triple(-0.12, 0.66, 2.6), Triple(-0.72, 0.22, 2.1), Triple(0.30, 0.16, 1.8), Triple(0.70, 0.46, 2.0))

    private val FROG = TrendKit.half("""
        ...####....
        ..######...
        ..##--##...
        .###--##.##
        .##########
        ###########
        ###########
        ###########
        ##-########
        ###--------
        .##########
        ..#########
        ....#######""")
    private val SMALL_FROG = TrendKit.half("""
        .###..
        ##-#..
        ######
        ######
        #-####
        ##----
        .#####""")

    /** A frog croaking: the pouch under its chin blows up on the beat. */
    private val frog = festive(
        "trend-frog", "Croaking frog", "A frog that croaks along: the pouch under its chin blows up on every beat",
        TREND, pct("pouch", "Pouch", 0.8f, MUSIC), toggle("blink", "Blinks", true), toggle("fly", "Fly", true),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.5)
                val art = if (g.compact) SMALL_FROG else FROG
                val x = mid - art[0].length / 2
                val y = if (g.compact) 2 else 4
                // The pouch, a soft bubble with a bright skin, behind the chin.
                val full = 0.25 + 0.75 * m.pulse * v["pouch"]
                val d = ((if (g.compact) 5.6 else 13.0) * full).roundToInt() / 2 * 2 + 1
                val py = y + art.size - if (g.compact) 0 else 1
                ball(d, MID, mid, py); circle(d, b, mid, py)
                for (side in listOf(-1, 1)) if (g.compact) { light(mid + side * 4, y + 8, b); light(mid + side * 3, y + 8, b) } else for (k in 0..3) for (h in 0..1) light(mid + side * (6 + k), y + 15 + h, b)
                paint(art, x, y, m, b)
                if (v.flag("blink") && m.clock % 4 == 2 && m.phase in 0.3f..0.65f) for (side in listOf(-1, 1)) {
                    if (g.compact) set(mid + side * 3, y + 1, b)
                    else for (dx in 0..1) set(mid + side * (5 + dx), y + 2, b)
                }
                if (v.flag("fly")) {
                    val a = m.t * PI / 4
                    light((g.c + cos(a) * g.s(5.0)).roundToInt(), ((if (g.compact) 1.0 else 2.5) + sin(a * 2) * g.s(1.6)).roundToInt(), 255)
                }
            }
        }
    }

    private val MUG = art("""
        #############....
        #############....
        #############....
        ##.#############.
        ##.##########..##
        ##.##########...#
        ##.##########...#
        ##.##########..##
        ##.############..
        #############....
        #############....
        .###########.....""")
    private val SMALL_MUG = art("""
        #######..
        #########
        #######.#
        #######.#
        ########.
        .#####...""")

    /** A mug of coffee, steaming. */
    private val coffee = festive(
        "trend-coffee", "Coffee mug", "A steaming mug of coffee: it hops off its saucer on every beat and the steam puffs up",
        TREND, pct("steam", "Steam", 0.7f), pct("hop", "Hops", 0.6f, MUSIC), toggle("saucer", "Saucer", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.45)
                val art = if (g.compact) SMALL_MUG else MUG
                val x = if (g.compact) 2 else 5
                // Up at once on the beat, down again before the next.
                val up = (m.pulse * v["hop"] * if (g.compact) 1.6 else 3.6).roundToInt()
                val y = (if (g.compact) 5 else 10) - up
                // Wisps winding upwards, tall on the beat.
                val tall = v["steam"] * (0.55 + 0.45 * m.pulse) * if (g.compact) 6.0 else 11.0
                val wisps = if (g.compact) listOf(1, 4) else listOf(2, 6, 10)
                wisps.forEachIndexed { k, at ->
                    val h = (tall * if (!g.compact && k == 1) 1.0 else 0.8).roundToInt()
                    for (l in 0 until h) {
                        val bend = sin((l + m.t * (if (g.compact) 4.0 else 6.0)) * PI / (if (g.compact) 2.0 else 3.0))
                        val sx = x + at + if (g.compact) (if (bend > 0.1) 1 else 0) else (bend * 1.2).roundToInt()
                        light(sx, y - 2 - l, if (l < h * 0.6) 190 else MID)
                    }
                }
                paint(art, x, y, m, b)
                if (v.flag("saucer")) {
                    val plate = lv(0.35 + 0.25 * m.pulse)
                    if (g.compact) for (px in 2..10) light(px, 11, plate) else { for (px in 3..19) light(px, 22, plate); for (px in 6..16) light(px, 23, plate) }
                }
            }
        }
    }

    private val DUCK = art("""
        .....#####........
        ....#######.......
        ...#########......
        ...##--#####......
        oooo#--#####......
        oooo########....#.
        ...#########...##.
        ....#######...###.
        ....#############.
        ...###############
        ..################
        ..######ooooo####.
        ..#######oooo####.
        ...#############..
        .....##########...""")
    private val SMALL_DUCK = art("""
        ...###....
        ..#####...
        ..#-###..#
        oo#####.##
        ...###.###
        ..########
        .#########
        ..#######.""")

    /** A rubber duck rocking on the water. */
    private val duck = festive(
        "trend-duck", "Rubber duck", "A rubber duck rocks on the waves, over to the other side on every beat",
        TREND, pct("rock", "Rocking", 0.7f, MUSIC), pct("waves", "Waves", 0.6f), toggle("bubbles", "Bubbles", true, LOOK),
    ) { g, v ->
        val soap = Particles(if (g.compact) 5 else 16);
        { m ->
            if (hash01(m.frame, 1) < 0.02 + 0.06 * m.pulse) soap.spawn(hash01(m.frame, 2) * g.n, g.s(19.0), 0.0, -g.s(0.12), tag = m.frame)
            soap.step(0.012)
            canvas {
                if (v.flag("bubbles")) soap.forEach { i ->
                    val x = soap.x[i].roundToInt(); val y = soap.y[i].roundToInt()
                    if (g.compact || soap.tag[i] % 2 == 0) light(x, y, 120) else circle(3, 120, x, y)
                }
                val b = beat(m, 0.5)
                val art = if (g.compact) SMALL_DUCK else DUCK
                val lean = swing(m) * v["rock"] * if (g.compact) 0.8 else 3.0
                val bob = (hop(m) * v["rock"] * if (g.compact) 0.6 else 1.4).roundToInt()
                val y = (if (g.compact) 2 else 4) + bob
                val x = mid - art[0].length / 2
                art.forEachIndexed { dy, row ->
                    val out = if (g.compact) lean.roundToInt() else (lean * (art.size - 1 - dy) / art.size).roundToInt()
                    for (dx in row.indices) when (row[dx]) {
                        '#' -> set(x + dx + out, y + dy, b)
                        'o' -> set(x + dx + out, y + dy, MID)
                        '-' -> set(x + dx + out, y + dy, 0)
                    }
                }
                val line = if (g.compact) 10 else 18
                for (px in 0 until g.n) {
                    val rise = (sin(px * (if (g.compact) 0.9 else 0.75) + m.t * PI / 2) * v["waves"] * if (g.compact) 1.0 else 1.6).roundToInt()
                    for (py in line + rise - (if (g.compact) 0 else 1) until g.n) set(px, py, if (py == line + rise) (if (g.compact) MID + 30 else b) else if (py < line + rise) 0 else 45)
                }
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(wingedHeart, butterfly, planet, mushroom, frog, coffee, duck)
}
