package com.glyphiq.core.events

import com.glyphiq.core.events.VolumeLook.Companion.has
import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.Centrepieces
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.Reading
import com.glyphiq.core.progress.Sign
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.halo
import com.glyphiq.core.render.haloDots
import com.glyphiq.core.render.hourglass
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.onHoop
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.vinyl
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scenes.Bits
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
    private val own: List<EffectParam> = emptyList(),
    /** Parts move on their own (a ripple, a spin): it gets Speed. */
    val moves: Boolean = false,
    /** Its version for a small matrix (13×13), in that matrix's own LEDs; null = [paint] fitted down. */
    private val small: (MatrixCanvas.(level: Double, timeMs: Long, v: EffectValues, dim: Int) -> Unit)? = null,
    override val section: String = "Volume",
    /** A [halo] round it shows the level, drawn after Contrast so its edge stays smooth. */
    private val halo: Halo? = null,
    private val paint: MatrixCanvas.(level: Double, timeMs: Long, v: EffectValues, dim: Int) -> Unit,
) : Tunable {
    override val defaultText: String? = null
    override val params = own + MomentLook.BRIGHTNESS + MomentLook.CONTRAST +
        (if (moves) listOf(BaseSettings.SPEED) else emptyList()) + (if (section == PROGRESS) listOf(TIMERS) + EndLight.PARAMS else emptyList()) + MomentLook.TRANSITIONS

    /** This gauge as a progress look ([ProgressLooks]): the app's icon instead of the speaker. */
    internal fun forProgress(description: String) =
        VolumeLook(id, title, description, own.map { if (it.key == SPEAKER.key) MIDDLE else it }, moves, small, PROGRESS, halo, paint)

    /** How a level goes round the edge: a closed ring, a gauge open at the bottom, or dots. */
    enum class Halo { ROUND, OPEN, DOTS }

    /** Its edge has soft sides at every contrast, on the 25×25. */
    internal val smooth get() = halo != null

    /** What a progress look can show besides the level; [sign] is the app's icon in this matrix's LEDs. */
    internal class Now(val left: Reading.Left? = null, val distance: Distance? = null, val sign: List<String>? = null)

    /** Digital leaves out what is switched off: the next thing it has takes its place. */
    internal fun shows(what: EffectParam, v: EffectValues) = (v.getOrNull(what.key) ?: 1f) >= 0.5f

    /** The gauge at [level]: a timer ([left] to the second) can run down instead. */
    private fun gauge(level: Double, left: Reading.Left?, v: EffectValues) =
        level.coerceIn(0.0, 1.0).let { if (left?.exact == true && v.getOrNull(TIMERS.key) == 1f) 1 - it else it }

    /** The part of the halo not yet reached: progress shows the whole circle, faintly at full contrast. */
    private fun track(dim: Int) = if (section == PROGRESS) HALO_TRACK + dim else dim

    private fun dimAt(v: EffectValues) = (TRACK * (1 - BaseSettings.crispness(v[MomentLook.CONTRAST.key]))).roundToInt()

    /** The end of [of], [t] ms in. */
    internal fun drawEnd(canvas: MatrixCanvas, of: Ended, t: Long, level: Double, left: Reading.Left?, v: EffectValues) {
        EndLight.draw(canvas, EndLight.ending(of, v), of, t, EndLight.ms(of, v), gauge(level, left, v), track(dimAt(v)))
        canvas.scale(v[MomentLook.BRIGHTNESS.key].toDouble())
    }

    internal fun draw(canvas: MatrixCanvas, level: Double, timeMs: Long, v: EffectValues, now: Now = Now()) {
        val dim = dimAt(v)
        val compact = canvas.surface.compact
        val t = (timeMs * (v.getOrNull(BaseSettings.SPEED.key) ?: 1f)).toLong()
        val shown = gauge(level, now.left, v)
        var edge = halo.takeIf { shows(HALO, v) }
        when {
            this === ProgressLooks.digital -> {
                val left = now.left.takeIf { shows(TIME, v) }
                if (now.distance == null && left == null && !shows(PERCENT, v)) now.sign?.let { canvas.icon(it) }
                else if (!compact) DigitalLook.big(canvas, shown, left, now.distance, now.sign)
                else if (!DigitalLook.small(canvas, shown, left, now.distance, now.sign)) edge = null
            }
            // A download on a small matrix: the arrow itself fills, as big as it goes, in place of a ring round a tiny one.
            compact && this === ProgressLooks.ring && now.sign == Sign.DOWNLOAD.small && v.getOrNull(MIDDLE.key)?.roundToInt() == 1 -> {
                edge = null
                VolumeLooksSmall.download(canvas, shown, dim)
            }
            small != null && compact -> canvas.small(shown, t, v, dim)
            else -> canvas.drawnAtDesignSize { it.paint(shown, t, v, dim) }
        }
        when (v.getOrNull(MIDDLE.key)?.roundToInt()) {
            1 -> if (edge != null || !compact || this !== ProgressLooks.ring) now.sign?.let { canvas.icon(it) }
            2 -> if (compact) DigitalLook.small(canvas, shown, null, null, null) else DigitalLook.big(canvas, shown, null, null, null)
        }
        BaseSettings.sharpen(canvas, v[MomentLook.CONTRAST.key])
        when (edge) {
            null -> Unit
            Halo.DOTS -> if (!compact) canvas.haloDots(shown, track(dim))
            else -> canvas.halo(shown, track(dim), open = edge == Halo.OPEN)
        }
        canvas.scale(v[MomentLook.BRIGHTNESS.key].toDouble())
    }

    /** Settings saved before the 0..100 % Contrast: its old crisp amount carried over. */
    override fun migrate(stored: Map<String, Float>) = BaseSettings.migrate(stored, BaseSettings.Sharpen.CRISP)

    internal companion object {
        /** The part not yet reached, at no contrast. */
        private const val TRACK = 28
        private const val HALO_TRACK = 30
        const val PROGRESS = "Progress"
        val SPEAKER = EffectParam.toggle("speaker", "Speaker in the middle", true, ParamGroup.LOOK)
        /** Was a switch for the icon: its 0 and 1 are saved. */
        val MIDDLE = EffectParam.choice("icon", "In the middle", listOf("Nothing", "App icon", "Percentage"), 1, ParamGroup.LOOK)
        val TURN = EffectParam.toggle("show_turn", "Next turn", true, ParamGroup.LOOK).copy(summary = "Directions: the arrow and how far it is")
        val TIME = EffectParam.toggle("show_time", "Time left", true, ParamGroup.LOOK).copy(summary = "Timers and arrivals; off shows the percentage")
        val PERCENT = EffectParam.toggle("show_percent", "Percentage", true, ParamGroup.LOOK).copy(summary = "Downloads and the like; off shows the app's icon")
        val HALO = EffectParam.toggle("halo", "Halo", true, ParamGroup.LOOK).copy(summary = "The circle round it that fills up")
        val TIMERS = EffectParam.choice("timers", "Timers", listOf("Fill up", "Run down"))
        /** Cut out of a gauge that covers the middle. */
        val NUMBER = EffectParam.toggle("number", "Number", false, ParamGroup.LOOK)

        /** The look has [switch], and it is on. */
        fun EffectValues.has(switch: EffectParam) = (getOrNull(switch.key) ?: 0f) >= 0.5f
    }
}

