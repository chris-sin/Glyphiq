package com.glyphiq.core.device

import kotlin.math.hypot

/**
 * The physical light surface on the back of a phone.
 *
 * Every surface is described the same way: a number of addressable [channelCount] slots (what the
 * Nothing SDK expects in its `int[]`) plus the geometry of each real LED. Previews only read the
 * geometry, so they can draw any surface (a round matrix today, light strips later) without
 * knowing what kind it is.
 */
sealed interface GlyphSurface {
    /** Length of the brightness array the SDK expects. */
    val channelCount: Int

    /** Every physical LED, with its position in surface units. Channels without an LED are absent. */
    val leds: List<GlyphLed>

    /** Bounding box of [leds], in surface units. */
    val width: Float
    val height: Float
}

enum class LedShape { SQUARE, ROUND, BAR }

/** One physical LED: [channel] is its index in the brightness array. */
data class GlyphLed(
    val channel: Int,
    val x: Float,
    val y: Float,
    val w: Float = 1f,
    val h: Float = 1f,
    val shape: LedShape = LedShape.SQUARE,
)

/**
 * A square dot matrix addressed row by row (index = y * size + x), of which only the cells inside
 * a circle of [ledRadius] around the centre carry an LED.
 *
 * Phone (3): size 25, radius 12.5, 489 LEDs.
 */
class MatrixSurface(
    val size: Int,
    val ledRadius: Double = size / 2.0,
) : GlyphSurface {

    override val channelCount: Int = size * size
    override val width: Float = size.toFloat()
    override val height: Float = size.toFloat()

    private val center = (size - 1) / 2.0

    private val mask = BooleanArray(channelCount) { i ->
        val x = i % size
        val y = i / size
        hypot(x - center, y - center) <= ledRadius
    }

    /** True when (x, y) is inside the grid and has an LED behind it. */
    fun isLed(x: Int, y: Int): Boolean =
        x in 0 until size && y in 0 until size && mask[y * size + x]

    /** True when [channel] has an LED behind it. */
    fun isLed(channel: Int): Boolean = mask[channel]

    override val leds: List<GlyphLed> = (0 until channelCount)
        .filter { mask[it] }
        .map { GlyphLed(channel = it, x = (it % size).toFloat(), y = (it / size).toFloat()) }
}

// Future: class ZoneSurface(zones: List<Zone>) : GlyphSurface for the Phone (3a) light strips
// (A = 11, B = 5, C = 20 channels). Give each LED its real position and the previews work as-is.
