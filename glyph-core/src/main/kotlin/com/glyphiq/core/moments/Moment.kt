package com.glyphiq.core.moments

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Transition
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.render.transition
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.MatrixScene
import com.glyphiq.core.scene.NEVER
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scenes.NameLayouts
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a moment light is for: a call (rings until it ends) or a notification (plays a few seconds). */
enum class MomentKind { CALL, NOTIFICATION }

/**
 * Who or what a moment light shows: [first] (a name, a sender, or the app) and an optional
 * [second] (a surname, or the app below a sender), the app's [icon] (size x size, 0..255, may be
 * null) and the reading direction.
 */
class Moment(
    val kind: MomentKind,
    val first: String,
    val second: String = "",
    val icon: IntArray? = null,
    val rtl: Boolean = false,
    /** Whether [second] is part of the name (a surname gives an initial); an app's name isn't. */
    val secondIsName: Boolean = kind == MomentKind.CALL,
    /** The centrepiece Auto stands for, for a phone event (null = by [kind]). */
    val emblem: Centre? = null,
    /** The battery level (0..100) a battery light shows; null for other moments. */
    val level: Int? = null,
)

/** The sections of the looks' picker, in order. */
enum class MomentSection(val label: String) {
    // A light's own looks, listed first on its page (each light shows only its own).
    CHARGING("Plugging in"),
    LOW("Low battery"),
    CHARGED("Charged"),
    UNLOCK("Unlock"),
    LOCK("Lock"),
    SHAKE("Shake"),
    TORCH("Torch"),
    ALARM("Alarm and timer"),
    IN_CALL("In a call"),

    // The looks every light can use.
    NAMES("Names"),
    CENTRE("Centrepiece"),
    EDGES("Rings and edges"),
    PLAYFUL("Playful"),

    /** The light effects library ([EffectLooks]): listed under their own categories. */
    LIBRARY("More light effects"),
}

/**
 * A look for the moment lights, shared by Call lights and Notification lights: one list, one
 * picker, one settings card. Every look has its own settings (Shape, Text, Look, Timing) and the
 * shared ones: Brightness and, for looks with a centrepiece, what it is and how it moves (Look);
 * Speed, and for notifications how many times it plays (Timing). Looks that show text ([named])
 * also get "Second line".
 *
 * A look draws as a pure function of time, so a call can loop it for as long as it rings and a
 * notification plays [passMs] of it a few times.
 */
