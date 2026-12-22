package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.comet
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.wrap
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import com.glyphiq.core.scene.NEVER

/*
 * Everyday Glyph Toys: battery, clock, focus timer, now playing. They show outside data (battery,
 * time, music), which reaches them only as events ([GlyphEvent.Battery], [GlyphEvent.Clock],
 * [GlyphEvent.Media]) so they stay replayable: the toy service sends them, previews and tests
 * make them up. Every look and detail is a [ToyOption] the user can change.
 */

/** Drawing pieces shared by the toys and the trigger lights. */
internal object Bits {
    val BOLT = listOf("...##", "..##.", ".####", "..##.", ".##..", "##...")
    val PLAY = listOf("#..", "##.", "###", "##.", "#..")
    val PAUSE = listOf("#.#", "#.#", "#.#", "#.#", "#.#")
    val NOTE = listOf("..#####", "..#...#", "..#...#", "..#...#", "###.###", "###.###")

    /** How to start a toy that waits for a nod, filling the matrix: TILT / OR / SHAKE. */
    fun tiltHint(canvas: MatrixCanvas, brightness: Int) {
        canvas.textCentered("TILT", 5, brightness)
        canvas.textCentered("OR", 10, (brightness * 0.45).roundToInt())
        canvas.textCentered("SHAKE", 15, brightness)
    }

    /** A number counting up to [to] as [p] goes 0..1, slowing at the end. */
    fun countUp(to: Int, p: Double): Int = (to * easeOut(p)).roundToInt()

    /** A sprite centred horizontally. */
    fun centred(canvas: MatrixCanvas, rows: List<String>, y: Int, brightness: Int, scale: Int = 1) {
        canvas.sprite(rows, ((canvas.size - rows[0].length * scale) / 2.0).roundToInt(), y, brightness, scale)
    }

    /** A hand from the centre at [turns], [length] LEDs long. */
    fun hand(canvas: MatrixCanvas, turns: Double, length: Double, brightness: Int, from: Double = 0.0) {
        var d = from
        while (d <= length) {
            val (x, y) = canvas.pointAt(d, turns)
            canvas.light(x.roundToInt(), y.roundToInt(), brightness)
            d += 0.35
        }
    }

    /** Twelve hour marks around the edge (the quarters brighter). */
    fun hourMarks(canvas: MatrixCanvas, dim: Int, bright: Int) {
        for (q in 0 until 12) {
            val (x, y) = canvas.pointAt(11.5, q / 12.0)
            canvas.light(x.roundToInt(), y.roundToInt(), if (q % 3 == 0) bright else dim)
        }
    }

    /** Liquid in the circle up to [level] (0..1 of the height), its surface tipped by [angle] radians. */
    fun liquid(canvas: MatrixCanvas, level: Double, angle: Double, timeMs: Long, brightness: Int, bubbles: Boolean) {
        val n = canvas.size
        val c = canvas.center
        val surface = n - 0.5 - level * n
        val slope = tan(angle.coerceIn(-0.9, 0.9))
        for (x in 0 until n) {
            val wave = 0.35 * sin(timeMs / 260.0 + x * 0.7) + 0.2 * sin(timeMs / 410.0 - x * 0.4)
            val top = surface + slope * (x - c) + wave
            for (y in 0 until n) {
                val depth = y - top
                if (depth < 0) continue
                // A bright skin on top, then deeper liquid a little darker.
                val v = when {
                    depth < 1 -> brightness.toDouble()
                    depth < 2.5 -> brightness * 0.62
                    else -> brightness * 0.48
                }
                canvas.light(x, y, v.roundToInt())
            }
        }
        if (bubbles) {
            for (i in 0 until 6) {
                val period = 1300L + i * 210
                val p = ((timeMs + i * 517) % period).toDouble() / period
                val bx = 4.0 + (i * 37 % 17) + sin(p * 6 + i) * 0.8
                val by = n - 1 - p * (n - 1 - surface)
                if (by > surface + 1) canvas.set(bx.roundToInt(), by.roundToInt(), brightness)
            }
        }
    }

    /** Digits of [text] cut out of whatever is lit (lit LEDs go dark, dark ones light up). */
    fun cutOut(canvas: MatrixCanvas, text: String, y: Int, brightness: Int) {
        for ((x, yy) in BigDigits.pixels(text, y, canvas.center)) {
            canvas.set(x, yy, if (canvas.get(x, yy) > brightness / 3) 0 else brightness)
        }
    }

