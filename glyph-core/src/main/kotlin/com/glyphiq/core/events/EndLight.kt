package com.glyphiq.core.events

import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.Centrepieces
import com.glyphiq.core.render.BigLetters
import com.glyphiq.core.render.DigitFont
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.glyphMap
import com.glyphiq.core.render.halo
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.smooth
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scenes.SmallToys
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** How something that got to its end says so. The order is saved: add at the end. */
enum class Ending(val label: String) { WORDS("Words"), TICK("Tick"), BELL("Bell"), FIREWORKS("Fireworks"), RINGS("Rings"), NONE("Nothing") }

/** What got to its end, in the words for it: [upper] over [lower] on the 25×25, passing by on a small matrix. */
internal enum class Ended(val upper: String, val lower: String = "") {
    TIME("TIME'S", "UP!"), DONE("DONE!"), ARRIVED("HERE!");

    val text = "$upper $lower".trim()
}

/** The end of progress and of the focus timer: one of the [Ending]s, picked for a timer and for everything else, for as long as is set. */
internal object EndLight {
    val TIME = EffectParam.choice("end_time", "When time's up", Ending.entries.map { it.label }, Ending.WORDS.ordinal).copy(summary = "Words say TIME'S UP!")
    val DONE = EffectParam.choice("end_done", "When it's done", Ending.entries.map { it.label }, Ending.TICK.ordinal).copy(summary = "A download, a delivery, directions. Words say DONE! or HERE!")
    val STAYS = EffectParam("end_s", "Ending stays", 2f, 10f, 4f, 1f, unit = " s")
    val PARAMS = listOf(TIME, DONE, STAYS)

    fun ending(of: Ended, v: EffectValues) = Ending.entries[v.int(if (of == Ended.TIME) TIME.key else DONE.key)]

    fun ms(of: Ended, v: EffectValues): Long = if (ending(of, v) == Ending.NONE) 0 else v.int(STAYS.key) * 1000L

    /** [t] ms into the [ms] of [ending]; the halo closes from [level] first. */
    fun draw(c: MatrixCanvas, ending: Ending, of: Ended, t: Long, ms: Long, level: Double = 0.0, track: Int = 0) {
        val compact = c.surface.compact
        val closed = t >= CLOSE_MS
        // TIME'S UP! needs the whole circle, as any words do on a small matrix; fireworks and rings have the dark to themselves.
        val halo = when (ending) {
            Ending.WORDS -> !closed || !compact && of.lower.isEmpty()
            Ending.FIREWORKS, Ending.RINGS -> !closed
            else -> ending != Ending.NONE
        }
        if (halo) c.halo(level + (1 - level) * smooth(t / CLOSE_MS.toDouble()), track)
        val since = t - CLOSE_MS
        when (ending) {
            Ending.TICK -> tick(c, t)
            Ending.BELL -> if (compact) bell(c, t, 0.45) else bell(c, t, 1.05)
            Ending.WORDS -> if (closed) { if (compact) passing(c, of.text, since, ms - CLOSE_MS) else words(c, of, since) }
            Ending.FIREWORKS -> if (closed) fireworks(c, since)
            Ending.RINGS -> if (closed) rings(c, since)
            Ending.NONE -> Unit
        }
    }

    private const val CLOSE_MS = 350L

    private fun tick(c: MatrixCanvas, t: Long) {
        val drawn = t / 450.0
        if (drawn <= 0) return
        if (c.surface.compact) {
            for ((x, y) in SMALL.take((SMALL.size * drawn).roundToInt())) for (k in 0..1) c.light(x, y + k)
        } else {
            for (i in 0 until (WIDE * drawn).roundToInt().coerceAtMost(WIDE)) for (k in 0..2) c.light(7 + i, (if (i <= 3) 11 + i else 17 - i) + k)
        }
    }

    private const val WIDE = 11
    private val SMALL = listOf(3 to 6, 4 to 7, 5 to 8, 6 to 7, 7 to 6, 8 to 5, 9 to 4)

    private fun bell(c: MatrixCanvas, t: Long, scale: Double) = Centrepieces.draw(c, Centre.BELL, null, c.center, c.center, scale, 0.35 * sin(2 * PI * t / 700), 255)

