package com.glyphiq.core.scenes

import com.glyphiq.core.events.EndLight
import com.glyphiq.core.events.Ended
import com.glyphiq.core.events.Ending
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.smooth
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.NEVER
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * A focus timer (Pomodoro): work, then a break that starts by itself (unless turned off). A press
 * (on the phone: a nod) starts or pauses; long press resets to a fresh work round. Time comes from
 * [GlyphEvent.Clock] when the app sends it, so it keeps time while the toy is closed ([save] /
 * [restore]).
 */
class FocusTimerScene : ToyScene() {
    override val id = "focus"
    override val title = "Focus timer"
    override val frameIntervalMs = 80L
    override val toyOptions = listOf(
        ToyOption("focus", "Work", FOCUS_MIN.map { "$it min" }, default = 1),
        ToyOption("break", "Break", BREAK_MIN.map { "$it min" }),
        ToyOption("display", "Look", listOf("Ring", "Dots", "Fill")),
        ToyOption.toggle("label", "Work and rest label"),
        ToyOption("end", "When time's up", listOf("What's next") + ENDINGS.map { it.label }, summary = "Words say TIME'S UP!, What's next says WORK or REST"),
        ToyOption.toggle("auto", "Start breaks by themselves"),
    )

    private var onBreak = false
    private var running = false
    /** While paused: ms left (-1 = a fresh round). While running: the time (see [now]) it ends. */
    private var remaining = -1L
    private var endsAt = 0L
    private var doneAt = NEVER
    private var wall: Long? = null
    private var wallT = 0L
    /** Restored as running: its end is a wall time, so it waits for the first clock event. */
    private var needsWall = false

    private fun total() = (if (onBreak) BREAK_MIN[option("break")] else FOCUS_MIN[option("focus")]) * 60_000L

    /** Ms left while paused (a fresh round = the full length, even if the length was just changed). */
    private fun pausedLeft() = if (remaining < 0) total() else remaining.coerceAtMost(total())

    /** Wall time if the app sends it, else scene time. */
    private fun now(t: Long): Long = wall?.let { it + (t - wallT) } ?: t

    /** Started, paused or reset since the toy was opened (or a saved timer was restored). */
    private var touched = false

