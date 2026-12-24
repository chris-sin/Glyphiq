package com.glyphiq.core.show

import com.glyphiq.core.design.DesignFrame
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.device.MatrixSurface
import kotlin.math.PI
import kotlin.math.atan2

/** A heart drawn dot by dot, then filled in: what Designs and Canvas are for, in the introduction. */
fun heartDrawing(surface: MatrixSurface): GlyphDesign {
    val n = surface.size
    val c = (n - 1) / 2.0
    fun inside(x: Int, y: Int): Boolean {
        val u = (x - c) / (n * 0.33)
        val v = (c - y) / (n * 0.33) + 0.1
        val r = u * u + v * v - 1
        return r * r * r - u * u * v * v * v <= 0
    }
    val heart = (0 until n * n).filter { inside(it % n, it / n) }
    val (edge, middle) = heart.partition { i -> listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).any { (dx, dy) -> !inside(i % n + dx, i / n + dy) } }
    // Round from the dip at the top, as a finger would.
    val strokes = edge.sortedBy { (atan2(it % n - c, c - it / n) + 2 * PI) % (2 * PI) }.map { listOf(it) } +
        middle.groupBy { it / n }.toSortedMap(reverseOrder()).values
    val leds = IntArray(surface.channelCount)
    val frames = strokes.map { dots ->
        dots.forEach { leds[it] = MAX_BRIGHTNESS }
        DesignFrame(leds, 1800 / strokes.size)
    }
    return GlyphDesign(surface, listOf(DesignFrame(IntArray(leds.size), 300)) + frames + DesignFrame(leds, 1500))
}
