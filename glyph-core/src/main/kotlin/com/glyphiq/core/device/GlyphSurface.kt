package com.glyphiq.core.device

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
/** Matrices narrower than this are [MatrixSurface.compact]. */
const val COMPACT_BELOW = 21

class MatrixSurface(
    val size: Int,
    val ledRadius: Double = size / 2.0,
) : GlyphSurface {

    override val channelCount: Int = size * size
    override val width: Float = size.toFloat()
    override val height: Float = size.toFloat()

    private val center = (size - 1) / 2.0

    /**
     * A small matrix (the Phone (4a) Pro's 13×13): one line of letters fits, fine detail doesn't.
     * Text takes turns in the middle there, and effects whose detail turns to haze are left out.
     */
    val compact: Boolean get() = size < COMPACT_BELOW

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

    /** A matrix [otherSize] wide fits inside this one, centred: its circle is no wider. */
    fun holds(otherSize: Int): Boolean = otherSize <= size

    /**
     * [values] of a square row-major matrix laid onto this one: as they are at the same size, centred
     * LED for LED when smaller (a smaller phone simulated on this one: its circle fits inside), null
     * when larger.
     */
    fun fit(values: IntArray): IntArray? {
        if (values.size == channelCount) return values
        val n = sqrt(values.size.toDouble()).roundToInt()
        if (n * n != values.size || !holds(n)) return null
        val off = (size - n) / 2
        return IntArray(channelCount).also { out ->
            for (y in 0 until n) for (x in 0 until n) out[(y + off) * size + x + off] = values[y * n + x]
        }
    }

    /**
     * Each channel's steps (up, down, left or right) in from the matrix's edge: 0 on its outline (an
     * unbroken ring one LED wide), 1 just inside, and so on; -1 without an LED.
     */
    val depth: IntArray by lazy {
        val d = IntArray(channelCount) { -1 }
        fun open(x: Int, y: Int) = !isLed(x, y)
        val queue = ArrayDeque<Int>()
        for (i in 0 until channelCount) {
            val x = i % size
            val y = i / size
            if (mask[i] && (open(x - 1, y) || open(x + 1, y) || open(x, y - 1) || open(x, y + 1))) { d[i] = 0; queue += i }
        }
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            for ((x, y) in listOf(i % size - 1 to i / size, i % size + 1 to i / size, i % size to i / size - 1, i % size to i / size + 1)) {
                if (isLed(x, y) && d[y * size + x] < 0) { d[y * size + x] = d[i] + 1; queue += y * size + x }
            }
        }
        d
    }

    override val leds: List<GlyphLed> = (0 until channelCount)
        .filter { mask[it] }
        .map { GlyphLed(channel = it, x = (it % size).toFloat(), y = (it / size).toFloat()) }
}

// Future: class ZoneSurface(zones: List<Zone>) : GlyphSurface for the Phone (3a) light strips
// (A = 11, B = 5, C = 20 channels). Give each LED its real position and the previews work as-is.
