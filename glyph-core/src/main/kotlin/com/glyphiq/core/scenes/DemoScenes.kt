package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.MatrixScene
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Breathing dot; each Glyph Button press sends out a ripple. Long press inverts. */
class PulseScene : MatrixScene() {
    override val id = "pulse"
    override val title = "Pulse"

    private val ripples = mutableListOf<Long>()
    private var inverted = false

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Press -> ripples += event.timeMs
            is GlyphEvent.LongPress -> inverted = !inverted
            else -> Unit
        }
    }

    override fun reset() {
        ripples.clear()
        inverted = false
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val breath = 0.5 + 0.5 * sin(2 * PI * timeMs / 2400.0)
        if (inverted) canvas.fill(60)
        canvas.disc(radius = 2.0 + 1.5 * breath, brightness = (140 + 115 * breath).roundToInt())

        ripples.removeAll { timeMs - it > RIPPLE_MS }
        for (start in ripples) {
            val p = (timeMs - start).toDouble() / RIPPLE_MS
            canvas.ring(radius = 3 + p * 11, brightness = (255 * (1 - p)).roundToInt(), thickness = 1.4)
        }
    }

    private companion object {
        const val RIPPLE_MS = 900L
    }
}

/** Counts Glyph Button presses. Handy for checking events arrive on a real phone. Long press resets. */
class CounterScene : MatrixScene() {
    override val id = "counter"
    override val title = "Press counter"
    override val frameIntervalMs = 0L

    private var count = 0
    private var aodTicks = 0

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Press -> count++
            is GlyphEvent.LongPress -> count = 0
            is GlyphEvent.AodTick -> aodTicks++
            else -> Unit
        }
    }

    override fun reset() {
        count = 0
        aodTicks = 0
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        canvas.ring(radius = 11.0, brightness = 70)
        canvas.textCentered(count.toString(), y = 10)
        // One dot per AOD tick along the bottom, so AOD delivery is visible too.
        for (i in 0 until aodTicks.coerceAtMost(7)) canvas.light(9 + i, 19, 120)
    }
}

/**
 * Scrolling text across the middle of the matrix: one LED every [stepMs], letters [scale] LEDs
 * per font pixel (2 = 6x10 letters, easier to read from a distance).
 */
class MarqueeScene(
    private val message: String = "GLYPHIQ",
    private val stepMs: Long = SPEED_MS,
    private val scale: Int = 1,
) : MatrixScene() {
    override val id = "marquee"
    override val title = "Marquee"
    override val frameIntervalMs = stepMs

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val width = PixelFont.width(message) * scale
        val travel = canvas.size + width
        val offset = ((timeMs / stepMs) % travel).toInt()
        canvas.text(message, canvas.size - offset, (canvas.size - PixelFont.HEIGHT * scale) / 2, scale = scale)
    }

    companion object {
        const val SPEED_MS = 90L
    }
}

/**
 * Calibration pattern: brightness rises column by column from left (dim) to right (full), with a
 * full-brightness bar across the top for reference. Used with the app's full-scale slider: once
 * the right-hand columns all look the same, the hardware is saturated.
 */
class LevelsScene : MatrixScene() {
    override val id = "levels"
    override val title = "Levels"
    override val frameIntervalMs = 0L

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val n = canvas.size
        for (x in 0 until n) {
            val level = (x + 1) * 255 / n
            for (y in 6 until n) canvas.light(x, y, level)
        }
        canvas.rect(0, 0, n, 5, brightness = 255)
    }
}
