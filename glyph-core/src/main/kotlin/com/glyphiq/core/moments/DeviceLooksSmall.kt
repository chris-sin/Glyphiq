package com.glyphiq.core.moments

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.moments.DeviceLooks.drift
import com.glyphiq.core.moments.DeviceLooks.shaking
import com.glyphiq.core.render.DIE_PIPS
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.insideStar
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.window
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Torch and Shake's own looks redrawn for a small matrix (13×13), LED by LED (`render/Pixels.kt`):
 * the same ideas and settings as [DeviceLooks], each shape on whole LEDs with a dark LED around it.
 */
internal object DeviceLooksSmall {
    /** A brightness that full Contrast shows as [level] (0..1) of full: for a second part that only glows, a dark LED away from the rest. */
    private fun glow(level: Double) = (MAX_BRIGHTNESS * MatrixCanvas.CRISP_FULL * level).roundToInt()

    /** [t] in steps of [ms]: which pose is held. */
    private fun step(t: Long, ms: Long) = (t / ms).toInt()

    private fun MatrixCanvas.row(xs: IntRange, y: Int, brightness: Int = MAX_BRIGHTNESS) = xs.forEach { light(it, y, brightness) }
    private fun MatrixCanvas.column(x: Int, ys: IntRange, brightness: Int = MAX_BRIGHTNESS) = ys.forEach { light(x, it, brightness) }

    /** Lights every LED where [inside]: for shading, so usually with [MomentFrame.shade]. */
    private fun MatrixCanvas.where(brightness: Int, inside: (x: Int, y: Int) -> Boolean) {
        if (brightness > 0) for (y in 0 until size) for (x in 0 until size) if (inside(x, y)) light(x, y, brightness)
    }

    /** A flame standing on row [base], [h] rows tall and 3 LEDs wide, its tip [lean] LEDs aside. */
    private fun MatrixCanvas.flame(cx: Int, base: Int, h: Int, lean: Int) {
        for (i in 0 until h) if ((i + 0.5) / h < 0.6) row(cx - 1..cx + 1, base - i) else light(cx + if (i == h - 1) lean else 0, base - i)
    }

    // ------------------------------------------------------------------ torch (held)

    fun beam(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.row(4..8, 9)
        for (y in 10..12) c.row(5..7, y)
        val sway = if (m.flag("sweep")) sin(2 * PI * t / 3000.0) else 0.0
        // Row by row up the cone: its middle leans with the sweep, its two edges open 2:1.
        fun middle(y: Int) = 6 + (sway * (8 - y) / 2.6).roundToInt()
        fun half(y: Int) = 2 + (8 - y) / 2
        for (y in 2..7) for (side in listOf(-1, 1)) c.light(middle(y) + side * half(y), y)
        val n = m.num("waves", 2f).toInt()
        for (k in 0 until n) {
            val y = 7 - (wrap(t / 1500.0 + k.toDouble() / n, 1.0) * 7).toInt()
            c.row(middle(y) - half(y) + 2..middle(y) + half(y) - 2, y)
        }
        c.where(m.shade(80)) { x, y -> y < 8 && abs(x - middle(y)) < half(y) }
    }

    private val LIGHTHOUSE = art("""
        ..#..
        .###.
        .....
        ..#..
        .....
        #####
        .###.
        .#.#.
        .###.
        #####""")

    fun lighthouse(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.icon(LIGHTHOUSE, 6, 5)
        // The beam turns round the tower: long at the side, short as it comes towards you.
        val beams = m.num("beams", 1f).toInt()
        for (b in 0 until beams) {
            val turn = sin(2 * PI * (t / 3000.0 + b * 0.5))
            val side = if (turn < 0) -1 else 1
            val reach = (5 * abs(turn)).roundToInt()
            if (reach < 2) c.row(5..7, 3)
            for (d in 2..reach) for (dy in if (d < 4) 0..0 else -1..1) c.light(6 + side * d, 3 + dy)
            c.where(m.shade(60)) { x, y -> side * (x - 6) in 2..reach && abs(y - 3) <= 2 }
        }
        if (m.flag("sea")) {
            val s = step(t, 300)
            for (x in 1..11) if ((x + s) % 4 != 0) c.light(x, 11)
        }
        c.light(6, 7, m.shade(60))
    }

    private val LANTERN = art("""
        ...###...
        ..#...#..
        ..#####..
        .#######.
        #.......#
        #.......#
        #.......#
        #.......#
        #.......#
        #.......#
        .#######.
        ..#####..""")