    /**
     * A crescent moon: the disc of [r] round ([cx], [cy]) less a [shadow] disc moved by ([dx], [dy]),
     * squeezed sideways to [w]; only the rows above [below].
     */
    fun crescent(canvas: MatrixCanvas, cx: Double, cy: Double, r: Double, shadow: Double, dx: Double, dy: Double, brightness: Int, w: Double = 1.0, below: Int = canvas.size) {
        for (y in 0 until below) for (x in 0 until canvas.size) {
            if (hypot((x - cx) / w, y - cy) <= r && hypot((x - cx) / w - dx, y - cy - dy) > shadow) canvas.light(x, y, brightness)
        }
    }

    /** A horizontal battery outline with [fill] (0..1) of its cells lit. [sweep] lights the rest dimly up to that fraction. */
    fun cell(canvas: MatrixCanvas, fill: Double, outline: Int, lit: Int, sweep: Double? = null, drawOutline: Boolean = true) {
        val x0 = CELL_X
        val y0 = CELL_Y
        if (drawOutline) {
            canvas.rect(x0, y0, 16, 9, outline, filled = false)
            canvas.rect(x0 + 16, y0 + 3, 2, 3, outline)
        }
        val cols = (12 * fill.coerceIn(0.0, 1.0)).roundToInt()
        for (i in 0 until 12) {
            val on = i < cols
            val swept = sweep != null && i >= cols && i < cols + ((12 - cols) * sweep).roundToInt()
            if (!on && !swept) continue
            canvas.rect(x0 + 2 + i, y0 + 2, 1, 5, if (on) lit else lit / 3)
        }
    }

    /** The battery outline's LEDs in drawing order (clockwise from the top left), for outlines that draw themselves. */
    val cellPath: List<Pair<Int, Int>> by lazy {
        val out = ArrayList<Pair<Int, Int>>()
        val x0 = CELL_X
        val y0 = CELL_Y
        for (x in x0..x0 + 15) out += x to y0
        for (y in y0 + 1..y0 + 2) out += (x0 + 15) to y
        out += (x0 + 16) to (y0 + 3)
        out += (x0 + 17) to (y0 + 3)
        out += (x0 + 17) to (y0 + 4)
        out += (x0 + 17) to (y0 + 5)
        out += (x0 + 16) to (y0 + 5)
        for (y in y0 + 6..y0 + 8) out += (x0 + 15) to y
        for (x in x0 + 14 downTo x0) out += x to (y0 + 8)
        for (y in y0 + 7 downTo y0 + 1) out += x0 to y
        out
    }

    /** Lights the first [fraction] of the battery outline, with a bright head where it is drawing. */
    fun cellOutline(canvas: MatrixCanvas, fraction: Double, brightness: Int) {
        val n = (cellPath.size * fraction.coerceIn(0.0, 1.0)).roundToInt()
        for (i in 0 until n) {
            val (x, y) = cellPath[i]
            canvas.light(x, y, if (i >= n - 2 && n < cellPath.size) 255 else brightness)
        }
    }

    const val CELL_X = 4
    const val CELL_Y = 8
}

/**
 * Battery level. Long press goes to the next look. Charging animates; a low battery (15 % or
 * less, not charging) breathes.
 */
class BatteryScene : ToyScene() {
    override val id = "battery"
    override val title = "Battery"
    override val frameIntervalMs = 40L
    override val lookKey = LOOK
    override val toyOptions = listOf(
        ToyOption(LOOK, "Look", listOf("Ring", "Segments", "Liquid", "Digits", "Cell")),
        ToyOption.toggle("number", "Show the number"),
        ToyOption.toggle("charging", "Charging animation", summary = "Movement while the phone charges"),
        ToyOption.toggle("low", "Low battery pulse", summary = "Breathes at 15 % or less"),
    )

