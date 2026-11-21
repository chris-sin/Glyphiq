package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.ringtone.DT
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Tilt Dodge: a paddle at the bottom follows the phone's sideways tilt ([GlyphEvent.Tilt]) and
 * dodges blocks falling from the top. Each block that falls past scores a point; the blocks fall
 * faster and more often over time. A hit shows the score ("BEST" for a new best), then a new round
 * starts by itself. [GlyphEvent.LongPress] starts a new round at once.
 */
class DodgeScene : GameScene() {
    override val id = "dodge"
    override val title = "Tilt Dodge"
    override val iconAtMs = 5000L // mid-round: blocks falling around the paddle
    override val iconPresses = emptyList<Long>()
    override val toyOptions = listOf(
        PACE,
        ToyOption("steer", "Steering", listOf("Gentle", "Normal", "Sharp"), default = 1, summary = "How far you tilt to reach the edge"),
    )

    private enum class Mode { READY, PLAY, OVER }

    private class Block(val x: Int, val w: Int, var y: Double)

    private var mode = Mode.READY
    private val blocks = ArrayList<Block>()
    private var paddle = 0.0 // centre of the paddle, LEDs from the matrix centre
    private var clock = 0.0 // seconds in this round (or since the crash)
    private var playSeconds = 0.0
    private var untilSpawn = 0.0
    private var size = 25

    init {
        newRound()
    }

    override fun newRound() {
        mode = Mode.READY
        blocks.clear()
        paddle = 0.0
        clock = 0.0
        playSeconds = 0.0
        untilSpawn = 0.0
        score = 0
        seed(0x2545F4914F6CDD1DL xor (rounds * 0x9E3779B97F4A7C15uL.toLong()))
        rounds++
    }

    private val centre get() = (size - 1) / 2.0
    private val row get() = size - 5 // the paddle's row

    /** Half the width of the matrix circle on row [y]. */
    private fun halfWidth(y: Double): Double {
        val r = size / 2.0
        val dy = y - centre
        return if (abs(dy) >= r) 0.0 else sqrt(r * r - dy * dy) - 0.5
    }

    override fun apply(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Tilt -> tilt(event)
            is GlyphEvent.LongPress -> if (mode != Mode.READY || clock > 0.3) newRound()
            else -> Unit
        }
    }

    override fun step() {
        clock += DT
        // The paddle follows the tilt: a third of full tilt (about 20 degrees) reaches the edge.
        val reach = halfWidth(row.toDouble()) - PADDLE_HALF
        val target = (tx.coerceIn(-1.0, 1.0) * GAIN[option("steer")]).coerceIn(-1.0, 1.0) * reach
        paddle += (target - paddle) * min(1.0, DT * PADDLE_RATE)
        when (mode) {
            Mode.READY -> if (clock > READY_S) {
                mode = Mode.PLAY
                clock = 0.0
            }
            Mode.OVER -> if (clock > OVER_S) newRound()
            Mode.PLAY -> play()
        }
    }

    private fun play() {
        playSeconds += DT
        val fall = min(MAX_FALL, START_FALL + FALL_ACCEL * playSeconds) * PACES[option("pace")]
        untilSpawn -= DT
        if (untilSpawn <= 0) {
            val w = if (random() < 0.3 + min(0.3, playSeconds / 120)) 2 else 1
            val half = halfWidth(row.toDouble())
            val x = floor(centre - half + random() * (2 * half - w + 1)).toInt()
            blocks += Block(x, w, -1.0)
            untilSpawn = max(MIN_GAP_S, START_GAP_S - playSeconds * 0.012) * (0.7 + random() * 0.6)
        }
        val left = centre + paddle - PADDLE_HALF
        val right = centre + paddle + PADDLE_HALF
        val iter = blocks.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            val before = b.y
            b.y += fall * DT
            // Crossing the paddle's row while overlapping it = a hit.
            if (before < row + 0.5 && b.y >= row - 0.5 && b.x <= right && b.x + b.w - 1 >= left) {
                mode = Mode.OVER
                clock = 0.0
                endRound()
                return
            }
            if (b.y > row + 1) {
                iter.remove()
                score++
            }
        }
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        size = canvas.surface.size
        advance(timeMs)
        for (b in blocks) {
            val y = b.y.roundToInt()
            for (dx in 0 until b.w) canvas.set(b.x + dx, y, 200)
        }
        val blink = mode == Mode.OVER && (clock * 6).toInt() % 2 == 1
        val ready = mode == Mode.READY && (clock * 4).toInt() % 2 == 1
        if (!blink && !ready) {
            val left = (centre + paddle - PADDLE_HALF).roundToInt()
            for (x in left until left + PADDLE_HALF.toInt() * 2 + 1) canvas.light(x, row, 255)
        }
        when (mode) {
            Mode.OVER -> if (clock > 0.4) drawResult(canvas, clock)
            Mode.READY -> if (best > 0) canvas.textCentered(best.toString(), y = 6, brightness = 70)
            Mode.PLAY -> for (i in 0 until min(9, score / 5)) canvas.light(8 + i, 2, 110) // one dot per 5 points
        }
    }

    companion object {
        private const val PADDLE_HALF = 1.0 // a 3-LED paddle
        private val GAIN = doubleArrayOf(2.2, 3.0, 4.2)
        private val PACES = doubleArrayOf(0.8, 1.0, 1.25)
        private const val PADDLE_RATE = 14.0
        private const val READY_S = 1.5
        private const val OVER_S = 3.0
        private const val START_FALL = 7.0 // rows per second
        private const val MAX_FALL = 18.0
        private const val FALL_ACCEL = 0.18
        private const val START_GAP_S = 0.8
        private const val MIN_GAP_S = 0.28
    }
}
