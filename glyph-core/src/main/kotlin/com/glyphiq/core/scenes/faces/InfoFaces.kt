package com.glyphiq.core.scenes.faces

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scenes.two
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Time and date faces for the always-on Glyph Toy: like a watch's always-on screen, the time with
 * a little more (the day, the battery, the next alarm). Lines sit where the round matrix is wide
 * enough for them: up to 11 LEDs at the top (three letters), 21 across the middle (the time), 17
 * at the bottom ("12.06").
 */

/** Top line (three letters), the time across the middle, bottom line. */
private const val TOP = 3
private const val MIDDLE = 9
private const val BOTTOM = 17

/** Secondary lines are a little dimmer than the time, so it leads. */
private const val SECONDARY = 200

/** The date as numbers: "12.06", or "06.12" month first. */
private fun numericDate(t: WallTime, monthFirst: Boolean) =
    if (monthFirst) "${two(t.month)}.${two(t.day)}" else "${two(t.day)}.${two(t.month)}"

/**
 * A page of two lines on a small matrix: [upper] on rows 2-6 (where three letters fit whole) and
 * [lower] right under it, on rows 7-11.
 */
private fun pageOf(canvas: MatrixCanvas, upper: String, lower: String) {
    val lowerRow = (canvas.size - 2 * PixelFont.HEIGHT - 1) / 2 + PixelFont.HEIGHT + 1
    canvas.textCentered(upper, lowerRow - PixelFont.HEIGHT, 255)
    canvas.textCentered(lower, lowerRow, 255)
}

/** The weekday on top, the time, the date below. */
class DateFace : FaceScene() {
    override val id = "face-date"
    override val title = "Day and date"
    override val toyOptions = listOf(
        FORMAT,
        ToyOption("order", "Date", listOf("Day first", "Month first")),
        ToyOption.toggle("weekday", "Weekday"),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        if (on("weekday")) canvas.textCentered(t.weekday, TOP, SECONDARY)
        SlimDigits.draw(canvas, timeText(t), MIDDLE)
        canvas.textCentered(numericDate(t, option("order") == 1), BOTTOM, SECONDARY)
    }

    /** The weekday over the day of the month (or the day over the month, in the Date order). */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        when {
            on("weekday") -> pageOf(canvas, t.weekday, t.day.toString())
            option("order") == 1 -> pageOf(canvas, two(t.month), two(t.day))
            else -> pageOf(canvas, two(t.day), two(t.month))
        }
        return true
    }
}

/** The battery level on top (a bolt while charging), the time, a five-step battery bar below. */
class BatteryFace : FaceScene() {
    override val id = "face-battery"
    override val title = "Time and battery"
    override val data = setOf(FaceData.BATTERY)
    override val toyOptions = listOf(
        FORMAT,
        ToyOption.toggle("percent", "Battery level"),
        ToyOption.toggle("bar", "Battery bar"),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        if (on("percent")) {
            // "80%", or a bolt and "80" while charging (the line holds 15 LEDs: "100%" or bolt + "100").
            val number = battery.toString()
            if (charging) {
                val w = BOLT[0].length + 1 + PixelFont.width(number)
                val x = ((canvas.size - w) / 2.0).roundToInt()
                canvas.sprite(BOLT, x, TOP, SECONDARY)
                canvas.text(number, x + BOLT[0].length + 1, TOP, SECONDARY)
            } else {
                canvas.textCentered("$number%", TOP, SECONDARY)
            }
        }
        SlimDigits.draw(canvas, timeText(t), MIDDLE)
        if (on("bar")) {
            val lit = ceil(battery / 20.0).toInt()
            for (i in 0 until 5) canvas.rect(5 + i * 3, 18, 2, 2, if (i < lit) 255 else 40)
        }
    }

    /** The time, the battery round the outline (every other LED while charging). */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        stackedTime(canvas, now(timeMs))
        if (on("percent") || on("bar")) rimArc(canvas, battery / 100.0, if (charging) 2 else 1)
        return true
    }

    private companion object {
        val BOLT = listOf("..#", ".#.", "###", ".#.", "#..")
    }
}