    private var level = 72
    private var charging = false
    private var tilt = 0.0
    private var angle = 0.0
    private var velocity = 0.0
    private var simMs = 0L

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Battery -> {
                level = event.level.coerceIn(0, 100)
                charging = event.charging
            }
            is GlyphEvent.Tilt -> tilt = event.x.toDouble()
            is GlyphEvent.LongPress -> nextLook()
            else -> Unit
        }
    }

    override fun reset() {
        level = 72
        charging = false
        tilt = 0.0
        angle = 0.0
        velocity = 0.0
        simMs = 0
    }

    /** The liquid's surface follows the tilt on a spring, so it sloshes. */
    private fun simulate(timeMs: Long) {
        if (timeMs - simMs > 2000) simMs = timeMs - 2000
        while (simMs + 16 <= timeMs) {
            simMs += 16
            val target = -tilt * 0.7
            velocity += ((target - angle) * 60 - velocity * 5) * 0.016
            angle += velocity * 0.016
        }
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        simulate(timeMs)
        val low = on("low") && !charging && level <= 15
        val bright = if (low) (90 + 165 * breathe(timeMs, 1600)).roundToInt() else 255
        val anim = charging && on("charging")
        val number = on("number")
        val f = level / 100.0
        val text = level.toString()
        when (option(LOOK)) {
            0 -> {
                val glow = if (anim) 0.82 + 0.18 * breathe(timeMs, 1800) else 1.0
                canvas.arc(11.0, f, (bright * glow).roundToInt(), track = 18)
                val (tx, ty) = canvas.pointAt(11.0, f)
                canvas.disc(0.8, bright, tx, ty) // a bright tip where the level ends
                if (anim) canvas.comet(11.0, (timeMs % 1600) / 1600.0 * f, 0.12, 255)
                if (number) BigDigits.draw(canvas, text, if (anim) 6 else 9, bright)
                if (anim) Bits.centred(canvas, Bits.BOLT, if (number) 15 else 9, (140 + 115 * breathe(timeMs, 1200)).roundToInt())
            }
            1 -> {
                segments(canvas, f, bright, if (anim) timeMs else null)
                if (number) {
                    BigDigits.draw(canvas, text, 9, bright)
                } else if (anim) {
                    Bits.centred(canvas, Bits.BOLT, 9, 230)
                }
            }
            2 -> {
                Bits.liquid(canvas, f, angle, timeMs, bright, bubbles = anim)
                canvas.ring(12.0, 40)
                if (number) Bits.cutOut(canvas, text, 9, 255)
            }
            3 -> {
                canvas.arc(11.0, f, 70, track = 12)
                if (anim) Bits.centred(canvas, Bits.BOLT, 2, (150 + 105 * breathe(timeMs, 1200)).roundToInt())
                BigDigits.draw(canvas, text, 9, bright)
                canvas.textCentered("%", 18, 150)
            }
            else -> {
                Bits.cell(canvas, f, 120, bright, if (anim) (timeMs % 1600) / 1600.0 else null)
                if (number) canvas.textCentered(text, 18, 170)
            }
        }
    }

    /** Twenty segments around the edge, one per 5 %; while charging the next one fills softly. */
    private fun segments(canvas: MatrixCanvas, f: Double, bright: Int, chargeT: Long?) {
        val lit = f * SEGMENTS
        val full = lit.toInt()
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val dx = x - canvas.center
            val dy = y - canvas.center
            val d = hypot(dx, dy)
            if (d < 10.3 || d > 12.2) continue
            val pos = canvas.turnsAt(x, y) * SEGMENTS
            val i = pos.toInt()
            if (pos - i < 0.18 || pos - i > 0.82) continue // the gaps between segments
            val v = when {
                i < full -> bright.toDouble()
                i == full -> {
                    val part = (lit - full) * bright
                    val pulse = chargeT?.let { breathe(it, 1000) * bright * 0.8 } ?: 0.0
                    maxOf(part, pulse) + 16
                }
                else -> 16.0
            }
            canvas.light(x, y, v.toInt())
        }
    }

    companion object {
        const val LOOK = "look"
        private const val SEGMENTS = 20
    }
}

/** The time in one of five faces; seconds, hour marks and the hour format are the user's choice. Long press = next face. */
class ClockScene : ToyScene() {
    override val id = "clock"
    override val title = "Clock"
    override val frameIntervalMs = 200L
    override val lookKey = FACE
    override val toyOptions = listOf(
        ToyOption(FACE, "Face", listOf("Digits", "Analog", "Orbit", "Minimal", "Sky")),
        ToyOption.toggle("seconds", "Seconds", summary = "A dot travelling round the edge"),
        ToyOption.toggle("marks", "Hour marks", summary = "Twelve marks around the edge"),
        ToyOption("format", "Hours", listOf("Phone's setting", "12-hour", "24-hour")),
    )

    /** The phone's own 12/24-hour setting, used when the format follows it. */
    var systemH24 = true

