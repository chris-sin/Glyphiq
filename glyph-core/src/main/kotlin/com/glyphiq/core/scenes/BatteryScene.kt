package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.comet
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
    override val paintsAtDesignSize get() = true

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

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        simulate(timeMs)
        val low = on("low") && !charging && level <= 15
        val bright = if (low) (90 + 165 * breathe(timeMs, 1600)).roundToInt() else 255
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
