package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.ringtone.DT
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Bug Zap: bugs crawl across the matrix one at a time. Tilt the phone to move the crosshair
 * ([GlyphEvent.Tilt]); hold it on the bug for a moment and it is zapped (a spark and a burst),
 * scoring a point. Every zap makes the next bug crawl faster. A bug that gets across costs a life
 * (dots at the bottom); with none left the round ends and shows the score ("BEST" for a new best).
 * [GlyphEvent.LongPress] starts over.
 */
class ZapScene : GameScene() {
    override val id = "zap"
    override val title = "Bug Zap"
    override val iconAtMs = 3200L // a bug on its way, the crosshair waiting in the middle
    override val iconPresses = emptyList<Long>()
    override val toyOptions = listOf(
        PACE,
        ToyOption("aim", "Aim", listOf("Gentle", "Normal", "Sharp"), default = 1, summary = "How far you tilt to reach the edge"),
        upIs("aim up"),
        ToyOption("lives", "Lives", listOf("1", "3", "5"), default = 1),
        // A solid dot is the easiest to follow at a glance; the crawling bug is for fun.
        ToyOption("target", "Target", listOf("Dot", "Ring", "Bug"), default = 0, summary = "What you aim at"),
    )

    private enum class Mode { READY, PLAY, OVER }

    /** A bug crawling from (sx, sy) to (ex, ey) in [crawl] seconds, wiggling on the way. */
    private class Bug(val sx: Double, val sy: Double, val ex: Double, val ey: Double, val crawl: Double, val wiggle: Double) {
        var t = 0.0 // seconds on its way
        var lock = 0.0 // seconds the crosshair has been on it
        val heading = atan2(ey - sy, ex - sx)
        fun x() = sx + (ex - sx) * f() - sin(heading) * sway()
        fun y() = sy + (ey - sy) * f() + cos(heading) * sway()
        private fun f() = (t / crawl).coerceIn(0.0, 1.0)
        private fun sway() = sin(t * 2 * PI * wiggle) * 1.1 * sin(PI * f())
    }

    private var mode = Mode.READY
    private var aimX = 0.0 // the crosshair, LEDs from the centre
    private var aimY = 0.0
    private var bug: Bug? = null
    private var untilBug = 0.0
    private var zapAt = -10.0 // clock of the last zap
    private var zapX = 0.0
    private var zapY = 0.0
    private var missAt = -10.0
    private var clock = 0.0
    private var lives = 0
    private var size = 25

    // For tests.
    internal val bugAt: Pair<Double, Double>? get() = bug?.let { it.x() to it.y() }
    internal val crawlSeconds: Double? get() = bug?.crawl
    internal val points: Int get() = score
    internal val over: Boolean get() = mode == Mode.OVER

    override fun reset() {
        aimX = 0.0
        aimY = 0.0
        super.reset()
    }

    init {
        newRound()
    }

    override fun newRound() {
        mode = Mode.READY
        clock = 0.0
        score = 0
        lives = LIVES[option("lives")]
        bug = null
        untilBug = FIRST_BUG_S
        zapAt = -10.0
        missAt = -10.0
        seed(0x2F0B3C5AL xor (rounds * -0x61c8864680b583ebL))
        rounds++
    }

    private val centre get() = (size - 1) / 2.0
    private val radius get() = size / 2.0 - 1.0 // where bugs come in and leave

