package com.glyphiq.core.ringtone

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The kit of the festival effects ([HolidayEffects], [IndianFestivalEffects]): pictures in whole LEDs
 * for both matrix sizes, moved by the beat clock. Every picture is dim between beats and full on one;
 * what moves is timed to arrive on the beat ([t], [swing], [hop]).
 */
internal object Festive {
    /** The one shade between dark and lit. */
    const val MID = 95

    fun lv(v: Double) = (MAX_BRIGHTNESS * v.coerceIn(0.0, 1.0)).roundToInt()

    /** A picture's main light: plain to see between beats, full on them. */
    fun beat(m: MusicPulse, rest: Double = 0.45) = lv(rest + (1 - rest) * m.pulse)

    /** Beats so far, with the part of the running one. */
    val MusicPulse.t: Double get() = clock + phase.toDouble()

    /** Swings from one side (-1) to the other (1), there on each beat. */
    fun swing(m: MusicPulse) = cos(PI * m.t)

    /** 0 on each beat, up to 1 between two. */
    fun hop(m: MusicPulse) = sin(PI * m.phase)

    /** Draws [rows] with its top left at ([x], [y]): '#' at [main], 'o' at [MID], '+' an accent that only shines on beats, '-' dark (cut out of what is behind). */
    fun MatrixCanvas.paint(rows: List<String>, x: Int, y: Int, m: MusicPulse, main: Int = beat(m), accent: Int = lv(0.15 + 0.85 * m.pulse), flip: Boolean = false) {
        rows.forEachIndexed { dy, row ->
            for (dx in row.indices) {
                val b = when (row[if (flip) row.length - 1 - dx else dx]) { '#' -> main; 'o' -> MID; '+' -> accent; '-' -> 0; else -> continue }
                set(x + dx, y + dy, b)
            }
        }
    }

    /** [paint] centred on ([cx], [cy]). */
    fun MatrixCanvas.paintAt(rows: List<String>, cx: Int, cy: Int, m: MusicPulse, main: Int = beat(m), accent: Int = lv(0.15 + 0.85 * m.pulse), flip: Boolean = false) =
        paint(rows, cx - rows[0].length / 2, cy - rows.size / 2, m, main, accent, flip)

    /** Whose turn it is and how many LEDs it is from its place: below 0 on its way in, above 0 on its way out. */
    class Turned(val who: Int, val away: Int)

    /** [n] things too big to share a small matrix take turns, a change every six beats. */
    fun takeTurns(m: MusicPulse, n: Int): Turned {
        val round = (m.t / 6).toInt(); val into = wrap(m.t, 6.0)
        val out = (into - 5).coerceAtLeast(0.0); val back = if (round == 0) 0.0 else (1 - into).coerceAtLeast(0.0)
        val who = if (n == 3) (3 - round % 3) % 3 else round % n // of three, the third comes second: a bigger count shows at the first change
        return Turned(who, ((out * out - back * back) * 14).roundToInt())
    }

    /** Lights every LED [inside], given as LEDs from the middle (y down). */
    inline fun MatrixCanvas.leds(brightness: Int, inside: (dx: Int, dy: Int) -> Boolean) {
        for (y in 0 until size) for (x in 0 until size) if (inside(x - mid, y - mid)) light(x, y, brightness)
    }

    /** Gives every LED its brightness from its distance to the middle and its angle (0 = right, clockwise). */
    inline fun MatrixCanvas.polar(at: (d: Double, a: Double) -> Int) {
        for (y in 0 until size) for (x in 0 until size) {
            val dx = x - mid; val dy = y - mid
            val b = at(hypot(dx.toDouble(), dy.toDouble()), atan2(dy.toDouble(), dx.toDouble()))
            if (b > 0) light(x, y, b)
        }
    }

    /**
     * [polar] with soft edges: [at] is the light (0..1) at a distance and an angle, averaged over each LED, so a
     * pattern that slowly turns or grows passes from LED to LED instead of blinking. For the large matrix.
     */
    inline fun MatrixCanvas.softPolar(at: (d: Double, a: Double) -> Double) {
        val spots = SubSpots.of(size)
        for (y in 0 until size) for (x in 0 until size) {
            if (!surface.isLed(x, y)) continue // [at] runs 16 times per LED
            var sum = 0.0
            val from = (y * size + x) * SUB * SUB
            for (i in from until from + SUB * SUB) sum += at(spots.distance[i], spots.angle[i])
            if (sum > 0) light(x, y, lv(sum / (SUB * SUB)))
        }
    }

    const val SUB = 4

    /** Where the [SUB] × [SUB] samples of every LED lie, seen from the middle: the same every frame, and slow to work out. */
    class SubSpots private constructor(size: Int) {
        val distance = DoubleArray(size * size * SUB * SUB)
        val angle = DoubleArray(distance.size)

        init {
            val mid = size / 2
            for (i in distance.indices) {
                val led = i / (SUB * SUB); val sub = i % (SUB * SUB)
                val dx = led % size - mid + (sub % SUB + 0.5) / SUB - 0.5
                val dy = led / size - mid + (sub / SUB + 0.5) / SUB - 0.5
                distance[i] = hypot(dx, dy)
                angle[i] = atan2(dy, dx)
            }
        }

