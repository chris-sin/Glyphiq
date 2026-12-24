package com.glyphiq.core.events

import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.Centrepieces
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.hourglass
import com.glyphiq.core.render.onHoop
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.vinyl
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.Tunable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A way to show the volume ([VolumeScene]): draws [level] (0..1) at [timeMs], the part not yet
 * reached at `dim`, which Contrast takes to nothing: at full contrast (the default) only the
 * level lights. A [Tunable], with the moment looks' Brightness and Contrast, so the shared
 * picker and settings card serve it.
 */
class VolumeLook(
    override val id: String,
    override val title: String,
    override val description: String,
    own: List<EffectParam> = emptyList(),
    /** Parts move on their own (a ripple, a spin): it gets Speed. */
    moves: Boolean = false,
    /** Its version for a small matrix (13×13), in that matrix's own LEDs; null = [paint] fitted down. */
    private val small: (MatrixCanvas.(level: Double, timeMs: Long, v: EffectValues, dim: Int) -> Unit)? = null,
    private val paint: MatrixCanvas.(level: Double, timeMs: Long, v: EffectValues, dim: Int) -> Unit,
) : Tunable {
    override val defaultText: String? = null
    override val section = "Volume"
    override val params = own + MomentLook.BRIGHTNESS + MomentLook.CONTRAST +
        (if (moves) listOf(BaseSettings.SPEED) else emptyList()) + MomentLook.TRANSITIONS

    fun draw(canvas: MatrixCanvas, level: Double, timeMs: Long, v: EffectValues) {
        val dim = (TRACK * (1 - BaseSettings.crispness(v[MomentLook.CONTRAST.key]))).roundToInt()
        val t = (timeMs * (v.getOrNull(BaseSettings.SPEED.key) ?: 1f)).toLong()
        val shown = level.coerceIn(0.0, 1.0)
        if (small != null && canvas.surface.compact) canvas.small(shown, t, v, dim) else canvas.drawnAtDesignSize { it.paint(shown, t, v, dim) }
        MomentLook.finish(canvas, v, 1.0)
    }

    /** Settings saved before the 0..100 % Contrast: its old crisp amount carried over. */
    override fun migrate(stored: Map<String, Float>) = BaseSettings.migrate(stored, BaseSettings.Sharpen.CRISP)

    private companion object {
        /** The part not yet reached, at no contrast. */
        const val TRACK = 28
    }
}

/** The volume looks, Glyphiq's own. Ids are saved: never rename them. */
object VolumeLooks {
    private val SPEAKER = EffectParam.toggle("speaker", "Speaker in the middle", true, ParamGroup.LOOK)

    private fun MatrixCanvas.speaker(v: EffectValues, scale: Double = 0.95, cx: Double = center) {
        if (v.flag(SPEAKER.key)) Centrepieces.draw(this, Centre.SPEAKER, null, cx, center, scale, 0.0, 230)
    }

    val ring = VolumeLook("ring", "Ring", "The edge fills clockwise from the top, a speaker in the middle", listOf(SPEAKER), small = VolumeLooksSmall::ring) { level, _, v, dim ->
        arc(center - 1.4, level, 255, dim, 2.0)
        speaker(v)
    }

    val dial = VolumeLook(
        "dial", "Dial", "A gauge round the edge with an open bottom, and the level in numbers",
        listOf(EffectParam.toggle("number", "Number", true, ParamGroup.LOOK)),
        small = VolumeLooksSmall::dial,
    ) { level, _, v, dim ->
        // The gauge runs from 7:30 clockwise over the top to 4:30, leaving the bottom quarter open.
        for (y in 0 until size) for (x in 0 until size) {
            val cover = ringCoverage(x, y, center - 1.4, 2.0)
            if (cover <= 0) continue
            val g = ((turnsAt(x, y) - 0.625 + 1) % 1) / 0.75
            if (g > 1) continue
            light(x, y, ((if (g <= level) 255 else dim) * cover).roundToInt())
        }
        if (v.flag("number")) BigDigits.draw(this, (level * 100).roundToInt().toString(), (center - 3).toInt())
    }

    val steps = VolumeLook("steps", "Steps", "A staircase of bars, rising left to right as it gets louder", small = VolumeLooksSmall::steps) { level, _, _, dim ->
        val bars = 7
        val bottom = (center + 7).toInt()
        for (i in 0 until bars) {
            val x = (center - 9).toInt() + i * 3
            val h = 3 + i * 2
            // The bar the level is in fills from the bottom, so every lit LED is fully lit.
            val lit = ((level * bars - i).coerceIn(0.0, 1.0) * h).roundToInt()
            rect(x, bottom - h + 1, 2, h - lit, dim)
            rect(x, bottom - lit + 1, 2, lit, 255)
        }
    }

