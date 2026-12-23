package com.glyphiq.core.scenes.faces

import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.BoldDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scenes.Bits
import com.glyphiq.core.scenes.two
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Clock faces for the always-on Glyph Toy: the time alone, each in its own style. Every LED is
 * fully on or off (shading only where a face asks for it), so the digits stay sharp, and all of
 * them stay still between minutes unless a moving option is on.
 */

/** The hour over the minutes in thick digits that fill the matrix. */
class BoldFace : FaceScene() {
    override val id = "face-bold"
    override val title = "Bold clock"
    override val toyOptions = listOf(FORMAT, ToyOption.toggle("dim", "Dim the minutes", on = false))

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        BoldDigits.draw(canvas, hourText(t), 2)
        BoldDigits.draw(canvas, two(t.minute), 13, if (on("dim")) 140 else 255)
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        stackedTime(canvas, now(timeMs), if (on("dim")) 140 else 255)
        return true
    }
}

/** The whole time on one line, in slim digits; the colon can blink. */
class SlimFace : FaceScene() {
    override val id = "face-slim"
    override val title = "Slim clock"
    override val frameIntervalMs = 500L
    override val toyOptions = listOf(
        FORMAT,
        ToyOption("colon", "Colon", listOf("Steady", "Blinking")),
        ToyOption.toggle("rim", "Edge ring", on = false),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        val blinkOff = option("colon") == 1 && t.second.toInt() % 2 == 1
        SlimDigits.draw(canvas, timeText(t), 9, hide = if (blinkOff) setOf(':') else emptySet())
        if (on("rim")) canvas.rim(90)
    }

    /** The colon becomes two dots at the sides of the row between hours and minutes. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        stackedTime(canvas, t)
        val blinkOff = option("colon") == 1 && t.second.toInt() % 2 == 1
        val row = stackedRows(canvas).second - 1
        if (!blinkOff) for (x in listOf(1, canvas.size - 2)) canvas.light(x, row, 255)
        if (on("rim")) canvas.rim(90)
        return true
    }
}

/** An analog dial: a thick hour hand, a thin minute hand, and 12, 3, 6 and 9 or twelve marks round it. */
class DialFace : FaceScene() {
    override val id = "face-dial"
    override val title = "Dial clock"
    override val toyOptions = listOf(
        ToyOption("numbers", "Around the dial", listOf("12, 3, 6, 9", "Twelve marks")),
        ToyOption.toggle("seconds", "Seconds hand", on = false),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        val numbers = option("numbers") == 0
        if (numbers) {
            canvas.textCentered("12", 0)
            canvas.text("3", 21, 10)
            canvas.textCentered("6", 20)
            canvas.text("9", 1, 10)
        } else {
            Bits.hourMarks(canvas, 120, 255)
        }
        // The hands stop a row short of the numbers, so they never touch.
        val reach = if (numbers) 6.0 else 9.0
        thickHand(canvas, ((t.hour % 12) + t.minute / 60.0) / 12, reach * 0.7)
        Bits.hand(canvas, t.minute / 60.0, reach, 255)
        if (on("seconds")) Bits.hand(canvas, t.second.toInt() / 60.0, reach, 110, from = 2.0)
        canvas.light(canvas.center.roundToInt(), canvas.center.roundToInt(), 255)
    }

    /** Hands and the outline's 12, 3, 6 and 9 (or twelve marks): no room for numbers. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        val marks = if (option("numbers") == 0) 4 else 12
        for (q in 0 until marks) rimDot(canvas, q / marks.toDouble())
        val reach = canvas.center - 1.6
        Bits.hand(canvas, ((t.hour % 12) + t.minute / 60.0) / 12, reach * 0.6, 255)
        Bits.hand(canvas, t.minute / 60.0, reach, 255)
        if (on("seconds")) Bits.hand(canvas, t.second.toInt() / 60.0, reach, 110, from = 2.0)
        return true
    }

    /** A hand two LEDs wide. */
    private fun thickHand(canvas: MatrixCanvas, turns: Double, length: Double) {
        val a = 2 * PI * turns
        for (side in listOf(-0.45, 0.45)) {
            var d = 0.0
            while (d <= length) {
                val (x, y) = canvas.pointAt(d, turns)
                canvas.light((x + side * cos(a)).roundToInt(), (y + side * sin(a)).roundToInt(), 255)
                d += 0.35
            }
        }
    }
}

/** Two flip cards: the hour on the top one, the minutes below; outlined, or lit with the digits cut out. */
class FlipFace : FaceScene() {
    override val id = "face-flip"
    override val title = "Flip clock"
    override val toyOptions = listOf(FORMAT, ToyOption("cards", "Cards", listOf("Outlined", "Lit")))

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        val lit = option("cards") == 1
        card(canvas, hourText(t), 2, lit)
        card(canvas, two(t.minute), 14, lit)
    }