    fun lantern(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.icon(LANTERN)
        val k = m.num("flicker", 0.5f)
        val h = (3.8 + 1.6 * k * drift(t, 7, 900.0)).roundToInt().coerceIn(2, 4)
        c.flame(6, 8, h, (1.6 * k * drift(t, 8, 1300.0)).roundToInt().coerceIn(-1, 1))
        c.where(m.shade(50)) { x, y -> x in 3..9 && y in 4..9 }
    }

    fun candle(c: MatrixCanvas, t: Long, m: MomentFrame) {
        for (y in 9..12) c.row(5..7, y)
        c.column(6, 7..8)
        c.flame(6, 6, if (drift(t, 4, 800.0) > -0.2) 5 else 4, (1.2 * drift(t, 3, 1500.0)).roundToInt())
        // The glow: a halo breathing round the flame, open where the candle stands.
        if (m.flag("halo")) {
            c.circle(9, glow(0.35 + 0.65 * breathe(t, 2000)), 6, 4)
            for (x in listOf(4, 7)) c.cut(x, 8, 2)
        }
        c.where(m.shade(40)) { x, y -> hypot(x - 6.0, y - 4.0) < 4 }
    }

    /** The bulb's rays, the nearest LED then the one it grows by; more of them as the setting rises. */
    private val BULB_RAYS = listOf(
        listOf(listOf(6 to 1, 6 to 0), listOf(1 to 6, 0 to 6), listOf(11 to 6, 12 to 6)),
        listOf(listOf(2 to 2), listOf(10 to 2)),
        listOf(listOf(2 to 9, 1 to 10), listOf(10 to 9, 11 to 10)),
        listOf(listOf(4 to 1, 4 to 0), listOf(8 to 1, 8 to 0), listOf(1 to 4, 0 to 4), listOf(11 to 4, 12 to 4)),
    )

    fun bulb(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.circle(7, cy = 6)
        c.row(5..7, 10)
        c.row(5..7, 11)
        c.light(6, 12)
        c.light(5, 6)
        c.light(6, 5)
        c.light(7, 6)
        val long = breathe(t, 1600) > 0.5
        val sets = (m.num("rays", 8f).toInt() / 2 - 1).coerceIn(1, 4)
        for (ray in BULB_RAYS.take(sets).flatten()) for ((x, y) in if (long) ray else ray.take(1)) c.light(x, y)
        c.where(m.shade(60)) { x, y -> hypot(x - 6.0, y - 6.0) < 3 }
    }

    fun spot(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val d = m.num("size", 5f).toInt() / 2 * 2 + 1
        val reach = 5.6 - d / 2
        c.ball(d, cx = (6 + reach * sin(2 * PI * t / 4100.0)).roundToInt(), cy = (6 + reach * sin(2 * PI * t / 2900.0 + 1.0)).roundToInt())
        c.rim(m.shade(60))
    }

    fun fireflies(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("count", 7f).toInt()
        for (i in 0 until n) {
            // Each wanders round its own part of the circle, so they never crowd.
            val (hx, hy) = c.pointAt(5.4 * sqrt((i + 0.5) / n), i * 0.382)
            val x = (hx + 1.6 * drift(t, 20 + i, 5000.0)).roundToInt()
            val y = (hy + 1.6 * drift(t, 40 + i, 6300.0)).roundToInt()
            val glow = 0.5 + 0.62 * sin(2 * PI * t / (1800.0 + i * 170) + i)
            c.light(x, y, (MAX_BRIGHTNESS * glow).roundToInt())
        }
        c.rim(m.shade(50))
    }

    fun star(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val p = m.num("points", 5f).toInt()
        // Quarter steps of a point: the poses that sit cleanly on the grid (a 5-point star points up, right, down, left).
        val turns = step(t, 600).toDouble() / (4 * p)
        val r = 5.6 + 1.0 * breathe(t, 1800)
        c.where(MAX_BRIGHTNESS) { x, y -> insideStar(x.toDouble(), y.toDouble(), 6.0, 6.0, r, p, turns, 0.45) }
        c.cut(6, 6)
        c.light(6, 6, m.shade(80))
    }