    /** Local ms of the day at scene time [anchorT]; 10:08 until the first clock event. */
    private var anchorLocal = START_LOCAL
    private var anchorT = 0L

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Clock -> {
                anchorLocal = event.wallMs + event.zoneOffsetMs
                anchorT = event.timeMs
            }
            is GlyphEvent.LongPress -> nextLook()
            else -> Unit
        }
    }

    override fun reset() {
        anchorLocal = START_LOCAL
        anchorT = 0
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val local = Math.floorMod(anchorLocal + (timeMs - anchorT), DAY_MS)
        val h = (local / 3_600_000).toInt()
        val m = (local / 60_000 % 60).toInt()
        val s = local % 60_000 / 1000.0
        val h24 = when (option("format")) {
            1 -> false
            2 -> true
            else -> systemH24
        }
        val shownH = if (h24) h else (h + 11) % 12 + 1
        val hText = if (h24) two(shownH) else shownH.toString()
        val marks = on("marks")
        val seconds = on("seconds")
        fun secondDot() {
            if (seconds) {
                val (x, y) = canvas.pointAt(11.4, s / 60)
                canvas.disc(0.6, 255, x, y)
            }
        }
        when (option(FACE)) {
            0 -> {
                if (marks) Bits.hourMarks(canvas, 30, 80)
                BigDigits.draw(canvas, hText, 4)
                BigDigits.draw(canvas, two(m), 14)
                secondDot()
            }
            1 -> {
                if (marks) Bits.hourMarks(canvas, 50, 140)
                Bits.hand(canvas, ((h % 12) + m / 60.0) / 12, 5.8, 255)
                Bits.hand(canvas, (m + s / 60) / 60, 9.6, 170)
                if (seconds) Bits.hand(canvas, s / 60, 10.8, 90, from = 7.0)
                canvas.disc(1.1, 255)
            }
            2 -> {
                if (marks) Bits.hourMarks(canvas, 40, 110)
                canvas.ring(5.0, 16)
                canvas.ring(8.5, 16)
                val (hx, hy) = canvas.pointAt(5.0, ((h % 12) + m / 60.0) / 12)
                val (mx, my) = canvas.pointAt(8.5, (m + s / 60) / 60)
                canvas.disc(1.6, 255, hx, hy)
                canvas.disc(1.1, 210, mx, my)
                secondDot()
                canvas.light(canvas.center.roundToInt(), canvas.center.roundToInt(), 120)
            }
            3 -> {
                // Minimal: the hour, big; the minutes as a ring filling up.
                canvas.arc(11.0, (m + s / 60) / 60, 200, track = if (marks) 14 else 0)
                BigDigits.draw(canvas, hText, 9)
                secondDot()
            }
            else -> sky(canvas, local, if (h24) "${two(shownH)}:${two(m)}" else "$shownH:${two(m)}")
        }
    }

    private fun sky(canvas: MatrixCanvas, local: Long, time: String) {
        val horizon = 14
        val c = canvas.center
        for (x in 0 until canvas.size) canvas.light(x, horizon, 70)
        val hours = local / 3_600_000.0
        val day = hours in 6.0..18.0
        val p = if (day) (hours - 6) / 12 else ((hours + 6) % 24) / 12
        val bx = c - cos(PI * p) * 9
        val by = horizon - sin(PI * p) * 9
        if (day) {
            canvas.disc(2.2, 255, bx, by)
            for (k in 0 until 8) {
                val a = k * PI / 4 + local / 60_000.0 * 0.05
                canvas.light((bx + 4 * cos(a)).roundToInt(), (by + 4 * sin(a)).roundToInt(), 120)
            }
        } else {
            Bits.crescent(canvas, bx, by, 2.6, 2.3, 1.4, -0.6, 230, below = horizon)
            for (k in 0 until 9) {
                val sx = (k * 53 + 7) % 21 + 2
                val sy = (k * 31 + 3) % 11 + 2
                if (hypot(sx - bx, sy - by) > 4) canvas.light(sx, sy, (40 + 60 * ((k * 7 + local / 1000) % 3) / 2).toInt())
            }
        }
        canvas.textCentered(time, 17, 200)
    }

    companion object {
        const val FACE = "face"
        private const val DAY_MS = 86_400_000L
        private const val START_LOCAL = (10 * 60 + 8) * 60_000L
    }
}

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

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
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
        val since = if (doneAt == NEVER) -1 else timeMs - doneAt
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
        val secs = ((left + 999) / 1000).coerceAtLeast(0)
        val digits = if (secs >= 60) ((secs + 59) / 60).toString() else secs.toString()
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

    companion object {
        val FOCUS_MIN = listOf(15, 25, 45, 50)
        val BREAK_MIN = listOf(5, 10, 15)
    }
}