    /** Two cards filling the halves, split by the hinge row: outlined by their notches, or lit with the digits cut out. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        val (top, bottom) = stackedRows(canvas)
        val hinge = bottom - 1
        if (option("cards") == 1) {
            for (y in 0 until canvas.size) for (x in 0 until canvas.size) if (y != hinge) canvas.light(x, y, 255)
            for ((text, row) in listOf(hourText(t) to top, two(t.minute) to bottom)) {
                val w = PixelFont.width(text)
                var x = ((canvas.size - w) / 2.0).roundToInt()
                for (c in text) {
                    val g = PixelFont.glyph(c)
                    g.forEachIndexed { dy, r -> r.forEachIndexed { dx, ch -> if (ch == '#') canvas.set(x + dx, row + dy, 0) } }
                    x += g[0].length + PixelFont.TRACKING
                }
            }
        } else {
            stackedTime(canvas, t)
            for (x in listOf(0, 1, canvas.size - 2, canvas.size - 1)) canvas.light(x, hinge, 255)
        }
        return true
    }

    /** A card [CARD_W] x [CARD_H] with rounded corners and a hinge notch on each side, its digits inside. */
    private fun card(canvas: MatrixCanvas, text: String, top: Int, lit: Boolean) {
        val left = CARD_X
        val right = CARD_X + CARD_W - 1
        val bottom = top + CARD_H - 1
        val hinge = top + CARD_H / 2
        for (y in top..bottom) for (x in left..right) {
            val corner = (x == left || x == right) && (y == top || y == bottom)
            val edge = x == left || x == right || y == top || y == bottom
            val notch = (x == left || x == right) && y == hinge
            if (!corner && !notch && (lit || edge)) canvas.light(x, y, 255)
        }
        if (lit) {
            for ((x, y) in BigDigits.pixels(text, top + 1, canvas.center)) canvas.set(x, y, 0)
        } else {
            BigDigits.draw(canvas, text, top + 1)
        }
    }

    private companion object {
        const val CARD_X = 5
        const val CARD_W = 15
        const val CARD_H = 9
    }
}

/** The hours as a slice (or a ring) growing round the dial, the minutes as a dot on the edge. */
class SweepFace : FaceScene() {
    override val id = "face-sweep"
    override val title = "Sweep clock"
    override val toyOptions = listOf(
        ToyOption("fill", "Hours as", listOf("A slice", "A ring")),
        ToyOption.toggle("marks", "Hour marks", on = false),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        val hours = ((t.hour % 12) + t.minute / 60.0) / 12
        val slice = option("fill") == 0
        if (on("marks")) Bits.hourMarks(canvas, 70, 150)
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val r = hypot(x - canvas.center, y - canvas.center)
            if (canvas.turnsAt(x, y) >= hours) continue
            if (slice && r <= 8.6) canvas.light(x, y, 110)
            if (!slice && r > 7.4 && r <= 8.9) canvas.light(x, y, 255)
        }
        Bits.hand(canvas, hours, 8.6, 255)
        // The minute: a small cross of LEDs on the edge.
        val (mx, my) = canvas.pointAt(10.8, t.minute / 60.0)
        val cx = mx.roundToInt()
        val cy = my.roundToInt()
        canvas.light(cx, cy, 255)
        for ((dx, dy) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) canvas.light(cx + dx, cy + dy, 200)
    }

    /** The hours as a slice (or the outline) growing round, the minute as a hand. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        val hours = ((t.hour % 12) + t.minute / 60.0) / 12
        if (option("fill") == 0) {
            for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
                if (canvas.turnsAt(x, y) < hours && hypot(x - canvas.center, y - canvas.center) in 2.5..canvas.center - 1.5) canvas.light(x, y, 255)
            }
        } else {
            rimArc(canvas, hours)
        }
        Bits.hand(canvas, t.minute / 60.0, canvas.center - 1.6, 255)
        if (option("fill") == 0) rimDot(canvas, t.minute / 60.0)
        return true
    }
}
