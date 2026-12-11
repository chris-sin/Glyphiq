package com.glyphiq.core.debug

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/** The developer page's test patterns: each shows one property of the matrix. */
enum class PatternKind(val label: String, val help: String) {
    SOLID("Solid", "Every LED at the level: uniformity between LEDs"),
    STEPS("Steps", "Columns from dark to the level in equal raw steps: is the response linear?"),
    GRADIENT("Gradient", "A smooth ramp left to right: banding shows the real bit depth"),
    RADIAL("Radial", "Bright centre to dark edge"),
    HALVES("Compare halves", "Left = level ÷ 2, right = level. Equal halves: the level is past full brightness"),
    CHECKER("Checker", "Alternating LEDs: crosstalk and bleed between neighbours"),
    RINGS("Rings", "Concentric rings: the circle's geometry"),
    EDGE("Edge", "Only the outermost LED of each row and column: where the circle ends"),
    ORIENTATION("Orientation", "A top bar, a dot at the top right and an arrow: which way is up"),
    CURSOR("Cursor", "One LED at X, Y: find any LED's channel"),
    CROSSHAIR("Crosshair", "The row and column through X, Y"),
    SCAN("Index scan", "Lights channels one by one in SDK array order: the index map"),
    ROW_SWEEP("Row sweep", "One row at a time, top to bottom"),
    SPIN("Spinner", "A rotating spoke: motion smoothness and refresh"),
    NOISE("Noise", "Seeded random levels: every LED at a different value"),
}

/**
 * Everything the developer page controls. [level] and [floor] are 0..1 of full scale; [gamma]
 * shapes the pattern's own 0..1 values before the level; [speed] is pattern steps per second.
 */
data class PatternSpec(
    val kind: PatternKind = PatternKind.STEPS,
    val level: Float = 1f,
    val floor: Float = 0f,
    val gamma: Float = 1f,
    val steps: Int = 8,
    val x: Int = 12,
    val y: Int = 12,
    val rotate: Int = 0,
    val mirror: Boolean = false,
    val invert: Boolean = false,
    val speed: Float = 4f,
    /** Blink the whole pattern on and off this many times a second (0 = steady). */
    val blinkHz: Float = 0f,
)

/** Pure and deterministic: the same spec and time give the same values, on the phone and in tests. */
object TestPattern {
    /** 0..1 per channel (0 for missing LEDs) at [timeMs]. */
    fun render(surface: MatrixSurface, spec: PatternSpec, timeMs: Long): FloatArray {
        val n = surface.size
        val out = FloatArray(surface.channelCount)
        if (spec.blinkHz > 0f && floor(timeMs / 1000.0 * spec.blinkHz * 2).toLong() % 2 == 1L) return out
        val tick = floor(timeMs / 1000.0 * spec.speed).toLong()
        val c = (n - 1) / 2f
        val r = n / 2f
        val ledOrder by lazy { surface.leds.map { it.channel }.sorted() }
        for (sy in 0 until n) for (sx in 0 until n) {
            if (!surface.isLed(sx, sy)) continue
            // The pattern is drawn in its own frame; rotate and mirror map the LED back into it.
            var x = sx
            var y = sy
            repeat(((spec.rotate / 90) % 4 + 4) % 4) { val t = x; x = y; y = n - 1 - t }
            if (spec.mirror) x = n - 1 - x
            val ch = sy * n + sx
            var v = when (spec.kind) {
                PatternKind.SOLID -> 1f
                PatternKind.STEPS -> {
                    val s = spec.steps.coerceIn(2, n)
                    (x * s / n).coerceAtMost(s - 1).toFloat() / (s - 1)
                }
                PatternKind.GRADIENT -> x / (n - 1f)
                PatternKind.RADIAL -> (1 - hypot(x - c, y - c) / r).coerceIn(0f, 1f)
                PatternKind.HALVES -> when {
                    x < n / 2 -> 0.5f
                    x > n / 2 -> 1f
                    else -> 0f
                }
                PatternKind.CHECKER -> if ((x + y + tick.toInt()) % 2 == 0) 1f else 0f
                PatternKind.RINGS -> if (hypot(x - c, y - c).roundToInt() % 3 == 0) 1f else 0f
                PatternKind.EDGE -> if (!surface.isLed(x - 1, y) || !surface.isLed(x + 1, y) ||
                    !surface.isLed(x, y - 1) || !surface.isLed(x, y + 1)
                ) 1f else 0f
                PatternKind.ORIENTATION -> when {
                    y <= 2 && x in 8..16 -> 1f // top bar
                    x in 18..19 && y in 4..5 -> 1f // top-right dot
                    x == 12 && y in 7..20 -> 0.6f // arrow shaft
                    y in 7..11 && abs(x - 12) == y - 7 -> 0.6f // arrow head
                    else -> 0f
                }
                PatternKind.CURSOR -> if (x == spec.x && y == spec.y) 1f else 0f
                PatternKind.CROSSHAIR -> when {
                    x == spec.x && y == spec.y -> 1f
                    x == spec.x || y == spec.y -> 0.35f
                    else -> 0f
                }
                PatternKind.SCAN -> if (ledOrder[(tick % ledOrder.size).toInt()] == ch) 1f else 0f
                PatternKind.ROW_SWEEP -> if (y == (tick % n).toInt()) 1f else 0f
                PatternKind.SPIN -> {
                    val a = wrap(atan2(y - c, x - c) / (2 * PI), 1.0)
                    val turn = (timeMs / 1000.0 * spec.speed / 8) % 1
                    val d = ((a - turn + 1.5) % 1 - 0.5).let { abs(it) }
                    (1 - d * 12).toFloat().coerceIn(0f, 1f)
                }
                PatternKind.NOISE -> hash(ch, tick)
            }
            if (spec.gamma != 1f && v > 0f) v = v.toDouble().pow(spec.gamma.toDouble()).toFloat()
            if (spec.invert) v = 1 - v
            out[ch] = spec.floor + (spec.level - spec.floor) * v
        }
        return out
    }

    /** Raw SDK values: [render] times [fullScale], rounded. */
    fun raw(surface: MatrixSurface, spec: PatternSpec, timeMs: Long, fullScale: Int): IntArray =
        render(surface, spec, timeMs).let { v -> IntArray(v.size) { (v[it] * fullScale).roundToInt().coerceIn(0, fullScale) } }

    private fun hash(i: Int, t: Long): Float {
        var h = i * 374761393L + t * 668265263L
        h = (h xor (h ushr 13)) * 1274126177L
        return ((h xor (h ushr 16)) and 0xFFFF).toFloat() / 0xFFFF
    }
}
