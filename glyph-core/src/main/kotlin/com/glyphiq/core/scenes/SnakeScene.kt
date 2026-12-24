package com.glyphiq.core.scenes

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.ringtone.DT
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tilt Snake: a snake crawls round the round matrix; tilt the phone to turn it (left, right, up,
 * down as seen on the matrix, [GlyphEvent.Tilt]). Each fruit eaten scores a point, makes it longer
 * and a little faster. Leaving one side brings it back in on the other; only biting itself ends the
 * round: it shows the score (and "BEST" for a new best), then waits for the phone to be held level and tilted again. [GlyphEvent.LongPress] starts over.
 *
 * The field is every LED, with no wall. On a small matrix it starts shorter, slower and grows less.
 */
class SnakeScene : GameScene() {
    override val id = "snake"
    override val title = "Tilt Snake"
    override val iconAtMs = 600L // waiting: the snake and a fruit
    override val iconPresses = emptyList<Long>()
    override val toyOptions = listOf(
        PACE,
        ToyOption("steer", "Steering", listOf("Gentle", "Normal", "Sharp"), default = 1, summary = "How far you tilt to turn"),
        upIs("go up"),
    )

    private enum class Mode { READY, PLAY, OVER }

    private enum class Dir(val dx: Int, val dy: Int) { RIGHT(1, 0), LEFT(-1, 0), UP(0, -1), DOWN(0, 1) }

    private var mode = Mode.READY
    private val body = ArrayDeque<Int>() // cells (y * size + x), head first
    private var dir = Dir.RIGHT
    private var next: Dir? = null // the turn taken at the next move
    private var grow = 0
    private var fruit = -1
    private var eatenAt = -10.0 // clock when the last fruit was eaten (its burst)
    private var eatenCell = -1
    private var moveDue = 0.0
    private var clock = 0.0 // seconds in this mode
    private var armed = false // held level once since the round was set up
    private var matrix = DeviceProfiles.default.surface as MatrixSurface
    private val size get() = matrix.size

    // For tests.
    internal val head: Pair<Int, Int> get() = body.first().let { it % size to it / size }
    internal val fruitAt: Pair<Int, Int>? get() = if (fruit < 0) null else fruit % size to fruit / size
    internal val points: Int get() = score
    internal val heading: Pair<Int, Int> get() = (next ?: dir).let { it.dx to it.dy }
    internal fun free(x: Int, y: Int): Boolean = matrix.isLed(x, y) && y * size + x !in body
    internal val playing: Boolean get() = mode == Mode.PLAY
    internal val over: Boolean get() = mode == Mode.OVER

    init {
        newRound()
    }

    override fun newRound() {
        mode = Mode.READY
        clock = 0.0
        score = 0
        armed = false
        grow = 0
        next = null
        dir = Dir.RIGHT
        eatenAt = -10.0
        seed(0x5DEECE66DL xor (rounds * -0x61c8864680b583ebL))
        rounds++
        body.clear()
        val c = size / 2
        for (i in 0 until if (matrix.compact) SMALL_LENGTH else START_LENGTH) body.addLast(c * size + c - 1 - i + 1) // head at the centre, body to the left
        placeFruit()
    }

    private fun placeFruit() {
        val free = (0 until size * size).filter { free(it % size, it / size) }
        // Clear of the snake, so it reads as a dot of its own, while there is room for that.
        val spots = free.filter { cell -> body.none { abs(it % size - cell % size) <= 1 && abs(it / size - cell / size) <= 1 } }.ifEmpty { free }
        fruit = if (spots.isEmpty()) -1 else spots[(random() * spots.size).toInt().coerceAtMost(spots.size - 1)]
    }

    /** The direction the tilt points to, if it is tipped far enough. */
    private fun wanted(): Dir? {
        val need = THRESHOLD[option("steer")]
        if (max(abs(tx), abs(ty)) < need) return null
        return if (abs(tx) >= abs(ty)) (if (tx > 0) Dir.RIGHT else Dir.LEFT) else (if (ty > 0) Dir.DOWN else Dir.UP)
    }

    private fun opposite(a: Dir, b: Dir) = a.dx == -b.dx && a.dy == -b.dy

    override fun step() {
        clock += DT
        val want = wanted()
        when (mode) {
            Mode.READY -> if (want == null) {
                armed = true
            } else if (armed && clock > READY_S) {
                // The first tilt sets off; backwards turns the snake round.
                if (opposite(want, dir)) body.reverse()
                dir = want
                mode = Mode.PLAY
                clock = 0.0
                moveDue = 0.0
            }
            Mode.OVER -> if (clock > OVER_S) newRound()
            Mode.PLAY -> {
                if (want != null && want != dir && !opposite(want, dir)) next = want
                moveDue -= DT
                if (moveDue <= 0) {
                    move()
                    moveDue += 1.0 / speed()
                }
            }
        }
    }

    private fun speed() = (if (matrix.compact) min(SMALL_MAX_SPEED, SMALL_START_SPEED + SMALL_SPEED_PER_FRUIT * score) else min(MAX_SPEED, START_SPEED + SPEED_PER_FRUIT * score)) * PACES[option("pace")]

