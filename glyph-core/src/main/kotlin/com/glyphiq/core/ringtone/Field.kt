package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Solid
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Grid helpers: on the Phone (3) [n] = 25, [c] = 12, [r] = 12. */
class Grid(val n: Int) {
    val c: Double = (n - 1) / 2.0
    val r: Double = c
    val last: Int = n - 1
    /** Scales 25-wide constants to other sizes. */
    fun s(v: Double): Double = v * n / 25.0
    /** A small matrix (Phone (4a) Pro): effects draw a version of their own there ([FieldDraw]). */
    val compact: Boolean = n < com.glyphiq.core.device.COMPACT_BELOW
    fun dist(x: Number, y: Number, cx: Double = c, cy: Double = c): Double {
        val dx = x.toDouble() - cx; val dy = y.toDouble() - cy
        return sqrt(dx * dx + dy * dy)
    }
    fun angle(x: Int, y: Int): Double = atan2(y - c, x - c)

    private val surface by lazy { MatrixSurface(n) }

    /** True where the matrix has an LED (the Phone (3)'s circle, for any size). */
    fun isLed(x: Int, y: Int): Boolean = surface.isLed(x, y)
}

/** A full turn in radians. */
internal const val TAU = 2 * PI

/** Brightness 1 inside [edge], 0 outside, with a soft edge [soft] wide (anti-aliased shapes). */
internal fun soft(edge: Double, x: Double, soft: Double = 0.6) = (0.5 - x / soft + edge / soft).coerceIn(0.0, 1.0)

/** Brightness of a ring of radius [r0], [width] wide, at distance [d]. */
internal fun ringAt(d: Double, r0: Double, width: Double) = soft(width / 2, abs(d - r0))

/** Band value at a fractional position 0..1 across the spectrum. */
internal fun bandAt(bands: FloatArray, pos: Double): Double {
    val x = (pos.coerceIn(0.0, 1.0) * (bands.size - 1))
    val i = x.toInt().coerceAtMost(bands.size - 2)
    val f = x - i
    return bands[i] * (1 - f) + bands[i + 1] * f
}

/**
 * Drawing on an effect's frame (0..1 per cell, n × n): soft dots, lines, rings and wireframes.
 * Overlapping draws keep the brighter value, as LEDs add light. Point [out] at the frame first.
 */
internal class Field(val g: Grid) {
    var out = FloatArray(g.n * g.n)

    fun put(x: Int, y: Int, v: Double) {
        if (x !in 0 until g.n || y !in 0 until g.n || v <= 0) return
        val i = y * g.n + x
        if (v > out[i]) out[i] = min(v, 1.0).toFloat()
    }

    /** Every cell in the box round ([cx], [cy]) out to [reach], given its brightness by [at]. */
    inline fun area(cx: Double, cy: Double, reach: Double, at: (x: Int, y: Int) -> Double) {
        for (y in max(0, floor(cy - reach).toInt())..min(g.last, ceil(cy + reach).toInt()))
            for (x in max(0, floor(cx - reach).toInt())..min(g.last, ceil(cx + reach).toInt())) put(x, y, at(x, y))
    }

    /** A soft dot of [r] at ([cx], [cy]). */
    fun dot(cx: Double, cy: Double, r: Double, v: Double, edge: Double = 0.8) =
        area(cx, cy, r + edge) { x, y -> v * soft(r, hypot(x - cx, y - cy), edge) }

    /** A soft line [width] wide. */
    fun line(x0: Double, y0: Double, x1: Double, y1: Double, v: Double, width: Double = 1.0) {
        val reach = width / 2 + 1
        for (y in max(0, floor(min(y0, y1) - reach).toInt())..min(g.last, ceil(max(y0, y1) + reach).toInt()))
            for (x in max(0, floor(min(x0, x1) - reach).toInt())..min(g.last, ceil(max(x0, x1) + reach).toInt()))
                put(x, y, v * soft(width / 2, PathShape.toSegment(x.toDouble(), y.toDouble(), x0, y0, x1, y1), 0.8))
    }

    /** A rectangle's outline, corners ([x0], [y0]) and ([x1], [y1]). */
    fun box(x0: Double, y0: Double, x1: Double, y1: Double, v: Double, width: Double = 1.0) {
        line(x0, y0, x1, y0, v, width); line(x0, y1, x1, y1, v, width)
        line(x0, y0, x0, y1, v, width); line(x1, y0, x1, y1, v, width)
    }

    /** A ring of radius [r] round ([cx], [cy]). */
    fun ring(cx: Double, cy: Double, r: Double, v: Double, width: Double = 1.0) =
        area(cx, cy, r + width + 1) { x, y -> v * ringAt(hypot(x - cx, y - cy), r, width) }

    /** A wireframe [solid] turned and placed at the centre, [scale] LEDs per unit; far edges dimmer by [depth]. */
    fun wireframe(solid: Solid, yaw: Double, pitch: Double, roll: Double, scale: Double, v: Double, width: Double = 1.0, depth: Double = 0.5) {
        val pts = solid.turned(yaw, pitch, roll).map { Solid.project(it, g.c, scale) }
        for (e in solid.edges) {
            val a = pts[e[0]]; val b = pts[e[1]]
            val near = ((a[2] + b[2]) / 2 + 1) / 2 // 0 far .. 1 near
            line(a[0], a[1], b[0], b[1], v * (1 - depth + depth * near), width)
        }
    }

    /** Copies a [MatrixCanvas] (0..255) in, keeping the brighter: so effects can use the shared props. */
    fun from(canvas: MatrixCanvas) {
        for (y in 0 until g.n) for (x in 0 until g.n) put(x, y, canvas.get(x, y) / 255.0)
    }

    /** A canvas the size of the frame, for the props (cleared on each [canvas] call). */
    private val surfaceCanvas by lazy { MatrixCanvas(MatrixSurface(g.n)) }

    /** Draws with [draw] on a cleared canvas, then copies it in. */
    inline fun canvas(draw: MatrixCanvas.() -> Unit) {
        val c = canvasFor()
        c.clear()
        c.draw()
        from(c)
    }

    fun canvasFor(): MatrixCanvas = surfaceCanvas
}

/**
 * An effect drawn on a [Field]: [make] sets it up and returns the per-frame drawing, which gets the
 * pulse and a field already pointed at the cleared frame. The shorthand most new effects use.
 */
internal fun fieldEffect(
    id: String, title: String, description: String, category: EffectCategory,
    sync: SyncDefaults, look: LookDefaults, vararg own: EffectParam,
    small: FieldDraw? = null, bigOnly: Boolean = false, turn: Turn = Turn.STILL, ownPicture: Boolean = false,
    make: FieldDraw,
) = effect(id, title, description, sync, look, *own, category = category, small = small, bigOnly = bigOnly, turn = turn, ownPicture = ownPicture) { g, v -> make.on(g, v) }

/** An effect's drawing on a [Field]: sets it up and returns the per-frame drawing. As `small`, its own version for a small matrix (13×13). */
internal typealias FieldDraw = (Grid, EffectValues) -> Field.(MusicPulse) -> Unit

/** This drawing on a field of its own for [g]. */
internal fun FieldDraw.on(g: Grid, v: EffectValues): EffectDraw {
    val field = Field(g)
    val draw = this(g, v)
    return EffectDraw { m, out -> field.out = out; field.draw(m) }
}
