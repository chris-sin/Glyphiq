package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The text layouts of the moment lights (calls and notifications): a [first] line (a first name,
 * or who sent a message) and a [second] (a surname, or the app), laid out around an [Emblem] that
 * the light draws itself (the rocking receiver, the app's icon...). A null emblem means none: the
 * text then takes the middle.
 *
 * Text always reads one way: left to right, or right to left with [rtl]. A line running round the
 * whole circle would read backwards along the bottom, so [orbit] uses two arcs instead.
 *
 * On a small matrix ([MatrixSurface.compact][com.glyphiq.core.device.MatrixSurface.compact], the Phone (4a) Pro's 13×13) one line of
 * letters fits, in the middle: the emblem and the lines take turns there, each held or gliding
 * through once ([turns]), and each layout keeps what makes it its own (the card's edge, the
 * marquee's bulbs, the spotlight's beam, the typed letters, the big initials).
 */
class NameLayouts(
    first: String,
    second: String = "",
    private val glide: Boolean = false,
    private val rtl: Boolean = false,
    /** Whether [second] belongs to the name (a surname) and gives an initial; false for an app's name. */
    private val secondIsName: Boolean = true,
    /** The width of the matrix it draws on. */
    private val matrixSize: Int = 25,
) {
    private val compact = matrixSize < com.glyphiq.core.device.COMPACT_BELOW
    private val cursorGlyph = if (compact) SLIM_CURSOR else CURSOR
    private val cursorW = cursorGlyph[0].length + PixelFont.TRACKING

    /** Draws the emblem centred on (cx, cy) at a scale (1 = about 13 LEDs wide) and brightness. */
    fun interface Emblem {
        fun draw(canvas: MatrixCanvas, cx: Double, cy: Double, scale: Double, brightness: Int)
    }

    val first: String = clean(first)
    val second: String = clean(second)

    private val lines = listOf(this.first, this.second).filter { it.isNotEmpty() }

    /** Both lines as one ("JOHN DOE"). */
    private val both = lines.joinToString(" ")

    // How long each look needs to show the text once (0 = it fits and stands still).
    /** The widest line that stands still: a small matrix's middle rows are its full width. */
    private val lineFits = if (compact) matrixSize else LINE_FITS
    private val lineEnters = if (compact) matrixSize else 21

    private fun lineMs(text: String) = if (PixelFont.width(text) > lineFits) (PixelFont.width(text) + 21) * LINE_MS else 0L
    private fun arcMs(text: String) = if (glide && text.isNotEmpty()) ((text.length + ARC_LETTERS + 1) * GLIDE_MS).toLong() else 0L
    private fun scrollStepMs(scale: Int) = if (scale >= 2) 55L else 75L

    /** Orbit: both names once. */
    fun orbitMs() = if (compact) turnsMs() else maxOf(arcMs(first), arcMs(second))

    /** Card, Marquee, Spotlight: both lines once. */
    fun linesMs() = if (compact) turnsMs() else maxOf(lineMs(first), lineMs(second))

    /** Scroll: one pass of everything at [scale]. */
    fun scrollMs(scale: Int) = (if (compact) EMBLEM_TURN_MS else 0) + (matrixSize + PixelFont.width(both) * scale + 6) * scrollStepMs(scale)

    /** Waterfall: one cycle with [gap] rows between items. */
    fun waterfallMs(gap: Int) = ((lines.size + 1) * gap * FALL_MS).toLong() + 600

    /** Typewriter: typing everything at [lettersPerS], then holding it a moment. */
    fun typeMs(lettersPerS: Double) = ((both.length + 1) / lettersPerS * 1000).toLong() + 1500

    /** First on the upper arc, second (dimmer) on the lower, the emblem in the middle. */
    fun orbit(canvas: MatrixCanvas, t: Long, emblem: Emblem?, brightness: Int, emblemBrightness: Int) {
        if (compact) return turns(canvas, t, emblem, brightness, emblemBrightness)
        arcText(canvas, first, upper = true, t, brightness)
        arcText(canvas, second, upper = false, t, (brightness * 0.75).roundToInt())
        emblem?.draw(canvas, canvas.center, canvas.center, 0.72, emblemBrightness)
    }

    /** The emblem at the top, both lines stacked below, and with [edge] a soft ring breathing with [pulse] (0..1). */
    fun card(canvas: MatrixCanvas, t: Long, emblem: Emblem?, pulse: Double, edge: Boolean, brightness: Int, emblemBrightness: Int) {
        if (compact) {
            turns(canvas, t, emblem, brightness, emblemBrightness)
        } else {
            emblem?.draw(canvas, canvas.center, 6.2, 0.62, emblemBrightness)
            stacked(canvas, t, emblem != null, brightness)
        }
        if (edge) canvas.rim((110 + 70 * pulse).roundToInt()) // solid when crisp; the pulse shows in shading
    }

    /** Everything gliding across under the emblem, in large ([scale] 2) or small letters. */
    fun scroll(canvas: MatrixCanvas, t: Long, emblem: Emblem?, scale: Int, brightness: Int, emblemBrightness: Int) {
        val text = both.let { if (rtl) it.reversed() else it }
        val w = PixelFont.width(text) * scale
        val span = canvas.size + w + 6
        val h = PixelFont.HEIGHT * scale
        var tt = t
        if (compact) {
            // The emblem has its own turn, then the text glides through the middle.
            val emblemMs = if (emblem != null) EMBLEM_TURN_MS else 0L
            tt = t % (emblemMs + span * scrollStepMs(scale))
            if (tt < emblemMs) return turnEmblem(canvas, emblem!!, tt, emblemMs, emblemBrightness)
            tt -= emblemMs
        } else {
            emblem?.draw(canvas, canvas.center, 5.6, 0.62, emblemBrightness)
        }
        val moved = ((tt / scrollStepMs(scale)) % span).toInt()
        val y = if (emblem != null && !compact) 11 + (10 - h) / 2 else (canvas.size - h) / 2
        canvas.text(text, if (rtl) moved - w else canvas.size - moved, y, brightness, scale = scale)
    }

    /** Up to [letters] initials, large, and with [halo] a ring that breathes and brightens with [pulse] (0..1). */
    fun initials(canvas: MatrixCanvas, t: Long, pulse: Double, letters: Int, halo: Boolean, brightness: Int) {
        val shown = (if (secondIsName) listOf(first, second) else listOf(first)).flatMap { it.split(' ') }.filter { it.isNotEmpty() }
            .take(letters).mapNotNull { p -> p.firstOrNull { it.isLetterOrDigit() } }.joinToString("").ifEmpty { "?" }
            .let { if (rtl) it.reversed() else it }
        if (compact) {
            // Room for one big letter: each initial in turn.
            val letter = shown[((t / INITIAL_TURN_MS) % shown.length).toInt()].toString()
            val local = t % INITIAL_TURN_MS
            val fade = if (shown.length == 1) 1.0 else turnFade(local, INITIAL_TURN_MS)
            val w = PixelFont.width(letter) * 2
            canvas.text(letter, (canvas.size - w) / 2, (canvas.size - PixelFont.HEIGHT * 2) / 2, (brightness * fade).roundToInt(), scale = 2)
        } else {
            val scale = if (shown.length == 1) 3 else 2
            val w = PixelFont.width(shown) * scale
            canvas.text(shown, ((canvas.size - w) / 2.0).roundToInt(), ((canvas.size - PixelFont.HEIGHT * scale) / 2.0).roundToInt(), brightness, scale = scale)
        }
        if (!halo) return
        val breathe = 0.5 + 0.5 * sin(2 * PI * t / 3000.0)
        canvas.rim((90 + 30 * breathe + 110 * pulse).roundToInt()) // solid when crisp; breath and pulse show in shading
    }

    /** Top to bottom, as read: emblem, first, second, then round again, flowing down, [gap] rows apart. */
    fun waterfall(canvas: MatrixCanvas, t: Long, emblem: Emblem?, gap: Int, brightness: Int, emblemBrightness: Int) {
        val items = (if (emblem != null) listOf<String?>(null) else emptyList()) + lines
        if (items.isEmpty()) return
        val g = if (compact) maxOf(7, gap * canvas.size / 25) else gap
        val cycle = items.size * g
        val off = (t.toDouble() / FALL_MS) % cycle
        val n = canvas.size
        for (k in -items.size * 3..items.size * 3) {
            val top = off + k * g - cycle
            val mid = top + 2.5
            if (mid < -3 || mid > n + 2) continue
            val edge = (minOf(mid - 1.0, n - 2.0 - mid) / (if (compact) 3.0 else 5.0)).coerceIn(0.0, 1.0)
            if (edge <= 0) continue
            val item = items[k.mod(items.size)]
            if (item == null) {
                emblem?.draw(canvas, canvas.center, mid, if (compact) 0.4 else 0.45, (emblemBrightness * edge).roundToInt())
            } else {
                val w = PixelFont.width(item)
                if (compact && w > lineFits) {
                    // Too wide to stand still: it glides across as it falls, in view the whole way.
                    val p = ((mid + 3) / (n + 5)).coerceIn(0.0, 1.0)
                    val shown = if (rtl) item.reversed() else item
                    val x = if (rtl) (-w + p * (w + n)).roundToInt() else (n - p * (w + n)).roundToInt()
                    canvas.text(shown, x, top.roundToInt(), (brightness * edge).roundToInt())
                } else {
                    line(canvas, item, top.roundToInt(), t, (brightness * edge).roundToInt())
                }
            }
        }
    }

    /**
     * Typed out letter by letter ([lettersPerS]), first line then second, with a block [cursor]
     * after the last letter (blinking once all is typed). A line too wide for the circle slides
     * along as it's typed, so the newest letter stays in view.
     */
    fun typewriter(canvas: MatrixCanvas, t: Long, emblem: Emblem?, lettersPerS: Double, cursor: Boolean, brightness: Int, emblemBrightness: Int) {
        if (!compact) emblem?.draw(canvas, canvas.center, 6.2, 0.62, emblemBrightness)
        val typed = (t / 1000.0 * lettersPerS).toInt()
        val rows = if (compact) IntArray(2) { middle(canvas) } else rows(emblem != null)
        // A small matrix has one line: the line being typed replaces the one before.
        val current = if (compact) currentTyped(typed) else -1
        var offset = 0
        for ((i, text) in lines.withIndex()) {
            val count = (typed - offset).coerceIn(0, text.length)
            offset += text.length + 1
            if (count == 0 && i > 0) break
            val typing = count < text.length
            val last = typing || i == lines.lastIndex
            val showCursor = cursor && last && (typing || (t / 450) % 2 == 0L)
            val shown = text.take(count)
            // Centred on the finished line (letters never shift), or sliding to keep the newest in view.
            val full = PixelFont.width(text) + if (cursor) cursorW else 0
            val now = PixelFont.width(shown) + if (showCursor) cursorW else 0
            val x = if (full <= lineFits) (canvas.size - full) / 2 else minOf(if (compact) 1 else 4, lineEnters - now)
            if (current < 0 || i == current) drawTyped(canvas, shown, showCursor, x, rows[i], brightness)
            if (typing) break
        }
    }

    /** A border of chasing bulbs ([bulbs] of them, [chase] steps a second) around both lines. */
    fun marquee(canvas: MatrixCanvas, t: Long, bulbs: Int, chase: Double, brightness: Int) {
        stacked(canvas, t, false, brightness)
        val step = (t / 1000.0 * chase).toInt()
        val r = if (compact) canvas.center - 0.4 else 11.3
        val count = if (compact) minOf(bulbs, (2 * PI * r / 2.2).toInt()) else bulbs
        for (i in 0 until count) {
            val a = 2 * PI * i / count
            val lit = (i + step) % 3 == 0
            val b = if (lit) brightness else brightness / 5
            val x = canvas.center + r * sin(a)
            val y = canvas.center - r * cos(a)
            if (compact) canvas.light(x.roundToInt(), y.roundToInt(), b) else canvas.disc(0.8, b, x, y)
        }
    }

    /** The lines (and emblem) lit faintly while a soft beam [beam] LEDs wide sweeps across and back, lighting them. */
    fun spotlight(canvas: MatrixCanvas, t: Long, emblem: Emblem?, beam: Double, sweepMs: Long, brightness: Int, emblemBrightness: Int) {
        val scratch = MatrixCanvas(canvas.surface)
        if (compact) {
            turns(scratch, t, emblem, brightness, emblemBrightness)
        } else {
            emblem?.draw(scratch, scratch.center, 6.2, 0.62, emblemBrightness)
            stacked(scratch, t, emblem != null, brightness)
        }
        val p = (t % (2 * sweepMs)).toDouble() / sweepMs
        val s = if (p < 1) p else 2 - p
        val bx = -4.0 + (canvas.size + 8) * (0.5 - 0.5 * cos(PI * s))
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val v = scratch.get(x, y)
            if (v == 0) continue
            val d = (x - bx) / (if (compact) maxOf(1.5, beam * canvas.size / 25) else beam)
            canvas.light(x, y, (v * (DIM + (1 - DIM) * exp(-d * d))).roundToInt())
        }
    }

    /** The rows two stacked lines sit on: under an emblem, or centred. */
    private fun rows(underEmblem: Boolean) = when {
        underEmblem -> intArrayOf(11, 17)
        lines.size < 2 -> intArrayOf(10, 10)
        else -> intArrayOf(7, 13)
    }

    private fun stacked(canvas: MatrixCanvas, t: Long, underEmblem: Boolean, brightness: Int) {
        if (compact) return turns(canvas, t, null, brightness, 0)
        val rows = rows(underEmblem)
        lines.forEachIndexed { i, text -> line(canvas, text, rows[i], t, if (i == 0) brightness else (brightness * 0.7).roundToInt()) }
    }

    /** [text] then, with [cursor], a block, from [x] (mirrored for right to left). */
    private fun drawTyped(canvas: MatrixCanvas, text: String, cursor: Boolean, x: Int, y: Int, brightness: Int) {
        val glyphs = text.map { PixelFont.glyph(it) to brightness } + if (cursor) listOf(cursorGlyph to brightness * 2 / 3) else emptyList()
        val shown = if (rtl) glyphs.reversed() else glyphs
        val w = shown.sumOf { it.first[0].length + PixelFont.TRACKING } - PixelFont.TRACKING
        var cx = if (rtl) canvas.size - x - w else x
        for ((g, b) in shown) {
            canvas.sprite(g, cx, y, b)
            cx += g[0].length + PixelFont.TRACKING
        }
    }

    /**
     * [text] on the [upper] or lower arc of the edge, letters upright, reading in one direction on
     * either arc. With [glide] it glides through the arc like a ticker, in the reading direction.
     * Without, it never moves: centred, up to [ARC_STILL] letters, a longer one cut short with a dot.
     */
    private fun arcText(canvas: MatrixCanvas, full: String, upper: Boolean, t: Long, brightness: Int) {
        if (full.isEmpty()) return
        val text = if (glide || full.length <= ARC_STILL) full else full.take(ARC_STILL - 1).trimEnd() + "."
        val step = LETTER_GAP / ARC_R
        val n = text.length
        val moving = glide
        val half = if (moving) ARC_LETTERS / 2.0 else ARC_STILL / 2.0
        val tape = if (moving) n + ARC_LETTERS + 1 else n
        val phase = if (moving) (t.toDouble() / GLIDE_MS) % tape else 0.0
        for (i in 0 until n) {
            // Slot along the arc in letters: 0 = the middle, positive = to the right.
            var slot = if (moving) {
                val p = i - phase + ARC_LETTERS / 2.0 + 1
                ((p % tape) + tape) % tape - ARC_LETTERS / 2.0 - 1
            } else {
                i - (n - 1) / 2.0
            }
            if (rtl) slot = -slot
            val fade = (half + 0.5 - abs(slot)).coerceIn(0.0, 1.0)
            if (fade <= 0) continue
            val a = if (upper) slot * step else PI - slot * step
            val x = canvas.center + ARC_R * sin(a)
            val y = canvas.center - ARC_R * cos(a)
            val g = PixelFont.glyph(text[i])
            canvas.sprite(g, (x - g[0].length / 2.0).roundToInt(), (y - g.size / 2.0).roundToInt(), (brightness * fade).roundToInt())
        }
    }

    /** [text] centred on row [y], or gliding across if it doesn't fit inside the circle there. */
    private fun line(canvas: MatrixCanvas, text: String, y: Int, t: Long, brightness: Int) {
        val shown = if (rtl) text.reversed() else text
        val w = PixelFont.width(shown)
        if (w <= lineFits) {
            canvas.text(shown, ((canvas.size - w) / 2.0).roundToInt(), y, brightness)
        } else {
            val span = w + lineEnters
            val moved = ((t / LINE_MS) % span).toInt()
            canvas.text(shown, if (rtl) moved - w + (if (compact) 0 else 2) else lineEnters - moved, y, brightness)
        }
    }

    // ------------------------------------------------------------------ small matrix

    /** The emblem (if any), then each line: what takes turns in the middle of a small matrix. */
    private fun turnItems(emblem: Boolean): List<String?> = (if (emblem) listOf<String?>(null) else emptyList()) + lines

    /** How long one takes its turn: the emblem and a line that fits are held, a longer line glides through once. */
    private fun turnMs(item: String?): Long = when {
        item == null -> EMBLEM_TURN_MS
        PixelFont.width(item) <= lineFits -> LINE_TURN_MS
        else -> (PixelFont.width(item) + lineEnters) * LINE_MS
    }

    /** One round of [turns], counting an emblem's turn (a pass may run a little long without one, never short). */
    fun turnsMs(): Long = turnItems(true).sumOf { turnMs(it) }

    /** The row a line of letters sits on: the middle. */
    private fun middle(canvas: MatrixCanvas) = (canvas.size - PixelFont.HEIGHT) / 2

    /** The emblem and the lines in turn, each in the middle of the matrix. */
    private fun turns(canvas: MatrixCanvas, t: Long, emblem: Emblem?, brightness: Int, emblemBrightness: Int) {
        val items = turnItems(emblem != null)
        if (items.isEmpty()) return
        var at = t % items.sumOf { turnMs(it) }
        // The very first turn comes in with the light's own In: no fade of its own on top.
        val first = t < turnMs(items[0])
        for ((i, item) in items.withIndex()) {
            val d = turnMs(item)
            if (at >= d) {
                at -= d
                continue
            }
            if (item == null) return turnEmblem(canvas, emblem!!, at, d, emblemBrightness, first)
            val b = if (item == lines.firstOrNull() && i <= 1) brightness else (brightness * 0.8).roundToInt()
            if (PixelFont.width(item) <= lineFits) {
                line(canvas, item, middle(canvas), 0, (b * turnFade(at, d, first)).roundToInt())
            } else {
                line(canvas, item, middle(canvas), at, b)
            }
            return
        }
    }

    private fun turnEmblem(canvas: MatrixCanvas, emblem: Emblem, at: Long, d: Long, brightness: Int, first: Boolean = false) =
        emblem.draw(canvas, canvas.center, canvas.center, SMALL_EMBLEM * canvas.size / 13.0, (brightness * turnFade(at, d, first)).roundToInt())

    /** 0..1: fading in at the start of a turn [d] long (unless it's the [first]) and out at its end. */
    private fun turnFade(at: Long, d: Long, first: Boolean = false) =
        (minOf(if (first) d else at, d - at).toDouble() / TURN_FADE_MS).coerceIn(0.0, 1.0)

    /** Which line the typewriter is on after [typed] letters. */
    private fun currentTyped(typed: Int): Int {
        var offset = 0
        for ((i, text) in lines.withIndex()) {
            offset += text.length + 1
            if (typed < offset) return i
        }
        return lines.lastIndex
    }

    companion object {
        /** Upper case, single spaces; emoji and other symbols dropped (letters, digits and ' - . & stay). */
        fun clean(s: String) = s.uppercase().filter { it.isLetterOrDigit() || it.isWhitespace() || it in "'-.&" }
            .trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

        private val CURSOR = listOf("###", "###", "###", "###", "###")
        private val SLIM_CURSOR = listOf("#", "#", "#", "#", "#")
        private const val DIM = 0.25
        private const val ARC_R = 9.9
        /** Letters seen at once on a gliding arc. */
        private const val ARC_LETTERS = 5
        /** The most letters an arc shows standing still. */
        private const val ARC_STILL = 6
        private const val LETTER_GAP = 4.4
        private const val GLIDE_MS = 380.0
        private const val LINE_FITS = 17
        private const val LINE_MS = 70L
        private const val FALL_MS = 95.0

        private const val EMBLEM_TURN_MS = 1400L
        private const val LINE_TURN_MS = 1800L
        private const val INITIAL_TURN_MS = 1200L
        private const val TURN_FADE_MS = 150L
        /** The emblem's scale on a 13×13 matrix, when it has the middle to itself. */
        private const val SMALL_EMBLEM = 0.66
    }
}