    private fun move() {
        next?.let { dir = it }
        next = null
        val head = body.first()
        var x = head % size + dir.dx
        var y = head / size + dir.dy
        // Off the matrix: come back in on the far side of the same row or column.
        if (!matrix.isLed(x, y)) do {
            x -= dir.dx
            y -= dir.dy
        } while (matrix.isLed(x - dir.dx, y - dir.dy))
        val cell = y * size + x
        // The tail moves away this step unless the snake is growing.
        val tailLeaves = grow == 0
        val hits = body.withIndex().any { (i, c) -> c == cell && !(tailLeaves && i == body.size - 1) }
        if (hits) return crash()
        body.addFirst(cell)
        if (grow > 0) grow-- else body.removeLast()
        if (cell == fruit) {
            score++
            grow += if (matrix.compact) 1 else GROW
            eatenAt = clock
            eatenCell = cell
            placeFruit()
        }
    }

    private fun crash() {
        mode = Mode.OVER
        clock = 0.0
        endRound()
    }

    /** Plays on to [timeMs] on this matrix; another size starts a round of its own. */
    private fun play(canvas: MatrixCanvas, timeMs: Long) {
        if (canvas.surface.size != size) {
            matrix = canvas.surface
            newRound()
        }
        advance(timeMs)
    }

    /** Four sparks where a fruit was eaten. */
    private fun drawSparks(canvas: MatrixCanvas) {
        val since = clock - eatenAt
        if (mode != Mode.PLAY || since !in 0.0..0.3) return
        val d = if (since < 0.12) 1 else 2
        for (sy in listOf(-d, d)) for (sx in listOf(-d, d)) canvas.light(eatenCell % size + sx, eatenCell / size + sy, if (d == 1) 255 else SMALL_MID)
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        play(canvas, timeMs)
        if (mode == Mode.OVER && clock > CRASH_S) {
            drawSmallResult(canvas, clock - CRASH_S)
            return true
        }
        // Waiting: the field and the best score take turns.
        val turn = clock % 4.5
        if (mode == Mode.READY && best > 0 && turn > 3) {
            drawCrowned(canvas, best, turn - 3)
            return true
        }
        val shown = mode != Mode.OVER || (clock * 8).toInt() % 2 == 0
        if (shown) body.forEachIndexed { i, cell -> canvas.set(cell % size, cell / size, if (i == 0) HEAD else SMALL_BODY) }
        // Waiting: the head blinks.
        if (mode == Mode.READY && clock % 1.0 > 0.7) canvas.set(body.first() % size, body.first() / size, SMALL_BODY)
        if (fruit >= 0) canvas.set(fruit % size, fruit / size, if (clock % 0.6 < 0.4) 255 else SMALL_MID)
        drawSparks(canvas)
        return true
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        play(canvas, timeMs)
        val over = mode == Mode.OVER
        // After a crash the snake blinks three times, then gives way to the score.
        val snakeShown = when (mode) {
            Mode.OVER -> clock < 0.9 && (clock * 6.6).toInt() % 2 == 0
            else -> true
        }
        if (snakeShown) {
            val n = body.size
            body.forEachIndexed { i, cell ->
                val v = if (i == 0) HEAD else (BODY_FAR + (BODY_NEAR - BODY_FAR) * (1 - i.toDouble() / n)).roundToInt()
                canvas.light(cell % size, cell / size, v)
            }
        }
        // Waiting: the head breathes.
        if (mode == Mode.READY) {
            val head = body.first()
            val k = 0.5 + 0.5 * sin(clock * 2 * PI / 1.2)
            canvas.set(head % size, head / size, (HEAD * (0.45 + 0.55 * k)).roundToInt())
        }
        if (fruit >= 0 && !(over && clock > 0.9)) {
            val pulse = 0.5 + 0.5 * sin(clock * 2 * PI / 0.8)
            canvas.light(fruit % size, fruit / size, (FRUIT_LOW + (255 - FRUIT_LOW) * pulse).roundToInt())
        }
        drawSparks(canvas)
        when (mode) {
            Mode.OVER -> if (clock > 0.9) drawResult(canvas, clock)
            Mode.READY -> if (best > 0) canvas.textCentered(best.toString(), y = 4, brightness = 60)
            Mode.PLAY -> Unit
        }
    }

    companion object {
        private const val START_LENGTH = 4
        private const val GROW = 2
        private const val READY_S = 0.4
        private const val OVER_S = 3.0
        private const val START_SPEED = 4.5 // cells per second
        private const val SPEED_PER_FRUIT = 0.18
        private const val MAX_SPEED = 10.0
        private val PACES = doubleArrayOf(0.75, 1.0, 1.3)
        private val THRESHOLD = doubleArrayOf(0.34, 0.26, 0.18) // sine of the tilt: about 20°, 15°, 10°
        private const val HEAD = 255
        private const val BODY_NEAR = 170
        private const val BODY_FAR = 60
        private const val FRUIT_LOW = 110

        // Small matrix: twelve moves across, so about a third slower.
        private const val SMALL_LENGTH = 3
        private const val SMALL_START_SPEED = 3.0
        private const val SMALL_SPEED_PER_FRUIT = 0.12
        private const val SMALL_MAX_SPEED = 6.5
        private const val SMALL_BODY = 150
        private const val CRASH_S = 0.8 // the crash blinks this long, then the score
    }
}
