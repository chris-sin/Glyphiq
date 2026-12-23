package com.glyphiq.core.scenes

import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.transition
import com.glyphiq.core.render.window
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.MatrixScene
import com.glyphiq.core.scene.OneShotScene
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Trigger lights: short one-shot scenes the app plays when something happens (plugged in, battery
 * low or charged, a notification). Each is [OneShotScene.durationMs] long, fades out and ends dark.
 * Brightness always rises over at least 150 ms, so none is a hard flash.
 */

/**
 * A battery look's settings, read with fallbacks so a scene made without any ([values] null, as
 * the toys, previewer and tests do) draws as it always did. Speed runs its time faster or slower;
 * Brightness scales the whole light.
 */
internal class BatteryOptions(private val values: EffectValues?, ends: List<EffectParam>) {
    fun num(key: String, default: Float): Float = values?.getOrNull(key) ?: default
    fun flag(key: String, default: Boolean = true): Boolean = num(key, if (default) 1f else 0f) >= 0.5f
    val speed: Double = num("speed", 1f).toDouble()
    val brightness: Double = num("brightness", 1f).toDouble()
    private val contrast: Float = num(BaseSettings.CONTRAST.key, BaseSettings.AS_DRAWN)

    /** "Show the level": the number. */
    val number: Boolean = flag("number")

    /** In and out: as set, else the look's own fade. */
    val ends = Transitions.Spec(values, ends)

    /** How long a look [baseMs] long plays at this speed. */
    fun durationOf(baseMs: Long): Long = (baseMs / speed).toLong()

    /** The look's own time at scene time [timeMs]: sped up, within 0..[baseMs]. */
    fun lookTime(timeMs: Long, baseMs: Long): Long = (timeMs.coerceIn(0, durationOf(baseMs)) * speed).toLong().coerceIn(0, baseMs)

    /**
     * Finishes a frame drawn at look time [t]: Contrast (as drawn by default, so a look without
     * settings draws as before), then In and out and Brightness.
     */
    fun finish(canvas: MatrixCanvas, t: Long, baseMs: Long) {
        BaseSettings.sharpen(canvas, contrast)
        canvas.transition(ends, t, baseMs - t, brightness)
    }
}

/**
 * Battery low (the cell draws itself, drains, then beats like a heart) or charged (the cell
 * fills, a shine runs along it and sparks twinkle round it).
 */
class BatteryAlertScene(private val level: Int = 15, private val low: Boolean = true, values: EffectValues? = null) : MatrixScene(), OneShotScene {
    override val id = "battery-alert"
    override val title = "Battery alert"
    override val frameIntervalMs = 33L
    private val o = BatteryOptions(values, BatteryLooks.ENDS)
    override val durationMs = o.durationOf(BASE_MS)

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val t = o.lookTime(timeMs, BASE_MS)
        val f = level.coerceIn(0, 100) / 100.0
        Bits.cellOutline(canvas, easeOut(window(t, 0, 600)), 150)
        if (low) {
            val drain = 1 - (1 - f.coerceAtLeast(0.09)) * easeOut(window(t, 500, 1300))
            // Lub-dub: two quick soft beats each second.
            val beat = if (t > 1300 && o.flag("beat")) {
                val m = (t - 1300) % 1000
                maxOf(pulse(m, 0), pulse(m, 220) * 0.7)
            } else {
                0.0
            }
            Bits.cell(canvas, drain, 0, (150 + 105 * beat).roundToInt(), drawOutline = false)
            if (o.number) canvas.textCentered(if (o.flag("word")) "LOW" else "$level%", 18, (200 * window(t, 900, 1200)).roundToInt())
        } else {
            val fill = f * easeOut(window(t, 500, 1400))
            Bits.cell(canvas, fill, 0, 200, drawOutline = false)
            if (t > 1400 && o.flag("shine")) {
                val shine = ((t - 1400) % 1100) / 1100.0 * 16
                for (y in Bits.CELL_Y + 2..Bits.CELL_Y + 6) canvas.light(Bits.CELL_X + 1 + shine.roundToInt(), y, 255)
            }
            if (t > 1400 && o.flag("sparks")) {
                for (k in 0 until 8) {
                    val (x, y) = SPARKS[k]
                    val tw = breathe(t + k * 170, 900)
                    if (tw > 0.4) canvas.light(x, y, (255 * tw).roundToInt())
                }
            }
            if (o.number) canvas.textCentered(if (level >= 100) "FULL" else "$level%", 18, (200 * window(t, 1200, 1500)).roundToInt())
        }
        o.finish(canvas, t, BASE_MS)
    }

    /** A soft 0..1..0 bump 180 ms wide starting at [at]. */
    private fun pulse(m: Long, at: Long): Double {
        val x = (m - at) / 180.0
        return if (x in 0.0..1.0) sin(PI * x) else 0.0
    }

    private companion object {
        const val BASE_MS = 3800L
        val SPARKS = listOf(3 to 5, 9 to 4, 16 to 5, 21 to 6, 2 to 13, 22 to 12, 6 to 19, 19 to 18)
    }
}
