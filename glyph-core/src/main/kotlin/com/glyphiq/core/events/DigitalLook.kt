package com.glyphiq.core.events

import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.Reading
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.DigitFont
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.glyphMap
import com.glyphiq.core.render.mid
import com.glyphiq.core.scenes.SmallToys
import com.glyphiq.core.scenes.faces.CardDigits
import com.glyphiq.core.scenes.faces.SmallCaps
import com.glyphiq.core.scenes.faces.SmallDigits
import kotlin.math.roundToInt

/**
 * Progress in digits: the next turn and how far it is, else the time left (a countdown to the
 * second, an estimate in minutes), else the percentage. [VolumeLook.draw] puts the halo round it.
 */
internal object DigitalLook {
    private const val HOUR = 3600L
    /** The longest line inside the halo of the 25×25, in LEDs. */
    private const val LINE = 17

    fun big(c: MatrixCanvas, level: Double, left: Reading.Left?, distance: Distance?, sign: List<String>?) {
        val s = left?.seconds ?: 0
        val percent = (level * 100).roundToInt()
        when {
            distance != null -> {
                // The unit where it fits; a decimal means kilometres or miles by itself.
                val text = (distance.number + distance.unit).takeIf { Letters.width(it) <= LINE } ?: distance.number
                val down = if (Letters.width(text) < LINE - 2) 1 else 0
                sign?.let { c.sprite(it, c.mid - it[0].length / 2, 4 + down) }
                Letters.draw(c, text, if (sign == null) 10 else 13 + down)
            }
            left == null -> if (percent < 100) Percent.draw(c, "$percent%", 9) else BigDigits.draw(c, "100", 9)
            !left.exact -> {
                (if (left.minutes < 100) BigDigits else SlimDigits).draw(c, left.minutes.toString(), 7)
                Letters.draw(c, "MIN", 15)
            }
            s < HOUR -> TallDigits.draw(c, "${s / 60}:${two(s % 60)}", 8)
            s >= 10 * HOUR -> TallDigits.draw(c, "${s / HOUR}:${two(s / 60 % 60)}", 8) // no room for seconds
            else -> {
                SlimDigits.draw(c, "${s / HOUR}:${two(s / 60 % 60)}", 7)
                SmallDigits.draw(c, two(s % 60), 15)
            }
        }
    }

    /**
     * The 13×13: a number in the halo as the focus timer has it, or two lines over its whole width
     * without one (arrow and distance, minutes and seconds, hours and minutes). False = no room for the halo.
     */
    fun small(c: MatrixCanvas, level: Double, left: Reading.Left?, distance: Distance?, sign: List<String>?): Boolean {
        val s = left?.let { if (it.exact) it.seconds else it.minutes * 60 } ?: 0
        val h = s / HOUR
        fun lines(upper: String, lower: String): Boolean {
            c.textCentered(upper, 1)
            c.textCentered(lower, 7)
            return false
        }
        fun ringed(n: Int): Boolean {
            SmallToys.inRing(c, n.toString(), 255)
            return true
        }
        return when {
            distance != null -> {
                sign?.let { c.sprite(it, c.mid - it[0].length / 2, 1) }
                val text = distance.number.let { if (Short.width(it) <= c.size - 2) it else it.substringBefore('.') }
                Short.draw(c, text, if (sign == null) 4 else 7)
                false
            }
            left == null -> ringed((level * 100).roundToInt())
            !left.exact && left.minutes < 100 -> ringed(left.minutes.toInt())
            h == 0L -> lines(two(s / 60), two(s % 60))
            h < 10 -> lines("${h}H", two(s / 60 % 60))
            else -> {
                c.textCentered(h.toString(), 1)
                SmallCaps.draw(c, "HR", 7)
                false
            }
        }
    }

    /** Rounded up, so it ends on 0:00 and not a second early. */
    private val Reading.Left.seconds get() = (ms + 999) / 1000
    private val Reading.Left.minutes get() = (ms + 59_999) / 60_000
    private fun two(n: Long) = n.toString().padStart(2, '0')

    /** 3x9 digits: 12:34 is 17 LEDs wide, so it fits inside the halo. */
    private object TallDigits : DigitFont(
        3, 9,
        ('0'..'9').associateWith { d -> PixelFont.glyph(d).let { g -> intArrayOf(0, 1, 1, 1, 2, 3, 3, 3, 4).map(g::get) } } +
            glyphMap(
                '1' to listOf(".#.", "##.", ".#.", ".#.", ".#.", ".#.", ".#.", ".#.", "###"),
                ':' to listOf(".", ".", ".", "#", ".", "#", ".", ".", "."),
            ),
    )

    /** [BigDigits] with a percent sign. */
    private object Percent : DigitFont(
        5, 7, ('0'..'9').associateWith { BigDigits.glyph(it)!! } + glyphMap('%' to listOf("##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##")),
    )

    /** The 3x5 letters and digits, with a one-LED point and an M that doesn't look like an H. */
    private object Letters : DigitFont(
        3, 5,
        (('0'..'9') + ('A'..'Z')).associateWith(PixelFont::glyph) +
            glyphMap('.' to listOf(".", ".", ".", ".", "#"), 'M' to listOf("#...#", "##.##", "#.#.#", "#...#", "#...#")),
    )

    /** 3x4 digits with a point. */
    private object Short : DigitFont(3, 4, ('0'..'9').associateWith { CardDigits.glyph(it)!! } + glyphMap('.' to listOf(".", ".", ".", "#")))
}
