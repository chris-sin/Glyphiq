package com.glyphiq.core.scene

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scenes.Bits
import kotlin.math.roundToInt

/**
 * One thing the user can change about a Glyph Toy: a choice among [choices], an on/off switch
 * when [choices] is empty (values 0 and 1), or a slider over [range] in [step]s, shown with
 * [unit]. Values are whole numbers (indexes for choices), so they store as ints. With [needs]
 * (an option's key and value) it only acts, and is only shown, while that option has that value.
 */
class ToyOption(
    val key: String,
    val label: String,
    val choices: List<String> = emptyList(),
    val default: Int = 0,
    val summary: String = "",
    val range: IntRange? = null,
    val step: Int = 1,
    val unit: String = "",
    val needs: Pair<String, Int>? = null,
) {
    val isSlider: Boolean get() = range != null
    val isToggle: Boolean get() = choices.isEmpty() && range == null

    /** The values it can take: a slider's whole range, else the indexes. */
    val valid: IntRange get() = range ?: 0 until if (isToggle) 2 else choices.size

    /** The values worth trying in tests: every choice, or a slider's ends and default. */
    val samples: List<Int> get() = range?.let { listOf(it.first, default, it.last).distinct() } ?: valid.toList()

    /** A percentage slider is shown as 0..1, as every light's percentages are. */
    private val scale: Float get() = if (unit == "%") 100f else 1f

    /**
     * This option as a light's setting, so the same settings card shows it: a choice, a switch or a
     * slider; its [needs] becomes "while that one isn't the other value" (the options it needs have two).
     */
    val param: EffectParam by lazy {
        val base = when {
            isToggle -> EffectParam.toggle(key, label, default == 1)
            isSlider -> EffectParam(key, label, range!!.first / scale, range.last / scale, default / scale, step / scale, unit = unit)
            else -> EffectParam.choice(key, label, choices, default)
        }.copy(summary = summary)
        needs?.let { (k, v) -> base.needingNot(k, (1 - v).toFloat()) } ?: base
    }

    /** A value of [param] as this option stores it, and back. */
    fun fromParam(value: Float): Int = (value * scale).roundToInt().coerceIn(valid)
    fun toParam(value: Int): Float = value / scale

    /** The value as shown: "Ring", "On", "70%". */
    fun format(value: Int): String = when {
        isSlider -> "$value$unit"
        isToggle -> if (value == 1) "On" else "Off"
        else -> choices[value.coerceIn(valid)]
    }

    companion object {
        fun toggle(key: String, label: String, on: Boolean = true, summary: String = "", needs: Pair<String, Int>? = null) =
            ToyOption(key, label, default = if (on) 1 else 0, summary = summary, needs = needs)

        fun slider(key: String, label: String, range: IntRange, default: Int, step: Int = 1, unit: String = "") =
            ToyOption(key, label, default = default, range = range, step = step, unit = unit)
    }
}

/**
 * A Glyph Toy the user can customise. Its [options] (plus a shared Brightness) are listed by the
 * Glyph Toys screen and stored by the app; the scene reads them while drawing, so a change shows
 * at once. Options survive [reset]. A long press cycles [lookKey], if the toy has one.
 */
abstract class ToyScene : MatrixScene(), Tunable {
    override val description = ""
    override val section = ""
    override val defaultText: String? = null

    /** The options as settings, for the shared settings card: the toy's own, then Brightness in Look. */
    override val params: List<EffectParam> by lazy { options.map { it.param } }

    /** The current options as setting values. */
    fun settings(): EffectValues = EffectValues(this, options.associate { it.key to it.toParam(option(it.key)) })

    /** Sets option [key] from a setting value. */
    fun setParam(key: String, value: Float) {
        options.firstOrNull { it.key == key }?.let { setOption(key, it.fromParam(value)) }
    }


    /** The toy's own options, in the order the customiser shows them. */
    protected abstract val toyOptions: List<ToyOption>