    override val waitsForFirstNod get() = !touched && !running

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Clock -> {
                wall = event.wallMs
                wallT = event.timeMs
            }
            is GlyphEvent.Press -> {
                touched = true
                val n = now(event.timeMs)
                if (running) {
                    remaining = (endsAt - n).coerceAtLeast(0)
                    running = false
                } else {
                    endsAt = n + pausedLeft()
                    running = true
                }
            }
            is GlyphEvent.LongPress -> {
                touched = true
                onBreak = false
                running = false
                remaining = -1
            }
            else -> Unit
        }
    }

    override fun reset() {
        onBreak = false
        running = false
        remaining = -1
        doneAt = NEVER
        wall = null
        wallT = 0
        needsWall = false
    }

    /** State to keep while the toy is closed: phase, running, and the end time or ms left. */
    fun save(): String = listOf(if (onBreak) 1 else 0, if (running) 1 else 0, if (running) endsAt else remaining).joinToString(",")

    fun restore(state: String) {
        val p = state.split(",").mapNotNull { it.toLongOrNull() }
        if (p.size != 3) return
        onBreak = p[0] == 1L
        running = p[1] == 1L
        touched = true
        if (running) endsAt = p[2] else remaining = p[2]
        needsWall = running
    }

    /** Moves the timer on to [timeMs] (work ends, a break starts) and gives the ms left. */
    private fun advance(timeMs: Long): Long {
        val knowsTime = wall != null || !needsWall
        val n = now(timeMs)
        var left = if (running && knowsTime) endsAt - n else pausedLeft()
        if (running && knowsTime && left <= 0) {
            // Phase over: celebrate; a break starts by itself (if chosen); after a break, wait for the next nod.
            doneAt = timeMs
            val wasBreak = onBreak
            onBreak = !onBreak
            remaining = -1
            running = !wasBreak && on("auto")
            if (running) endsAt = n + total()
            left = total()
        }
        return left
    }

    /** Minutes left, or seconds in the last minute. */
    private fun digits(left: Long): String {
        val secs = ((left + 999) / 1000).coerceAtLeast(0)
        return if (secs >= 60) ((secs + 59) / 60).toString() else secs.toString()
    }

    /** The picked end of a round, [since] ms in; false = none now, or What's next. */
    private fun ended(canvas: MatrixCanvas, since: Long): Boolean {
        val end = option("end")
        if (end == 0 || since !in 0 until END_MS) return false
        EndLight.draw(canvas, ENDINGS[end - 1], Ended.TIME, since, END_MS)
        return true
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val left = advance(timeMs)
        val since = if (doneAt == NEVER) -1 else timeMs - doneAt
        if (ended(canvas, since)) return
        if (since in 0 until 3000) {
            for (k in 0 until 3) {
                val p = ((since - k * 400) % 1200) / 1200.0
                if (since - k * 400 >= 0) canvas.ring(2 + easeOut(p) * 10, (255 * (1 - p)).roundToInt(), 1.4)
            }
            canvas.textCentered(if (onBreak) "REST" else "WORK", 10, (255 * smooth(since / 400.0)).roundToInt())
            return
        }
        val fraction = left.toDouble() / total()
        val bright = if (running) 255 else (110 + 90 * breathe(timeMs, 2000)).roundToInt()
        val main = if (onBreak) (bright * 0.75).roundToInt() else bright
        val digits = digits(left)
        val label = on("label")
        val digitsY = if (label) 5 else 9
        when (option("display")) {
            0 -> {
                canvas.arc(11.0, fraction, main, track = 18)
                if (running) {
                    val (x, y) = canvas.pointAt(11.0, fraction)
                    canvas.disc(0.9, 255, x, y)
                }
                BigDigits.draw(canvas, digits, digitsY, bright)
            }
            1 -> {
                val dots = 24
                val lit = ceil(fraction * dots).toInt()
                for (i in 0 until dots) {
                    val (x, y) = canvas.pointAt(11.2, i / dots.toDouble())
                    val v = when {
                        i < lit - 1 -> main
                        i == lit - 1 -> if (running) (main * (0.35 + 0.65 * breathe(timeMs, 1000))).roundToInt() else main
                        else -> 22
                    }
                    canvas.disc(0.55, v, x, y)
                }
                BigDigits.draw(canvas, digits, digitsY, bright)
            }
            else -> {
                Bits.liquid(canvas, fraction, 0.0, timeMs, (main * 0.85).roundToInt(), bubbles = false)
                Bits.cutOut(canvas, digits, digitsY, bright)
            }
        }
        if (label) canvas.textCentered(if (onBreak) "REST" else "WORK", 13, if (running) 170 else 110)
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val left = advance(timeMs)
        val since = if (doneAt == NEVER) -1 else timeMs - doneAt
        val word = if (onBreak) "REST" else "WORK"
        if (ended(canvas, since)) return true
        if (since in 0 until 3000) {
            // A ring opens, then the word for what comes next slides by.
            if (since < 700) canvas.circle(3 + 2 * (since / 120).toInt().coerceAtMost(5)) else SmallToys.word(canvas, word, since - 700)
            return true
        }
        val fraction = left.toDouble() / total()
        val bright = if (running) 255 else (110 + 90 * breathe(timeMs, 2000)).roundToInt()
        // A break is the calmer one: its scale is dimmer.
        val scale = if (onBreak) bright / 2 else bright
        val tick = running && timeMs % 1000 >= 500
        when (option("display")) {
            0 -> {
                SmallToys.arc(canvas, fraction, scale)
                val rim = canvas.circlePath()
                if (tick) rim[SmallToys.steps(fraction, rim.size).coerceAtLeast(1) - 1].let { (x, y) -> canvas.set(x, y, 0) }
            }
            1 -> {
                val lit = ceil(fraction * 12).toInt() - if (tick) 1 else 0
                val rim = canvas.circlePath()
                for (i in 0 until lit) rim[i * rim.size / 12].let { (x, y) -> canvas.light(x, y, scale) }
            }
            else -> SmallToys.liquid(canvas, fraction, 0.0, null, scale)
        }
        // The label takes the number's place for a moment now and then.
        val t = timeMs % 8000 - 6000
        if (on("label") && t >= 0) SmallToys.word(canvas, word, t, bright)
        else SmallToys.onTop(canvas, SmallToys.digits(canvas, digits(left), 3, tall = true), bright)
        return true
    }

    companion object {
        val FOCUS_MIN = listOf(15, 25, 45, 50)
        val BREAK_MIN = listOf(5, 10, 15)
        private val ENDINGS = Ending.entries - Ending.NONE
        private const val END_MS = 4000L
    }
}
