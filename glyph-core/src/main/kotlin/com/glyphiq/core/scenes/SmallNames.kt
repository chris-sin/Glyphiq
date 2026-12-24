package com.glyphiq.core.scenes

import com.glyphiq.core.render.BigLetters
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.SmallText
import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.smooth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * [NameLayouts] for a small matrix (13×13): three letters fit across, so each layout shows the
 * name its own way, always in whole letters. A longer line is read through a [Reel], letter by
 * letter, resting on each, or runs past as a [Ribbon]. Right to left mirrors where things
 * stand, never the letters.
 */
internal class SmallNames(
    first: String,
    second: String,
    private val glide: Boolean,
    private val rtl: Boolean,
    private val initials: String,
) {
    private val lines = listOf(first, second).filter { it.isNotEmpty() }.map { Line(SmallText.plain(it)) }
    /** Word by word: a line of several rests on whole ones. */
    private val reels = listOf(first, second).flatMap { SmallText.plain(it).split(' ') }.filter { it.isNotEmpty() }.map { Reel(Line(it)) }
    private val both = SmallText.plain("$first $second".trim())
    private val passing = Ribbon(Line(both), GLIDE_MS, 0, emblem = false)
    private val sign = Ribbon(Line(both), SIGN_MS, START_MS, emblem = false)

    // ------------------------------------------------------------------ how long each shows everything once

    fun linesMs() = EMBLEM_MS + reels.sumOf { it.ms }
    fun marqueeMs() = sign.ms
    fun orbitMs() = if (glide) passing.ms else EMBLEM_MS + reels.sumOf { it.passMs }
    fun scrollMs(large: Boolean) = ribbon(large, true).ms
    fun waterfallMs() = linesMs() + (reels.size + 1) * FALL_MS
    fun typeMs(lettersPerS: Double) = lines.indices.sumOf { typeMs(it, lettersPerS) }

    // ------------------------------------------------------------------ layouts

    /** The emblem, then each word in the middle: standing still, or a longer one passing by. Gliding, everything passes over the small emblem. */
    fun orbit(canvas: MatrixCanvas, t: Long, emblem: NameLayouts.Emblem?, brightness: Int, emblemBrightness: Int) {
        if (glide) {
            passing.each(t) { shift -> passing.line.each(shift) { g, x -> put(canvas, g, x, if (emblem == null) MIDDLE_ROW else 2, brightness) } }
            emblem?.draw(canvas, MID.toDouble(), 10.0, MINI, emblemBrightness)
            return
        }
        inTurn(t, listOfNotNull(EMBLEM_MS.takeIf { emblem != null }) + reels.map { it.passMs }) { i, at, fade ->
            val reel = reels.getOrNull(if (emblem == null) i else i - 1)
            if (reel == null) emblem!!.draw(canvas, MID.toDouble(), MID.toDouble(), FULL, (emblemBrightness * fade).roundToInt())
            else if (reel.still) reel.draw(canvas, at, brightness * fade) { MIDDLE_ROW }
            else reel.line.each(LAST - (at / PASS_MS).toInt()) { g, x -> put(canvas, g, x, MIDDLE_ROW, brightness) }
        }
    }

    /** The emblem alone in its ring, then small above the lines, each in turn; the [edge] is whole or, beside words that need the width, gone. */
    fun card(canvas: MatrixCanvas, t: Long, emblem: NameLayouts.Emblem?, edge: Boolean, brightness: Int, emblemBrightness: Int) {
        inTurn(t, listOfNotNull(EMBLEM_MS.takeIf { emblem != null }) + reels.map { it.ms }) { i, at, fade ->
            val reel = reels.getOrNull(if (emblem == null) i else i - 1)
            if (reel == null) {
                emblem!!.draw(canvas, MID.toDouble(), MID.toDouble(), if (edge) RINGED else FULL, (emblemBrightness * fade).roundToInt())
                if (edge) rim(canvas, (EDGE * fade).roundToInt())
                return@inTurn
            }
            // The small emblem stays on from line to line; it fades only beside the emblem's own turn.
            val first = i == 1 && at < reel.ms / 2
            val last = i == reels.size && at >= reel.ms / 2
            val around = if (emblem != null && (first || last)) fade else 1.0
            emblem?.draw(canvas, MID.toDouble(), 2.0, MINI, (emblemBrightness * around).roundToInt())
            reel.draw(canvas, at, brightness * fade) { if (emblem == null) MIDDLE_ROW else 6 }
            if (edge && emblem == null) rim(canvas, EDGE) { _, y -> clearOfLine(y) }
        }
    }

    /** One ribbon gliding past: the emblem, resting in the middle first, then everything in large (5×7) or small letters. */
    fun scroll(canvas: MatrixCanvas, t: Long, emblem: NameLayouts.Emblem?, large: Boolean, brightness: Int, emblemBrightness: Int) {
        val r = ribbon(large, emblem != null)
        r.each(t) { shift ->
            r.line.each(shift) { g, x -> put(canvas, g, x, MID - g.size / 2, brightness) }
            val x = shift + MID - r.lead
            if (emblem != null && x in -MID..LAST + MID) emblem.draw(canvas, (if (rtl) LAST - x else x).toDouble(), MID.toDouble(), FULL, emblemBrightness)
        }
    }

    /** One or two initials, 5×7, or two slimmer ones where the [halo], the whole edge, goes round them. */
    fun initials(canvas: MatrixCanvas, letters: Int, halo: Boolean, brightness: Int) {
        val shown = SmallText.plain(initials).take(letters)
        val slim = halo && shown.length > 1
        val line = Line(shown, large = !slim)
        line.each((canvas.size - line.width) / 2) { g, x -> put(canvas, if (slim) SmallToys.tall(g) else g, x, 3, brightness) }
        if (halo) rim(canvas, EDGE)
    }

    /** Emblem and lines come down in turn: each rests in the middle to be read, then drops away, letter after letter, as the next falls in [gap] rows behind. */
    fun waterfall(canvas: MatrixCanvas, t: Long, emblem: NameLayouts.Emblem?, gap: Int, brightness: Int, emblemBrightness: Int) {
        val items: List<Reel?> = (if (emblem != null) listOf(null) else emptyList()) + reels
        if (items.isEmpty()) return
        val drop = gap + 2
        fun fallen(p: Double) = (drop * smooth(p)).roundToInt()
        fun item(k: Int, at: Long, falling: Double, incoming: Boolean) {
            val reel = items[k]
            val from = if (incoming) -drop else 0
            if (reel == null) emblem!!.draw(canvas, MID.toDouble(), (MID + from + fallen(falling)).toDouble(), FULL, emblemBrightness)
            else reel.draw(canvas, at, brightness.toDouble()) { d -> MIDDLE_ROW + from + fallen(falling * (1 + STAGGER) - STAGGER * (d + MID) / LAST) }
        }
        val rest = items.map { it?.ms ?: EMBLEM_MS }
        var at = t % rest.sumOf { it + FALL_MS }
        for (k in items.indices) {
            if (at < rest[k]) return item(k, at, 0.0, false)
            at -= rest[k]
            if (at < FALL_MS) {
                val p = at.toDouble() / FALL_MS
                item(k, rest[k] - 1, p, false)
                return item((k + 1) % items.size, 0, p, true)
            }
            at -= FALL_MS
        }
    }

    /** Typed letter by letter with a thin [cursor], the newest letters in view; the next line replaces the last. */
    fun typewriter(canvas: MatrixCanvas, t: Long, emblem: NameLayouts.Emblem?, lettersPerS: Double, cursor: Boolean, brightness: Int, emblemBrightness: Int) {
        emblem?.draw(canvas, MID.toDouble(), 2.0, MINI, emblemBrightness)
        // Under an emblem the line sits lower, where the circle is narrower.
        val margin = if (emblem == null) 0 else 1
        val y = if (emblem == null) MIDDLE_ROW else 6
        inTurn(t, lines.indices.map { typeMs(it, lettersPerS) }) { i, at, _ ->
            val line = lines[i]
            val typed = (1 + at / stepMs(lettersPerS)).toInt().coerceAtMost(line.glyphs.size)
            val end = line.lefts[typed - 1] + line.glyphs[typed - 1][0].length
            val tail = if (cursor) CURSOR[0].length + 1 else 0
            val room = canvas.size - 2 * margin
            val x = if (line.width + tail <= room) (canvas.size - line.width - tail) / 2 else minOf(margin, canvas.size - margin - end - tail)
            for (k in 0 until typed) if (x + line.lefts[k] >= margin) put(canvas, line.glyphs[k], x + line.lefts[k], y, brightness)
            if (cursor && (typed < line.glyphs.size || at / BLINK_MS % 2 == 0L)) put(canvas, CURSOR, x + end + 1, y, brightness)
        }
    }

    /** Everything running past between two rows of chasing bulbs. */
    fun marquee(canvas: MatrixCanvas, t: Long, bulbs: Int, chase: Double, brightness: Int) {
        sign.each(t) { shift -> sign.line.each(shift) { g, x -> put(canvas, g, x, MIDDLE_ROW, brightness) } }
        val every = when { bulbs < 15 -> 9; bulbs < 22 -> 6; bulbs < 30 -> 4; else -> 3 } // whole numbers of them round the edge
        val step = (t / 1000.0 * chase).toInt()
        canvas.circlePath().forEachIndexed { i, (x, y) -> if (clearOfLine(y) && (i - step).mod(every) < every / 2) canvas.light(x, y, brightness) }
    }

    /** The lines (after the emblem), faint until the light sweeping along the floor below passes under each letter. */
    fun spotlight(canvas: MatrixCanvas, t: Long, emblem: NameLayouts.Emblem?, beam: Double, sweepMs: Long, brightness: Int, emblemBrightness: Int) {
        val half = (beam / 2).roundToInt().coerceIn(1, 4)
        val x0 = (MID - (MID - 1) * cos(PI * (t % (2 * sweepMs)) / sweepMs)).roundToInt()
        inTurn(t, listOfNotNull(EMBLEM_MS.takeIf { emblem != null }) + reels.map { it.ms }) { i, at, fade ->
            val reel = reels.getOrNull(if (emblem == null) i else i - 1)
            if (reel == null) return@inTurn emblem!!.draw(canvas, MID.toDouble(), MID.toDouble(), FULL, (emblemBrightness * fade).roundToInt())
            val (shift, moving) = reel.at(at)
            reel.line.each(shift) { g, x ->
                val near = abs(x + g[0].length / 2 - (if (rtl) LAST - x0 else x0)) <= half + 1
                if (moving || inView(x, g)) put(canvas, g, x, 3, (brightness * fade * (if (near) 1.0 else FAINT)).roundToInt(), moving)
            }
            for (x in x0 - half..x0 + half) canvas.light(x, 10, brightness)
        }
    }

    // ------------------------------------------------------------------ parts

    /** A line's letters and where each starts. */
    private class Line(text: String, large: Boolean = false) {
        val glyphs: List<List<String>> = text.map { c -> if (large) BigLetters.glyph(c) ?: PixelFont.glyph(c) else small(c) }
        val lefts: List<Int> = glyphs.runningFold(0) { x, g -> x + g[0].length + 1 }
        val width: Int = maxOf(0, lefts.last() - 1)

        inline fun each(shift: Int, draw: (glyph: List<String>, x: Int) -> Unit) {
            for (i in glyphs.indices) draw(glyphs[i], lefts[i] + shift)
        }

        private fun small(c: Char) = if (c == 'I') SLIM_I else SmallText.PIXEL_EXTRA[c] ?: PixelFont.glyph(c)
    }

    /** A word read in place: standing still if it fits, else moving on a letter at a time, resting on each. */
    private inner class Reel(val line: Line) {
        private val stops: List<Int> =
            if (line.width <= VIEW) listOf((LAST + 1 - line.width) / 2)
            else line.glyphs.indices.map { maxOf(1 - line.lefts[it], LAST - line.width) }.distinct()
        val ms: Long = if (stops.size == 1) STILL_MS else 2 * END_MS + (stops.size - 2) * REST_MS + (stops.size - 1) * SLIDE_MS

        val still = stops.size == 1
        /** Standing still, or passing by once from the right to the left. */
        val passMs: Long = if (still) STILL_MS else (LAST + line.width) * PASS_MS

        /** How far the line is moved at [t], and whether it is between two rests. */
        fun at(t: Long): Pair<Int, Boolean> {
            var left = t
            for (i in stops.indices) {
                val rest = if (i == 0 || i == stops.lastIndex) END_MS else REST_MS
                if (left < rest || i == stops.lastIndex) return stops[i] to false
                left -= rest
                if (left < SLIDE_MS) return (stops[i] + (stops[i + 1] - stops[i]) * (left + SLIDE_MS / 8) / SLIDE_MS.toDouble()).roundToInt() to true
                left -= SLIDE_MS
            }
            return stops.last() to false
        }

        /** Drawn at [t], each letter's top at [row] of its distance from the middle. */
        fun draw(canvas: MatrixCanvas, t: Long, brightness: Double, row: (Int) -> Int) {
            val (shift, moving) = at(t)
            line.each(shift) { g, x -> if (moving || inView(x, g)) put(canvas, g, x, row(x + g[0].length / 2 - MID), brightness.roundToInt(), moving) }
        }
    }

    /** A line running past without end, resting [restMs] where it starts; [emblem] leaves the emblem its own place first. */
    private class Ribbon(val line: Line, private val stepMs: Long, private val restMs: Long, emblem: Boolean) {
        /** Where the letters start. */
        val lead = if (emblem) LAST + 2 else 1
        private val period = lead + line.width + GAP
        val ms = restMs + period * stepMs

        inline fun each(t: Long, draw: (shift: Int) -> Unit) {
            val moved = ((t % ms - restMs).coerceAtLeast(0) / stepMs).toInt()
            draw(lead - moved)
            draw(lead - moved + period)
        }
    }

    private fun ribbon(large: Boolean, emblem: Boolean) = ribbons.getOrPut(large to emblem) { Ribbon(Line(both, large), if (large) LARGE_MS else SMALL_MS, if (emblem) EMBLEM_MS else START_MS, emblem) }
    private val ribbons = HashMap<Pair<Boolean, Boolean>, Ribbon>()

    /** Which of the turns [ms] long is on at [t], how far in, and its fade between turns (none on the very first: the light's own In). */
    private inline fun inTurn(t: Long, ms: List<Long>, draw: (index: Int, at: Long, fade: Double) -> Unit) {
        if (ms.isEmpty()) return
        var at = t % ms.sum()
        for ((i, d) in ms.withIndex()) {
            if (at < d) return draw(i, at, if (ms.size == 1) 1.0 else (minOf(if (t < d && i == 0) d else at + 16, d - at) / FADE_MS).coerceIn(0.0, 1.0))
            at -= d
        }
    }

    /** [glyph] at column [x] as read (mirrored right to left); [clip] keeps it inside the reel's window. */
    private fun put(canvas: MatrixCanvas, glyph: List<String>, x: Int, y: Int, brightness: Int, clip: Boolean = false) {
        val left = if (rtl) canvas.size - x - glyph[0].length else x
        glyph.forEachIndexed { dy, row -> row.forEachIndexed { dx, c -> if (c == '#' && (!clip || left + dx in 1 until LAST)) canvas.light(left + dx, y + dy, brightness) } }
    }

    private fun inView(x: Int, glyph: List<String>) = x >= 1 && x + glyph[0].length <= LAST

    private fun clearOfLine(y: Int) = y <= 2 || y >= LAST - 2

    private inline fun rim(canvas: MatrixCanvas, brightness: Int, where: (x: Int, y: Int) -> Boolean = { _, _ -> true }) {
        for ((x, y) in canvas.circlePath().filter { (x, y) -> where(x, y) }) canvas.light(x, y, brightness)
    }

    private companion object {
        const val MID = 6
        const val LAST = 12
        /** LEDs across a resting line may take: three letters. */
        const val VIEW = 11
        const val MIDDLE_ROW = 4
        val SLIM_I = List(5) { "#" }
        val CURSOR = List(5) { "#" }
        const val EDGE = 180
        /** Emblem scales: its full-size and its small shape. */
        const val FULL = 0.66
        const val MINI = 0.4
        /** Inside a whole ring. */
        const val RINGED = 0.43
        /** Under this a letter stays visible beside a lit one, however crisp. */
        const val FAINT = 0.12

        const val EMBLEM_MS = 1200L
        const val STILL_MS = 1400L
        const val END_MS = 700L
        const val REST_MS = 280L
        const val SLIDE_MS = 160L
        const val FADE_MS = 260.0
        const val FALL_MS = 620L
        const val STAGGER = 0.6
        const val START_MS = 700L
        const val LARGE_MS = 70L
        const val SMALL_MS = 85L
        const val SIGN_MS = 85L
        const val GLIDE_MS = 105L
        const val PASS_MS = 95L
        /** Dark LEDs before a ribbon comes round again. */
        const val GAP = 6
        const val BLINK_MS = 450L
        const val LINE_REST_MS = 800L

        /** One line of letters needs longer to read than a whole name: typed a little slower. */
        fun stepMs(lettersPerS: Double) = (1400 / lettersPerS).toLong()
    }

    private fun typeMs(line: Int, lettersPerS: Double) =
        lines[line].glyphs.size * stepMs(lettersPerS) + LINE_REST_MS * (if (line == lines.lastIndex) 2 else 1)
}
