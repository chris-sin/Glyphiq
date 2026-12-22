package com.glyphiq.core.scene

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scenes.Bits

/**
 * One thing the user can change about a Glyph Toy: a choice among [choices], or an on/off
 * switch when [choices] is empty (values 0 and 1). Values are indexes, so they store as ints.
 */
class ToyOption(
    val key: String,
    val label: String,
    val choices: List<String> = emptyList(),
    val default: Int = 0,
    val summary: String = "",
) {
    val isToggle: Boolean get() = choices.isEmpty()
    val count: Int get() = if (isToggle) 2 else choices.size

    companion object {
        fun toggle(key: String, label: String, on: Boolean = true, summary: String = "") =
            ToyOption(key, label, default = if (on) 1 else 0, summary = summary)
    }
}

/**
 * A Glyph Toy the user can customise. Its [options] (plus a shared Brightness) are listed by the
 * Glyph Toys screen and stored by the app; the scene reads them while drawing, so a change shows
 * at once. Options survive [reset]. A long press cycles [lookKey], if the toy has one.
 */
abstract class ToyScene : MatrixScene() {

    /** The toy's own options, in the order the customiser shows them. */
    protected abstract val toyOptions: List<ToyOption>

    /** Everything the customiser shows: the toy's options, then Brightness. */
    val options: List<ToyOption> by lazy { toyOptions + BRIGHTNESS }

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
        return (values[key] ?: o.default).coerceIn(0, o.count - 1)
    }

    fun setOption(key: String, value: Int) {
        values[key] = value
    }

    protected fun on(key: String): Boolean = option(key) == 1

    /** The current values of every option, to store. */
    fun optionValues(): Map<String, Int> = options.associate { it.key to option(it.key) }

    /** Steps [lookKey] on, if the toy has one. */
    protected fun nextLook() {
        val key = lookKey ?: return
        setOption(key, (option(key) + 1) % options.first { it.key == key }.count)
    }

    /**
     * True while the toy waits for its first nod since it was opened ([reset]): then the toy and its
     * instructions ([Bits.tiltHint]: TILT / OR / SHAKE, filling the matrix) take turns, [TURN_MS] each.
     * Once the toy has been played it must turn false for good (until [reset]), so the instructions
     * never interrupt a game, a pause or the next round.
     */
    protected open val waitsForFirstNod: Boolean get() = false

    final override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        if (waitsForFirstNod && timeMs % (2 * TURN_MS) >= TURN_MS) {
            Bits.tiltHint(canvas, 220)
        } else {
            paint(canvas, timeMs)
        }
        canvas.scale(LEVELS[option(BRIGHTNESS.key)])
    }

    protected abstract fun paint(canvas: MatrixCanvas, timeMs: Long)

    companion object {
        /** How long the toy and its instructions each show, in turn, while it waits for the first nod. */
        const val TURN_MS = 2000L

        val BRIGHTNESS = ToyOption("brightness", "Brightness", listOf("Soft", "Medium", "Full"), default = 2)
        private val LEVELS = doubleArrayOf(0.45, 0.7, 1.0)
    }
}
