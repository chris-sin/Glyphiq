package com.glyphiq.core.ringtone

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.BoldDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.along
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectCategory.HOLIDAY
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.Falling
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.flame
import com.glyphiq.core.ringtone.Festive.hop
import com.glyphiq.core.ringtone.Festive.inStar
import com.glyphiq.core.ringtone.Festive.leds
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.paintAt
import com.glyphiq.core.ringtone.Festive.polar
import com.glyphiq.core.ringtone.Festive.rays
import com.glyphiq.core.ringtone.Festive.specks
import com.glyphiq.core.ringtone.Festive.stick
import com.glyphiq.core.ringtone.Festive.swing
import com.glyphiq.core.ringtone.Festive.takeTurns
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.render.mirrored
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Holidays section: New Year, Valentine's Day, St Patrick's Day, Easter, the Fourth of July,
 * Halloween, Bonfire Night, Thanksgiving and Christmas, three or more effects each. Glyphiq's own
 * drawings, from the [Festive] kit; a small matrix has its own pictures.
 */
object HolidayEffects {
    // ------------------------------------------------------------------ New Year

    /** The last seconds of the year, one a beat, a ring running out round them; then the sky goes off. */
    private val countdown = festive(
        "new-year-countdown", "New Year countdown", "New Year: the last seconds of the year, one on every beat, then the whole sky goes off",
        HOLIDAY, count("from", "Count from", 3, 10, 10), toggle("ring", "Ring running out", true, LOOK),
    ) { g, v ->
        val from = v.int("from");
        { m ->
            canvas {
                val at = m.beats.mod(from + 3)
                if (at < from) {
                    val n = from - at
                    val b = beat(m)
                    if (g.compact) { if (n == 10) SlimDigits.draw(this, "10", 3, b) else BigDigits.draw(this, "$n", 3, b) }
                    else if (n == 10) BoldDigits.draw(this, "10", 8, b)
                    else for ((x, y) in BigDigits.pixels("$n", 0, 2.0)) rect(8 + 2 * x, 6 + 2 * y, 2, 2, b)
                    if (v.flag("ring")) along(circlePath(), n / from.toDouble(), b, 0)
                } else {
                    // Midnight: a burst on each beat, a new one inside the last.
                    val out = easeOut(m.phase.toDouble()) * (g.r + 1)
                    rays(g.c, g.c, if (g.compact) 8 else 16, max(1.0, out - g.s(6.0)), out, beat(m, 0.3), (at % 2) * PI / 16)
                    if (m.phase > 0.25f) rays(g.c, g.c, 8, max(0.0, out * 0.4 - 2), out * 0.45, beat(m, 0.35), PI / 8)
                }
            }
        }
    }

    /** A clock's hands closing on twelve, a step a beat; at midnight it strikes, and rings of light run out. */
    private val midnight = festive(
        "new-year-midnight", "Midnight clock", "New Year: the hands creep up to twelve, a step on every beat, then midnight strikes",
        HOLIDAY, count("steps", "Beats to midnight", 4, 12, 8), toggle("ticks", "Hour marks", true, LOOK),
    ) { g, v ->
        val steps = v.int("steps");
        { m ->
            canvas {
                val at = m.beats.mod(steps + 4)
                val left = (steps - at).coerceAtLeast(0)
                val striking = at >= steps
                val b = beat(m)
                if (!striking) circle(size, beat(m, 0.35)) else {
                    val r = (easeOut(m.phase.toDouble()) * g.r).toInt()
                    // Clear of the hands' hub and of the edge.
                    if (r > 2 && r < mid - 1) circle(2 * r + 1, b)
                    circle(size, beat(m, 0.3))
                }
                if (v.flag("ticks")) for (k in 0 until 12) if (!g.compact || k % 3 == 0) {
                    val r = g.r - 2
                    light((g.c + sin(k * PI / 6) * r).roundToInt(), (g.c - cos(k * PI / 6) * r).roundToInt(), if (k == 0) b else MID)
                }
                // The minute hand springs on to the next mark on the beat.
                val min = -(left + if (striking) 0.0 else (1 - easeOut(m.phase * 3.0)) * 0.9) * PI / 14
                val long = g.r - if (g.compact) 2 else 4
                stick(g.c, g.c, g.c + sin(min) * long, g.c - cos(min) * long, b)
                val hour = min / 6
                stick(g.c, g.c, g.c + sin(hour) * long * 0.6, g.c - cos(hour) * long * 0.6, b)
                if (!g.compact) { stick(g.c + 1, g.c, g.c + 1 + sin(hour) * long * 0.6, g.c - cos(hour) * long * 0.6, b); ball(3, b) }
            }
        }
    }

    private val FLUTE = art("""
        #.....#
        #.....#
        #.....#
        #.....#
        #.....#
        #.....#
        .#...#.
        ..###..
        ...#...
        ...#...
        ...#...
        ...#...
        .#####.""")
    private val SMALL_FLUTE = art("""
        #...#
        #...#
        #...#
        #...#
        .#.#.
        ..#..
        ..#..
        .###.""")

    /** Two glasses that meet on every beat: a small clink over the rims, bubbles rising inside. */
    private val cheers = festive(
        "new-year-cheers", "Cheers", "New Year: two glasses clink on every beat, bubbles rushing up inside",
        HOLIDAY, pct("bubbles", "Bubbles", 0.6f), pct("spark", "Spark", 0.8f, MUSIC),
    ) { g, v ->
        val glass = if (g.compact) SMALL_FLUTE else FLUTE
        val w = glass[0].length
        val bubbles = Particles(if (g.compact) 8 else 24);
        { m ->
            if (hash01(m.frame, 3) < v["bubbles"] * (0.1 + 0.3 * m.pulse) * (if (g.compact) 0.6 else 1.0))
                bubbles.spawn((hash01(m.frame, 4) - 0.5) * (w - 3), 0.0, 0.0, -g.s(0.18), tag = m.beats + m.frame % 2)
            bubbles.step(if (g.compact) 0.02 else 0.022)
            canvas {
                val apart = (hop(m) * hop(m) * if (g.compact) 1.0 else 4.0).roundToInt() // they rest against each other for a moment
                val top = if (g.compact) 4 else 8
                val b = beat(m)
                for (side in 0..1) {
                    // On a small matrix the rims share a column as they touch, which also keeps the feet clear of the edge.
                    val near = if (g.compact) 0 else 1
                    val x = if (side == 0) mid - w + 1 - near - apart else mid + near + apart
                    paint(glass, x, top, m, b)
                    val floor = top + if (g.compact) 3 else 6
                    // The wine, and what rises in it.
                    val inner = if (g.compact) 0 else w / 2 - 1 // clear of the walls
                    if (!g.compact) for (y in floor - 3..floor) for (dx in -inner..inner) if (y < floor || abs(dx) < inner) light(x + w / 2 + dx, y, MID / 2 + 14)
                    bubbles.forEach { i -> if (bubbles.tag[i] % 2 == side && floor + bubbles.y[i] >= top) light(x + w / 2 + bubbles.x[i].roundToInt().coerceIn(-inner, inner), (floor + bubbles.y[i]).roundToInt(), 255) }
                }
                // Three short ticks over the rims, only while they touch.
                val clink = v["spark"] * (1 - m.phase * 4.0)
                if (clink > 0.1) {
                    val b2 = lv(clink * 1.25)
                    if (g.compact) { rect(mid, top - 3, 1, 2, b2); for (s in intArrayOf(-1, 1)) light(mid + 2 * s, top - 2, b2) }
                    else { rect(mid, top - 5, 1, 3, b2); for (s in intArrayOf(-1, 1)) for (k in 0..1) light(mid + (2 + k) * s, top - 3 - k, b2) }
                }
            }
        }
    }

    private val POPPER = art("""
        .....##..
        ....####.
        ...#oo#..
        ..#oo#...
        .#oo#....
        #oo#.....
        ###......""")
    private val SMALL_POPPER = art("""
        ..##
        .###
        ###.
        ##..""")

    /** A party popper firing on every beat: paper bits fly up, turn over and flutter down. */
    private val popper = festive(
        "new-year-popper", "Party popper", "New Year: a party popper goes off on every beat and confetti flutters down",
        HOLIDAY, pct("amount", "Confetti", 0.6f), toggle("streamers", "Streamers", true, LOOK),
    ) { g, v ->
        val bits = Particles(if (g.compact) 22 else 70);
        { m ->
            if (m.hit || m.frame == 0) for (k in 0 until ((if (g.compact) 3 else 8) + v["amount"] * (if (g.compact) 8 else 22)).toInt()) {
                val a = -PI / 4 + (hash01(m.beats, k) - 0.5) * 1.1
                val sp = g.s(0.5 + 0.75 * hash01(k, m.beats))
                bits.spawn(g.c - g.s(4.5), g.c + g.s(4.5), cos(a) * sp, sin(a) * sp, tag = k)
            }
            bits.step(0.011, g.s(0.012), 0.95)
            canvas {
                // Paper turning over: each bit shows its bright side, then its edge.
                bits.forEach { i ->
                    val x = bits.x[i] + sin(m.frame * 0.12 + i) * g.s(1.0)
                    val side = sin(m.frame * 0.2 + i * 2.0)
                    val b = lv((if (side > 0) 0.55 + 0.45 * m.pulse else 0.35) * (bits.life[i] * 3).coerceAtMost(1.0))
                    light(x.roundToInt(), bits.y[i].roundToInt(), b)
                    if (!g.compact && bits.tag[i] % 3 == 0 && side > 0) light(x.roundToInt() + 1, bits.y[i].roundToInt(), b)
                }
                if (v.flag("streamers")) for (s in 0..1) {
                    val out = easeOut(m.phase * 1.4) * g.s(17.0)
                    var r = 0.0
                    while (r < out) {
                        val a = -PI / 4 + (s - 0.5) * 0.9
                        val wave = sin(r * (if (g.compact) 1.5 else 0.9) + s) * g.s(1.6)
                        if (r > out - g.s(9.0)) light((g.c - g.s(4.0) + cos(a) * r - sin(a) * wave).roundToInt(), (g.c + g.s(4.0) + sin(a) * r + cos(a) * wave).roundToInt(), beat(m, 0.25))
                        r += 0.5
                    }
                }
                if (g.compact) paint(SMALL_POPPER, 1, 7, m) else paint(POPPER, 3, 13, m)
            }
        }
    }

    // ------------------------------------------------------------------ Valentine's Day

    /** How wide a heart is at [dy] LEDs from its middle, for a heart [r] LEDs in half-width. */
    private fun inHeart(dx: Double, dy: Double, r: Double) = PathShape.heart(dx / r, dy / r) > 0

    private val SMALL_HEART = TrendKit.half("""
        ...##..
        ..#####
        ..#####
        ..#####
        ...####
        ....###
        .....##
        ......#""")
    /** The arrow through [SMALL_HEART]: its point, then its feathers. */
    private val SMALL_ARROW = listOf(10 to 1, 9 to 1, 10 to 2, 2 to 9, 1 to 10, 1 to 9, 2 to 10)

    /** An arrow that flies in and strikes the heart on every other beat. */
    private val arrow = festive(
        "valentine-arrow", "Cupid's arrow", "Valentine's Day: a heart beats with the kick and an arrow strikes it on every other beat",
        HOLIDAY, pct("beat", "Heartbeat", 0.6f, MUSIC), toggle("sparks", "Sparks when it strikes", true, LOOK),
    ) { g, v ->
        { m ->
            if (g.compact) canvas {
                val b = beat(m, 1 - 0.75 * v["beat"])
                paint(SMALL_HEART, 0, 3, m, b)
                // Struck on one beat, whole again three later; with sparks the arrow stays bright while the heart dims.
                if (wrap(m.t, 4.0) >= 1) for ((x, y) in SMALL_ARROW) light(x, y, if (v.flag("sparks")) 255 else b)
            } else canvas {
                val b = beat(m)
                val grown = m.pulse * v["beat"]
                leds(b) { dx, dy -> inHeart(dx.toDouble(), dy - 0.5, 7.2 + 1.9 * grown) }
                // In flight on the off beat; it strikes as the next one lands, and stays a while.
                val two = wrap(m.t, 2.0)
                val far = g.r * 2.4
                val along = if (two >= 1) -far * (2 - two) * (2 - two) else 0.0
                if (two >= 1 || two < 0.7) {
                    val tip = g.r * 0.95
                    fun at(r: Double, side: Double = 0.0) = (g.c + (r + along) * 0.86 + side * 0.5).roundToInt() to (g.c - (r + along) * 0.5 + side * 0.86).roundToInt()
                    var r = -tip
                    while (r <= tip) {
                        val (x, y) = at(r)
                        // Hidden inside the heart, with a dark LED round the shaft where it comes out.
                        val inside = inHeart(x - g.c, y - g.c - 0.5, 7.2 + 1.9 * grown)
                        if (!inside) light(x, y, 255)
                        r += 0.4
                    }
                    for (k in 1..3) for (s in intArrayOf(-1, 1)) {
                        at(tip - k, s * k.toDouble()).let { (x, y) -> light(x, y, 255) } // the head
                        at(-tip + 2 - k, s * 1.6).let { (x, y) -> light(x, y, b) } // the feathers
                    }
                }
                if (v.flag("sparks") && two < 0.6) rays(g.c, g.c, 10, g.r * (0.85 + 0.2 * two), g.r * (0.95 + 0.25 * two), lv(m.pulse.toDouble()), 0.3)
            }
        }
    }

