package com.glyphiq.core.moments

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.window
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** In a call's looks on a small matrix ([CallLooks]): the same quiet motion, in whole LEDs. */
internal object CallLooksSmall {
    private const val FULL = 255


    private val TALKING = art("""
        .#####.
        #######
        #######
        #######
        .#####.
        .#.....""")
    private val LISTENING = art("""
        .###.
        #####
        .###.
        .#...""")

    fun timer(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val ms = longArrayOf(10_000, 30_000, 60_000)[m.num("round", 2f).toInt().coerceIn(0, 2)]
        val q = (t % ms).toDouble() / ms
        // Twelve marks, joined up as the round goes on.
        c.rimFill(q, m.shade(60))
        c.rimDots(12) { FULL }
        for (i in 0 until (t / ms).toInt().coerceAtMost(12)) {
            val (x, y) = c.pointAt(4.3, i / 12.0)
            c.light(x.roundToInt(), y.roundToInt())
        }
        if (m.flag("hand")) c.hand(q, 3)
        c.light(c.mid, c.mid)
    }

    fun chat(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val speaker = (t % 3000 / 1500).toInt()
        // Between turns both are small for a moment, so the swelling shows.
        val swollen = t % 1500 in 130..1370
        for (side in 0..1) {
            val big = side == speaker && swollen
            val art = (if (big) TALKING else LISTENING).let { a -> if (side == 0) a else a.map { it.reversed() } }
            val x = if (side == 0) 1 else 12 - art[0].length
            val y = if (side == 0) (if (big) 1 else 2) else 12 - art.size
            c.sprite(art, x, y)
            if (big && m.flag("dots")) for (k in 0..2) c.set(x + 1 + 2 * k, y + 2, m.shade(60))
        }
    }

    /** The receiver, bottom left; its waves leave from the earpiece's hollow towards the top right. */
    fun handset(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.sprite(SmallSprites.RECEIVER, 1, 3)
        val n = m.num("waves", 2f).toInt()
        val step = t / 600
        val ease = window(t % 600, 0, 200)
        for (k in 0..2) {
            fun lit(at: Long) = if (Math.floorMod(at - k, 4L) < n) 1.0 else 0.0
            val b = m.fade(lit(step - 1) * (1 - ease) + lit(step) * ease)
            val x = intArrayOf(7, 8, 10)[k]
            val y = intArrayOf(5, 3, 2)[k]
            c.line(x - 1, y - 1, x + 1, y + 1, b)
            if (k == 1) c.light(x + 2, y + 2, b)
        }
        c.rim(m.shade(60))
    }

    /** A wave travelling a whole LED at a time under a swelling and fading envelope, so its line stays joined and never shimmers. */
    fun voice(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val step = t / 120
        val swell = m.num("height", 4f) * 0.8 * (0.5 + 0.5 * sin(2 * PI * t / 4000))
        fun row(x: Int): Int {
            val u = (x - step % 12).toDouble()
            return c.mid - (swell * sin(PI * x / 12) * sin(PI * u / 3) * (0.75 + 0.25 * sin(PI * u / 6))).roundToInt()
        }
        for (x in 1 until c.size) c.line(x - 1, row(x - 1), x, row(x))
        c.rect(0, c.mid, c.size, 1, m.shade(60))
    }

    fun duet(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val r = 2.6 + (m.num("apart", 5f) - 3) * 0.48
        val turn = t / 5000.0
        for (k in 0..1) {
            fun at(behind: Double) = c.pointAt(r, turn + k * 0.5 - behind / (2 * PI * r)).let { (x, y) -> x.roundToInt() to y.roundToInt() }
            val (x, y) = at(0.0)
            c.ball(3, cx = x, cy = y)
            if (m.flag("trail")) for (d in listOf(3.0, 4.6)) at(d).let { (tx, ty) -> c.light(tx, ty) }
        }
        c.ring(r, m.shade(50))
    }

    fun tinCans(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val k = m.num("hum", 0.5f) * 2.2
        fun row(x: Int) = c.mid + (k * sin(PI * (x - 2) / 8) * sin(t * 0.006 + x * 0.8)).roundToInt()
        for (x in 3..10) c.line(x - 1, row(x - 1), x, row(x))
        // Each can: its open mouth outwards, tapering to the end the string is knotted in.
        for (x in listOf(0, 11)) c.rect(x, 4, 2, 5)
        for (x in listOf(2, 10)) c.rect(x, 5, 1, 3)
        c.rect(3, c.mid, 7, 1, m.shade(50))
    }

    /** The two words fill the matrix; the frame is a tally light under them, drawing out and in. */
    fun onAir(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.textCentered("ON", 0)
        c.textCentered("AIR", 6)
        if (m.flag("frame")) {
            val half = (2 * (0.5 + 0.5 * sin(2 * PI * t / 3000))).roundToInt()
            c.rect(c.mid - half, 12, 2 * half + 1, 1)
        }
        c.rim(m.shade(50))
    }

    fun signal(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val n = m.num("bars", 4f).toInt()
        val w = intArrayOf(3, 2, 1)[(n - 3).coerceIn(0, 2)]
        val x0 = (c.size - (n * (w + 1) - 1)) / 2
        val at = t % 3200 * n / 3200.0
        for (i in 0 until n) {
            // A bar not reached yet is just its foot.
            val h = (9.0 * (i + 1) / n).roundToInt()
            val up = 1 + ((h - 1) * window(((at - i) * 3200 / n).toLong(), 0, 250)).roundToInt()
            c.rect(x0 + i * (w + 1), 11 - h, w, h, m.shade(70))
            c.rect(x0 + i * (w + 1), 11 - up, w, up)
        }
    }

    /** A solid globe and the satellites round it on the matrix's edge: two bright LEDs and a dimmer trail. */
    fun satellite(c: MatrixCanvas, t: Long, m: MomentFrame) {
        c.ball(7)
        val path = c.circlePath()
        val n = m.num("orbits", 1f).toInt()
        val at = (t % 1800 * path.size / 1800).toInt()
        for (k in 0 until n) for (j in 0..4) {
            val (x, y) = path[(at + k * path.size / n - j).mod(path.size)]
            if (j < 2) c.light(x, y) else c.second(x, y, 95 + m.shade(40))
        }
    }

    fun equaliser(c: MatrixCanvas, t: Long, m: MomentFrame) {
        // One LED wide, every other column: seven fill the matrix.
        val n = (m.num("bars", 7f).toInt() - 1).coerceAtMost(7)
        for (i in 0 until n) {
            val h = (5.4 * sin(PI * (i + 0.5) / n) * (0.5 + 0.5 * sin(2 * PI * t / (1400 + i * 230) + i * 1.3))).roundToInt()
            c.rect(c.mid - (n - 1) + 2 * i, c.mid - h, 1, 2 * h + 1)
        }
        c.rim(m.shade(60))
    }
}
