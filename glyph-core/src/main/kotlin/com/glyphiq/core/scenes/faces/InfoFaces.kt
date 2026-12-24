package com.glyphiq.core.scenes.faces

import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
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

    /** The time beside the week (today bright), taking turns with the weekday and the date. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        when {
            !FacesSmall.infoTurn(t) -> {
                FacesSmall.numbers(canvas, hourText(t), two(t.minute))
                if (on("weekday")) FacesSmall.week(canvas, t)
            }
            on("weekday") && t.minute % 2 == 1 -> FacesSmall.weekdayPage(canvas, t)
            else -> FacesSmall.datePage(canvas, t, option("order") == 1)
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

    /** The time beside a battery (a bolt while charging), taking turns with the level in numbers. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        if (on("percent") && FacesSmall.infoTurn(t)) {
            FacesSmall.batteryPage(canvas, battery, charging)
        } else {
            FacesSmall.numbers(canvas, hourText(t), two(t.minute), beside = on("bar"))
            if (on("bar")) if (charging) FacesSmall.icon(canvas, FacesSmall.BOLT) else FacesSmall.battery(canvas, battery)
        }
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

    /** The month (in turns, the weekday) over the day in thick digits, with the binder rings at the top edge. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        val letters = if (on("weekday") && FacesSmall.infoTurn(t)) t.weekday else t.monthName
        FacesSmall.page(canvas, letters, t.day.toString(), BoldSmallDigits)
        if (on("rings")) for (x in listOf(canvas.mid - 2, canvas.mid + 2)) canvas.light(x, 0)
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

    /** The time beside a dim bell; in turns, the bell bright and the alarm dim, so the two are never mixed up (an hourglass with the time left). */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        val a = alarm()
        val left = untilAlarm(timeMs)?.takeIf { it >= 0 }
        val timeLeft = option("show") == 1
        when {
            a == null || left == null -> {
                val date = option("none") == 0
                if (date && FacesSmall.infoTurn(t)) return true.also { FacesSmall.weekdayPage(canvas, t) }
                FacesSmall.numbers(canvas, hourText(t), two(t.minute))
                if (date) FacesSmall.week(canvas, t)
            }
            !FacesSmall.infoTurn(t) -> {
                FacesSmall.numbers(canvas, hourText(t), two(t.minute), beside = true)
                FacesSmall.icon(canvas, FacesSmall.BELL, FacesSmall.MID)
            }
            timeLeft && left >= DAY_MS -> {
                SmallCaps.draw(canvas, a.weekday, FacesSmall.UPPER + 1)
                canvas.icon(SmallSprites.MINI_BELL, cy = FacesSmall.LOWER + 2)
            }
            else -> {
                val (upper, lower) = if (timeLeft) (left / 3_600_000).toString() to left / 60_000 % 60 else hourText(a) to a.minute
                FacesSmall.numbers(canvas, upper, two(lower.toInt()), beside = true, level = FacesSmall.MID)
                FacesSmall.icon(canvas, if (timeLeft) FacesSmall.GLASS else FacesSmall.BELL)
            }
        }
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

    /** The time between the battery, filling both sides from below, taking turns with the day. */
    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val t = now(timeMs)
        if (FacesSmall.infoTurn(t)) {
            if (on("day")) FacesSmall.weekdayPage(canvas, t) else canvas.textCentered(t.weekday, canvas.mid - 2)
        } else {
            FacesSmall.numbers(canvas, hourText(t), two(t.minute))
            if (on("battery")) for (i in 0 until FacesSmall.steps(battery, 9)) FacesSmall.sides(canvas, canvas.mid + 4 - i)
        }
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
