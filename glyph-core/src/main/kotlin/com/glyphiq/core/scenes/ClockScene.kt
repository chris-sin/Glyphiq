package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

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