/** The volume looks, Glyphiq's own. Ids are saved: never rename them. */
object VolumeLooks {
    private fun MatrixCanvas.speaker(v: EffectValues, scale: Double = 0.95, cx: Double = center) {
        if (v.has(VolumeLook.SPEAKER)) Centrepieces.draw(this, Centre.SPEAKER, null, cx, center, scale, 0.0, 230)
    }

    val ring = VolumeLook("ring", "Ring", "The edge fills clockwise from the top, a speaker in the middle", listOf(VolumeLook.SPEAKER), small = VolumeLooksSmall::ring, halo = VolumeLook.Halo.ROUND) { _, _, v, _ ->
        speaker(v)
    }

    val dial = VolumeLook(
        "dial", "Dial", "A gauge round the edge with an open bottom, and the level in numbers",
        listOf(EffectParam.toggle("number", "Number", true, ParamGroup.LOOK)),
        small = VolumeLooksSmall::dial, halo = VolumeLook.Halo.OPEN,
    ) { level, _, v, _ ->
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

    val fill = VolumeLook("fill", "Fill", "The circle fills like a glass, its surface gently rippling", listOf(VolumeLook.NUMBER), moves = true, small = VolumeLooksSmall::fill) { level, t, v, dim ->
        val surfaceAt = { x: Int -> size - 0.5 - level * size + 0.6 * sin(x * 0.55 + t * 0.005) }
        for (y in 0 until size) for (x in 0 until size) {
            val d = y - surfaceAt(x)
            light(x, y, if (d >= 1) 200 else if (d > -0.5) 255 else dim) // the surface line brightest
        }
        if (v.flag("number")) Bits.cutOut(this, (level * 100).roundToInt().toString(), (center - 3).toInt(), 255)
    }

    val dots = VolumeLook("dots", "Dots", "Dots in a ring light up one by one", listOf(VolumeLook.SPEAKER), small = VolumeLooksSmall::dots, halo = VolumeLook.Halo.DOTS) { _, _, v, _ ->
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
