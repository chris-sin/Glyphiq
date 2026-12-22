package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Solid
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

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
    make: (Grid, EffectValues) -> Field.(MusicPulse) -> Unit,
) = effect(id, title, description, sync, look, *own, category = category) { g, v ->
    val field = Field(g)
    val draw = make(g, v)
    EffectDraw { m, out -> field.out = out; field.draw(m) }
}
