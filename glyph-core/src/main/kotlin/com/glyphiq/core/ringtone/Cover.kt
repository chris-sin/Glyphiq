package com.glyphiq.core.ringtone

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A song's cover as the album-art effects see it: [size] × [size] brightness (0..1), stretched to
 * use the whole range, with its outline ready. Made once per song (the app samples the picture's
 * centre circle; never saved or logged). [at] reads it anywhere, in one of the [STYLES].
 */
class Cover private constructor(val size: Int, private val shades: FloatArray, private val lines: FloatArray) {
    /** Drawn LED by LED for a small matrix: shown just as it is, not made into a poster. */
    internal var drawn = false


    /** Brightness at ([u], [v]), -1..1 across the cover (0 outside), in style [style] (index into [STYLES]). */
    fun at(u: Double, v: Double, style: Int): Double {
        if (u < -1 || u > 1 || v < -1 || v > 1) return 0.0
        val grid = if (style == OUTLINE) lines else shades
        val x = (u + 1) / 2 * (size - 1)
        val y = (v + 1) / 2 * (size - 1)
        val x0 = x.toInt().coerceAtMost(size - 2); val y0 = y.toInt().coerceAtMost(size - 2)
        val fx = x - x0; val fy = y - y0
        fun g(a: Int, b: Int) = grid[b * size + a].toDouble()
        val b = (g(x0, y0) * (1 - fx) + g(x0 + 1, y0) * fx) * (1 - fy) + (g(x0, y0 + 1) * (1 - fx) + g(x0 + 1, y0 + 1) * fx) * fy
        return if (style == TWO_TONE) (if (b >= 0.5) 1.0 else 0.0) else b
    }

    /** Light and dark swapped: for a dark drawing on white paper. */
    val negative: Cover by lazy { of(FloatArray(shades.size) { 1 - shades[it] }, size) }

    companion object {
        /** Cells across a cover: enough to zoom and turn it smoothly on 25 dots. */
        const val SIZE = 48
        val STYLES = listOf("Shades", "Outline", "Two-tone")
        internal const val OUTLINE = 1
        internal const val TWO_TONE = 2

        /** A cover from [cells] (size × size, 0..1, row-major), its levels stretched to 0..1. */
        fun of(cells: FloatArray, size: Int = SIZE): Cover {
            require(cells.size == size * size) { "Cover cells: ${cells.size} for $size × $size" }
            var lo = 1f; var hi = 0f
            for (c in cells) { lo = min(lo, c); hi = max(hi, c) }
            val range = max(hi - lo, 0.25f)
            val shades = FloatArray(cells.size) { ((cells[it] - lo) / range).coerceIn(0f, 1f) }
            return Cover(size, shades, pictureEdges(shades, size))
        }

        /** Glyphiq's own stand-in when there's no cover: a sun over rippling rings. */
        val PLACEHOLDER: Cover by lazy {
            of(FloatArray(SIZE * SIZE) { i ->
                val x = (i % SIZE) / (SIZE - 1.0) * 2 - 1
                val y = (i / SIZE) / (SIZE - 1.0) * 2 - 1
                val sun = if (hypot(x + 0.25, y + 0.25) < 0.35) 1.0 else 0.0
                val rings = 0.5 + 0.5 * sin(hypot(x - 0.3, y - 0.3) * 14)
                max(sun, rings * 0.45 * (1 - y) / 2 + 0.1).toFloat()
            })
        }
    }
}