abstract class MomentLook(
    override val id: String,
    override val title: String,
    override val description: String,
    val group: MomentSection,
    own: List<EffectParam>,
    /** Shows the name (and so the name settings). */
    val named: Boolean = false,
    /** Has a centrepiece (and so its settings). */
    val hasCentre: Boolean = true,
    defaultCentre: Centre = Centre.AUTO,
    /** Settings that replace the shared layout below (a library effect brings its own). */
    custom: List<EffectParam>? = null,
) : Tunable {
    override val defaultText: String? = null
    override val section: String get() = group.label

    override val params: List<EffectParam> = custom ?: own.filter { it.group == ParamGroup.SHAPE } +
        (if (named) own.filter { it.group == ParamGroup.TEXT } + SECOND_LINE else emptyList()) +
        BRIGHTNESS + CONTRAST + (if (hasCentre) listOf(centreParam(defaultCentre), MOTION) else emptyList()) +
        own.filter { it.group == ParamGroup.LOOK } +
        SPEED + PLAYS + own.filter { it.group == ParamGroup.TIMING } + TRANSITIONS

    init {
        require(params.map { it.key }.toSet().size == params.size) { "$id has two settings with the same key" }
    }

    /** How long one pass takes at speed 1: a notification plays it "Plays" times. */
    abstract fun passMs(m: MomentFrame): Long

    /** Draws the look at [t] (already sped up), full brightness; the scene applies Brightness and fades. */
    abstract fun draw(canvas: MatrixCanvas, t: Long, m: MomentFrame)

    /** Draws the look's own version for a small matrix (13×13); false = it has none (then [draw]). */
    open fun drawSmall(canvas: MatrixCanvas, t: Long, m: MomentFrame): Boolean = false

    /**
     * Drawn in the Phone (3)'s LED units and fitted to a smaller matrix ([MatrixCanvas.drawnAtDesignSize]).
     * Looks with text lay it out for the matrix they're on instead.
     */
    open val drawnAtDesignSize: Boolean get() = !named

    /** How fast the look's time runs (Speed). */
    open fun speed(values: EffectValues): Double = values[SPEED.key].toDouble()

    /** Finishes a drawn frame before In and out: by default its Contrast ([BaseSettings.sharpen]); returns the brightness to apply. */
    open fun finishFrame(canvas: MatrixCanvas, values: EffectValues): Double {
        BaseSettings.sharpen(canvas, values[CONTRAST.key])
        return values[BRIGHTNESS.key].toDouble()
    }

    /** Settings saved before the 0..100 % Contrast: its old crisp amount carried over. */
    override fun migrate(stored: Map<String, Float>) = BaseSettings.migrate(stored, BaseSettings.Sharpen.CRISP)

    companion object {
        val BRIGHTNESS = BaseSettings.BRIGHTNESS

        /** 100% (the default): every lit LED equally bright, the rest dark ([MatrixCanvas.crisp]); 50 % as drawn, lower softer. */
        val CONTRAST = BaseSettings.contrast(1f)

        /** Finishes a look's frame drawn on [canvas]: its contrast, then [brightness] (a fade included). */
        fun finish(canvas: MatrixCanvas, values: EffectValues, brightness: Double) {
            BaseSettings.sharpen(canvas, values[CONTRAST.key])
            canvas.scale(values[BRIGHTNESS.key] * brightness)
        }
        /** How the centrepiece moves: only while there is one. */
        val MOTION = EffectParam.choice("motion", "Centrepiece moves", listOf("Auto", "Still", "Rock", "Pulse", "Bounce"), group = ParamGroup.LOOK)
            .needingNot("centre", Centre.picks.indexOf(Centre.NONE).toFloat())
        val SPEED = BaseSettings.SPEED
        val PLAYS = EffectParam("plays", "Plays", 1f, 5f, 1f, 1f, group = ParamGroup.TIMING, unit = "×")

        /** In and out: a soft fade by default, as moment lights always had. */
        val TRANSITIONS = Transitions.params(Transition.FADE, 0.15f, Transition.FADE, 0.4f)
        val SECOND_LINE = EffectParam.toggle("second", "Second line (surname or app)", true, ParamGroup.TEXT)

        fun centreParam(default: Centre) =
            EffectParam.choice("centre", "Centrepiece", Centre.picks.map { it.label }, default.ordinal, ParamGroup.LOOK)

        /** Settings only notifications use (a call rings as long as it rings). */
        val NOTIFICATION_ONLY = setOf(PLAYS.key)
    }
}

/**
 * What a look draws with, for one moment: the chosen [values], the [moment], the [names] laid
 * out for it, the centrepiece as an [emblem] (null for none), and the rhythm: [pulse] is the
 * call's double ring or a notification's double tap, 0..1.
 */
class MomentFrame internal constructor(
    val look: MomentLook,
    val values: EffectValues,
    val moment: Moment,
    /** The width of the matrix it plays on. */
    val size: Int = MatrixCanvas.DESIGN_SIZE,
) {
    val call get() = moment.kind == MomentKind.CALL

    /** A setting's value, or [default] if this look doesn't have it. */
    fun num(key: String, default: Float = 0f): Float = if (look.params.any { it.key == key }) values[key] else default
    fun flag(key: String, default: Boolean = false): Boolean = num(key, if (default) 1f else 0f) >= 0.5f

    /** [brightness] for a part only shading shows (a track, unlit dots): none at full contrast. */
    fun shade(brightness: Int): Int = (brightness * (1 - BaseSettings.crispness(num(MomentLook.CONTRAST.key, BaseSettings.AS_DRAWN)))).roundToInt()

    val names = NameLayouts(
        moment.first,
        if (flag(MomentLook.SECOND_LINE.key, true)) moment.second else "",
        glide = flag("glide"),
        rtl = moment.rtl,
        secondIsName = moment.secondIsName,
        matrixSize = size,
    )

    /** The centrepiece shape after Auto and a missing icon are resolved; null = none. */
    val centre: Centre? = run {
        if (!look.hasCentre) return@run null
        val chosen = Centre.picks[num("centre", Centre.AUTO.ordinal.toFloat()).toInt().coerceIn(0, Centre.picks.size - 1)]
        val fallback = moment.emblem ?: if (call) Centre.RECEIVER else Centre.BUBBLE
        when {
            chosen == Centre.NONE -> null
            chosen == Centre.AUTO -> if (moment.emblem == null && !call && moment.icon != null) Centre.ICON else fallback
            chosen == Centre.ICON && moment.icon == null -> fallback
            else -> chosen
        }
    }

    private val motion = num(MomentLook.MOTION.key).toInt().let { if (it == 0) (if (call) ROCK else PULSE) else it }

    /** The time the look is drawing (set by the scene before each frame), for the centrepiece's motion. */
    internal var t = 0L

    /** What a look that draws step by step keeps between frames of one scene (a library effect's player). */
    internal var state: Any? = null

    /** 0..1: the call's double ring (two bursts, then a pause), or a notification's double tap, at [t]. */
    fun pulse(t: Long = this.t): Double = if (call) {
        val p = (t % 2000).toDouble()
        fun burst(from: Double, to: Double) = (minOf(p - from, to - p) / 70.0).coerceIn(0.0, 1.0)
        max(burst(0.0, 420.0), burst(620.0, 1040.0))
    } else {
        val p = t % 2600
        fun tap(from: Long, to: Long) = if (p in from..to) sin(PI * (p - from) / (to - from)) else 0.0
        max(tap(100, 500), tap(600, 1000))
    }

    /** The centrepiece, moving as chosen with the [pulse]; null when there is none. */
    val emblem: NameLayouts.Emblem? = centre?.let { shape ->
        NameLayouts.Emblem { canvas, cx, cy, scale, brightness ->
            val p = pulse()
            var angle = 0.0
            var k = 1.0
            var dy = 0.0
            when (motion) {
                ROCK -> angle = p * ROCK_ANGLE * sin(2 * PI * t / 260.0)
                PULSE -> k = 1 + 0.14 * p
                BOUNCE -> dy = -2.2 * scale * p
            }
            Centrepieces.draw(canvas, shape, moment.icon, cx, cy + dy, scale * k, angle, brightness)
        }
    }

    companion object {
        const val TEXT = 240
        const val EMBLEM = 240
        private const val ROCK = 2
        private const val PULSE = 3
        private const val BOUNCE = 4
        private const val ROCK_ANGLE = 18 * PI / 180
    }
}