    /** The 3x5 letters stretched to 7 rows, so that TIME'S is as wide as the matrix; I, M and N as wide as they need. */
    private object TallLetters : DigitFont(
        3, 7,
        ('A'..'Z').associateWith { SmallToys.tall(PixelFont.glyph(it)) } + glyphMap(
            'I' to List(7) { "#" }, 'N' to listOf("#..#", "##.#", "##.#", "#.##", "#.##", "#..#", "#..#"),
            'M' to BigLetters.glyph('M')!!, '\'' to BigLetters.glyph('\'')!!, '!' to BigLetters.glyph('!')!!,
        ),
    )

    /** Two lines fill the circle and blink once a second, as a clock at its end does; one stands still in the halo. */
    private fun words(c: MatrixCanvas, of: Ended, t: Long) {
        if (of.lower.isEmpty()) return TallLetters.draw(c, of.upper, 9)
        val b = if (t % 1000 < 700) 255 else 60
        TallLetters.draw(c, of.upper, 5, b)
        BigLetters.draw(c, of.lower, 13, b)
    }

    /** [text] passes by in 7-LED letters, whole times only within [ms]; its first letters are there at once. */
    private fun passing(c: MatrixCanvas, text: String, t: Long, ms: Long) {
        val way = BigLetters.width(text) + START
        val times = (ms.toDouble() / (HOLD_MS + way * STEP_MS)).roundToInt().coerceAtLeast(1)
        val each = ms / times
        val step = (each - HOLD_MS).coerceAtLeast(1).toDouble() / way
        var x = START - ((t % each - HOLD_MS).coerceAtLeast(0) / step).toInt()
        for (ch in text) {
            val g = BigLetters.glyph(ch) ?: continue
            c.sprite(g, x, c.mid - 3)
            x += g[0].length + 1
        }
    }

    private const val START = 1
    private const val HOLD_MS = 400L
    private const val STEP_MS = 65L

    /** One burst after the other, a new one every [BURST_MS]. */
    private fun fireworks(c: MatrixCanvas, t: Long) {
        val spots = if (c.surface.compact) SMALL_SPOTS else BIG_SPOTS
        for (k in 0L..1L) {
            val n = t / BURST_MS - k
            if (n < 0) continue
            val (x, y, reach) = spots[(n % spots.size).toInt()]
            burst(c, x, y, reach, (t - n * BURST_MS) / (2.0 * BURST_MS))
        }
    }

    /** Eight sparks flying out from ([x], [y]), a short tail behind each, gone at [age] 1. */
    private fun burst(c: MatrixCanvas, x: Int, y: Int, reach: Int, age: Double) {
        val head = (easeOut(age) * reach).roundToInt()
        val left = 255 * (1 - age * age)
        for (tail in 0..if (c.surface.compact) 1 else 2) {
            val r = head - tail
            if (r < 0) continue
            for (i in 0 until 8) c.light(x + (r * cos(i * PI / 4)).roundToInt(), y + (r * sin(i * PI / 4)).roundToInt(), (left * (1 - tail * 0.4)).roundToInt())
        }
    }

    private const val BURST_MS = 550L
    private val BIG_SPOTS = listOf(Triple(12, 11, 9), Triple(6, 8, 6), Triple(18, 9, 6), Triple(9, 17, 6), Triple(16, 16, 7))
    private val SMALL_SPOTS = listOf(Triple(6, 6, 5), Triple(4, 4, 3), Triple(9, 5, 3), Triple(6, 9, 3))

    /** Rings opening from the middle to the edge, one after the other. */
    private fun rings(c: MatrixCanvas, t: Long) {
        for (k in 0..2) {
            val at = t - k * 400
            if (at < 0) continue
            val p = at % 1200 / 1200.0
            if (c.surface.compact) { if (k != 1) c.circle(3 + 2 * (p * 6).toInt().coerceAtMost(5), (255 * (1 - 0.6 * p)).roundToInt()) }
            else c.ring(2 + easeOut(p) * 10, (255 * (1 - p)).roundToInt(), 1.4)
        }
    }
}