    val fill = VolumeLook("fill", "Fill", "The circle fills like a glass, its surface gently rippling", moves = true, small = VolumeLooksSmall::fill) { level, t, _, dim ->
        val surfaceAt = { x: Int -> size - 0.5 - level * size + 0.6 * sin(x * 0.55 + t * 0.005) }
        for (y in 0 until size) for (x in 0 until size) {
            val d = y - surfaceAt(x)
            light(x, y, if (d >= 1) 200 else if (d > -0.5) 255 else dim) // the surface line brightest
        }
    }

    val dots = VolumeLook("dots", "Dots", "Dots in a ring light up one by one", listOf(SPEAKER), small = VolumeLooksSmall::dots) { level, _, v, dim ->
        val n = 16
        val lit = (level * n).roundToInt()
        for (i in 0 until n) {
            val (x, y) = pointAt(center - 2.5, i.toDouble() / n)
            disc(0.9, if (i < lit) 255 else dim, x, y)
        }
        speaker(v, 0.8)
    }

    val waves = VolumeLook("waves", "Waves", "A speaker on the left sends out more sound waves the louder it is", small = VolumeLooksSmall::waves) { level, _, _, dim ->
        val cx = center - 5
        for (x in 0..5) { // the speaker: a box, then its cone
            val h = 2 + (x - 2).coerceAtLeast(0)
            rect(x + 3, center.toInt() - h, 1, 2 * h + 1, 230)
        }
        val radii = listOf(5.0, 8.0, 11.0)
        val reach = level * radii.size
        for (y in 0 until size) for (x in 0 until size) {
            // Only the right-hand side; a wave grows from the middle outward as it fills.
            val off = abs(atan2(y - center, x - cx)) / (PI * 0.3)
            if (off > 1) continue
            radii.forEachIndexed { i, r ->
                if (onHoop(x - cx, y - center, r)) light(x, y, if (off <= (reach - i).coerceIn(0.0, 1.0)) 255 else dim)
            }
        }
    }

    val hourglass = VolumeLook(
        "hourglass", "Hourglass", "Sand piles up in an hourglass as it gets louder, grains glinting as they fall", moves = true, small = VolumeLooksSmall::hourglass,
    ) { level, t, _, dim ->
        hourglass(1 - level, level, t, falling = level in 0.001..0.999, glass = 110, topSand = dim * 3) // the glass is the object, the top sand what is not reached
    }

    val vinyl = VolumeLook(
        "vinyl", "Vinyl", "A spinning record whose grooves light up from the edge as the tonearm moves in", moves = true, small = VolumeLooksSmall::vinyl,
    ) { level, t, _, dim ->
        vinyl(t / 1000.0 * 0.6, level, dim * 2, level, rings = 2)
    }

    val fader = VolumeLook(
        "fader", "Fader", "A mixing-desk fader: the knob slides along its track as it gets louder",
        listOf(EffectParam.choice("direction", "Slides", listOf("Up", "Right"), 0, ParamGroup.LOOK)),
        small = VolumeLooksSmall::fader,
    ) { level, _, v, dim ->
        val across = v["direction"] >= 0.5f
        val from = 4
        val len = 17
        val at = (level * (len - 1)).roundToInt()
        // The track not reached (shading only), the part reached, then the knob.
        fun bar(along: Int, l: Int, w: Int, b: Int) {
            if (l <= 0) return
            if (across) rect(from + along, 12 - w / 2, l, w, b) else rect(12 - w / 2, from + len - along - l, w, l, b)
        }
        bar(at + 1, len - at - 1, 1, dim)
        bar(0, at, 1, 255)
        // The scale: short marks on both sides of the track, so it reads as a fader at any level.
        for (k in 0..4) {
            val along = from + k * (len - 1) / 4
            if (across) { rect(along, 6, 1, 2, 255); rect(along, 17, 1, 2, 255) }
            else { rect(6, from + len - 1 - (along - from), 2, 1, 255); rect(17, from + len - 1 - (along - from), 2, 1, 255) }
        }
        if (across) rect(from + at - 1, 9, 3, 7, 255) else rect(9, from + len - 1 - at - 1, 7, 3, 255)
    }

    val number = VolumeLook(
        "number", "Number", "The volume in big numbers, a bar beneath filling up",
        listOf(EffectParam.toggle("bar", "Bar beneath", true, ParamGroup.LOOK)),
        small = VolumeLooksSmall::number,
    ) { level, _, v, dim ->
        val bar = v.flag("bar")
        val top = (center - BigDigits.HEIGHT / 2.0).roundToInt() - if (bar) 2 else 0
        BigDigits.draw(this, (level * 100).roundToInt().toString(), top)
        if (bar) {
            val w = 15
            val lit = (level * w).roundToInt()
            rect(5, top + BigDigits.HEIGHT + 2, lit, 2, 255)
            rect(5 + lit, top + BigDigits.HEIGHT + 2, w - lit, 2, dim)
        }
    }

    val all: List<VolumeLook> = listOf(ring, dial, steps, fill, dots, waves, hourglass, vinyl, fader, number)

    fun byId(id: String?): VolumeLook? = all.firstOrNull { it.id == id }
}