    private val HEART_SIZES = listOf(
        art("""
            #.#
            ###
            .#."""),
        art("""
            .#.#.
            #####
            #####
            .###.
            ..#.."""),
        art("""
            .##.##.
            #######
            #######
            .#####.
            ..###..
            ...#..."""),
    )

    /** Hearts rising like bubbles, bigger with the bass; each beat lets go of new ones and lifts them all. */
    private val floating = festive(
        "valentine-hearts", "Floating hearts", "Valentine's Day: hearts float up, bigger with the bass, and every beat sends new ones on their way",
        HOLIDAY, count("hearts", "Hearts on a beat", 1, 3, 2), pct("sway", "Sway", 0.5f),
    ) { g, v ->
        val hearts = Particles(if (g.compact) 5 else 12);
        { m ->
            if (m.hit || m.frame == 0) for (k in 0 until v.int("hearts").let { if (g.compact) (if (it == 1) 1 - m.beats % 2 else it - 1) else it }) {
                val big = if (g.compact) 1 - k else ((0.5 + 2 * m.bass) * (0.5 + hash01(m.beats, k + 9))).toInt().coerceIn(0, 2)
                // Left, right and middle by turns, so two seldom touch.
                val x = if (g.compact) g.c + (if (k == 1) 0.0 else if (m.beats / (if (v.int("hearts") == 1) 2 else 1) % 2 == 0) -3.0 else 3.0)
                else g.c + (((m.beats * v.int("hearts") + k) * 2) % 3 - 1) * 7.0
                hearts.spawn(x, g.n + 2.0 + k * (if (g.compact) 6.0 else 7.0), 0.0, -g.s(0.2 + 0.05 * hash01(k, m.beats)), size = big.toDouble(), tag = m.beats + k)
            }
            hearts.forEach { i -> hearts.y[i] += hearts.vy[i] * 1.6 * m.pulse }
            hearts.step(0.0045)
            canvas {
                hearts.forEach { i ->
                    val x = hearts.x[i] + sin(m.frame * 0.05 + hearts.tag[i]) * v["sway"] * g.s(2.6)
                    val high = hearts.y[i] / g.n
                    paintAt(HEART_SIZES[hearts.size[i].toInt()], x.roundToInt(), hearts.y[i].roundToInt(), m, lv((0.4 + 0.6 * m.pulse) * (0.45 + 0.55 * high.coerceIn(0.0, 1.0))))
                    if (hearts.y[i] < -4) hearts.kill(i)
                }
            }
        }
    }

    /** A rose from above: rings of petals round a tight heart, opening wide on the beat. */
    private val rose = festive(
        "valentine-rose", "Rose", "Valentine's Day: a rose seen from above opens its petals, ring by ring, with the music",
        HOLIDAY, count("petals", "Petals", 3, 7, 5), pct("open", "Opens on beats", 0.6f, MUSIC),
        turn = Turn.CLOCKWISE,
    ) { g, v ->
        val petals = v.int("petals")
        val open = Spring(0.6, stiffness = 0.1, damping = 0.75)
        var turned = 0.0;
        { m ->
            open.target = 0.62 + 0.38 * max(m.energy * 0.6f, m.pulse) * v["open"] + 0.2 * (1 - v["open"])
            val reach = open.step() * (g.r + 0.4)
            turned += v.spinRate * (0.002 + 0.006 * m.energy)
            val rings = if (g.compact) 2 else 4
            canvas {
                polar { d, a ->
                    var b = 0
                    for (k in 0 until rings) {
                        val out = reach * (k + 1.0) / rings
                        // Each ring's petals sit over the gaps of the one inside, and bulge outwards.
                        val petal = abs(sin((a - turned * (if (k % 2 == 0) 1 else -1) + k * PI / petals) * petals / 2.0))
                        val edge = out * (0.74 + 0.26 * petal)
                        if (abs(d - edge) < 0.55) b = beat(m, 0.4 + 0.1 * k)
                        else if (!g.compact && k == rings - 1 && d < edge && d > edge - 1.6 && petal > 0.8) b = max(b, MID / 2)
                    }
                    if (d < (if (g.compact) 1.0 else 1.5)) b = 255
                    b
                }
            }
        }
    }

    // ------------------------------------------------------------------ St Patrick's Day

    private val CLOVER3 = art("""
        ....##.##....
        ....#####....
        ....#####....
        .....###.....
        .##...#...##.
        ####.....####
        .####.o.####.
        ####..o..####
        .##...o...##.
        .....oo......
        ....oo.......""")
    private val CLOVER4 = art("""
        ..##...##..
        .####.####.
        #####.#####
        #####.#####
        ..###.###..
        .....#.....
        ..###.###..
        #####.#####
        #####.#####
        .####o####.
        ..##.oo##..""")

    /** Leaves shaped like hearts, each dancing to a part of the music, on a stem that sways; every beat may send out sparks of luck. */
    private fun clover(id: String, title: String, description: String, leaves: Int) = festive(
        id, title, description, HOLIDAY, pct("sway", "Sway", 0.6f), pct("luck", "Sparks of luck", if (leaves == 4) 0.6f else 0f, MUSIC),
    ) { g, v ->
        val lean = Spring(0.0, stiffness = 0.06, damping = 0.88)
        val luck = Particles(if (g.compact) 8 else 26);
        { m ->
            if (m.hit) lean.kick((if (m.beats % 2 == 0) 0.05 else -0.05) * v["sway"])
            val tilt = lean.step()
            if (m.hit) for (k in 0 until (v["luck"] * (if (g.compact) 6 else 18)).roundToInt()) {
                val a = TAU * hash01(k, m.beats); val sp = g.s(0.08 + 0.12 * hash01(m.beats, k))
                luck.spawn(g.c + cos(a) * g.s(9.5), g.c + sin(a) * g.s(9.5), cos(a) * sp, sin(a) * sp, tag = k)
            }
            luck.step(0.03)
            canvas {
                specks(luck, 255)
                if (g.compact) {
                    paint(if (leaves == 3) CLOVER3 else CLOVER4, (tilt * 9).roundToInt().coerceIn(-1, 1) + (if (leaves == 3) 0 else 1), 1, m)
                } else {
                    val from = if (leaves == 3) -PI / 2 else -PI / 4
                    for (k in 0 until leaves) {
                        val a = from + tilt + TAU * k / leaves
                        val loud = bandAt(m.bands, k / (leaves - 1.0))
                        val r = 5.0 + 1.0 * loud
                        val px = cos(a) * (r + 0.6); val py = sin(a) * (r + 0.6) - 1.5
                        // A heart with its point to the middle.
                        leds(lv(0.35 + 0.2 * loud + 0.45 * m.pulse)) { dx, dy ->
                            val x = dx - px; val y = dy - py
                            inHeart(-x * sin(a) + y * cos(a), -(x * cos(a) + y * sin(a)), r) && abs(-x * sin(a) + y * cos(a)) + 0.0 >= (if (x * cos(a) + y * sin(a) in -r..r * 0.2) 0.5 else 0.0)
                        }
                    }
                    var s = 0.0
                    while (s < 1) { rect((g.c + tilt * 8 * (1 - s) + 3.2 * s * s).roundToInt(), (g.c + 1 + s * 11).roundToInt(), 2, 1, MID + 40); s += 0.05 }
                }
            }
        }
    }

    private val shamrock = clover("st-patrick-shamrock", "Shamrock", "St Patrick's Day: a three-leaf shamrock sways to the beat, each leaf lit by its own part of the music", 3)

    private val luckyClover = clover("st-patrick-clover", "Four-leaf clover", "St Patrick's Day: a lucky four-leaf clover sways to the beat, sparks of luck flying off it", 4)

    private val POT = art("""
        ..+++++++++..
        .+++++++++++.
        #############
        .###########.
        ..#ooooooo#..
        .#ooooooooo#.
        .#ooooooooo#.
        .#ooooooooo#.
        ..#ooooooo#..
        ...#######...""")
    private val SMALL_POT = art("""
        .+++++.
        #######
        .#ooo#.
        #ooooo#
        .#####.""")

    /** A pot of gold at the rainbow's foot: each band of the rainbow is a part of the music, coins jump on beats. */
    private val potOfGold = festive(
        "st-patrick-gold", "Pot of gold", "St Patrick's Day: every band of the rainbow is a part of the music, and coins leap from the pot on the beat",
        HOLIDAY, count("bands", "Rainbow bands", 2, 4, 4), pct("coins", "Coins", 0.7f, MUSIC),
    ) { g, v ->
        val bands = if (g.compact) (v.int("bands") + 1) / 2 else v.int("bands")
        val coins = Particles(16);
        { m ->
            if (m.hit) for (k in 0 until (v["coins"] * (if (g.compact) 3 else 6)).roundToInt()) {
                val a = -PI / 2 + (hash01(m.beats, k) - 0.5) * 1.3
                coins.spawn(g.c, g.c + g.s(1.0), cos(a) * g.s(0.55), sin(a) * g.s(0.75 + 0.25 * hash01(k, m.beats)), tag = 2 * k)
            }
            coins.step(0.016, g.s(0.035))
            canvas {
                for (k in 0 until bands) {
                    val r = g.r - k * 2 + 0.3
                    val on = bandAt(m.bands, if (bands == 1) 0.0 else k / (bands - 1.0))
                    // Each band runs as far round as its part of the music is loud.
                    polar { d, a -> if (abs(d - r) < 0.55 && a < 0.25 && a > -PI - 0.25 && (a + PI + 0.25) < (0.25 + 0.75 * on) * (PI + 0.5)) lv(0.3 + 0.25 * on + 0.45 * m.pulse) else 0 }
                }
                specks(coins, 255, fat = !g.compact)
                if (g.compact) paint(SMALL_POT, 3, 8, m) else paint(POT, 6, 14, m)
            }
        }
    }

    /* Taken out for now (hard to make out). To bring it back, uncomment this and its name in [all].

    private val HAT = art("""
        ...###########...
        ...###########...
        ...###########...
        ...###########...
        ...###########...
        ...###########...
        ...----------- ..
        ...ooo+++++ooo...
        ...ooo+---+ooo...
        ...ooo+++++ooo...
        ...-----------...
        #################
        .###############.""")
    private val SMALL_HAT = art("""
        ..#####..
        ..#####..
        ..#####..
        ..o+-+o..
        ..-----..
        #########""")

    /** A lucky hat that jumps off on every beat, coins and sparks underneath. */
    private val hat = festive(
        "st-patrick-hat", "Lucky hat", "St Patrick's Day: a buckled hat jumps on every beat, letting out sparks of luck",
        HOLIDAY, pct("jump", "Jump", 0.6f, MUSIC), toggle("luck", "Sparks of luck", true, LOOK),
    ) { g, v ->
        val lift = Spring(0.0, stiffness = 0.07, damping = 0.86);
        { m ->
            if (m.hit) lift.kick(g.s(1.5) * v["jump"])
            val up = lift.step().coerceAtLeast(0.0)
            canvas {
                val art = if (g.compact) SMALL_HAT else HAT
                val y = (if (g.compact) 4 else 7) - up.roundToInt()
                paint(art, mid - art[0].length / 2, y, m)
                if (v.flag("luck")) for (k in 0 until if (g.compact) 5 else 9) {
                    val a = PI * (k + 0.5) / (if (g.compact) 5 else 9)
                    val r = g.s(3.0) + g.s(9.0) * easeOut(m.phase.toDouble())
                    val x = (g.c + cos(a) * r).roundToInt(); val yy = ((if (g.compact) 10 else 18) + sin(a) * r * 0.55).roundToInt()
                    if (hash01(k, m.beats) < 0.8) light(x, yy, lv(0.2 + 0.8 * m.pulse))
                }
            }
        }
    }
    */

    // ------------------------------------------------------------------ Easter

