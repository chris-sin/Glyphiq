package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scenes.faces.FaceScene
import com.glyphiq.core.scenes.faces.FacesSmall
import com.glyphiq.core.scenes.faces.WallTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The time in one of five faces; seconds, hour marks and the hour format are the user's choice. Long press = next face. */
class ClockScene : FaceScene() {
    override val id = "clock"
    override val title = "Clock"
    override val frameIntervalMs = 200L
    override val lookKey = FACE
    override val toyOptions = listOf(
        ToyOption(FACE, "Face", listOf("Digits", "Analog", "Orbit", "Minimal", "Sky")),
        ToyOption.toggle("seconds", "Seconds", summary = "A dot travelling round the edge"),
        ToyOption.toggle("marks", "Hour marks", summary = "Twelve marks around the edge"),
        FORMAT,
    )

    override fun onFaceEvent(event: GlyphEvent) {
        if (event is GlyphEvent.LongPress) nextLook()
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        val local = t.dayMs
        val h = t.hour
        val m = t.minute
        val s = t.second
        val hText = hourText(t)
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
            else -> sky(canvas, local, timeText(t))
        }
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        val marks = on("marks")
        val minutes = t.minute / 60.0
        val hours = (t.hour % 12 + minutes) / 12
        when (option(FACE)) {
            0 -> {
                if (marks) SmallToys.marks(canvas, SmallToys.MID, 0)
                FacesSmall.numbers(canvas, hourText(t), two(t.minute))
            }
            1 -> {
                if (marks) SmallToys.marks(canvas, 255, SmallToys.MID)
                hand(canvas, hours, 3.0)
                hand(canvas, minutes, 5.0)
            }
            2 -> {
                // The hour in the middle; the minutes a moon on its orbit, the edge.
                canvas.rim(SmallToys.MID / 2)
                if (marks) SmallToys.marks(canvas, SmallToys.MID * 3 / 2, 0)
                val rim = canvas.circlePath()
                val at = (minutes * rim.size).roundToInt()
                for (i in at - 1..at + 1) rim[Math.floorMod(i, rim.size)].let { (x, y) -> canvas.light(x, y, 255) }
                SmallToys.inRing(canvas, hourText(t), 255)
            }
            3 -> {
                if (marks) SmallToys.marks(canvas, SmallToys.MID, SmallToys.MID)
                SmallToys.arc(canvas, minutes, 255)
                SmallToys.inRing(canvas, hourText(t), 255)
            }
            else -> smallSky(canvas, t)
        }
        if (on("seconds") && option(FACE) < 4) SmallToys.rimDot(canvas, t.second / 60)
        return true
    }

    private fun hand(canvas: MatrixCanvas, turns: Double, length: Double) {
        val (x, y) = canvas.pointAt(length, turns)
        canvas.line(canvas.mid, canvas.mid, x.roundToInt(), y.roundToInt())
    }

    /** The sun or moon over the horizon, which fills with the minutes; the hour under it. */
    private fun smallSky(canvas: MatrixCanvas, t: WallTime) {
        val hours = t.dayMs / 3_600_000.0
        val day = hours in 6.0..18.0
        val p = if (day) (hours - 6) / 12 else ((hours + 6) % 24) / 12
        val x = (canvas.center - cos(PI * p) * 3).roundToInt()
        val y = (HORIZON - sin(PI * p) * 4).roundToInt()
        SmallToys.sky(canvas, day, x, y, HORIZON, (t.dayMs / 1000).toInt())
        val lit = (t.minute * canvas.size / 60.0).roundToInt()
        for (i in 0 until canvas.size) canvas.light(i, HORIZON, if (i < lit) 255 else SmallToys.MID / 2)
        canvas.textCentered(hourText(t), HORIZON + 2)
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
        /** The row the small Sky face's horizon is on. */
        private const val HORIZON = 5
    }
}