        companion object {
            private val bySize = ConcurrentHashMap<Int, SubSpots>()
            fun of(size: Int): SubSpots = bySize.getOrPut(size) { SubSpots(size) }
        }
    }

    /**
     * How deep ([d], [a]) lies inside the nearest of [n] petals that run from [from] to [to] LEDs out, [wide] at their
     * widest: LEDs from the petal's side, below 0 outside. The first petal points at angle 0.
     */
    fun petal(d: Double, a: Double, n: Int, from: Double, to: Double, wide: Double): Double {
        val off = wrap(a + PI / n, TAU / n) - PI / n
        val u = (d * cos(off) - from) / (to - from)
        if (u <= 0 || u >= 1) return -1.0
        return wide / 2 * sin(PI * Math.pow(u, 1.25)) - abs(d * sin(off))
    }

    /** A line of whole LEDs between two points, in LEDs. */
    fun MatrixCanvas.stick(x0: Double, y0: Double, x1: Double, y1: Double, b: Int) = line(x0.roundToInt(), y0.roundToInt(), x1.roundToInt(), y1.roundToInt(), b)

    /** [n] rays round ([cx], [cy]) from [from] to [to] LEDs out, turned by [turn]. */
    fun MatrixCanvas.rays(cx: Double, cy: Double, n: Int, from: Double, to: Double, b: Int, turn: Double = 0.0) {
        if (to < from) return
        for (k in 0 until n) {
            val a = turn + TAU * k / n
            stick(cx + cos(a) * from, cy + sin(a) * from, cx + cos(a) * to, cy + sin(a) * to, b)
        }
    }

    /** Lights each of [p] as one LED, or [fat] ones as a 2×2, fading out as it dies. */
    fun MatrixCanvas.specks(p: Particles, b: Int, fat: Boolean = false) = p.forEach { i ->
        val x = p.x[i].roundToInt(); val y = p.y[i].roundToInt()
        val v = (b * (p.life[i] * 2).coerceAtMost(1.0)).roundToInt()
        light(x, y, v)
        if (fat && p.tag[i] % 2 == 0) { light(x + 1, y, v); light(x, y + 1, v); light(x + 1, y + 1, v) }
    }

    /** A flame [wide] LEDs wide at its foot ([cx], [foot]) and [tall] high, its tip licking with the frame; a dark heart when it is big. */
    fun MatrixCanvas.flame(cx: Double, foot: Int, wide: Double, tall: Double, m: MusicPulse, b: Int, heart: Int = -1) {
        val rows = tall.roundToInt().coerceAtLeast(1)
        for (k in 0 until rows) {
            val up = (k + 0.5) / rows
            val lean = sin(m.frame * 0.13 + up * 2) * up * up * wide * 0.14
            val half = wide / 2 * sin(PI * Math.pow(up, 0.62)) // a teardrop: round below, drawn out to a point
            for (x in 0 until size) {
                val off = abs(x - cx - lean)
                if (off > half.coerceAtLeast(0.45)) continue
                light(x, foot - k, b)
                if (heart >= 0 && off < half - 1.6 && up < 0.5) set(x, foot - k, heart)
            }
        }
    }

    /** True inside a five-pointed star of radius [r], point up. */
    fun inStar(dx: Double, dy: Double, r: Double): Boolean {
        val d = hypot(dx, dy)
        val a = abs(wrap(atan2(dy, dx) + PI / 2 + PI / 5, TAU / 5) - PI / 5) // 0 at a point, PI / 5 between two
        // The straight side from a point (r, 0) to the notch between two.
        val nx = 0.42 * r * cos(PI / 5); val ny = 0.42 * r * sin(PI / 5)
        val px = d * cos(a); val py = d * sin(a)
        return (px - r) * ny - py * (nx - r) <= 0
    }

    /** Specks falling like snow or petals, [n] of them, swaying, faster on the beat. Kept in one place per effect. */
    class Falling(private val n: Int, private val size: Int) {
        val x = DoubleArray(n) { hash01(it, 1) * size }
        val y = DoubleArray(n) { hash01(it, 2) * (size + 2) }
        fun step(speed: Double, drift: Double = 0.0) {
            for (i in 0 until n) {
                y[i] += speed * (0.7 + 0.6 * hash01(i, 3))
                x[i] = wrap(x[i] + drift, size.toDouble())
                if (y[i] > size + 1) { y[i] = -1.0; x[i] = hash01(i, (x[i] * 100).toInt()) * size }
            }
        }
        inline fun forEach(each: (i: Int, x: Int, y: Int) -> Unit) {
            for (i in x.indices) each(i, x[i].roundToInt(), y[i].roundToInt())
        }
    }

    /** A festival effect: one drawing in whole LEDs for both matrix sizes. */
    fun festive(
        id: String, title: String, description: String, category: EffectCategory, vararg own: EffectParam,
        follow: Follow = Follow.BEAT, fadeMs: Float = 280f, turn: Turn = Turn.STILL, draw: FieldDraw,
    ) = wholeEffect(id, title, description, category, SyncDefaults(follow, fadeMs = fadeMs), LookDefaults(contrast = 1.1f), *own, turn = turn, draw = draw)
}
