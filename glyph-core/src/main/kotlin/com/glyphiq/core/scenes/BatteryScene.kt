package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.comet
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Battery level. Long press goes to the next look. Charging animates; a low battery (15 % or
 * less, not charging) breathes.
 */
class BatteryScene : ToyScene() {
    override val id = "battery"
    override val title = "Battery"
    override val frameIntervalMs = 40L
    override val lookKey = LOOK
    override val toyOptions = listOf(
        ToyOption(LOOK, "Look", listOf("Ring", "Segments", "Liquid", "Digits", "Cell")),
        ToyOption.toggle("number", "Show the number"),
        ToyOption.toggle("charging", "Charging animation", summary = "Movement while the phone charges"),
        ToyOption.toggle("low", "Low battery pulse", summary = "Breathes at 15 % or less"),
    )

    private var level = 72
    private var charging = false
    private var tilt = 0.0
    private var angle = 0.0
    private var velocity = 0.0
    private var simMs = 0L

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Battery -> {
                level = event.level.coerceIn(0, 100)
                charging = event.charging
            }
            is GlyphEvent.Tilt -> tilt = event.x.toDouble()
            is GlyphEvent.LongPress -> nextLook()
            else -> Unit
        }
    }

    override fun reset() {
        level = 72
        charging = false
        tilt = 0.0
        angle = 0.0
        velocity = 0.0
        simMs = 0
    }

    /** The liquid's surface follows the tilt on a spring, so it sloshes. */
    private fun simulate(timeMs: Long) {
        if (timeMs - simMs > 2000) simMs = timeMs - 2000
        while (simMs + 16 <= timeMs) {
            simMs += 16
            val target = -tilt * 0.7
            velocity += ((target - angle) * 60 - velocity * 5) * 0.016
            angle += velocity * 0.016
        }
    }

    /** Full, or breathing while the battery is low. */
    private fun brightAt(timeMs: Long): Int =
        if (on("low") && !charging && level <= 15) (90 + 165 * breathe(timeMs, 1600)).roundToInt() else 255

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        simulate(timeMs)
        val bright = brightAt(timeMs)
        val anim = charging && on("charging")
        val number = on("number")
        val f = level / 100.0
        val text = level.toString()
        when (option(LOOK)) {
            0 -> {
                val glow = if (anim) 0.82 + 0.18 * breathe(timeMs, 1800) else 1.0
                canvas.arc(11.0, f, (bright * glow).roundToInt(), track = 18)
                val (tx, ty) = canvas.pointAt(11.0, f)
                canvas.disc(0.8, bright, tx, ty) // a bright tip where the level ends
                if (anim) canvas.comet(11.0, (timeMs % 1600) / 1600.0 * f, 0.12, 255)
                if (number) BigDigits.draw(canvas, text, if (anim) 6 else 9, bright)
                if (anim) Bits.centred(canvas, Bits.BOLT, if (number) 15 else 9, (140 + 115 * breathe(timeMs, 1200)).roundToInt())
            }
            1 -> {
                segments(canvas, f, bright, if (anim) timeMs else null)
                if (number) {
                    BigDigits.draw(canvas, text, 9, bright)
                } else if (anim) {
                    Bits.centred(canvas, Bits.BOLT, 9, 230)
                }
            }
            2 -> {
                Bits.liquid(canvas, f, angle, timeMs, bright, bubbles = anim)
                canvas.ring(12.0, 40)
                if (number) Bits.cutOut(canvas, text, 9, 255)
            }
            3 -> {
                canvas.arc(11.0, f, 70, track = 12)
                if (anim) Bits.centred(canvas, Bits.BOLT, 2, (150 + 105 * breathe(timeMs, 1200)).roundToInt())
                BigDigits.draw(canvas, text, 9, bright)
                canvas.textCentered("%", 18, 150)
            }
            else -> {
                Bits.cell(canvas, f, 120, bright, if (anim) (timeMs % 1600) / 1600.0 else null)
                if (number) canvas.textCentered(text, 18, 170)
            }
        }
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        simulate(timeMs)
        val bright = brightAt(timeMs)
        val anim = charging && on("charging")
        val number = on("number")
        val f = level / 100.0
        val text = level.toString()
        // While charging, the empty part fills up over and over.
        val sweep = if (anim) f + (1 - f) * (timeMs % 1800) / 1800.0 else 0.0
        fun middle() = when {
            number -> SmallToys.inRing(canvas, text, bright)
            anim -> canvas.icon(SmallSprites.BOLT)
            else -> Unit
        }
        when (option(LOOK)) {
            0 -> {
                SmallToys.arc(canvas, f, bright)
                if (anim) SmallToys.arc(canvas, sweep, SmallToys.MID)
                middle()
            }
            1 -> {
                // Twelve pairs of LEDs with a dark one between.
                val rim = canvas.circlePath()
                val lit = SmallToys.steps(f, 12)
                rim.forEachIndexed { i, (x, y) ->
                    val part = i / 3
                    if (i % 3 != 0) canvas.light(x, y, if (part < lit) bright else if (anim && part == lit && timeMs % 1200 < 800) bright else SmallToys.MID / 2)
                }
                middle()
            }
            2 -> {
                SmallToys.liquid(canvas, f, angle, if (anim) timeMs else null, bright)
                if (number) SmallToys.onTop(canvas, SmallToys.digits(canvas, text, 4), bright)
            }
            3 -> {
                if (level == 100) {
                    canvas.rect(1, 2, 1, 7, bright)
                    SlimDigits.draw(canvas, "00", 2, bright, cx = 7.0)
                } else BigDigits.draw(canvas, text, 2, bright)
                bar(canvas, 2, 10, 9, 1, f, sweep, bright, SmallToys.MID / 3)
            }
            else -> if (number) {
                canvas.rect(2, 1, 8, 5, SmallToys.MID, filled = false)
                canvas.rect(10, 2, 1, 3, SmallToys.MID)
                bar(canvas, 3, 2, 6, 3, f, sweep, bright, 0)
                SmallToys.light(canvas, SmallToys.digits(canvas, text, 7), bright)
            } else {
                canvas.rect(0, 3, 12, 7, 255, filled = false)
                canvas.rect(12, 5, 1, 3, 255)
                bar(canvas, 2, 5, 8, 3, f, sweep, bright, 0)
            }
        }
        return true
    }

    /** A bar of [w] columns lit up to [f], at the middle level up to [sweep], the rest at [rest]. */
    private fun bar(canvas: MatrixCanvas, x: Int, y: Int, w: Int, h: Int, f: Double, sweep: Double, bright: Int, rest: Int) {
        val lit = SmallToys.steps(f, w)
        val swept = SmallToys.steps(sweep, w)
        for (i in 0 until w) canvas.rect(x + i, y, 1, h, if (i < lit) bright else if (i < swept) SmallToys.MID else rest)
    }

    /** Twenty segments around the edge, one per 5 %; while charging the next one fills softly. */
    private fun segments(canvas: MatrixCanvas, f: Double, bright: Int, chargeT: Long?) {
        val lit = f * SEGMENTS
        val full = lit.toInt()
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val dx = x - canvas.center
            val dy = y - canvas.center
            val d = hypot(dx, dy)
            if (d < 10.3 || d > 12.2) continue
            val pos = canvas.turnsAt(x, y) * SEGMENTS
            val i = pos.toInt()
            if (pos - i < 0.18 || pos - i > 0.82) continue // the gaps between segments
            val v = when {
                i < full -> bright.toDouble()
                i == full -> {
                    val part = (lit - full) * bright
                    val pulse = chargeT?.let { breathe(it, 1000) * bright * 0.8 } ?: 0.0
                    maxOf(part, pulse) + 16
                }
                else -> 16.0
            }
            canvas.light(x, y, v.toInt())
        }
    }

    companion object {
        const val LOOK = "look"
        private const val SEGMENTS = 20
    }
}
