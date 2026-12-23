package com.glyphiq.core.scenes.faces

import kotlin.math.roundToInt
import com.glyphiq.core.render.turnsAt
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.two
import java.time.LocalDate

/** Outside data a face shows besides the time: the toy service starts a feed for each. */
enum class FaceData { BATTERY, ALARM }

/** A moment on the wall clock, in local time. */
class WallTime(local: Long) {
    /** Milliseconds since local midnight. */
    val dayMs: Long = Math.floorMod(local, DAY_MS)
    val date: LocalDate = LocalDate.ofEpochDay(Math.floorDiv(local, DAY_MS))
    val hour = (dayMs / 3_600_000).toInt()
    val minute = (dayMs / 60_000 % 60).toInt()
    val second: Double get() = dayMs % 60_000 / 1000.0

    /** Three letters, as the 3x5 font draws them: MON..SUN. */
    val weekday: String get() = WEEKDAYS[date.dayOfWeek.value - 1]
    val day: Int get() = date.dayOfMonth
    val month: Int get() = date.monthValue
    val monthName: String get() = MONTHS[month - 1]

    internal companion object {
        const val DAY_MS = 86_400_000L
        val WEEKDAYS = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
    }
}

/**
 * Base of every clock face (the Clock toy and the always-on faces). It keeps the time from
 * [GlyphEvent.Clock] (counting on between events), the battery and the next alarm, so a face only
 * draws. Until the first events it shows Friday 12 June, 10:08, 80 % and an alarm at 07:00, which
 * the icons and tests use.
 */
abstract class FaceScene : ToyScene() {

    /** What the face shows besides the time (the toy service feeds only these). */
    open val data: Set<FaceData> = emptySet()

    /** Faces are laid out on the Phone (3)'s matrix; a smaller one gets them fitted, digits sharp. */
    override val paintsAtDesignSize get() = true

    /** Faces change at most once a second (and the phone mostly shows them on always-on). */
    override val frameIntervalMs = 1000L

    /** The phone's own 12/24-hour setting, used when [FORMAT] follows it. */
    var systemH24 = true

    private var anchorLocal = START_LOCAL
    private var anchorT = 0L
    private var zoneMs = 0L

    /** The battery, 0..100, and whether it is charging. */
    protected var battery = START_BATTERY
        private set
    protected var charging = false
        private set

    /** The next alarm (epoch ms), or null when none is set. */
    private var alarmAt: Long? = START_ALARM

    final override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Clock -> {
                anchorLocal = event.wallMs + event.zoneOffsetMs
                anchorT = event.timeMs
                zoneMs = event.zoneOffsetMs.toLong()
            }
            is GlyphEvent.Battery -> {
                battery = event.level.coerceIn(0, 100)
                charging = event.charging
            }
            is GlyphEvent.NextAlarm -> alarmAt = event.atMs
            else -> onFaceEvent(event)
        }
    }

    /** Events other than the clock, battery and alarm (a long press). */
    protected open fun onFaceEvent(event: GlyphEvent) = Unit

    override fun reset() {
        anchorLocal = START_LOCAL
        anchorT = 0
        zoneMs = 0
        battery = START_BATTERY
        charging = false
        alarmAt = START_ALARM
    }

    /** The local time at scene time [timeMs]. */
    protected fun now(timeMs: Long) = WallTime(anchorLocal + (timeMs - anchorT))

    /** The next alarm in local time, or null. */
    protected fun alarm(): WallTime? = alarmAt?.let { WallTime(it + zoneMs) }

    /** Milliseconds from [timeMs] to the next alarm, or null. */
    protected fun untilAlarm(timeMs: Long): Long? = alarmAt?.let { it + zoneMs - (anchorLocal + (timeMs - anchorT)) }

    /** Whether hours show 0..23, from the [FORMAT] option (faces without it follow the phone). */
    protected val h24: Boolean
        get() = when (option(FORMAT.key)) {
            1 -> false
            2 -> true
            else -> systemH24
        }

    /** The hour as shown: "09" or "21" in 24-hour time, "9" in 12-hour. */
    protected fun hourText(t: WallTime): String = if (h24) two(t.hour) else ((t.hour + 11) % 12 + 1).toString()

    /** "21:05" or "9:05". */
    protected fun timeText(t: WallTime): String = "${hourText(t)}:${two(t.minute)}"

    // ------------------------------------------------------------------ small matrix (13×13)
    // A line of three 3x5 letters fits, two lines stacked fill it: these are the pieces faces
    // build their small layouts from. Everything on or off, as on the big matrix.

    /** The rows two stacked lines start on: rows 1-5 and 7-11 on 13×13, a dark row between. */
    protected fun stackedRows(canvas: MatrixCanvas): Pair<Int, Int> {
        val top = (canvas.size - 2 * PixelFont.HEIGHT - 1) / 2
        return top to top + PixelFont.HEIGHT + 1
    }

    /** [upper] over [lower], centred. */
    protected fun stacked(canvas: MatrixCanvas, upper: String, lower: String, lowerBrightness: Int = 255) {
        val (a, b) = stackedRows(canvas)
        canvas.textCentered(upper, a, 255)
        canvas.textCentered(lower, b, lowerBrightness)
    }

    /** The hour over the minutes. */
    protected fun stackedTime(canvas: MatrixCanvas, t: WallTime, minuteBrightness: Int = 255) =
        stacked(canvas, hourText(t), two(t.minute), minuteBrightness)

    /** The outline's LEDs from 12 o'clock clockwise up to [fraction] of the way round; [every] 2 = every other one. */
    protected fun rimArc(canvas: MatrixCanvas, fraction: Double, every: Int = 1) {
        val rim = canvas.surface.leds.filter { canvas.surface.depth[it.channel] == 0 }
            .map { it.channel % canvas.size to it.channel / canvas.size }
            .sortedBy { (x, y) -> canvas.turnsAt(x, y) }
        val lit = (fraction.coerceIn(0.0, 1.0) * rim.size).roundToInt()
        for ((i, p) in rim.take(lit).withIndex()) if (i % every == 0) canvas.light(p.first, p.second, 255)
    }

    /** One LED of the outline at [turns] round from 12 o'clock. */
    protected fun rimDot(canvas: MatrixCanvas, turns: Double) {
        val (x, y) = canvas.pointAt(canvas.center, turns)
        val px = x.roundToInt()
        val py = y.roundToInt()
        val p = canvas.surface.leds.map { it.channel % canvas.size to it.channel / canvas.size }
            .filter { (lx, ly) -> canvas.surface.depth[ly * canvas.size + lx] == 0 }
            .minBy { (lx, ly) -> (lx - px) * (lx - px) + (ly - py) * (ly - py) }
        canvas.light(p.first, p.second, 255)
    }

    companion object {
        /** Hours: the phone's setting, 12 or 24 (its key is the Clock toy's, which already saves it). */
        val FORMAT = ToyOption("format", "Hours", listOf("Phone's setting", "12-hour", "24-hour"))

        private val START_DAY = LocalDate.of(2026, 6, 12).toEpochDay() * WallTime.DAY_MS
        private val START_LOCAL = START_DAY + (10 * 60 + 8) * 60_000L
        private val START_ALARM = START_DAY + WallTime.DAY_MS + 7 * 3_600_000L
        private const val START_BATTERY = 80
    }
}