/** A calendar page: the month in its header, the day big, the weekday under it. */
class CalendarFace : FaceScene() {
    override val id = "face-calendar"
    override val title = "Calendar"
    override val toyOptions = listOf(
        ToyOption.toggle("weekday", "Weekday"),
        ToyOption.toggle("rings", "Binder rings"),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        if (on("rings")) for (x in listOf(8, 16)) for (y in 1..2) canvas.light(x, y, 255)
        canvas.rect(5, 3, 15, 7, 255)
        // The month cut out of the header.
        val month = t.monthName
        var x = ((canvas.size - PixelFont.width(month)) / 2.0).roundToInt()
        for (c in month) {
            val glyph = PixelFont.glyph(c)
            glyph.forEachIndexed { dy, row -> row.forEachIndexed { dx, ch -> if (ch == '#') canvas.set(x + dx, 4 + dy, 0) } }
            x += glyph[0].length + PixelFont.TRACKING
        }
        BigDigits.draw(canvas, t.day.toString(), 11)
        if (on("weekday")) canvas.textCentered(t.weekday, 19, SECONDARY)
    }

    /** The month over the day, with the binder rings at the top edge. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        pageOf(canvas, t.monthName, t.day.toString())
        if (on("rings")) for (x in listOf(canvas.size / 2 - 2, canvas.size / 2 + 2)) canvas.light(x, 0, 255)
        return true
    }
}

/** The time with the next alarm under a bell: its time, or the time left until it. */
class AlarmFace : FaceScene() {
    override val id = "face-alarm"
    override val title = "Time and alarm"
    override val data = setOf(FaceData.ALARM)
    override val toyOptions = listOf(
        FORMAT,
        ToyOption("show", "Alarm line", listOf("Alarm time", "Time left")),
        ToyOption("none", "Without an alarm", listOf("Day and date", "Only the time")),
    )

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        SlimDigits.draw(canvas, timeText(t), MIDDLE)
        val a = alarm()
        val left = untilAlarm(timeMs)
        if (a != null && left != null && left >= 0) {
            canvas.sprite(BELL, ((canvas.size - BELL[0].length) / 2.0).roundToInt(), 2, SECONDARY)
            val line = when {
                option("show") == 0 -> timeText(a)
                left < DAY_MS -> "${left / 3_600_000}:${two(left / 60_000 % 60)}"
                else -> a.weekday // more than a day away: the day it rings
            }
            canvas.textCentered(line, BOTTOM, SECONDARY)
        } else if (option("none") == 0) {
            canvas.textCentered(t.weekday, TOP, SECONDARY)
            canvas.textCentered(numericDate(t, false), BOTTOM, SECONDARY)
        }
    }

    private companion object {
        const val DAY_MS = 86_400_000L
        val BELL = listOf("..#..", ".###.", ".###.", "#####", "..#..")
    }

    /** The time, and the alarm as a dot on the outline where the hour hand will point when it rings. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        stackedTime(canvas, now(timeMs))
        val a = alarm()
        val left = untilAlarm(timeMs)
        if (a != null && left != null && left in 0 until DAY_MS) rimDot(canvas, ((a.hour % 12) + a.minute / 60.0) / 12)
        return true
    }
}

/** A watch's glance: the weekday, the time, then the day of the month and a battery icon. */
class GlanceFace : FaceScene() {
    override val id = "face-glance"
    override val title = "Glance"
    override val data = setOf(FaceData.BATTERY)
    override val toyOptions = listOf(
        FORMAT,
        ToyOption.toggle("day", "Day of the month"),
        ToyOption.toggle("battery", "Battery"),
    )

    /** The time, the battery round the outline in dots. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        stackedTime(canvas, now(timeMs))
        if (on("battery")) rimArc(canvas, battery / 100.0, 2)
        return true
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val t = now(timeMs)
        canvas.textCentered(t.weekday, TOP, SECONDARY)
        SlimDigits.draw(canvas, timeText(t), MIDDLE)
        val day = if (on("day")) two(t.day) else null
        val showBattery = on("battery")
        // The bottom line holds 17 LEDs: the day (7), a gap of 3, the battery (7).
        val width = (if (day != null) PixelFont.width(day) else 0) + (if (showBattery) ICON_W else 0) +
            (if (day != null && showBattery) 3 else 0)
        var x = ((canvas.size - width) / 2.0).roundToInt()
        if (day != null) {
            canvas.text(day, x, BOTTOM, SECONDARY)
            x += PixelFont.width(day) + 3
        }
        if (showBattery) batteryIcon(canvas, x, BOTTOM)
    }

    /** A battery 7 x 5: outline, nub, and up to four columns filled. */
    private fun batteryIcon(canvas: MatrixCanvas, x: Int, y: Int) {
        canvas.rect(x, y, 6, 5, SECONDARY, filled = false)
        canvas.rect(x + 6, y + 1, 1, 3, SECONDARY)
        val cols = if (battery <= 0) 0 else maxOf(1, (battery / 25.0).roundToInt())
        if (cols > 0) canvas.rect(x + 1, y + 1, minOf(cols, 4), 3, 255)
    }

    private companion object {
        const val ICON_W = 7
    }
}