    fun floodlight(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val reach = POOL_REACH[m.num("rings", 4f).toInt() - 2]
        val r2 = POOL[(reach * breathe(t, 3000)).roundToInt()]
        c.where(MAX_BRIGHTNESS) { x, y -> (x - 6) * (x - 6) + (y - 6) * (y - 6) <= r2 }
        c.where(m.shade(40)) { _, _ -> true }
    }

    /** The pool's discs (radius squared), the round ones, each only a little bigger so none flashes on. */
    private val POOL = intArrayOf(2, 5, 10, 13, 20, 26, 29, 34, 37, 42)
    private val POOL_REACH = intArrayOf(2, 4, 6, 9)

    fun campfire(c: MatrixCanvas, t: Long, m: MomentFrame) {
        // Two logs, one on the other, and the fire over them: its two poses, then the same mirrored.
        c.row(2..10, 10)
        c.row(4..8, 12)
        val pose = step(t, 170) % 4
        val fire = FIRES[m.num("flames", 3f).toInt().coerceIn(1, 3) - 1][pose % 2]
        c.sprite(if (pose >= 2) fire.map { it.reversed() } else fire, 2, 9 - fire.size)
        if (m.flag("sparks")) for (k in 0 until 2) {
            val at = t + k * 1050
            c.light(if ((at / 2100 + k) % 2 == 0L) 2 + k else 10 - k, 4 - (at % 2100 / 420).toInt())
        }
        c.where(m.shade(50)) { _, y -> y == 11 }
    }

    /** One, two and three tongues of one solid fire, two poses each. */
    private val FIRES = listOf(
        listOf(art("""
            .....#...
            ....##...
            ....##...
            ...###...
            ...####..
            ..#####..
            ..#####..
            ...###..."""), art("""
            .........
            ...#.....
            ...##....
            ...###...
            ..####...
            ..#####..
            ..#####..
            ...###...""")),
        listOf(art("""
            ..#......
            ..##.....
            .###..#..
            .###..##.
            .####.##.
            .#######.
            .#######.
            ..#####.."""), art("""
            .........
            .##......
            .##....#.
            .###..##.
            .####.##.
            .#######.
            .#######.
            ..#####..""")),
        listOf(art("""
            .....#...
            ....##...
            ...###...
            .#.####..
            .##.###.#
            .########
            .#######.
            ..#####.."""), art("""
            .........
            ....#....
            ....##...
            .#.###.#.
            ##.###.##
            #########
            .#######.
            ..#####..""")),
    )

    // ------------------------------------------------------------------ shake (once)

    fun snowGlobe(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.circle(11, cy = 5)
        c.row(3..9, 11)
        c.row(4..8, 12)
        val n = (3 + m.num("flakes", 12f) / 3).roundToInt()
        val fall = smooth(window(t, 500, 1900))
        for (i in 0 until n) {
            val a = 2 * PI * (i * 0.382 + t / 1300.0 * (1 - fall))
            val r = 3.6 * sqrt((i + 0.7) / n)
            val (px, py) = DRIFT[i]
            val x = 6 + r * sin(a) + (px - r * sin(a)) * fall
            val y = 5 - r * cos(a) + (py + r * cos(a)) * fall
            c.light(x.roundToInt(), y.roundToInt())
        }
        c.where(m.shade(50)) { x, y -> hypot(x - 6.0, y - 5.0) < 5 }
    }

    /** Where the settled snow lies, from the globe's middle: a drift filled from the bottom row. */
    private val DRIFT = listOf(0 to 3, -1 to 3, 1 to 3, -2 to 3, 2 to 3, 0 to 2, -1 to 2, 1 to 2, 0 to 1, -2 to 2, 2 to 2)

    fun dice(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("dice", 2f).toInt()
        val s = shaking(t)
        val pose = step(t, 130)
        for (d in 0 until n) {
            val rolling = s > 0.12
            val pips = DIE_PIPS[if (rolling) (hash01(pose, d) * 6).toInt() else (hash01(17, d) * 6).toInt()]
            val cy = 6 + (s * 2.6 * drift(t, 90 + d, 320.0)).roundToInt()
            // Two dice tumble in turn: one on its corner while the other lies flat.
            val tilted = rolling && (pose + d) % 2 == 0
            if (n == 1) {
                val r = if (tilted) 5 else 4
                c.where(MAX_BRIGHTNESS) { x, y ->
                    val dx = abs(x - 6)
                    val dy = abs(y - cy)
                    if (tilted) dx + dy == r else maxOf(dx, dy) == r && dx + dy < 2 * r
                }
                if (tilted) c.light(6, cy) else for ((px, py) in pips) c.light(6 + 2 * px, cy + 2 * py)
                c.where(m.shade(50)) { x, y -> if (tilted) abs(x - 6) + abs(y - cy) < r else maxOf(abs(x - 6), abs(y - cy)) < r }
            } else {
                val cx = 3 + 6 * d
                c.where(MAX_BRIGHTNESS) { x, y -> x != 6 && if (tilted) abs(x - cx) + abs(y - cy) <= 3 else maxOf(abs(x - cx), abs(y - cy)) <= 2 }
                for ((px, py) in if (tilted) DIE_PIPS[0] else pips) {
                    c.cut(cx + px, cy + py)
                    c.light(cx + px, cy + py, m.shade(80))
                }
            }
        }
    }

