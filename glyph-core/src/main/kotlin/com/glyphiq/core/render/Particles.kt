package com.glyphiq.core.render

/**
 * A fixed pool of moving points (sparks, stars, bubbles, droplets) shared by the effects: no
 * allocation per frame, the oldest replaced when full. Each has a position, a speed, a life that
 * counts down from 1, a size and a free value [tag] (a kind or a seed). Deterministic: effects
 * seed what they spawn.
 */
internal class Particles(val capacity: Int) {
    val x = DoubleArray(capacity)
    val y = DoubleArray(capacity)
    val vx = DoubleArray(capacity)
    val vy = DoubleArray(capacity)
    val life = DoubleArray(capacity)
    val size = DoubleArray(capacity)
    val tag = IntArray(capacity)
    private var next = 0

    fun spawn(x: Double, y: Double, vx: Double = 0.0, vy: Double = 0.0, size: Double = 1.0, tag: Int = 0): Int {
        // A free slot if there is one, else the oldest (round robin).
        val i = (0 until capacity).firstOrNull { life[(next + it) % capacity] <= 0 }?.let { (next + it) % capacity } ?: next
        next = (i + 1) % capacity
        this.x[i] = x; this.y[i] = y; this.vx[i] = vx; this.vy[i] = vy
        this.size[i] = size; this.tag[i] = tag; life[i] = 1.0
        return i
    }

    /** Moves every live one by its speed, adds [gravity] to its fall, keeps [drag] of its speed and ages it by [age]. */
    fun step(age: Double, gravity: Double = 0.0, drag: Double = 1.0) {
        for (i in 0 until capacity) {
            if (life[i] <= 0) continue
            vy[i] += gravity
            vx[i] *= drag; vy[i] *= drag
            x[i] += vx[i]; y[i] += vy[i]
            life[i] -= age
        }
    }

    inline fun forEach(each: (Int) -> Unit) {
        for (i in 0 until capacity) if (life[i] > 0) each(i)
    }

    fun kill(i: Int) { life[i] = 0.0 }

    /** How many are alive. */
    fun count(): Int = life.count { it > 0 }
}
