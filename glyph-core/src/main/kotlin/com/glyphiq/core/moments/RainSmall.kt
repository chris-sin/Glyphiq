package com.glyphiq.core.moments

import com.glyphiq.core.render.LetterRain
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.window
import kotlin.math.roundToInt

/** [MomentLooks.rain] for a small matrix: the letters rain first, then the name has the middle to itself, with drops above and below. */
internal object RainSmall {
    private const val ROWS_PER_S = 9.0
    private const val NAME_AT = 1300L

    fun draw(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val reveal = m.flag("reveal", true)
        val density = m.num("density", 0.7f).toDouble()
        fun rain(size: LetterRain.Size, trail: Int, brightness: Double) = LetterRain(
            c.size, "${m.moment.first} ${m.moment.second}", size, m.num("order", 1f) >= 0.5f, density, trail, seed = 7,
        ).draw(c, { t / 1000.0 * ROWS_PER_S }, brightness)

        val letters = if (reveal) 1 - window(t, NAME_AT - 300, NAME_AT) else 1.0
        if (letters > 0) return rain(LetterRain.Size.LETTERS, m.num("trail", 4f).toInt(), 240 * letters)
        val name = window(t, NAME_AT, NAME_AT + 300)
        rain(LetterRain.Size.DOTS, 1, 200 * name)
        val middle = c.size / 2 - 3
        c.cut(0, middle, c.size, 7)
        m.names.card(c, t - NAME_AT + 300, null, 0.0, false, (MomentFrame.TEXT * name).roundToInt(), MomentFrame.EMBLEM)
    }
}
