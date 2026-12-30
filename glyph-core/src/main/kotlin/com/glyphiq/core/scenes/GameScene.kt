package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.icon
import com.glyphiq.core.ringtone.DT
import com.glyphiq.core.ringtone.FPS
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The shared base of the game toys. Deterministic: the game is simulated in fixed 60 Hz steps
 * ([step]) from scene time, events are applied ([apply]) at their own time, and each round seeds
 * its own generator ([seed], [random]). Keeps the score, the tilt and "BEST" for a new best.
 */
abstract class GameScene : ToyScene() {
    override val frameIntervalMs = 33L
    override val scored = true

    private var steps = 0L
    private val pending = ArrayDeque<GlyphEvent>()
    private var rng = 1L

    /** Rounds started since [reset]. */
    protected var rounds = 0
    protected var score = 0
    private var newBest = false

    /** The last tilt: [tx] absolute, [ty] flipped by the "Up is" option. */
    protected var tx = 0.0
    protected var ty = 0.0

    /** The events the game reacts to; others are not queued. */
    protected open fun wants(event: GlyphEvent) = event is GlyphEvent.Tilt || event is GlyphEvent.LongPress

    final override fun onEvent(event: GlyphEvent) {
        if (wants(event)) pending += event
    }

    override fun reset() {
        steps = 0
        pending.clear()
        tx = 0.0
        ty = 0.0
        rounds = 0
        newRound()
    }

    protected abstract fun newRound()

    /** Applies an event the game [wants]: by default a tilt steers and a long press starts a new round. */
    protected open fun apply(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Tilt -> tilt(event)
            is GlyphEvent.LongPress -> newRound()
            else -> Unit
        }
    }

    /** One [DT] step of the game. */
    protected abstract fun step()

    protected fun tilt(event: GlyphEvent.Tilt) {
        tx = event.x.toDouble()
        ty = event.y.toDouble() * if (option("updown") == 1) -1 else 1
    }

    protected fun seed(value: Long) {
        rng = value
    }

    protected fun random(): Double {
        rng = rng * 6364136223846793005L + 1442695040888963407L
        return ((rng ushr 33) and 0x7FFFFFFF).toDouble() / 0x7FFFFFFF
    }

    /** Runs every step due by [timeMs], applying each event before the first step at or after it. */
    final override fun update(timeMs: Long) {
        while ((steps + 1) * 1000 / FPS <= timeMs) {
            val now = steps * 1000 / FPS
            while (pending.isNotEmpty() && pending.first().timeMs <= now) apply(pending.removeFirst())
            step()
            steps++
        }
    }

    /** Ends the round: raises [best] and remembers whether this was a new best. */
    protected fun endRound() {
        newBest = score > best
        best = max(best, score)
    }

    /** The score at [scoreY], with "BEST" blinking at [bestY] after a new best ([seconds] since the end). */
    protected fun drawResult(canvas: MatrixCanvas, seconds: Double, scoreY: Int = 10, bestY: Int = 4) {
        canvas.textCentered(score.toString(), y = scoreY, brightness = 255)
        if (newBest && (seconds * 3).toInt() % 2 == 0) canvas.textCentered("BEST", y = bestY, brightness = 160)
    }

    /** The result on a small matrix, alone on it: big digits, or a new best under its crown ([seconds] since it came up). */
    protected fun drawSmallResult(canvas: MatrixCanvas, seconds: Double) {
        if (newBest) drawCrowned(canvas, score, seconds, blink = true) else {
            val text = score.toString()
            val v = appear(seconds)
            if (BigDigits.width(text) <= canvas.size - 2) BigDigits.draw(canvas, text, 3, v) else canvas.textCentered(text, 4, v)
        }
    }

    /** The best score on a small matrix: the number under a crown. */
    protected fun drawCrowned(canvas: MatrixCanvas, value: Int, seconds: Double, blink: Boolean = false) {
        val v = appear(seconds)
        if (!blink || seconds * 2 % 1 < 0.7) canvas.icon(CROWN, cy = 3, brightness = v)
        canvas.textCentered(value.toString(), 7, v)
    }

    /** Progress on a small matrix: up to five dim LEDs along its bottom row, [n] of them lit. */
    protected fun drawSmallProgress(canvas: MatrixCanvas, n: Int) {
        for (i in 0 until min(5, n)) canvas.light(4 + i, canvas.size - 1, SMALL_MID)
    }

    /** Full brightness, reached gently so a whole screen of digits doesn't flash. */
    private fun appear(seconds: Double) = (255 * (seconds / 0.25).coerceIn(0.0, 1.0)).roundToInt()

    companion object {
        /** The one level besides full on a small matrix: the ground, a sight, sparks. */
        internal const val SMALL_MID = 100

        /** The marks running along a small matrix's ground. */
        internal const val SMALL_MARK = 190

        /** A small matrix's background level, well under anything in play: the wall, lives left. */
        internal const val SMALL_DIM = 55

        private val CROWN = listOf("#..#..#", "#.###.#", "#######", "#######")

        internal val PACE = ToyOption("pace", "Pace", listOf("Relaxed", "Normal", "Fast"), default = 1)

        internal fun upIs(what: String) = ToyOption("updown", "Up is", listOf("Top away", "Top toward you"), summary = "Which way you tip the phone's top edge to $what")
    }
}