    /** Everything the customiser shows: the toy's options, then Brightness. */
    val options: List<ToyOption> by lazy { toyOptions + BRIGHTNESS }

    /** The [options] that act on [matrix]. */
    open fun optionsOn(matrix: MatrixSurface): List<ToyOption> = options

    /** The option a long press of the Glyph Button steps through (null: the long press does something else). */
    open val lookKey: String? = null

    /** A game with a score: the app keeps its [best] across plays. */
    open val scored: Boolean get() = false

    /**
     * The best score so far. The app sets it before play (from its store) and saves it when it
     * rises; the game raises it when a round ends. It survives [reset].
     */
    var best: Int = 0

    private val values = HashMap<String, Int>()

    fun option(key: String): Int {
        val o = options.firstOrNull { it.key == key } ?: return 0
        return (values[key] ?: o.default).coerceIn(o.valid)
    }

    fun setOption(key: String, value: Int) {
        values[key] = value
    }

    protected fun on(key: String): Boolean = option(key) == 1

    /** Steps [lookKey] on, if the toy has one. */
    protected fun nextLook() {
        val key = lookKey ?: return
        setOption(key, (option(key) + 1) % options.first { it.key == key }.valid.count())
    }

    /**
     * True while the toy waits for its first nod since it was opened ([reset]): then the toy and its
     * instructions ([Bits.tiltHint]: TILT / OR / SHAKE, filling the matrix) take turns, [TURN_MS] each.
     * Once the toy has been played it must turn false for good (until [reset]), so the instructions
     * never interrupt a game, a pause or the next round.
     */
    protected open val waitsForFirstNod: Boolean get() = false

    /**
     * Painted in the Phone (3)'s LED positions: on a smaller matrix it is drawn at that size, fitted
     * down, its digits set again sharp, and made crisp (every LED on or off), as faces must be.
     */
    protected open val paintsAtDesignSize: Boolean get() = false

    final override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        update(timeMs)
        if (waitsForFirstNod && timeMs % (2 * TURN_MS) >= TURN_MS) {
            Bits.tiltHint(canvas, 220)
        } else if (canvas.surface.compact && paintCompact(canvas, timeMs)) {
            // Drawn in its own layout for a small matrix.
        } else if (paintsAtDesignSize && canvas.surface.compact) {
            canvas.drawnAtDesignSize { paint(it, timeMs) }
            canvas.crisp(1.0)
        } else {
            paint(canvas, timeMs)
        }
        canvas.scale(option(BRIGHTNESS.key) / 100.0)
    }

    /** Brings the toy up to [timeMs] before anything is drawn, also in the instructions' turn: a nod then ends them at once. */
    protected open fun update(timeMs: Long) = Unit

    protected abstract fun paint(canvas: MatrixCanvas, timeMs: Long)

    /** Paints a layout of its own for a small matrix (13×13); false = it has none (then [paint], fitted when [paintsAtDesignSize]). */
    protected open fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean = false

    companion object {
        /** How long the toy and its instructions each show, in turn, while it waits for the first nod. */
        const val TURN_MS = 2000L

        /** Shared by every toy: 10..100 %. Its key is new; [OLD_BRIGHTNESS] was a Soft/Medium/Full choice. */
        val BRIGHTNESS = ToyOption.slider("brightness_level", "Brightness", 10..100, default = 100, step = 5, unit = "%")

        /** The old Brightness choice's key, and the level each of its choices stands for (Soft, Medium, Full). */
        const val OLD_BRIGHTNESS = "brightness"
        private val OLD_LEVELS = intArrayOf(45, 70, 100)

        /** The Brightness level an old Soft/Medium/Full pick ([index]) stands for. */
        fun oldBrightness(index: Int): Int = OLD_LEVELS[index.coerceIn(0, OLD_LEVELS.size - 1)]
    }
}