    override fun apply(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Tilt -> tilt(event)
            is GlyphEvent.LongPress -> newRound()
            else -> Unit
        }
    }

    private fun spawn() {
        val a = random() * 2 * PI
        val b = a + PI + (random() - 0.5) * 1.6 // across, give or take
        val crawl = max(MIN_CRAWL_S, START_CRAWL_S[option("pace")] * FASTER.pow(score))
        bug = Bug(
            cos(a) * radius, sin(a) * radius, cos(b) * radius, sin(b) * radius,
            crawl, wiggle = 0.6 + random() * 0.8,
        )
    }

    override fun step() {
        clock += DT
        // The crosshair follows the tilt; about 20° (normal aim) reaches the edge.
        val reach = radius - 0.5
        var gx = tx * GAIN[option("aim")] * reach
        var gy = ty * GAIN[option("aim")] * reach
        val d = hypot(gx, gy)
        if (d > reach) {
            gx *= reach / d
            gy *= reach / d
        }
        val k = min(1.0, DT * AIM_RATE)
        aimX += (gx - aimX) * k
        aimY += (gy - aimY) * k
        when (mode) {
            Mode.READY -> if (clock > READY_S) {
                mode = Mode.PLAY
                clock = 0.0
            }
            Mode.OVER -> if (clock > OVER_S) newRound()
            Mode.PLAY -> play()
        }
    }

    private fun play() {
        val b = bug
        if (b == null) {
            untilBug -= DT
            if (untilBug <= 0) spawn()
            return
        }
        b.t += DT
        if (hypot(b.x() - aimX, b.y() - aimY) <= LOCK_DISTANCE) b.lock += DT else b.lock = max(0.0, b.lock - DT * 2)
        if (b.lock >= LOCK_S) {
            score++
            zapAt = clock
            zapX = b.x()
            zapY = b.y()
            bug = null
            untilBug = GAP_S
        } else if (b.t >= b.crawl) {
            lives--
            missAt = clock
            bug = null
            untilBug = GAP_S
            if (lives <= 0) {
                mode = Mode.OVER
                clock = 0.0
                endRound()
            }
        }
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        size = canvas.surface.size
        advance(timeMs)
        val c = centre
        if (mode == Mode.OVER) {
            if (clock > 0.4) drawResult(canvas, clock)
            return
        }
        bug?.let { drawTarget(canvas, it, c) }
        drawZap(canvas, c)
        drawCrosshair(canvas, c)
        // Lives left, as dots along the bottom; the one just lost blinks out.
        val n = lives + if (clock - missAt < 0.6) 1 else 0
        for (i in 0 until n) {
            val lost = i == lives && ((clock - missAt) * 8).toInt() % 2 == 0
            if (!lost) canvas.light(c.roundToInt() - (n - 1) + i * 2, size - 3, LIVES_DOT)
        }
        if (mode == Mode.READY && best > 0) canvas.textCentered(best.toString(), y = 4, brightness = 60)
    }

    /** The target as picked: a solid dot (default), a ring, or the crawling bug. Full brightness while locked on. */
    private fun drawTarget(canvas: MatrixCanvas, b: Bug, c: Double) {
        val x = c + b.x()
        val y = c + b.y()
        val v = if (b.lock > 0) 255 else BUG
        when (option("target")) {
            0 -> canvas.disc(DOT_RADIUS, v, x, y)
            1 -> canvas.ring(RING_RADIUS, v, cx = x, cy = y)
            else -> drawBug(canvas, b, x, y)
        }
    }

    /** A small bug: a body of two LEDs along its heading, legs flickering as it walks. */
    private fun drawBug(canvas: MatrixCanvas, b: Bug, x: Double, y: Double) {
        val hx = cos(b.heading)
        val hy = sin(b.heading)
        val locked = b.lock > 0
        val body = if (locked) 255 else BUG
        canvas.light((x + hx * 0.6).roundToInt(), (y + hy * 0.6).roundToInt(), body)
        canvas.light((x - hx * 0.6).roundToInt(), (y - hy * 0.6).roundToInt(), (body * 0.75).roundToInt())
        val step = ((b.t * 8).toInt() % 2) * 2 - 1 // the legs swap every 1/8 s
        val px = -hy * 1.4
        val py = hx * 1.4
        canvas.light((x + px + hx * 0.6 * step).roundToInt(), (y + py + hy * 0.6 * step).roundToInt(), LEGS)
        canvas.light((x - px - hx * 0.6 * step).roundToInt(), (y - py - hy * 0.6 * step).roundToInt(), LEGS)
    }

    /** Four arms round a gap; they close in while the crosshair is on a bug. */
    private fun drawCrosshair(canvas: MatrixCanvas, c: Double) {
        val x = (c + aimX).roundToInt()
        val y = (c + aimY).roundToInt()
        val lock = bug?.lock ?: 0.0
        val gap = if (lock > 0) 1 else 2
        val v = if (lock > 0) 255 else CROSS
        for (i in gap..gap + 1) {
            canvas.light(x + i, y, v)
            canvas.light(x - i, y, v)
            canvas.light(x, y + i, v)
            canvas.light(x, y - i, v)
        }
        // Charging up: the centre fills in as the lock nears.
        if (lock > 0) canvas.light(x, y, (255 * (lock / LOCK_S).coerceIn(0.0, 1.0)).roundToInt())
    }

    /** The zap: a forked spark of short spokes and an expanding ring, gone in half a second. */
    private fun drawZap(canvas: MatrixCanvas, c: Double) {
        val since = clock - zapAt
        if (since !in 0.0..ZAP_S) return
        val fade = 1 - since / ZAP_S
        val x = c + zapX
        val y = c + zapY
        canvas.ring(1.0 + since * 14, (200 * fade).roundToInt(), cx = x, cy = y)
        // Spokes at angles fixed per zap, so each one looks a bit different.
        val seed = (zapAt * 1000).roundToInt()
        for (i in 0 until 6) {
            val a = i * PI / 3 + (seed % 7) * 0.13 + (if (i % 2 == 0) 0.2 else -0.2)
            val len = 2.0 + since * 10 * (0.7 + 0.3 * ((seed + i) % 3))
            val ex = x + cos(a) * len
            val ey = y + sin(a) * len
            canvas.line(x.roundToInt(), y.roundToInt(), ex.roundToInt(), ey.roundToInt(), (170 * fade).roundToInt())
        }
        if (since < 0.08) canvas.disc(1.5, 255, cx = x, cy = y)
    }

    companion object {
        private const val READY_S = 1.2
        private const val OVER_S = 3.5
        private const val FIRST_BUG_S = 0.8
        private const val GAP_S = 0.9
        private val START_CRAWL_S = doubleArrayOf(7.0, 5.5, 4.2)
        private const val FASTER = 0.92 // each zap: the next bug crawls 8 % faster
        private const val MIN_CRAWL_S = 1.4
        private const val LOCK_DISTANCE = 1.6
        private const val LOCK_S = 0.3
        private const val ZAP_S = 0.5
        private val LIVES = intArrayOf(1, 3, 5)
        private val GAIN = doubleArrayOf(2.2, 3.0, 4.2)
        private const val AIM_RATE = 12.0
        private const val BUG = 200
        private const val LEGS = 90
        private const val DOT_RADIUS = 1.2 // a solid blob about 3 LEDs across
        private const val RING_RADIUS = 1.6
        private const val CROSS = 150
        private const val LIVES_DOT = 70
    }
}
