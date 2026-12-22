package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Small 3D wireframes for the matrix: points on a unit scale and the edges between them. [turned]
 * rotates them (yaw, then pitch, then roll, in radians) and [project] puts them on screen with a
 * little perspective. Shared by every effect that shows an object in space.
 */
internal class Solid(val points: List<DoubleArray>, val edges: List<IntArray>) {
    /** The points rotated by [yaw] (round the vertical), [pitch] and [roll]. */
    fun turned(yaw: Double, pitch: Double, roll: Double = 0.0): List<DoubleArray> = points.map { p ->
        var x = p[0]; var y = p[1]; var z = p[2]
        val cy = cos(yaw); val sy = sin(yaw)
        x = x * cy + z * sy; z = -p[0] * sy + z * cy
        val cp = cos(pitch); val sp = sin(pitch)
        val y2 = y * cp - z * sp; z = y * sp + z * cp; y = y2
        val cr = cos(roll); val sr = sin(roll)
        val x2 = x * cr - y * sr; y = x * sr + y * cr; x = x2
        doubleArrayOf(x, y, z)
    }

    companion object {
        /** Screen position of [p] for a matrix centred at [c], [scale] LEDs per unit; z towards the viewer. */
        fun project(p: DoubleArray, c: Double, scale: Double): DoubleArray {
            val k = scale * 3.2 / (3.2 - p[2])
            return doubleArrayOf(c + p[0] * k, c + p[1] * k, p[2])
        }

        private fun solid(points: List<List<Double>>, edges: List<Pair<Int, Int>>) =
            Solid(points.map { it.toDoubleArray() }, edges.map { intArrayOf(it.first, it.second) })

        val cube = solid(
            listOf(-1, 1).flatMap { x -> listOf(-1, 1).flatMap { y -> listOf(-1, 1).map { z -> listOf(x * 0.7, y * 0.7, z * 0.7) } } },
            (0 until 8).flatMap { a -> (a + 1 until 8).filter { b -> Integer.bitCount(a xor b) == 1 }.map { b -> a to b } },
        )

        val pyramid = solid(
            listOf(listOf(0.0, -1.0, 0.0)) + (0 until 4).map { listOf(cos(it * PI / 2) * 0.9, 0.6, sin(it * PI / 2) * 0.9) },
            (1..4).map { 0 to it } + (1..4).map { it to (it % 4 + 1) },
        )

        val diamond = solid(
            listOf(listOf(0.0, -1.0, 0.0), listOf(0.0, 1.0, 0.0)) + (0 until 4).map { listOf(cos(it * PI / 2) * 0.75, 0.0, sin(it * PI / 2) * 0.75) },
            (2..5).flatMap { listOf(0 to it, 1 to it) } + (2..5).map { it to ((it - 1) % 4 + 2) },
        )

        /** A coin: two rims of [sides] points and the edge between them. */
        fun coin(sides: Int = 12): Solid = solid(
            (0 until sides).flatMap { i -> listOf(-0.12, 0.12).map { z -> listOf(cos(i * 2 * PI / sides), sin(i * 2 * PI / sides), z) } },
            (0 until sides).flatMap { i -> listOf(2 * i to 2 * ((i + 1) % sides), 2 * i + 1 to 2 * ((i + 1) % sides) + 1, 2 * i to 2 * i + 1) },
        )
    }
}