    private val SMALL_EGG = TrendKit.half("""
        .....##
        ....###
        ...####
        ...####
        ..#####
        ..#####
        ..#####
        ..#####
        ..#####
        ...####
        ....###""")

    /** A painted egg rocking on the beat; its stripes, zigzags and dots light with the bands. */
    private val egg = festive(
        "easter-egg", "Easter egg", "Easter: a painted egg rocks to the beat, each stripe of its pattern lit by a part of the music",
        HOLIDAY, choice("pattern", "Pattern", listOf("Zigzag", "Dots", "Stripes"), 0), pct("rock", "Rocking", 0.6f),
    ) { g, v ->
        val pattern = v.int("pattern")
        val tilt = Spring(0.0, stiffness = 0.05, damping = 0.9);
        { m ->
            if (m.hit) tilt.kick((if (m.beats % 2 == 0) 0.055 else -0.055) * v["rock"])
            val a = tilt.step()
            // It rocks on its round end: the foot rolls, the top swings.
            val ca = cos(a); val sa = sin(a)
            val h = g.r * 0.97
            val rows = 5
            fun half(y: Double): Double { // half the egg's width at height y (-1 top .. 1 foot)
                if (abs(y) >= 1) return -1.0
                return kotlin.math.sqrt(1 - y * y) * (0.74 + 0.1 * y)
            }
            if (g.compact) canvas {
                // A solid egg rocking as a whole; the paint is a shade darker.
                val x0 = (swing(m) * v["rock"] * 1.2).roundToInt()
                SMALL_EGG.forEachIndexed { y, row -> row.forEachIndexed { x, c ->
                    val painted = when (pattern) { 0 -> y == 4 || y == 7; 1 -> (y == 3 || y == 5 || y == 7) && (x + y / 2) % 2 == 0 && c == '#' && x in 3..9; else -> y == 2 || y == 5 || y == 8 }
                    if (c == '#') light(x + x0, y + 1, if (painted) MID else beat(m, 0.6))
                } }
            } else canvas {
                for (y in 0 until size) for (x in 0 until size) {
                    val dx = x - g.c - a * g.r; val dy = y - g.c
                    val ex = dx * ca + dy * sa; val ey = -dx * sa + dy * ca
                    fun inside(px: Double, py: Double) = abs(px) <= half(py / h) * h
                    if (!inside(ex, ey)) continue
                    if (!inside(ex - 1, ey) || !inside(ex + 1, ey) || !inside(ex, ey - 1) || !inside(ex, ey + 1)) { light(x, y, beat(m)); continue }
                    if (!inside(ex - 2, ey) || !inside(ex + 2, ey)) continue // a dark LED inside the shell
                    val step = 2 * h / rows
                    val k = floor((ey + h) / step).toInt().coerceIn(0, rows - 1)
                    val into = ey + h - (k + 0.5) * step // LEDs from the stripe's middle
                    val zig = abs(wrap(ex, 4.0) - 2) - 1
                    val on = when ((k + pattern) % 3) {
                        0 -> abs(into - zig) < 0.6
                        1 -> abs(into) < 0.8 && wrap(ex + 0.5, 3.0) < 1.6
                        else -> abs(into) < 1.0
                    }
                    if (on) light(x, y, lv(0.3 + 0.35 * bandAt(m.bands, 1 - k / (rows - 1.0)) + 0.35 * m.pulse))
                }
            }
        }
    }

    private val BUNNY_FACE = art("""
        ....#######....
        ..###########..
        .#############.
        ###--#####--###
        ###--#####--###
        ###############
        ######---######
        #######-#######
        .####-###-####.
        ..####---####..
        ....#######....""")
    private val BUNNY_EAR = art("""
        .##.
        #oo#
        #oo#
        #oo#
        #oo#
        #oo#
        #oo#
        #oo#
        .###""")
    private val BUNNY_EAR_DOWN = art("""
        .####..
        #oooo##
        #ooooo#
        #oo####
        ####..#""")
    private val SMALL_BUNNY = art("""
        ..#####..
        .#######.
        ##-###-##
        #########
        ####-####
        .##---##.
        ..#####..""")