/**
 * A moment light playing [look] with [values] for [moment]. A call plays until a
 * [GlyphEvent.End] (answered, declined or missed), then fades out (at most [MAX_MS], unless it is [lasting]); a
 * notification plays the look's pass "Plays" times, fading in and out.
 */
class MomentScene(
    val look: MomentLook,
    val values: EffectValues,
    val moment: Moment,
    /** The matrix it will play on: its size sets the name layouts and so how long a pass takes. */
    surface: MatrixSurface = MatrixSurface(MatrixCanvas.DESIGN_SIZE),
    /** Stays until its [GlyphEvent.End], however long that takes (the torch, being on a call). */
    private val lasting: Boolean = false,
) : MatrixScene(), OneShotScene {
    override val id = if (moment.kind == MomentKind.CALL) "call" else "notify"
    override val title = if (moment.kind == MomentKind.CALL) "Call" else "Notification"
    override val frameIntervalMs = 33L

    private val frame = MomentFrame(look, values, moment, surface.size)
    private val speed = look.speed(values)
    private var endAt = NEVER

    private val ends = Transitions.Spec(values, MomentLook.TRANSITIONS)

    private val playMs: Long = (look.passMs(frame) * values[MomentLook.PLAYS.key] / speed).toLong().coerceIn(MIN_MS, MAX_NOTIFY_MS)
        .coerceAtLeast(ends.inMs + ends.outMs + 200)

    override val durationMs: Long
        get() = when {
            moment.kind == MomentKind.NOTIFICATION -> playMs
            endAt == NEVER -> if (lasting) Long.MAX_VALUE else MAX_MS
            else -> endAt + ends.outMs
        }

    override fun reset() {
        endAt = NEVER
    }

    override fun onEvent(event: GlyphEvent) {
        if (moment.kind == MomentKind.CALL && event is GlyphEvent.End && endAt == NEVER) endAt = event.timeMs
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val t = timeMs.coerceIn(0, durationMs)
        val lt = (t * speed).toLong()
        frame.t = lt
        if (canvas.surface.compact && look.drawSmall(canvas, lt, frame)) {
            // Its own version for a small matrix.
        } else if (look.drawnAtDesignSize) canvas.drawnAtDesignSize { look.draw(it, lt, frame) } else look.draw(canvas, lt, frame)
        val gain = look.finishFrame(canvas, values)
        val ending = durationMs <= MAX_MS || endAt != NEVER
        canvas.transition(ends, t, if (ending) durationMs - t else null, gain)
    }

    companion object {
        const val MAX_MS = 90_000L
        private const val MIN_MS = 1500L
        private const val MAX_NOTIFY_MS = 30_000L
    }
}
