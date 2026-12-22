package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Closed paths and shapes on a unit scale (about -1..1, y down), shared by the effects and looks:
 * [at] gives a point a fraction 0..1 of the way round, [inside] how far a point is inside the shape.
 */
internal enum class PathShape(val label: String) {
    INFINITY("Infinity"), HEART("Heart"), STAR("Star"), CIRCLE("Circle");

    /** The point [t] (0..1, wrapping) of the way round. */
    fun at(t: Double): Pair<Double, Double> {
        val a = 2 * PI * t
        return when (this) {
            INFINITY -> { val d = 1 + sin(a).pow(2); cos(a) / d to sin(a) * cos(a) / d * 1.3 }
            HEART -> (sin(a).pow(3) * 0.95) to -(13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)) / 17.0 + 0.05
            STAR -> {
                // Ten corners, outer and inner in turn, joined by straight lines.
                val k = t * 10
                val i = k.toInt()
                val f = k - i
                fun corner(j: Int): Pair<Double, Double> {
                    val r = if (j % 2 == 0) 1.0 else 0.42
                    val b = 2 * PI * j / 10 - PI / 2
                    return r * cos(b) to r * sin(b)
                }
                val (x0, y0) = corner(i); val (x1, y1) = corner(i + 1)
                x0 + (x1 - x0) * f to y0 + (y1 - y0) * f
            }
            CIRCLE -> cos(a - PI / 2) to sin(a - PI / 2)
        }
    }

    companion object {
        /** How far ([x], [y]) is inside a heart of unit size: positive inside, about 0 on the outline. */
        fun heart(x: Double, y: Double): Double {
            val px = abs(x) * 1.15
            val py = -y * 1.15 + 0.25
            val q = px * px + py * py - 1
            return -(q * q * q - px * px * py * py * py)
        }

        /** Distance from ([x], [y]) to the segment ([ax], [ay])–([bx], [by]). */
        fun toSegment(x: Double, y: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
            val dx = bx - ax; val dy = by - ay
            val len = dx * dx + dy * dy
            val t = if (len == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / len).coerceIn(0.0, 1.0)
            val ex = x - (ax + t * dx); val ey = y - (ay + t * dy)
            return sqrt(ex * ex + ey * ey)
        }

        /** Lambert shading of a sphere at ([dx], [dy]) from its centre, radius [r], lit from ([lx], [ly]) (unit, up-left = -,-). */
        fun sphere(dx: Double, dy: Double, r: Double, lx: Double, ly: Double): Double {
            val nx = dx / r; val ny = dy / r
            val nz2 = 1 - nx * nx - ny * ny
            if (nz2 <= 0) return 0.0
            val lz = sqrt(max(0.0, 1 - lx * lx - ly * ly))
            return max(0.0, nx * lx + ny * ly + sqrt(nz2) * lz)
        }
    }
}
