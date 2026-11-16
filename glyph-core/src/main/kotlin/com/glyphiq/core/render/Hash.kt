package com.glyphiq.core.render

/**
 * Deterministic pseudo-random in 0..1 from two ints: the seeded randomness scenes and effects
 * use, so the same input always draws the same picture. [seed] gives a file its own sequence.
 */
internal fun hash01(a: Int, b: Int, seed: Int = 0x5bd1e995): Double {
    var h = a * 0x27d4eb2d xor (b * 0x165667b1) xor seed
    h = (h xor (h ushr 15)) * 0x2c1b3c6d
    h = (h xor (h ushr 12)) * 0x297a2d39
    return ((h xor (h ushr 15)) ushr 1) / Int.MAX_VALUE.toDouble()
}
