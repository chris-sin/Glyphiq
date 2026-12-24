package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.arc
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.pointAt
import com.glyphiq.core.render.record
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.roundToInt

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

    /** How far into the track, in ms. */
    private fun positionAt(timeMs: Long): Long {
        val pos = if (playing) position + (timeMs - at) else position
        return if (duration > 0) pos.coerceIn(0, duration) else pos.coerceAtLeast(0)
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        if (!active) {
            canvas.ring(11.0, 25)
            Bits.centred(canvas, Bits.NOTE, 9, (70 + 60 * breathe(timeMs, 3000)).roundToInt())
            return
        }
        val shownPos = positionAt(timeMs)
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

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        if (!active) {
            canvas.icon(SmallToys.NOTE, brightness = (80 + 80 * breathe(timeMs, 3000)).roundToInt())
            return true
        }
        val pos = positionAt(timeMs)
        val f = if (duration > 0) pos.toDouble() / duration else 0.0
        when (option("look")) {
            0 -> {
                SmallToys.arc(canvas, f, 255, rest = SmallToys.MID / 2)
                if (!smallWords(canvas, timeMs, pos)) symbol(canvas, canvas.mid)
            }
            1 -> {
                SmallToys.arc(canvas, f, 255)
                // The record: one groove with two glints going round, and its label.
                val turn = if (playing) timeMs / 1800.0 else at / 1800.0
                canvas.circle(9, SmallToys.MID)
                for (k in 0..1) {
                    val (x, y) = canvas.pointAt(4.0, ((turn * 16).toInt() / 16.0) + k / 2.0)
                    for (dy in -1..1) for (dx in -1..1) if (canvas.get(x.roundToInt() + dx, y.roundToInt() + dy) == SmallToys.MID) canvas.light(x.roundToInt() + dx, y.roundToInt() + dy, 255)
                }
                if (playing) canvas.circle(3) else canvas.icon(SmallToys.MINI_PAUSE)
            }
            else -> {
                if (smallWords(canvas, timeMs, pos)) canvas.icon(if (playing) SmallToys.MINI_PLAY else SmallToys.MINI_PAUSE, cy = 1)
                else symbol(canvas, 4)
                val lit = SmallToys.steps(f, BAR)
                for (i in 0 until BAR) canvas.light(1 + i, 10, if (i < lit) 255 else SmallToys.MID)
            }
        }
        return true
    }

    private fun symbol(canvas: MatrixCanvas, cy: Int) =
        canvas.icon(if (playing) SmallToys.PLAY else SmallToys.PAUSE, cx = canvas.mid + if (playing) 1 else 0, cy = cy)

    /** The time and the title sliding by, in turn, on the middle rows of a small matrix; false when it is the symbol's turn. */
    private fun smallWords(canvas: MatrixCanvas, timeMs: Long, pos: Long): Boolean {
        val titleMs = if (on("title") && playing && track.isNotEmpty()) SmallToys.passMs(canvas, track) else 0
        val clockMs = if (on("time")) TIME_MS else 0
        val t = timeMs % (SYMBOL_MS + titleMs + clockMs) - SYMBOL_MS
        when {
            t < 0 -> return false
            t < clockMs -> {
                val sec = pos / 1000
                // From ten minutes on, the minutes and the seconds take turns.
                val time = if (sec < 600) "${sec / 60}:${two(sec % 60)}" else if (t < clockMs / 2) "${sec / 60}M" else "${two(sec % 60)}S"
                SmallToys.line(canvas, time, (canvas.size - PixelFont.width(time)) / 2)
            }
            else -> SmallToys.pass(canvas, track, t - clockMs)
        }
        return true
    }

    private companion object {
        /** The small progress bar's width, and how long the symbol and the time show there. */
        const val BAR = 11
        const val SYMBOL_MS = 1500L
        const val TIME_MS = 3000L
    }

    private fun title(canvas: MatrixCanvas, timeMs: Long, y: Int) {
        if (track.isEmpty()) return
        val w = PixelFont.width(track)
        val travel = canvas.size + w + 6
        val off = if (playing) ((timeMs / 90) % travel).toInt() else 0
        val x = if (w <= 17) ((canvas.size - w) / 2.0).roundToInt() else canvas.size - off
        canvas.text(track, x, y, 200)
    }

    /** A record: the shared record with its shine turning while playing, and the progress round the rim. */
    private fun record(canvas: MatrixCanvas, timeMs: Long, f: Double) {
        val spin = if (playing) timeMs / 1800.0 else at / 1800.0
        canvas.record(spin, { _, _ -> 1.0 }, track = 16, shine = 0.6, sheen = spin, label = false)
        if (playing) canvas.disc(1.6, 210) else Bits.centred(canvas, Bits.PAUSE, 10, 230)
        if (duration > 0) canvas.arc(11.6, f, 230, track = 0, thickness = 1.0)
    }
}