/**
 * What's playing: how far into the track, play or pause, the title and the time, as a ring, a
 * spinning record or a bar. With nothing playing, a dim note.
 */
class NowPlayingScene : ToyScene() {
    override val id = "now-playing"
    override val title = "Now playing"
    override val frameIntervalMs = 60L
    override val toyOptions = listOf(
        ToyOption("look", "Look", listOf("Ring", "Record", "Bar")),
        ToyOption.toggle("title", "Song title", summary = "Slides across when it's long"),
        ToyOption.toggle("time", "Time into the song"),
    )

    private var active = false
    private var playing = false
    private var position = 0L
    private var duration = 0L
    private var at = 0L
    private var track = ""

    override fun onEvent(event: GlyphEvent) {
        if (event !is GlyphEvent.Media) return
        active = event.active
        playing = event.playing
        position = event.positionMs
        duration = event.durationMs
        at = event.timeMs
        track = event.title.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == ' ' }.trim()
    }

    override fun reset() {
        active = false
        playing = false
        track = ""
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        if (!active) {
            canvas.ring(11.0, 25)
            Bits.centred(canvas, Bits.NOTE, 9, (70 + 60 * breathe(timeMs, 3000)).roundToInt())
            return
        }
        val pos = if (playing) position + (timeMs - at) else position
        val shownPos = if (duration > 0) pos.coerceIn(0, duration) else pos.coerceAtLeast(0)
        val f = if (duration > 0) shownPos.toDouble() / duration else 0.0
        val sec = shownPos / 1000
        val time = "${sec / 60}:${two(sec % 60)}"
        when (option("look")) {
            0 -> {
                if (duration > 0) canvas.arc(11.0, f, 230, track = 25) else canvas.ring(11.0, 25)
                Bits.centred(canvas, if (playing) Bits.PLAY else Bits.PAUSE, 3, 255)
                if (on("title")) title(canvas, timeMs, 10)
                if (on("time")) canvas.textCentered(time, 17, 150)
            }
            1 -> record(canvas, timeMs, f)
            else -> {
                Bits.centred(canvas, if (playing) Bits.PLAY else Bits.PAUSE, 2, 255)
                if (on("title")) title(canvas, timeMs, 8)
                val x0 = 4
                val w = 17
                val lit = (w * f).roundToInt()
                for (i in 0 until w) canvas.light(x0 + i, 14, if (i < lit) 230 else 30)
                canvas.light(x0 + lit.coerceAtMost(w - 1), 13, 200)
                canvas.light(x0 + lit.coerceAtMost(w - 1), 15, 200)
                if (on("time")) canvas.textCentered(time, 17, 150)
            }
        }
    }

    private fun title(canvas: MatrixCanvas, timeMs: Long, y: Int) {
        if (track.isEmpty()) return
        val w = PixelFont.width(track)
        val travel = canvas.size + w + 6
        val off = if (playing) ((timeMs / 90) % travel).toInt() else 0
        val x = if (w <= 17) ((canvas.size - w) / 2.0).roundToInt() else canvas.size - off
        canvas.text(track, x, y, 200)
    }

    /** A record: grooves, a label, a glint that turns while playing, and the progress round the rim. */
    private fun record(canvas: MatrixCanvas, timeMs: Long, f: Double) {
        val spin = if (playing) timeMs / 1800.0 else at / 1800.0
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val dx = x - canvas.center
            val dy = y - canvas.center
            val d = hypot(dx, dy)
            if (d < 2.6 || d > 10.2) continue
            val a = wrap(canvas.turnsAt(x, y) - spin, 1.0)
            // Two glints opposite each other, like light on a turning record.
            val glint = maxOf(0.0, 1 - minOf(a, 1 - a, abs(a - 0.5)) / 0.07)
            val groove = if (d.roundToInt() % 2 == 0) 34 else 16
            canvas.light(x, y, (groove + 170 * glint * (d / 10.2)).roundToInt())
        }
        if (playing) canvas.disc(1.6, 210) else Bits.centred(canvas, Bits.PAUSE, 10, 230)
        if (duration > 0) canvas.arc(11.6, f, 230, track = 0, thickness = 1.0)
    }
}

/** Two digits, zero-padded (locale-independent, unlike `"%02d".format`). */
private fun two(n: Number) = n.toString().padStart(2, '0')
