package com.glyphiq.core.design

import com.glyphiq.core.device.MatrixSurface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * What the editor does to a design. Every edit returns a new value (designs and frames never change
 * in place), so undo is just keeping the old one.
 */
object DesignEdits {
    /** Brush sizes: a single LED, then round brushes. */
    const val MAX_BRUSH = 3

    /** A dab of [value] at (x, y), [brush] 1..[MAX_BRUSH] wide. */
    fun DesignFrame.paint(surface: MatrixSurface, x: Int, y: Int, value: Int, brush: Int = 1): DesignFrame =
        line(surface, x, y, x, y, value, brush)

    /** A stroke from (x0, y0) to (x1, y1) with no gaps, however fast the finger moved. */
    fun DesignFrame.line(surface: MatrixSurface, x0: Int, y0: Int, x1: Int, y1: Int, value: Int, brush: Int = 1): DesignFrame {
        val out = leds.copyOf()
        val r = brush.coerceIn(1, MAX_BRUSH) - 1
        val steps = max(abs(x1 - x0), abs(y1 - y0))
        for (i in 0..steps) {
            val t = if (steps == 0) 0.0 else i.toDouble() / steps
            val cx = Math.round(x0 + (x1 - x0) * t).toInt()
            val cy = Math.round(y0 + (y1 - y0) * t).toInt()
            for (dy in -r..r) for (dx in -r..r) {
                if (hypot(dx.toDouble(), dy.toDouble()) > r + 0.25) continue
                if (surface.isLed(cx + dx, cy + dy)) out[(cy + dy) * surface.size + cx + dx] = value
            }
        }
        return DesignFrame(out, ms)
    }

    /** Fills the area of equal brightness around (x, y), as a paint bucket does (4-connected). */
    fun DesignFrame.fill(surface: MatrixSurface, x: Int, y: Int, value: Int): DesignFrame {
        if (!surface.isLed(x, y)) return this
        val n = surface.size
        val target = leds[y * n + x]
        if (target == value) return this
        val out = leds.copyOf()
        val stack = ArrayDeque<Int>().apply { add(y * n + x) }
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (out[i] != target || !surface.isLed(i)) continue
            out[i] = value
            val cx = i % n
            if (cx > 0) stack.add(i - 1)
            if (cx < n - 1) stack.add(i + 1)
            if (i >= n) stack.add(i - n)
            if (i < n * (n - 1)) stack.add(i + n)
        }
        return DesignFrame(out, ms)
    }

    fun DesignFrame.cleared() = DesignFrame(IntArray(leds.size), ms)

    fun DesignFrame.inverted(surface: MatrixSurface) =
        DesignFrame(IntArray(leds.size) { if (surface.isLed(it)) 255 - leds[it] else 0 }, ms)

    /** Mirrored left to right (the circle is symmetric, so every LED lands on an LED). */
    fun DesignFrame.flipped(surface: MatrixSurface): DesignFrame {
        val n = surface.size
        return DesignFrame(IntArray(leds.size) { i -> leds[i / n * n + (n - 1 - i % n)] }, ms)
    }

    // ---------------------------------------------------------------- frames

    fun GlyphDesign.withFrame(index: Int, frame: DesignFrame) = copy(frames = frames.toMutableList().also { it[index] = frame })

    /** A copy of frame [index] right after it. */
    fun GlyphDesign.duplicated(index: Int) = copy(frames = frames.toMutableList().also { it.add(index + 1, frames[index]) })

    /** Frame [index] removed; the last frame stays (a design has at least one). */
    fun GlyphDesign.without(index: Int) = if (frames.size == 1) this else copy(frames = frames.filterIndexed { i, _ -> i != index })

    /** Frame [from] moved to [to]. */
    fun GlyphDesign.moved(from: Int, to: Int) = copy(frames = frames.toMutableList().also { it.add(to.coerceIn(0, frames.lastIndex), it.removeAt(from)) })

    /** Every frame shown for [ms]. */
    fun GlyphDesign.timed(ms: Int) = copy(frames = frames.map { it.withMs(ms) })
}