    fun jelly(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val k = 5 * m.num("wobble", 0.25f) * shaking(t)
        // Squashed wide, at rest or stretched tall, its top swaying while its foot stays put.
        val squash = (k * sin(t * 0.021)).roundToInt().coerceIn(-1, 1)
        val half = 4 + squash
        val top = 3 + 2 * squash
        val sway = k * 1.2 * sin(t * 0.013)
        fun shift(y: Int) = (sway * (10 - y) / 8).roundToInt().coerceIn(-1, 1).let { if (half == 5) 0 else it }
        for (y in top..10) {
            val x = 6 + shift(y)
            if (y == top || y == 10) c.row(x - half + 2..x + half - 2, y)
            else (if (y == top + 1 || y == 9) half - 1 else half).let { w -> c.light(x - w, y); c.light(x + w, y) }
            c.row(x - half + 1..x + half - 1, y, m.shade(60))
        }
        if (m.flag("face")) {
            // Smiling; surprised (a round mouth) when squashed, its eyes closer when stretched thin.
            val eyes = if (squash < 0) 4 else top + 2
            val apart = if (squash < 0) 1 else 2
            for (side in listOf(-apart, apart)) {
                c.light(6 + shift(eyes) + side, eyes)
                if (squash == 0) c.light(6 + shift(7) + side, 7)
            }
            val mouth = if (squash > 0) 0 else 1
            c.row(6 + shift(8) - mouth..6 + shift(8) + mouth, 8)
        }
    }

    fun maraca(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val s = shaking(t)
        val tilt = (1.4 * s * sin(t * 0.02)).roundToInt()
        val cx = 6 + tilt
        val cy = if (tilt == 0) 4 else 5
        c.circle(9, cx = cx, cy = cy)
        for (y in cy + 5..12) c.light(if (tilt == 0) 6 else if (y == 10) 6 else 6 - tilt, y)
        val n = m.num("beads", 5f).toInt()
        val beads = if (s < 0.3) PILE else step(t, 110).let { p -> LEAPS[p % 2].sortedBy { (x, y) -> hash01(p, x * 7 + y) } }
        for ((x, y) in beads.take(n)) c.light(cx + x, cy + y)
        c.where(m.shade(50)) { x, y -> hypot((x - cx).toDouble(), (y - cy).toDouble()) < 4 }
    }

    /** The maraca's beads lying still, filled from the bottom. */
    private val PILE = listOf(0 to 2, -1 to 2, 1 to 2, 0 to 1, -1 to 1, 1 to 1, -2 to 1, 2 to 1)

    /** Where beads can be in mid-air: every other LED inside the head, and the ones between, in turn. */
    private val LEAPS = List(2) { odd ->
        (-2..2).flatMap { y -> (-2..2).map { it to y } }.filter { (x, y) -> abs(x + y) % 2 == odd && abs(x) + abs(y) < 4 }
    }

    fun seismograph(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("lines", 1f).toInt()
        val amp = listOf(5, 2, 1)[n - 1]
        val now = step(t, 90)
        for (line in 0 until n) {
            val base = listOf(listOf(6), listOf(3, 9), listOf(2, 6, 10))[n - 1][line]
            // A reading every second column, up and down in turn, so the strokes stay apart.
            fun reading(k: Int): Int {
                val s = if (k < 0) 0.0 else shaking(k * 90L)
                return base + ((if (k / 2 % 2 == 0) -amp else amp) * s * (0.45 + 0.55 * hash01(k + line * 997, 11))).roundToInt()
            }
            var k = Math.floorDiv(now - 13, 2) * 2
            while (k <= now) {
                c.line(k - now + 12, reading(k), k - now + 14, reading(k + 2))
                k += 2
            }
        }
        c.rim(m.shade(60))
    }

