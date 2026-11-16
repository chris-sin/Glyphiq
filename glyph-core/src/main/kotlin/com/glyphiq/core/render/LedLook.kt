package com.glyphiq.core.render

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How an LED of a given brightness looks on screen. Shared by every preview (Android, desktop) so
 * they agree with each other. Tune [GAMMA] / [OFF_GREY] after comparing with the real phone.
 */
object LedLook {
    /** LEDs look brighter at low values than linear pixels; < 1 lifts dim values. */
    const val GAMMA = 0.6

    /** Grey of an unlit LED behind the back glass. */
    const val OFF_GREY = 28

    private const val MIN_LIT = 40

    /** Screen grey level 0..255 for an LED [brightness] 0..255. */
    fun grey(brightness: Int): Int {
        if (brightness <= 0) return OFF_GREY
        return (MIN_LIT + (255 - MIN_LIT) * (brightness / 255.0).pow(GAMMA)).roundToInt().coerceIn(0, 255)
    }
}