    /** A bunny that hops on the beat, its ears flopping by turns. */
    private val bunny = festive(
        "easter-bunny", "Easter bunny", "Easter: a bunny hops on the beat, twitches its nose and flops one ear, then the other",
        HOLIDAY, pct("hop", "Hop", 0.6f, MUSIC), toggle("ears", "Floppy ears", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val up = (hop(m) * v["hop"] * (if (g.compact) 1.6 else 4.0) * (0.4 + 0.6 * m.energy)).roundToInt()
                val b = beat(m, 0.5)
                val down = if (v.flag("ears") && m.phase > 0.12f) m.clock % 4 else -1 // 0 = left ear, 2 = right
                if (g.compact) {
                    val y = 6 - up
                    paint(SMALL_BUNNY, 2, y, m, b)
                    for (side in 0..1) {
                        val x = if (side == 0) 3 else 8
                        if (down == side * 2) { rect(if (side == 0) 0 else 11, y + 1, 2, 4, b); light(if (side == 0) 2 else 10, y, b) }
                        else { rect(x, y - 5, 2, 5, b); rect(x + side, y - 4, 1, 3, MID) }
                    }
                    if (hash01(m.clock, 4) < 0.5 && m.phase < 0.3f) cut(6, y + 3, 1, 1) else set(6, y + 3, b)
                } else {
                    val y = 12 - up
                    for (side in 0..1) if (down == side * 2) paint(BUNNY_EAR_DOWN, if (side == 0) 3 else 15, y - 3, m, b, flip = side == 1)
                    else paint(BUNNY_EAR, if (side == 0) 7 else 14, y - 8, m, b, flip = side == 1)
                    paint(BUNNY_FACE, 5, y, m, b)
                    if (m.phase < 0.3f) rect(11, y + 6, 3, 1, b) // the nose twitches
                }
            }
        }
    }

    private val HOPPER = art("""
        ........##..##...
        ........##..##...
        ........##..##...
        .........##.##...
        .........##.##...
        ..........####...
        .........######..
        ........####-###.
        ...####.########.
        .########.######.
        .##########.###..
        ##############...
        ##############...
        ##.##########....""")
    private val HOPPER_SITS = art("""
        ...######..###...
        ...#######.####..""")
    private val HOPPER_LEAPS = art("""
        .####......####..
        ###..........###.""")
    private val SMALL_HOPPER = art("""
        ......#.#..
        ......#.#..
        ......#.#..
        ......####.
        .###..##-##
        ##########.
        #########..
        .#######...""")
    private val SMALL_HOPPER_SITS = art("""
        .###.###...""")
    private val SMALL_HOPPER_LEAPS = art("""
        ##.....##..""")

    /** The bunny from the side, leaping over the grass as it runs past, painted eggs lying in it. */
    private val hopping = festive(
        "easter-bunny-hop", "Hopping bunny", "Easter: a bunny leaps along through the grass, up off every beat, past painted eggs",
        HOLIDAY, pct("leap", "Leap", 0.6f, MUSIC), toggle("eggs", "Eggs in the grass", true, LOOK),
    ) { g, v ->
        var run = 0.0;
        { m ->
            run += g.s(0.16 + 0.22 * m.energy)
            canvas {
                val air = hop(m) * v["leap"]
                val up = (air * (if (g.compact) 3.0 else 6.0)).roundToInt()
                val b = beat(m, 0.55)
                val ground = if (g.compact) 11 else 21
                rect(0, ground, size, 1, MID)
                // Tufts, and an egg now and then, coming towards the bunny.
                val gap = if (g.compact) 5 else 7
                val step = floor(run).toInt()
                for (x in 0 until size) {
                    val at = x + step
                    if (at.mod(gap) == 0) { light(x, ground - 1, MID); if (!g.compact) { light(x, ground - 2, MID); light(x + 1, ground - 1, MID) } }
                    if (v.flag("eggs") && at.mod(gap * 4) == gap / 2 + 1) if (g.compact) { rect(x, ground - 2, 2, 2, 200) } else { ball(3, 200, x, ground - 2); light(x, ground - 4, 200); cut(x - 1, ground - 2, 3, 1); light(x, ground - 2, 200) }
                }
                val pic = if (g.compact) SMALL_HOPPER else HOPPER
                val leaping = if (g.compact) up >= 1 else up >= 2
                val legs = if (g.compact) (if (leaping) SMALL_HOPPER_LEAPS else SMALL_HOPPER_SITS) else if (leaping) HOPPER_LEAPS else HOPPER_SITS
                val x = if (g.compact) 1 else 4
                val y = ground - pic.size - legs.size - up
                for (k in pic.indices) cut(x + pic[k].indexOfFirst { it != '.' } - 1, y + k, pic[k].trim('.').length + 2)
                paint(pic, x, y, m, b)
                paint(legs, x, y + pic.size, m, b)
            }
        }
    }

    /* Taken out for now (hard to make out; two other bunnies stay). To bring it back, uncomment this and its name in [all].

    /** The bunny hiding behind a painted egg: ears first, then the eyes, popping up on the beat. */
    private val peeking = festive(
        "easter-bunny-egg", "Bunny behind the egg", "Easter: a bunny hides behind a painted egg and pops up on every beat, ears first",
        HOLIDAY, pct("pop", "Pops up", 0.7f, MUSIC), toggle("pattern", "Painted egg", true, LOOK),
    ) { g, v ->
        val rise = Spring(0.0, stiffness = 0.12, damping = 0.72);
        { m ->
            rise.target = v["pop"] * (0.15 * m.energy + 0.85 * m.pulse)
            val up = rise.step().coerceIn(-0.1, 1.1)
            canvas {
                val b = beat(m, 0.5)
                if (g.compact) {
                    val y = (9 - up * 7).roundToInt().coerceAtLeast(4)
                    paint(SMALL_BUNNY, 2, y, m, b)
                    for (side in 0..1) rect(if (side == 0) 3 else 8, y - 4, 2, 4, b)
                } else {
                    val y = (18 - up * 14).roundToInt().coerceAtLeast(8)
                    for (side in 0..1) paint(BUNNY_EAR, if (side == 0) 7 else 14, y - 8, m, b, flip = side == 1)
                    paint(BUNNY_FACE, 5, y, m, b)
                }
                // The egg in front, a dark line round it.
                val cy = if (g.compact) 13.0 else 24.0; val rx = if (g.compact) 4.6 else 8.4; val ry = if (g.compact) 5.6 else 9.4
                for (y in 0 until size) for (x in 0 until size) {
                    val d = hypot((x - g.c) / rx, (y - cy) / ry)
                    if (d > 1 + 1.3 / rx) continue
                    val row = (cy - y).roundToInt()
                    // Two plain bands, and dots between them.
                    val dark = v.flag("pattern") && if (g.compact) row == 3 && x % 2 == 1 else row == 6 || row == 2 || row == 4 && (x - mid) % 3 == 0
                    set(x, y, if (d > 1 || dark) 0 else lv(0.6 + 0.4 * m.pulse))
                }
            }
        }
    }
    */

    private val CHICK = art("""
        ......#......
        .....###.....
        ...#######...
        ..#########..
        .##-#####-##.
        .##-#####-##.
        .####ooo####.
        .#####o#####.
        .###########.""")
    private val SMALL_CHICK = art("""
        ...#...
        .#####.
        ##-#-##
        ###o###
        #######""")

    /** An egg that cracks a little more on every beat, until the chick pops out and bobs to the music. */
    private val chick = festive(
        "easter-chick", "Hatching chick", "Easter: an egg cracks a little more on every beat until a chick pops out and dances",
        HOLIDAY, count("cracks", "Beats to hatch", 2, 8, 4), count("stays", "Beats it dances", 2, 8, 4),
    ) { g, v ->
        val hatch = v.int("cracks")
        val cap = Spring(0.0, stiffness = 0.1, damping = 0.75);
        { m ->
            val at = m.beats.mod(hatch + v.int("stays"))
            val out = at >= hatch
            cap.target = if (out) g.s(8.5) else 0.0
            if (m.hit) cap.kick(if (out) g.s(0.8) else 0.0)
            val up = cap.step().coerceAtLeast(0.0)
            canvas {
                val rx = if (g.compact) 4.6 else 9.0; val ry = if (g.compact) 6.5 else 11.6
                val crackY = if (g.compact) 6 else 12
                val shake = if (!out && m.phase < 0.3f && at > 0) (if (m.frame / 4 % 2 == 0) 1 else -1) else 0
                fun edge(x: Int) = crackY + if (g.compact) abs(x - mid) % 2 else abs(wrap(x.toDouble(), 6.0) - 3).toInt() - 1
                fun inside(x: Int, y: Int) = hypot((x - g.c) / rx, (y - g.c) / ry) <= 1
                val b = beat(m)
                for (y in 0 until size) for (x in 0 until size) {
                    val dy = if (out) up.roundToInt() else 0
                    // Two halves: the cap above the crack, moved up, and the cup below it.
                    if (inside(x, y) && y >= edge(x) + 1) light(x + shake, y, if (inside(x - 1, y) && inside(x + 1, y) && inside(x, y + 1) && y > edge(x) + 1) MID / 2 + 14 else b)
                    if (inside(x, y) && y <= edge(x)) light(x + shake, y - dy, if (inside(x - 1, y) && inside(x + 1, y) && inside(x, y - 1) && (!out || y < edge(x))) MID / 2 + 14 else b)
                }
                if (!out) {
                    // The crack grows out from the middle.
                    val long = g.s(9.0) * at / hatch
                    for (x in 0 until size) if (abs(x - g.c) <= long && at > 0 && inside(x, edge(x))) light(x + shake, edge(x), 255)
                } else {
                    val pic = if (g.compact) SMALL_CHICK else CHICK
                    val bob = (hop(m) * if (g.compact) 1.0 else 2.0).roundToInt()
                    val high = min(up, g.s(6.5)).roundToInt()
                    val top = crackY - high - bob + if (g.compact) 0 else 1
                    pic.forEachIndexed { k, row -> if (top + k <= edge(mid) + 1) paint(listOf(row), mid - row.length / 2, top + k, m) }
                }
            }
        }
    }

    // ------------------------------------------------------------------ Fourth of July

    /** Stars bursting out of one another, a new one on every beat. */
    private val starburst = festive(
        "july-starburst", "Star burst", "Fourth of July: a star bursts from the middle on every beat and grows until it fills the sky",
        HOLIDAY, p("speed", "Speed", 0.5f, 2f, 1f), choice("style", "Style", listOf("Outline", "Solid"), 0),
    ) { g, v ->
        val stars = Particles(5);
        { m ->
            if (m.hit && (!g.compact || m.beats % 2 == 0) || m.frame == 0) stars.spawn(0.0, 0.0)
            stars.forEach { i -> stars.x[i] += g.s(0.28) * v["speed"] * (0.5 + 1.2 * m.pulse); if (stars.x[i] > g.n * 1.3) stars.kill(i) }
            canvas {
                val solid = v.int("style") == 1
                stars.forEach { i ->
                    val r = stars.x[i] + g.s(3.0)
                    val b = lv((0.35 + 0.65 * m.pulse) * (1 - 0.4 * (r / g.n).coerceAtMost(1.0)))
                    val inner = r - if (g.compact) (if (solid) 5.0 else 2.6) else if (solid) 7.0 else 3.4
                    leds(b) { dx, dy -> inStar(dx.toDouble(), dy.toDouble(), r) && (inner <= 0 || !inStar(dx.toDouble(), dy.toDouble(), inner)) }
                }
                if (g.compact) ball(if (m.pulse > 0.5f) 3 else 1, 255) else leds(255) { dx, dy -> inStar(dx.toDouble(), dy.toDouble(), 2.0 + 2.5 * m.pulse) }
            }
        }
    }

    private val TORCH = art("""
        ###########
        .#o#o#o#o#.
        ..#######..
        ...##o##...
        ....#o#....
        ....#o#....
        ....#o#....
        ....###....""")
    private val SMALL_TORCH = art("""
        #######
        .##o##.
        ..#o#..
        ..###..""")

    /** Liberty's torch: the flame leaps with the bass, rays of light on every beat. */
    private val torch = festive(
        "july-torch", "Liberty torch", "Fourth of July: a torch held high, its flame leaping with the bass and light shining out on every beat",
        HOLIDAY, pct("flame", "Flame", 0.6f, MUSIC), toggle("rays", "Rays", true, LOOK),
    ) { g, v ->
        val high = Spring(0.0, stiffness = 0.12, damping = 0.7);
        { m ->
            high.target = 0.25 + v["flame"] * (0.4 * m.bass + 0.6 * m.pulse)
            val h = high.step().coerceIn(0.0, 1.1)
            canvas {
                if (v.flag("rays") && m.pulse > 0.15f) for (k in 0 until 7) {
                    val a = -PI * (k + 0.5) / 7
                    val r0 = g.r * (if (g.compact) 0.85 else 0.72); val r1 = r0 + g.r * 0.45 * m.pulse
                    if (k != 3) stick(g.c + cos(a) * r0, g.s(12.0) + sin(a) * r0, g.c + cos(a) * r1, g.s(12.0) + sin(a) * r1, beat(m, 0.1))
                }
                val foot = if (g.compact) 7 else 15
                flame(g.c, foot, if (g.compact) 5.0 else 9.5, g.s(8.0 + 6.5 * h), m, beat(m, 0.6), heart = if (g.compact) -1 else MID)
                if (g.compact) paint(SMALL_TORCH, 3, 8, m) else paint(TORCH, 7, 16, m)
            }
        }
    }

    // ------------------------------------------------------------------ Halloween

    private val PUMPKIN = art("""
        ............ooo..........
        ...........ooo...........
        ...........ooo...........
        .......###########.......
        ....###...##.##...###....
        ...##....#.....#....##...
        ..##....#.......#....##..
        .##....#.........#....##.
        .#.....#.........#.....#.
        ##.....................##
        #.......................#
        #.......................#
        #.......................#
        #.......................#
        ##.....................##
        .#.....................#.
        .##...................##.
        ..##.................##..
        ...##...............##...
        ....###...........###....
        ......#############......""")
    private val PUMPKIN_EYE = art("""
        ..#..
        .###.
        #####""")
    /** A solid pumpkin, its face dark: `e` is where the candle shows, `t` the teeth, dark too while the grin is open. */
    private val SMALL_PUMPKIN = TrendKit.half("""
        ......o
        .....oo
        ..#####
        .######
        ###e###
        ##eee##
        #######
        #e#####
        ##eeeee
        .##t#t#
        ..#####""")

    /** A jack-o'-lantern lit from inside: the candle flickers, the grin opens with the bass. */
    private val pumpkin = festive(
        "halloween-pumpkin", "Jack-o'-lantern", "Halloween: a carved pumpkin glows with the beat, its candle flickering and its grin opening with the bass",
        HOLIDAY, pct("grin", "Grin", 0.7f, MUSIC), pct("flicker", "Candle flicker", 0.5f, LOOK),
    ) { g, v ->
        { m ->
            // A candle never stands still: two slow waves and a quick shiver.
            val candle = 1 - v["flicker"] * (0.25 + 0.2 * sin(m.frame * 0.21) + 0.2 * hash01(m.frame / 4, 3))
            val glow = lv((0.45 + 0.55 * m.pulse) * candle)
            canvas {
                val rind = beat(m, 0.3) * 2 / 3
                if (g.compact) {
                    val solid = beat(m, 0.6)
                    val ember = (110 * v["flicker"] * hash01(m.frame / 9, 3)).roundToInt()
                    val grins = max(m.bass, m.pulse) * v["grin"] > 0.25f
                    SMALL_PUMPKIN.forEachIndexed { y, row -> row.forEachIndexed { x, c ->
                        when (c) { '#' -> light(x, y + 1, solid); 'o' -> light(x, y + 1, MID); 'e' -> light(x, y + 1, ember); 't' -> light(x, y + 1, if (grins) ember else solid) }
                    } }
                } else {
                    paint(PUMPKIN, 0, 2, m, rind)
                    paint(PUMPKIN_EYE, 5, 9, m, glow); paint(PUMPKIN_EYE, 15, 9, m, glow)
                    light(12, 13, glow); rect(11, 14, 3, 1, glow)
                    // The grin: a crescent with square teeth.
                    val open = 1 + 3.2 * v["grin"] * max(m.bass, m.pulse)
                    for (dx in -7..7) {
                        val top = 16.0 + (1 - dx * dx / 49.0) * 1.2 - 0.6
                        val foot = top + open * (1 - dx * dx / 56.0) + 0.4
                        for (y in top.roundToInt()..foot.roundToInt()) light(12 + dx, y, glow)
                        if (open > 2 && abs(dx) in 2..3) cut(12 + dx, top.roundToInt(), 1, 1)
                        if (open > 2.6 && abs(dx) == 0) cut(12, foot.roundToInt(), 1, 1)
                    }
                }
            }
        }
    }

    /** A ghost that floats about, its hem rippling; on the beat it shouts and swells. */
    private val ghost = festive(
        "halloween-ghost", "Ghost", "Halloween: a ghost drifts about with a rippling hem and goes boo on the beat",
        HOLIDAY, pct("drift", "Drift", 0.6f), pct("boo", "Boo on beats", 0.7f, MUSIC),
    ) { g, v ->
        { m ->
            val x0 = (sin(m.frame * 0.022) * v["drift"] * g.s(4.0)).roundToInt()
            val y0 = (sin(m.frame * 0.051) * v["drift"] * g.s(2.0)).roundToInt()
            val boo = m.pulse * v["boo"]
            val half = if (g.compact) 4 else 7 + (if (boo > 0.55) 1 else 0)
            val top = if (g.compact) 2 else 4 - (if (boo > 0.55) 1 else 0)
            val foot = if (g.compact) 10 else 20
            canvas {
                val b = beat(m, 0.4)
                for (dx in -half..half) {
                    val u = dx / (half + 0.4)
                    val crown = top + half * (1 - kotlin.math.sqrt(1 - u * u))
                    val hem = foot + (sin(dx * (if (g.compact) 1.57 else 1.05) + m.t * PI) * (if (g.compact) 0.8 else 1.6)).roundToInt()
                    for (y in crown.roundToInt()..hem) light(mid + x0 + dx, y0 + y, b)
                }
                val ey = y0 + top + if (g.compact) 3 else 6
                for (s in intArrayOf(-1, 1)) if (g.compact) cut(mid + x0 + s * 2, ey, 1, 2) else cut(mid + x0 + s * 3 - 1, ey, 2 + (if (s > 0) 1 else 1), 4)
                // The mouth opens round on the beat.
                val r = if (g.compact) (if (boo > 0.3) 1 else 0) else (0.6 + 2.6 * boo).roundToInt()
                if (g.compact) cut(mid + x0 - r + (if (r == 1) 1 else 0), ey + 3, 1 + r, 1 + r)
                else for (dy in -r..r) for (dx in -r..r) if (hypot(dx.toDouble(), dy.toDouble()) <= r + 0.3) cut(mid + x0 + dx, ey + 7 + dy)
            }
        }
    }

    private val BAT = listOf(
        art("""
            #.........#
            ##..#.#..##
            ###.###.###
            ###########
            .#########.
            ..##.#.##..
            .....#....."""),
        art("""
            ....#.#....
            ....###....
            .#########.
            ###########
            ###.###.###
            ##...#...##
            #.........#"""),
    )
    /** One big bat, as wide as the matrix: wings up, wings down. */
    private val SMALL_BAT = listOf(
        TrendKit.half("""
            .#.....
            ##...#.
            ###..##
            #######
            #.#####
            ..#.###
            ......#"""),
        TrendKit.half("""
            .......
            .....#.
            ..#..##
            .######
            #######
            ##.####
            .#..###
            .#....#"""),
    )

    /** Bats crossing a full moon, a wing beat on every beat. */
    private val bats = festive(
        "halloween-bats", "Bats", "Halloween: bats cross a full moon, their wings beating in time",
        HOLIDAY, count("bats", "Bats", 1, 3, 2), toggle("moon", "Full moon", true, LOOK),
    ) { g, v ->
        val n = v.int("bats")
        var far = 0.0;
        { m ->
            far += g.s(0.06 + 0.1 * m.energy + 0.25 * m.pulse)
            if (g.compact) canvas {
                // One at a time, each from its own side; the moon shows while they change over.
                val turn = takeTurns(m, n)
                if (v.flag("moon") && turn.away != 0) ball(7, MID)
                val (dx, dy) = listOf(1 to 0, -1 to 0, 0 to -1)[turn.who]
                paint(SMALL_BAT[if (m.phase < 0.36f) 0 else 1], dx * turn.away, 3 + dy * turn.away, m, beat(m, 0.6))
            } else canvas {
                val moon = v.flag("moon")
                if (moon) {
                    ball(21, beat(m, 0.35) / 2)
                    for ((x, y, d) in listOf(Triple(8, 7, 3), Triple(16, 14, 5), Triple(9, 17, 3))) ball(d, beat(m, 0.35) * 3 / 4, x, y)
                }
                for (k in 0 until n) {
                    val room = g.n + 14.0
                    val x = (wrap(far * (if (k == 1) -0.8 else 1.0) + k * room / n + (if (k == 1) 6 else 0), room) - 7).roundToInt()
                    val half = (m.phase * 2).toInt() // wings down on the beat, up between
                    val y = intArrayOf(12, 5, 19)[k] + if (half == 0) -1 else 0
                    val pic = BAT[if (half == 0) 1 else 0]
                    // Over the moon a bat is a dark shape; off it, a lit one.
                    pic.forEachIndexed { dy, row -> row.forEachIndexed { dx, c ->
                        if (c == '#') { val px = x + dx - row.length / 2; val py = y + dy - pic.size / 2; if (moon && get(px, py) > 0) cut(px, py) else light(px, py, beat(m, 0.5)) }
                    } }
                }
            }
        }
    }

    /** A spider that drops down its thread on the beat and climbs up again, a web behind it. All eight legs show on both sizes. */
    private val spider = festive(
        "halloween-spider", "Spider", "Halloween: a spider drops down its thread on the beat, all eight legs twitching, and climbs back up",
        HOLIDAY, pct("drop", "Drop", 0.7f, MUSIC), toggle("web", "Web", true, LOOK),
    ) { g, v ->
        val y = Spring(0.0, stiffness = 0.03, damping = 0.88);
        { m ->
            // Down on one beat, up on the next.
            y.target = if (m.beats % 2 == 0) 1.0 else 0.0
            val low = v["drop"] * y.step()
            canvas {
                val b = beat(m, 0.55)
                val kick = if (m.phase < 0.35f) 1 else 0
                val web = beat(m, 0.35) / 2
                if (g.compact) {
                    val top = (3 + 2.4 * low).roundToInt().coerceIn(3, 5) // the body's first row
                    if (v.flag("web")) { line(0, 3, 3, 1, web); line(12, 3, 9, 1, web); line(0, 9, 2, 11, web); line(12, 9, 10, 11, web) }
                    rect(mid, 0, 1, top, beat(m, 0.3))
                    rect(mid - 1, top, 3, 5, b); cut(mid - 1, top + 1); cut(mid + 1, top + 1)
                    for (s in intArrayOf(-1, 1)) {
                        // From the front: up, out and up, out and down, down; a dark LED between any two.
                        for ((x, dy) in listOf(2 to -1, 3 to -2, 3 + kick to -3)) light(mid + s * x, top + dy, b)
                        for ((x, dy) in listOf(2 to 1, 3 to 1, 4 to 0, 5 to 1 - kick)) light(mid + s * x, top + dy, b)
                        for ((x, dy) in listOf(2 to 3, 3 to 3, 4 to 4, 5 to 3 + kick)) light(mid + s * x, top + dy, b)
                        for ((x, dy) in listOf(2 to 5, 3 to 6, 3 + kick to 7)) light(mid + s * x, top + dy, b)
                    }
                    return@canvas
                }
                val cy = (8.0 + 7.0 * low).roundToInt()
                if (v.flag("web")) {
                    val shiver = m.pulse * 0.5
                    for (k in listOf(1, 2, 4, 5)) stick(12.0, -1.0, 12 + cos(PI * k / 6) * 24, -1 + sin(PI * k / 6) * 24, web)
                    for (k in 0 until 6) {
                        val a = PI * k / 6; val c = PI * (k + 1) / 6; val r = 7 + shiver
                        stick(12 + cos(a) * r, -1 + sin(a) * r, 12 + cos(c) * r, -1 + sin(c) * r, web)
                    }
                }
                for (yy in 0 until size) for (xx in 0 until size) if (hypot((xx - 12) / 11.0, (yy - cy - 2) / 8.0) < 1) set(xx, yy, 0)
                rect(mid, 0, 1, cy, beat(m, 0.3))
                ball(7, b, 12, cy + 4); ball(5, b, 12, cy)
                for (s in intArrayOf(-1, 1)) for (k in 0..3) {
                    val from = cy - 1 + k * 2 + k / 3 // where it leaves the body
                    val knee = intArrayOf(cy - 6, cy - 2, cy + 4, cy + 9)[k] + kick * (if (k < 2) 1 else -1) // each side's pairs move together, so no two legs touch
                    val foot = intArrayOf(cy - 5, cy + 1, cy + 7, cy + 12)[k]
                    line(12 + s * 3, from, 12 + s * (if (k == 0 || k == 3) 6 else 7), knee, b)
                    line(12 + s * (if (k == 0 || k == 3) 6 else 7), knee, 12 + s * (if (k == 0) 8 else if (k == 3) 7 else 10), foot, b)
                }
                cut(11, cy); cut(13, cy)
            }
        }
    }

    private val WITCH = art("""
        ..........##.....
        .........##......
        .........###.....
        ........####.....
        ........#####....
        ......#########..
        .........###.....
        ....#...#####....
        ....########.....
        ...########.##...
        .#.#######.....#.
        ####.#############
        .####..####......
        #.#.....##.......""")
    private val SMALL_WITCH = art("""
        .......#...
        ......##...
        .....####..
        ......##...
        ....###....
        #..#####...
        ###########
        #...##.....""")

    /** A witch riding her broom across the full moon, bobbing with the beat, clouds sliding by. */
    private val witch = festive(
        "halloween-witch", "Witch", "Halloween: a witch rides her broom across the full moon, dipping on every beat as the clouds slide by",
        HOLIDAY, pct("bob", "Bob", 0.6f), pct("clouds", "Clouds", 0.6f, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                ball(size, if (g.compact) 50 else beat(m, 0.42) * 4 / 5)
                // Clouds: dark bars low over the moon, going the other way.
                val n = (v["clouds"] * 3).roundToInt()
                for (k in 0 until n) {
                    val long = g.s(9.0 + 3 * k)
                    val x = (g.n - wrap(m.frame * g.s(0.05 + 0.02 * k) + k * g.s(13.0), g.n + long)).roundToInt()
                    val y = if (g.compact) intArrayOf(11, 10, 1)[k] else intArrayOf(21, 19, 3)[k]
                    cut(x, y, long.roundToInt(), 1)
                    if (!g.compact) cut(x + 2, y - 1, (long * 0.5).roundToInt(), 1)
                }
                val pic = if (g.compact) SMALL_WITCH else WITCH
                val dip = (cos(TAU * m.phase) * v["bob"] * (if (g.compact) 1.0 else 2.4)).roundToInt()
                val x = mid - pic[0].length / 2 + (sin(m.t * PI / 4) * v["bob"] * g.s(2.0)).roundToInt()
                val y = mid - pic.size / 2 - (if (g.compact) 1 else 2) + dip
                fun each(at: (Int, Int) -> Unit) { for (r in pic.indices) for (c in pic[r].indices) if (pic[r][c] == '#') at(x + c, y + r) }
                // Dark on the bright moon; a small matrix shows her lit on a dim one, a dark line round her.
                each { px, py -> cut(px, py) }
                if (g.compact) { each { px, py -> cut(px - 1, py, 3, 1); cut(px, py - 1, 1, 3) }; each { px, py -> light(px, py, beat(m, 0.6)) } }
            }
        }
    }

    private val SKULL = mirrored(art("""
        .......######
        .....########
        ....#########
        ...##########
        ...##########
        ...##########
        ...##########
        ...##....####
        ...#......###
        ...#......###
        ...##.....##.
        ....##...##..
        .....######..
        ......#######
        .......#.#.#.
        .......#.#.#."""))
    private val SKULL_JAW = mirrored(art("""
        ......##.#.#.
        ......#######
        .......######
        ........#####"""))
    private val SMALL_SKULL = mirrored(art("""
        ...####
        ..#####
        .######
        .######
        .#...##
        .#...##
        .######
        ..####.
        ...#.#."""))
    private val SMALL_SKULL_JAW = mirrored(art("""
        ..#####
        ...####"""))

    /** A skull whose jaw drops on the beat and chatters shut, a light deep in its eyes. */
    private val skull = festive(
        "halloween-skull", "Skull", "Halloween: a grinning skull chatters its jaw on the beat, a light burning deep in its eyes",
        HOLIDAY, pct("jaw", "Jaw", 0.7f, MUSIC), toggle("eyes", "Glowing eyes", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.45)
                val pic = if (g.compact) SMALL_SKULL else SKULL
                val top = if (g.compact) 0 else 1
                // Open on the beat, and a smaller clack halfway to the next.
                val clack = if (m.phase in 0.5f..0.65f) 0.45 else 0.0
                val open = (max(m.pulse.toDouble(), clack) * v["jaw"] * (if (g.compact) 2.4 else 4.2)).roundToInt()
                paint(pic, mid - pic[0].length / 2, top, m, b)
                val jaw = if (g.compact) SMALL_SKULL_JAW else SKULL_JAW
                paint(jaw, mid - jaw[0].length / 2, top + pic.size + open, m, b)
                if (!g.compact && open > 0) for (s in intArrayOf(-1, 1)) rect(mid + s * 6, top + pic.size - 2, 1, open + 2, MID)
                if (v.flag("eyes")) for (s in intArrayOf(-1, 1)) {
                    val e = lv(0.3 + 0.7 * m.pulse)
                    if (g.compact) light(mid + s * 3, 5, e) else ball(3, e, mid + s * 5, 10)
                }
            }
        }
    }

    private val CAULDRON = mirrored(art("""
        ..###########
        ...##########
        .....########
        ....#########
        ...##########
        ..###########
        ..###########
        ..###########
        ..###########
        ...##########
        ....#########
        ....#########
        ....##.######
        ....#........"""))
    private val SMALL_CAULDRON = mirrored(art("""
        #######
        ..#####
        .######
        .######
        .######
        ..#####
        ..#...."""))

    /** A witch's cauldron: the brew froths over its rim, bubbles rise and pop on the beat, a fire licks under it. */
    private val cauldron = festive(
        "halloween-cauldron", "Cauldron", "Halloween: a witch's cauldron bubbles over a fire, its bubbles swelling and popping on the beat",
        HOLIDAY, pct("bubbles", "Bubbles", 0.6f), toggle("fire", "Fire", true, LOOK),
    ) { g, v ->
        { m ->
            canvas {
                val b = beat(m, 0.45)
                val pic = if (g.compact) SMALL_CAULDRON else CAULDRON
                val top = if (g.compact) 5 else 9
                // Bubbles: each rises over two beats, swelling, and pops as a beat lands.
                val n = 1 + (v["bubbles"] * (if (g.compact) 2 else 4)).roundToInt()
                for (k in 0 until n) {
                    val u = wrap(m.t / 2 + k * 0.5, 1.0)
                    val round = (m.t / 2 + k * 0.5).toInt()
                    val spots = if (g.compact) intArrayOf(-3, 3, 0) else intArrayOf(-5, 4, 0, -3, 5)
                    val x = mid + spots[(k + round) % spots.size]
                    val y = top - 1 - (u * (if (g.compact) 4.0 else 7.5) * (1 - 0.12 * k)).roundToInt()
                    if (u > 0.93) { // popped
                        val r = if (g.compact) 1 else 3
                        for (s in intArrayOf(-1, 1)) { light(x + s * r, y - 1, 255); light(x + s * r, y + 1, 255) }
                    } else if (g.compact) { if (u > 0.4) circle(3, 255, x, y) else light(x, y, 255) }
                    else circle(if (u > 0.6) 5 else if (u > 0.25) 3 else 1, 255, x, y)
                }
                // The froth along the rim.
                for (dx in -(mid - 2)..(mid - 2)) if (sin(dx * (if (g.compact) 1.6 else 0.9) + m.t * PI) > 0.2) light(mid + dx, top - 1, b)
                paint(pic, 0, top, m, b)
                // A shine on its belly.
                if (g.compact) { cut(2, 8, 1, 2) } else { cut(5, 14, 1, 3); cut(6, 13) }
                if (v.flag("fire")) for (x in (if (g.compact) 3..9 else 6..18)) {
                    val lick = (hash01(x, m.frame / 7) * (if (g.compact) 1.6 else 3.0) * (0.5 + 0.5 * m.pulse)).roundToInt()
                    for (k in 0..lick) if (get(x, size - 1 - k) == 0) light(x, size - 1 - k, if (k == lick) MID else 255)
                }
            }
        }
    }

    /** '^' a roof, '#' a wall, 'a'..'e' a window or the door. */
    private val MANOR = mirrored(art("""
        ............^
        ............^
        ...........^^
        ..........^^^
        .........^^^^
        ........^^^^^
        .....^...####
        .....^...##aa
        ....^^^..##a#
        ...^^^^^.##aa
        ..^^^^^^^####
        ...#####.####
        ...#b#b#^^^^^
        ...#b#b######
        ...##########
        ...##########
        ...##dd####ee
        ...##dd###eee
        ...#######eee
        ...#######eee
        ^^^^^^^^^^^^^
        ^^^^^^^^^^^^^
        #############"""))
    private val SMALL_MANOR = art("""
        ......^......
        .....^^^.....
        ....^^^^^....
        .^...###...^.
        ^^^..#a#..^^^
        ###..#a#..###
        #b#########c#
        #b#########c#
        ######d######
        #####ddd#####
        .####ddd####.
        ..^^^^^^^^^..""")

    /** A haunted house on its hill: a tall tower between two turrets, windows that light up one after another. */
    private val manor = festive(
        "halloween-house", "Haunted house", "Halloween: an old house with pointed towers stands in the dark, another window lighting up on every beat",
        HOLIDAY, pct("walls", "Walls", 0.4f, LOOK), pct("lit", "Lights on", 0.4f),
    ) { g, v ->
        { m ->
            canvas {
                val pic = if (g.compact) SMALL_MANOR else MANOR
                val rooms = if (g.compact) 4 else 5
                val roof = beat(m, 0.35) * 3 / 4
                val wall = (15 + 80 * v["walls"]).roundToInt()
                pic.forEachIndexed { r, row -> row.forEachIndexed { c, ch ->
                    if (ch == '^') set(c, r, roof)
                    else if (ch == '#') set(c, r, wall)
                    else if (ch in 'a'..'e') {
                        // Its own turn on the beat; the others stay lit from the last turns, as many as asked.
                        val since = (m.beats - (ch - 'a') * 3).mod(rooms)
                        set(c, r, if (since == 0) 255 else if (since <= v["lit"] * (rooms - 1)) 200 else 0)
                    }
                } }
            }
        }
    }

    /** A dead hand out of the grave: five clawed fingers and a wrist. */
    private val CLAW = art("""
        .....##........
        .....##..##....
        ..#..##..##....
        .##..##..##..#.
        .##..##..##.##.
        .###.##.##..##.
        ..##.##.##.##..
        ..#########.#..
        ...#######.....
        #..########....
        ##.########....
        .##########....
        ..#########....
        ...#######.....
        ....######.....
        ....#####......
        ....#####......
        ....#####......
        ....#####......""")
    private val SMALL_CLAW = art("""
        ...#.#...
        .#.#.#.#.
        .#.#.#.#.
        .#.#.#.#.
        .#######.
        .######.#
        #.######.
        .######..
        ..####...
        ..####...
        ..####...""")

    /** A hand bursts out of the ground on the beat, claws at the air and sinks back. */
    private val graveHand = festive(
        "halloween-hand", "Hand from the grave", "Halloween: a dead hand bursts out of the earth on the beat, clods flying, and sinks back in",
        HOLIDAY, pct("reach", "Reach", 0.8f, MUSIC), pct("clods", "Clods", 0.6f),
    ) { g, v ->
        val rise = Spring(0.0, stiffness = 0.12, damping = 0.74)
        val clods = Particles(if (g.compact) 12 else 40);
        { m ->
            // Out on one beat, in before the one after next.
            val out = m.clock % 2 == 0 || m.phase < 0.3f
            rise.target = if (out) 1.0 else 0.0
            val up = rise.step().coerceIn(0.0, 1.1) * v["reach"]
            val ground = if (g.compact) 10 else 19
            if (m.hit && out) for (k in 0 until (v["clods"] * (if (g.compact) 8 else 28)).roundToInt()) {
                val a = -PI / 2 + (hash01(k, m.beats) - 0.5) * 2.2
                val sp = g.s(0.3 + 0.5 * hash01(m.beats, k))
                clods.spawn(g.c + (hash01(k, 7) - 0.5) * g.s(10.0), ground - 1.0, cos(a) * sp, sin(a) * sp, tag = k)
            }
            clods.step(0.022, g.s(0.03))
            canvas {
                val b = beat(m, 0.5)
                val pic = if (g.compact) SMALL_CLAW else CLAW
                val y = ground + 1 - (pic.size * (0.3 + 0.7 * up)).roundToInt()
                paint(pic, mid - pic[0].length / 2, y, m, b)
                specks(clods, 200, fat = false)
                // The earth: a mound heaped up round the wrist.
                for (x in 0 until size) {
                    val heap = if (abs(x - mid) < g.s(9.0)) (cos(PI / 2 * (x - mid) / g.s(9.0)) * (if (g.compact) 1.0 else 2.4)).roundToInt() else 0
                    val hump = abs(x - mid) in (if (g.compact) 4..5 else 6..9)
                    for (yy in ground - (if (hump) heap else 0)..size) set(x, yy, if ((x * 5 + yy * 3) % 7 == 0) 0 else MID)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Bonfire Night

    /** For a small matrix: the fire low, middling and high, all of one shape; mirrored, it licks the other way. */
    private val SMALL_BONFIRE = listOf(art("""
        ....#....
        ...##..#.
        .#.###.#.
        .#######.
        .##ooo##.
        ..#ooo#.."""), art("""
        ...#.....
        ...##....
        ...##..#.
        #..###.##
        ##.######
        .##ooo##.
        .##ooo##.
        ..#ooo#.."""), art("""
        ....#....
        ...##....
        ...###...
        #..###..#
        #..###.##
        ##.######
        .##ooo##.
        .##ooo##.
        ..#ooo#.."""))
    private val SMALL_LOGS = art("""
        ##.....##
        ..#####..
        ##.....##""")

    private val LOGS = art("""
        ##.............##
        #####.......#####
        ..#####...#####..
        ....#########....
        ..#####...#####..
        #####.......#####""")

    /** A bonfire on crossed logs: three tongues, each a part of the music, round a white-hot heart; embers fly up on beats. */
    private val bonfire = festive(
        "bonfire-fire", "Bonfire", "Bonfire Night: flames leap from crossed logs, the bass in the middle and the treble at the sides, sending up embers on every beat",
        HOLIDAY, pct("height", "Flames", 0.7f), pct("embers", "Embers", 0.6f, MUSIC),
    ) { g, v ->
        val high = List(3) { Spring(0.4, stiffness = 0.14, damping = 0.66) }
        val embers = Particles(if (g.compact) 4 else 14);
        { m ->
            if (m.hit) for (k in 0 until (v["embers"] * (if (g.compact) 2 else 6)).roundToInt()) {
                // Off the sides, where the dark is.
                val side = if ((m.beats + k) % 2 == 0) 1 else -1
                embers.spawn(g.c + side * (if (g.compact) 5.0 else 5.0 + 4.0 * hash01(m.beats, k)), if (g.compact) 3.0 else g.c + 1.0, side * g.s(0.03), -g.s(0.2 + 0.12 * hash01(k + 5, m.beats)))
            }
            embers.step(0.018)
            canvas {
                embers.forEach { i -> light((embers.x[i] + sin(m.frame * 0.1 + i) * 0.6).roundToInt(), embers.y[i].roundToInt(), lv(embers.life[i])) }
                for (k in high.indices) {
                    high[k].target = 0.45 + 0.55 * max(bandAt(m.bands, k / 2.0), 0.9 * m.pulse)
                    high[k].step()
                }
                if (g.compact) {
                    val pose = SMALL_BONFIRE[(high[0].value * v["height"] * 3.2).toInt().coerceIn(0, 2)]
                    val b = beat(m, 0.6)
                    // The heart ('o') is the brightest, the tongues a shade deeper.
                    val flip = (m.t * 2).toInt() % 2 == 1
                    paint(pose.map { it.replace('o', '.') }, 2, 9 - pose.size, m, b * 6 / 10, flip = flip)
                    paint(pose.map { it.replace('#', '.').replace('o', '#') }, 2, 9 - pose.size, m, b, flip = flip)
                    paint(SMALL_LOGS, 2, 9, m, 190)
                    return@canvas
                }
                // The middle one, then left and right: round at the foot, widest a quarter up, drawn out to a tip that sways.
                fun inside(x: Double, y: Double, k: Int, foot: Double, tall: Double, wide: Double): Boolean {
                    val s = (foot - y) / tall // 0 at the foot, 1 at the tip
                    if (s !in 0.0..1.0) return false
                    val belly = if (s < 0.25) kotlin.math.sqrt(1 - 9 * (0.25 - s) * (0.25 - s)) else Math.pow((1 - s) / 0.75, 1.15)
                    val side = if (k == 0) 0.0 else if (k == 1) -5.2 else 5.2
                    return abs(x - g.c - side - (side * 0.2 + 1.5 * sin(m.frame * 0.09 + k * 1.9)) * s * s) <= wide * belly
                }
                val tall = high.mapIndexed { k, h -> 5.0 + (if (k == 0) 17.0 else 9.5) * v["height"] * h.value }
                val outer = beat(m, 0.45) * 6 / 10
                for (y in 0..18) for (x in 0 until size) {
                    if (inside(x.toDouble(), y.toDouble(), 0, 18.4, tall[0] * 0.55, 2.7)) light(x, y, beat(m, 0.75))
                    else if (tall.indices.any { inside(x.toDouble(), y.toDouble(), it, if (it == 0) 18.4 else 17.4, tall[it], if (it == 0) 4.9 else 3.2) }) light(x, y, outer)
                }
                paint(LOGS, 4, 18, m, 190)
            }
        }
    }

    /** A Catherine wheel: it spits sparks along its spin and leaps forward on every beat. */
    private val catherine = festive(
        "bonfire-wheel", "Catherine wheel", "Bonfire Night: a pinned wheel whirls and throws off curls of sparks, faster and further on every beat",
        HOLIDAY, count("jets", "Jets", 1, 4, 2), p("spin", "Spin", -1f, 1f, 0.6f), pct("sparks", "Sparks", 0.7f),
    ) { g, v ->
        val jets = v.int("jets")
        val sparks = Particles(if (g.compact) 60 else 220)
        var angle = 0.0
        var kick = 0.0;
        { m ->
            kick = kick * 0.93 + if (m.hit) 0.07 else 0.0
            angle += v["spin"] * (0.09 + 0.08 * m.energy) + kick * v.way
            val hub = g.s(3.6)
            for (j in 0 until jets) {
                val a = angle + TAU * j / jets
                for (extra in 0 until if (g.compact) 1 else 2) if (hash01(m.frame, j + 30 * extra) < 0.25 + 0.75 * v["sparks"]) {
                    // Out along the rim's tangent, behind the turn.
                    val sp = g.s(0.24 + 0.26 * m.pulse) * (0.75 + 0.5 * hash01(m.frame, j + 9 + 30 * extra))
                    sparks.spawn(g.c + cos(a) * hub, g.c + sin(a) * hub, (cos(a) + v.way * sin(a) * 0.9) * sp, (sin(a) - v.way * cos(a) * 0.9) * sp, tag = 1)
                }
            }
            sparks.step(0.02 + 0.02 * (1 - v["sparks"]), g.s(0.003), 0.985)
            canvas {
                sparks.forEach { i -> light(sparks.x[i].roundToInt(), sparks.y[i].roundToInt(), lv(sparks.life[i] * (0.4 + 0.6 * m.pulse) + 0.05)) }
                polar { d, a -> if (d < 1.2) 255 else if (d < hub && wrap(d * (if (g.compact) 1.2 else 0.9) - v.way * (a - angle) * 1.0, TAU) < 3.4) beat(m) else 0 }
            }
        }
    }

    /** A sparkler: a white-hot head crackling with fine star sparks, wide on the beat, burning down its wire. */
    private val sparkler = festive(
        "bonfire-sparkler", "Sparkler", "Bonfire Night: a sparkler crackles white hot, its star of sparks bursting wide on every beat",
        HOLIDAY, pct("size", "Size", 0.7f), pct("crackle", "Crackle", 0.6f), fadeMs = 340f,
    ) { g, v ->
        { m ->
            canvas {
                val hx = g.c + g.s(1.0); val hy = g.c - g.s(2.0)
                stick(hx, hy, g.c - g.s(6.0), g.last.toDouble(), MID)
                val n = if (g.compact) 12 else 26
                val slot = m.frame / 3
                for (k in 0 until n) {
                    // Every spark lives a few frames, somewhere new each time.
                    val a = TAU * (k + 0.7 * hash01(k, slot)) / n
                    if (hash01(k, slot + 7) > 0.45 + 0.5 * v["crackle"]) continue
                    val long = g.s(3.0) + g.r * v["size"] * (0.25 + 0.75 * m.pulse) * (0.45 + 0.55 * hash01(k, slot + 3))
                    val tip = lv(0.5 + 0.5 * m.pulse)
                    if (k % 2 == 0) stick(hx + cos(a) * long * 0.45, hy + sin(a) * long * 0.45, hx + cos(a) * long, hy + sin(a) * long, tip / 2)
                    val x = (hx + cos(a) * long).roundToInt(); val y = (hy + sin(a) * long).roundToInt()
                    light(x, y, tip)
                    if (!g.compact && k % 3 == 0) for ((dx, dy) in listOf(1 to 1, -1 to 1, 1 to -1, -1 to -1)) light(x + dx, y + dy, tip / 2)
                }
                ball(if (g.compact) (if (m.pulse > 0.4f) 3 else 1) else if (m.pulse > 0.5f) 5 else 3, 255, hx.roundToInt(), hy.roundToInt())
            }
        }
    }

    // ------------------------------------------------------------------ Thanksgiving

    private val TURKEY = art("""
        ....###....
        ...#####...
        ...#-#-#...
        ...##o##...
        ....#oo....
        ....###....
        ..#######..
        .#########.
        ##-#####-##
        ##-#####-##
        ##-#####-##
        .#########.
        ..#######..
        ...o...o...
        ..ooo.ooo..""")
    private val SMALL_TURKEY = art("""
        .###.
        .#o#.
        .###.
        #####
        #####
        #####
        .#.#.""")

    /** A turkey whose tail is the spectrum: a full fan of feathers, each a band, spreading on the beat. */
    private val turkey = festive(
        "thanksgiving-turkey", "Turkey", "Thanksgiving: a turkey struts to the beat before a great fan of a tail, every feather a part of the music",
        HOLIDAY, count("feathers", "Feathers", 5, 11, 9), pct("strut", "Strut", 0.6f, MUSIC),
    ) { g, v ->
        val feathers = if (g.compact) (if (v.int("feathers") < 8) 5 else if (v.int("feathers") < 10) 7 else 9) else v.int("feathers")
        val long = List(feathers) { Spring(0.3, stiffness = 0.2, damping = 0.6) };
        { m ->
            canvas {
                val oy = 16.0
                val spread = PI * 1.16
                val h = DoubleArray(feathers) { k ->
                    long[k].target = max(bandAt(m.bands, abs(2.0 * k / (feathers - 1) - 1)), 0.6 * m.pulse)
                    long[k].step().coerceIn(0.0, 1.1)
                }
                if (g.compact) for (k in 0 until feathers) {
                    // Straight quills, one LED wide, their tips bright.
                    val a = -PI / 2 + (k - (feathers - 1) / 2) * PI / (feathers - 1)
                    val end = 5.0 + 2.4 * h[k]
                    stick(g.c + cos(a) * 3.0, 7.0 + sin(a) * 3.0, g.c + cos(a) * 4.6, 7.0 + sin(a) * 4.6, MID)
                    stick(g.c + cos(a) * 5.0, 7.0 + sin(a) * 5.0, g.c + cos(a) * end, 7.0 + sin(a) * end, beat(m, 0.5))
                } else for (y in 0 until size) for (x in 0 until size) {
                    val dx = x - g.c; val dy = y - oy
                    val d = hypot(dx, dy)
                    val at = (kotlin.math.atan2(dy, dx) + PI / 2).let { wrap(it + PI, TAU) - PI } / spread + 0.5
                    if (at !in 0.0..1.0 || d < 1) continue
                    val k = (at * feathers).toInt().coerceAtMost(feathers - 1)
                    val gap = abs(at * feathers - k - 0.5) * spread / feathers * d // LEDs from the feather's middle
                    val half = d * spread / feathers / 2 - 0.6
                    val end = 11.0 + 5.0 * h[k]
                    // Round at the end: narrower over the last LEDs.
                    val round = if (d > end - half) kotlin.math.sqrt((half * half - (d - end + half) * (d - end + half)).coerceAtLeast(0.0)) else half
                    if (d > end || gap > round.coerceAtLeast(0.35)) continue
                    val tip = d > end - 3.0
                    light(x, y, if (tip) beat(m, 0.5) else MID * 3 / 4)
                }
                val pic = if (g.compact) SMALL_TURKEY else TURKEY
                val x = (swing(m) * v["strut"] * g.s(2.6)).roundToInt()
                val top = size - pic.size - (if (g.compact) 0 else 1)
                for (dy in -1 until pic.size) { val row = pic[max(dy, 0)].trim('.').length; cut(mid + x - row / 2 - 1, top + dy, row + 2) }
                paint(pic, mid + x - pic[0].length / 2, top, m, beat(m, 0.6))
            }
        }
    }

    private val LEAVES = listOf(
        art("""
            ....#....
            ...###...
            .#.###.#.
            .#######.
            #########
            .#######.
            ..#####..
            .###o###.
            ....o....
            ....o...."""),
        art("""
            .....##
            ...####
            ..#####
            .#####.
            .####..
            .o##...
            o......"""),
    )
    private val SMALL_LEAVES = listOf(
        art("""
            ..#..
            #.#.#
            #####
            .###.
            ..o.."""),
        art("""
            ..##.
            .####
            ####.
            .##..
            o...."""),
    )

    /** Autumn leaves rocking down; every beat is a gust that lifts and scatters them. */
    private val leaves = festive(
        "thanksgiving-leaves", "Autumn leaves", "Thanksgiving: leaves rock down through the air and every beat is a gust that lifts them",
        HOLIDAY, count("leaves", "Leaves", 2, 6, 4), pct("gust", "Gust on beats", 0.6f, MUSIC),
    ) { g, v ->
        val n = if (g.compact) v.int("leaves") / 2 + 1 else v.int("leaves")
        val y = DoubleArray(n) { it * (g.n + 10.0) / n }
        val gust = Spring(0.0, stiffness = 0.05, damping = 0.86)
        val pics = if (g.compact) SMALL_LEAVES else LEAVES;
        { m ->
            if (m.hit) gust.kick(g.s(0.75) * v["gust"])
            gust.step()
            canvas {
                for (i in 0 until n) {
                    y[i] = y[i] + g.s(0.1 + 0.08 * m.energy) - gust.speed * 0.25
                    if (y[i] > g.n + 6) y[i] -= g.n + 11.0
                    if (y[i] < -6) y[i] += g.n + 11.0
                    val rock = sin(m.frame * 0.045 + i * 2.1)
                    val x = g.c + ((i * 2 + 1.0) / n - 1) * g.s(8.5) + rock * g.s(3.0) + gust.value * 0.7 * (if (i % 2 == 0) 1 else -1)
                    paintAt(pics[i % 2], x.roundToInt(), y[i].roundToInt(), m, beat(m, 0.4 + 0.12 * (i % 2)), flip = rock > 0)
                }
            }
        }
    }

    /** A pie from above: a slice goes on every beat, until there is none and the next one is served. */
    private val pie = festive(
        "thanksgiving-pie", "Pumpkin pie", "Thanksgiving: a pie from above loses a slice on every beat until a fresh one is served",
        HOLIDAY, count("slices", "Slices", 4, 8, 8), toggle("crust", "Crimped crust", true, LOOK),
    ) { g, v ->
        val slices = v.int("slices").let { if (g.compact) (if (it < 6) 2 else 4) else it }
        val away = Spring(0.0, stiffness = 0.06, damping = 0.8);
        { m ->
            if (m.hit) { away.value = 0.0; away.speed = 0.0 }
            away.target = 1.0
            val out = away.step()
            val gone = m.beats.mod(slices)
            canvas {
                circle(size, MID)
                if (g.compact) {
                    // Halves or quarters with a dark cut between, the taken one sliding off corner first.
                    for (y in -4..4) for (x in -4..4) {
                        if (x == 0 || slices == 4 && y == 0 || x * x + y * y > 20) continue
                        val k = if (slices == 4) (if (x > 0) (if (y < 0) 0 else 1) else if (y > 0) 2 else 3) else if (x > 0) 0 else 1
                        if (k < gone) continue
                        val crust = x * x + y * y > 12
                        val slide = if (k == gone) (out * 3).roundToInt() else 0
                        val dim = if (k == gone) 1 - 0.8 * out.coerceIn(0.0, 1.0) else 1.0
                        val b = (if (crust && !(v.flag("crust") && (x + y) % 2 == 0)) 1.0 else 0.5) * (0.4 + 0.6 * m.pulse) * dim
                        light(mid + x + (if (x > 0) slide else -slide), mid + y + (if (slices == 2) 0 else if (y > 0) slide else -slide), lv(b))
                    }
                    return@canvas
                }
                val r = g.r - if (g.compact) 1.6 else 2.2
                for (y in 0 until size) for (x in 0 until size) for (k in gone until slices) {
                    val mid0 = -PI / 2 + (k + 0.5) * TAU / slices
                    // The slice being taken slides out and fades.
                    val slide = if (k == gone) out * g.r * 0.9 else if (g.compact) 0.0 else 0.4
                    val dx = x - g.c - cos(mid0) * slide; val dy = y - g.c - sin(mid0) * slide
                    val d = hypot(dx, dy)
                    if (d > r || d < 0.3) continue
                    val off = abs(wrap(kotlin.math.atan2(dy, dx) - mid0 + PI, TAU) - PI)
                    if (off > PI / slices || sin(PI / slices - off) * d < (if (g.compact) 0.45 else 0.55)) continue
                    val crust = d > r - (if (g.compact) 1.0 else 2.0)
                    val dotted = crust && v.flag("crust") && ((x + y) % 2 == 0)
                    val b = (if (crust) (if (dotted) 0.35 else 1.0) else 0.55) * (0.45 + 0.55 * m.pulse) * if (k == gone) 1 - 0.8 * out.coerceIn(0.0, 1.0) else 1.0
                    light(x, y, lv(b))
                }
            }
        }
    }

    // ------------------------------------------------------------------ Hanukkah

    /** Nine candles: the middle one first, then one more on every beat, until all of them dance. */
    private val menorah = festive(
        "hanukkah-menorah", "Menorah", "Hanukkah: the candles of the menorah are lit one by one on the beat, until all nine flames dance with the music",
        HOLIDAY, count("nights", "Night", 1, 8, 8), pct("flames", "Flames", 0.6f, MUSIC),
    ) { g, v ->
        { m ->
            canvas {
                val nights = v.int("nights")
                val lit = min(nights, m.beats.mod(nights + 10)) // all lit for ten beats, then from the start
                val b = beat(m, 0.45)
                // Which candle is the nth to be lit: from the outside right inwards, then on to the left.
                fun loud(k: Int) = max(bandAt(m.bands, k / 8.0), 0.6 * m.pulse) * v["flames"]
                if (g.compact) {
                    // The branches in three arcs; the flames stand on the round edge over them.
                    circle(9, b, mid, 6); circle(5, b, mid, 6); cut(0, 0, size, 6)
                    rect(mid, 3, 1, 9, b); rect(mid - 2, 11, 5, 1, b)
                    val flames = listOf(12 to 5, 11 to 3, 10 to 1, 8 to 0, 4 to 0, 2 to 1, 1 to 3, 0 to 5)
                    light(mid, 1, 255); if (loud(8) > 0.3) light(mid, 0, 255)
                    flames.forEachIndexed { k, (x, y) -> if (k < nights) light(x, y, if (k < lit) lv(0.6 + 0.4 * loud(k)) else MID / 3) }
                    return@canvas
                }
                for (y in 11..21) for (x in 0 until size) {
                    val d = hypot(x - g.c, y - 11.0)
                    if ((1..4).any { abs(d - (it * 2.0 + 1)) < 0.5 }) light(x, y, b)
                }
                rect(mid, 8, 1, 14, b); rect(mid - 3, 22, 7, 1, b); rect(mid - 1, 21, 3, 1, b)
                fun candle(x: Int, foot: Int, k: Int, on: Boolean) {
                    rect(x, foot - 1, 1, 2, b)
                    if (on) { val h = 2 + (loud(k) * 3).roundToInt(); rect(x, foot - 2 - h, 1, h, 255) }
                }
                rect(mid - 1, 8, 3, 1, b); candle(mid, 7, 8, true)
                for (k in 0 until 8) { val x = mid + if (k < 4) 9 - 2 * k else -(3 + 2 * (k - 4)); candle(x, 10, k, k < lit) }
            }
        }
    }

    /** The six-pointed star: two triangles laced through each other, lit by turns. */
    private val star = festive(
        "hanukkah-star", "Star of David", "Hanukkah: the two triangles of the star take turns to shine on the beat, its heart glowing with the bass",
        HOLIDAY, pct("size", "Grows on beats", 0.5f, MUSIC), toggle("heart", "Glowing heart", true, LOOK),
    ) { g, v ->
        val grow = Spring(0.0, stiffness = 0.14, damping = 0.7);
        { m ->
            grow.target = m.pulse * v["size"].toDouble()
            val k = grow.step().coerceIn(-0.1, 1.1)
            canvas {
                val r = if (g.compact) (if (k > 0.4) 6.0 else 5.0) else 9.6 + 2.6 * k
                val first = m.beats % 2 == 0
                if (v.flag("heart")) {
                    val glow = max(m.bass, m.pulse) * (if (g.compact) 1.8 else 4.4)
                    leds(lv(0.25 + 0.45 * m.pulse)) { dx, dy -> hypot(dx.toDouble(), dy.toDouble()) <= glow }
                }
                for (s in intArrayOf(-1, 1)) {
                    val b = if ((s == 1) == first) 255 else lv(0.34 + 0.2 * m.pulse)
                    val wide = (r * 0.88).roundToInt(); val foot = (r * 0.5).roundToInt()
                    val tip = mid - s * r.roundToInt(); val base = mid + s * foot
                    for (thick in 0..(if (g.compact) 0 else 1)) {
                        line(mid, tip + s * thick, mid - wide + thick, base, b); line(mid, tip + s * thick, mid + wide - thick, base, b)
                        rect(mid - wide, base - s * thick, 2 * wide + 1, 1, b)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ Christmas

    /** The Christmas tree: baubles light in turn, each row its own band; the star flares on beats. */
    private val tree = festive(
        "christmas-tree", "Christmas tree", "Christmas: a tree whose lights dance with the music, row by row, under a star that flares on every beat",
        HOLIDAY, choice("lights", "Lights", listOf("Twinkle", "Chase", "Music"), 0), toggle("star", "Star", true, LOOK),
    ) { g, v ->
        val style = v.int("lights");
        { m ->
            canvas {
                val top = if (g.compact) 2 else 4
                val tiers = if (g.compact) 3 else 4
                val tall = if (g.compact) 3 else 4
                for (tier in 0 until tiers) for (k in 0 until tall) {
                    val y = top + tier * tall + k
                    val half = if (g.compact) tier + k + (if (tier == 2) 0 else 0) else 1 + tier + k + tier
                    for (dx in -half..half) {
                        val row = tier * tall + k
                        val edge = k == tall - 1
                        // Baubles on a slant, a dark LED round none: the green is dim enough.
                        val bauble = if (g.compact) (dx + 2 * row).mod(4) == 0 && row % 2 == 1 else (dx + row).mod(4) == 0 && row % 2 == 1
                        val i = (dx + 30) * 7 + row
                        val on = when (style) {
                            0 -> hash01(i, m.beats) < 0.55
                            1 -> (row / 2 + m.clock).mod(3) == 0
                            else -> bandAt(m.bands, 1 - row / (tiers * tall - 1.0)) > 0.35
                        }
                        val b = when { bauble && on -> beat(m, 0.6); bauble && g.compact -> 0; edge -> MID + 15; else -> if (g.compact) MID / 2 + 12 else 42 }
                        set(mid + dx, y, b)
                    }
                }
                val foot = top + tiers * tall
                rect(mid - (if (g.compact) 0 else 1), foot, if (g.compact) 1 else 3, if (g.compact) 1 else 3, MID + 15)
                if (v.flag("star")) {
                    val s = beat(m, 0.4)
                    if (g.compact) { light(mid, 1, s); if (m.pulse > 0.4f) { rect(mid - 1, 1, 3, 1, s); light(mid, 0, s) } }
                    else { rect(mid - 2, 2, 5, 1, s); rect(mid, 0, 1, 4, s); rect(mid - 1, 1, 3, 3, s); if (m.pulse > 0.4f) for (d in intArrayOf(-1, 1)) { line(mid + 3 * d, 2, mid + 5 * d, 2, lv(m.pulse * 0.8)); light(mid + 3 * d, 0, s); light(mid + 3 * d, 4, s) } }
                }
            }
        }
    }

    /** The crystal on a small matrix: eight arms, as those alone run straight there, with [branches] kinds of twigs, longer when [grown]. */
    private fun MatrixCanvas.crystal(branches: Int, grown: Boolean, b: Int) {
        val leds = ArrayList<Pair<Int, Int>>()
        for (k in 1..(if (grown) 6 else 5)) { leds += 0 to k; leds += k to 0 }
        for (k in 1..(if (grown) 4 else 3)) leds += k to k
        // Forks near the ends of the upright arms, then a frame round the heart.
        if (branches >= 2) leds += listOf(1 to 4, 4 to 1, 2 to 5, 5 to 2) else leds += listOf(1 to 5, 5 to 1)
        if (branches >= 3) { leds += listOf(1 to 2, 2 to 1); leds -= setOf(0 to 1, 1 to 0, 1 to 1) }
        for ((x, y) in leds) for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) light(mid + sx * x, mid + sy * y, b)
    }

    /** A six-armed snow crystal that grows its branches on the beat, snow falling behind it. */
    private val snowflake = festive(
        "christmas-snowflake", "Snowflake", "Christmas: a snow crystal grows new branches on every beat while snow falls round it",
        HOLIDAY, count("branches", "Branches", 1, 3, 2), toggle("snow", "Falling snow", true, LOOK),
    ) { g, v ->
        val snow = Falling(if (g.compact) 7 else 22, g.n)
        val grow = Spring(0.7, stiffness = 0.1, damping = 0.72)
        val branches = v.int("branches");
        { m ->
            grow.target = 0.62 + 0.38 * max(m.pulse, 0.5f * m.energy)
            val r = grow.step() * (g.r - 0.5)
            snow.step(g.s(0.07 + 0.1 * m.pulse), 0.02)
            canvas {
                val b = beat(m, 0.45)
                val near = ArrayList<Triple<Double, Double, Pair<Double, Double>>>()
                for (k in 0 until 6) {
                    val a = -PI / 2 + k * PI / 3
                    near += Triple(0.0, 0.0, cos(a) * r to sin(a) * r)
                    for (j in 1..branches) {
                        val at = r * (if (branches == 1) 0.62 else 0.34 + 0.5 * (j - 1) / (branches - 1.0) + 0.04)
                        val long = r * (if (g.compact) 0.34 else 0.36) * (1.15 - 0.3 * j / branches)
                        for (s in intArrayOf(-1, 1)) near += Triple(cos(a) * at, sin(a) * at, cos(a) * at + cos(a + s * PI / 3) * long to sin(a) * at + sin(a + s * PI / 3) * long)
                    }
                }
                if (v.flag("snow")) snow.forEach { i, x, y -> light(x, y, if (i % 3 == 0) MID + 30 else MID / 2 + 12) }
                if (g.compact) crystal(v.int("branches"), r > 4.7, b)
                else for ((x0, y0, to) in near) stick(g.c + x0, g.c + y0, g.c + to.first, g.c + to.second, b)
                light(mid, mid, 255)
            }
        }
    }

    private val BELL = art("""
        ......#......
        ....#####....
        ...#######...
        ..#########..
        ..#########..
        ..#########..
        ..#########..
        ..#########..
        ..#########..
        ..#########..
        .###########.
        #############
        #############""")
    private val SMALL_BELL = art("""
        ...#...
        .#####.
        .#####.
        .#####.
        .#####.
        #######""")

    /** A bell swinging from beat to beat, its clapper late, rings of sound on each stroke. */
    private val bell = festive(
        "christmas-bell", "Jingle bell", "Christmas: a bell swings from side to side and strikes on every beat, its ring spreading out",
        HOLIDAY, pct("swing", "Swing", 0.7f), toggle("sound", "Sound waves", true, LOOK),
    ) { g, v ->
        val bow = if (g.compact) SMALL_BELL else BELL;
        { m ->
            canvas {
                val lean = swing(m) * v["swing"] * (if (g.compact) 0.45 else 0.62)
                val hang = if (g.compact) 1.0 else 3.0
                val b = beat(m, 0.4)
                if (g.compact) {
                    // Turned, so few LEDs lose the bell's shape: it slides from side to side, rows further down going further.
                    val far = lean / 0.45 * 2.4
                    bow.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c == '#') light(mid - row.length / 2 + x - (far * (y + 2) / (bow.size + 2)).roundToInt(), 1 + y, b) } }
                    light(mid - (far * 1.5).roundToInt(), 2 + bow.size, 255)
                } else {
                // Turned about the point it hangs from.
                val ca = cos(lean); val sa = sin(lean)
                for (y in 0 until size) for (x in 0 until size) {
                    val dx = x - g.c; val dy = y - hang
                    val bx = (dx * ca + dy * sa + bow[0].length / 2).roundToInt(); val by = (-dx * sa + dy * ca).roundToInt()
                    if (bow.getOrNull(by)?.getOrNull(bx) == '#') light(x, y, b)
                }
                val drop = bow.size + if (g.compact) 1.0 else 1.5
                val clap = -lean * 0.35 + lean
                ball(if (g.compact) 1 else 3, 255, (g.c - sin(clap) * drop).roundToInt(), (hang + cos(clap) * drop).roundToInt())
                }
                if (v.flag("sound")) {
                    val out = m.phase * g.s(5.0)
                    val side = if (m.clock % 2 == 0) 1 else -1 // the side it struck
                    val r = g.r * 0.72 + out
                    if (m.phase < 0.7f) polar { d, a -> if (abs(d - r) < 0.55 && cos(a) * side < -0.8) lv(0.9 * (1 - m.phase)) else 0 }
                }
            }
        }
    }

    private val SNOWMAN = art("""
        .....ooooooo.....
        .....ooooooo.....
        .....ooooooo.....
        ...ooooooooooo...
        .....#######.....
        ....##-###-##....
        ....####o####....
        ....##-###-##....
        .....##---##.....
        .....ooooooo.....
        ....#####oo##....
        o..######oo###..o
        .oo###########oo.
        ..######-######..
        ..#############..
        ..######-######..
        ..#############..
        ...###########...""")
    /** The hat's three rows sit on a whole head; hat and head lean together over a body that stays. */
    private val SMALL_SNOWMAN = TrendKit.half("""
        ....ooo
        ....ooo
        ..ooooo
        ...####
        ...#-##
        ...####
        ....###
        ..#####
        .######
        .#####-
        .######
        ..#####""")

    /** A snowman bopping under his hat while the snow comes down. */
    private val snowman = festive(
        "christmas-snowman", "Snowman", "Christmas: a snowman bops to the beat and tips his hat while snow swirls down",
        HOLIDAY, pct("dance", "Dance", 0.6f, MUSIC), pct("snow", "Snow", 0.6f),
    ) { g, v ->
        val pic = SNOWMAN
        val snow = Falling((34 * v["snow"]).roundToInt(), g.n)
        val hatRows = 4
        var fallen = 0.0;
        { m ->
            snow.step(g.s(0.07 + 0.08 * m.energy + 0.08 * m.pulse), g.s(0.03) * swing(m))
            if (g.compact) canvas {
                val lean = (swing(m) * v["dance"] * 1.2).roundToInt()
                SMALL_SNOWMAN.forEachIndexed { y, row -> paint(listOf(row), if (y < 7) lean else 0, y, m, beat(m, 0.6)) }
                // Now and then one flake down either side, always clear of him.
                fallen += (0.04 + 0.04 * m.energy) * v["snow"]
                if (v["snow"] > 0) for ((k, x) in intArrayOf(0, size - 1).withIndex()) light(x, 4 + wrap(fallen + k * 5, 10.0).toInt().let { if (it < 4) it else size }, MID)
            } else canvas {
                snow.forEach { i, x, y -> light(x, y, if (i % 2 == 0) MID + 30 else MID / 2 + 12) }
                val x = mid - pic[0].length / 2
                val lean = swing(m) * v["dance"] * 2.4
                val tip = if (hop(m) * v["dance"] > 0.45) 1 else 0
                val top = 4
                pic.forEachIndexed { k, row ->
                    // He leans from the waist: the higher, the further; the hat jumps between beats.
                    val dx = (lean * (1 - k / (pic.size - 1.0))).roundToInt()
                    val y = top + k - if (k < hatRows) tip else 0
                    val first = row.indexOfFirst { it != '.' }; val last = row.indexOfLast { it != '.' }
                    cut(x + dx + first - 1, y, last - first + 3)
                    paint(listOf(row), x + dx, y, m, beat(m, 0.5))
                }
                rect(0, g.last - 2, size, 3, MID)
            }
        }
    }

    /** By the calendar, from New Year to Christmas. */
    val all: List<RingtoneEffect> = listOf(
        countdown, midnight, cheers, popper, arrow, floating, rose, shamrock, luckyClover, potOfGold, /* hat, */ egg, bunny, hopping, /* peeking, */ chick,
        starburst, torch, pumpkin, ghost, bats, spider, witch, skull, cauldron, manor, graveHand, bonfire, catherine, sparkler, turkey, leaves, pie,
        menorah, star, tree, snowflake, bell, snowman,
    )
}