    private val BOTTLE = art("""
        ..###..
        ..#.#..
        ..#.#..
        .#...#.
        #.....#
        #.....#
        #.....#
        #.....#
        #.....#
        .#####.""")

    fun soda(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val shake = if (t < 700) (1.2 * sin(t * 0.025)).roundToInt() else 0
        c.icon(BOTTLE, 6 + shake, 7)
        val n = (m.num("bubbles", 8f) / 2 + 1).toInt()
        val fizz = window(t, 100, 1700)
        if (fizz < 1) for (i in 0 until n) {
            val y = (10 - 11.9 * wrap(fizz * (1.2 + hash01(i, 12)) * 1.6 + i.toDouble() / n, 1.0)).roundToInt()
            // Up its own column, together through the neck, then apart as spray.
            val lane = (i * 2) % 3 - 1
            c.light(6 + shake + (if (y > 5) lane else if (y > 1) 0 else lane * (2 - y)), y)
        }
        c.where(m.shade(50)) { x, y -> abs(x - 6 - shake) <= 2 && y in 6..10 }
    }

    fun jingle(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val s = shaking(t)
        val swing = s * sin(t * 0.016)
        SmallSprites.BELL.forEachIndexed { i, row -> c.sprite(listOf(row), 2 + (1.7 * swing * i / 7).roundToInt(), 1 + i) }
        // The sound leaves on the side the bell swings away from.
        if (m.flag("waves") && s > 0.25 && abs(swing) > 0.32) {
            val x = if (swing > 0) 0 else 12
            c.column(x, 5..7)
            for (y in listOf(4, 8)) c.light(if (swing > 0) 1 else 11, y)
        }
        c.rim(m.shade(60))
    }

    fun scatter(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("dots", 12f).toInt().let { if (it <= 10) 8 else if (it <= 15) 12 else 16 }
        val s = shaking(t)
        for (i in 0 until n) {
            // The ring is the matrix's edge: a shaken dot flies in and round, and back out.
            val push = s * abs(sin(t * 0.009 + i * 1.3))
            val (x, y) = c.pointAt(6 - (2 + 3.5 * hash01(i, 21)) * push, i.toDouble() / n + 0.12 * push * (2 * hash01(i, 22) - 1))
            c.light(x.roundToInt(), y.roundToInt())
        }
        if (t > 1300) c.light(6, 6)
        if (t > 1450) for ((x, y) in listOf(5 to 6, 7 to 6, 6 to 5, 6 to 7)) c.light(x, y)
        c.where(m.shade(60)) { x, y -> hypot(x - 6.0, y - 6.0) < 4 }
    }

    fun spring(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("coils", 3f).toInt().coerceAtMost(4)
        val top = (if (n == 4) 9 else 8) + (2 * shaking(t) * sin(t * 0.014)).roundToInt().coerceIn(-1, if (n == 4) 1 else 2)
        c.row(4..8, 0)
        for (y in top..top + 2) c.row(3..9, y)
        // Coils seen from the side: bars joined at alternate ends, spread over whatever room there is.
        val coils = List(n) { k -> (0.5 + (top - 1) * (k + 0.5) / n).roundToInt() }
        for (y in coils) c.row(4..8, y)
        c.column(6, 1 until coils.first())
        for (k in 1 until n) c.column(if (k % 2 == 1) 8 else 4, coils[k - 1]..coils[k])
        c.column(6, coils.last() until top)
        c.where(m.shade(60)) { x, y -> x in 5..7 && y in 1 until top }
    }

    fun word(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val k = m.num("jitter", 0.7f) * shaking(t) * 1.4
        val pose = step(t, 100)
        "SHAKE".forEachIndexed { i, ch ->
            val upper = i < 3
            fun hop(seed: Int) = if (hash01(pose, i + seed) < k) 1 else 0
            // Two rows; a letter hops away from its neighbours, never into them.
            val x = (if (upper) 1 + 4 * i else 3 + 4 * (i - 3)) + if (upper) 0 else hop(50) * (if (i == 3) -1 else 1)
            c.sprite(PixelFont.glyph(ch), x, if (upper) 1 - hop(0) else 7 + hop(0))
        }
        c.rim(m.shade(60))
    }
}
