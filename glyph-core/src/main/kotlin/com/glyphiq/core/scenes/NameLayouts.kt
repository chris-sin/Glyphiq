package com.glyphiq.core.scenes

import com.glyphiq.core.device.COMPACT_BELOW
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.circlePath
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
 * A small matrix ([MatrixSurface.compact][com.glyphiq.core.device.MatrixSurface.compact], the Phone (4a) Pro's 13×13) has its own version of each: [SmallNames].
 */
class NameLayouts(
    first: String,
    second: String = "",
    private val glide: Boolean = false,
    private val rtl: Boolean = false,
    /** Whether [second] belongs to the name (a surname) and gives an initial; false for an app's name. */
    private val secondIsName: Boolean = true,
    /** The width of the matrix it draws on. */
    matrixSize: Int = 25,
) {
    private val cursorW = CURSOR[0].length + PixelFont.TRACKING

    /** Draws the emblem centred on (cx, cy) at a scale (1 = about 13 LEDs wide) and brightness. */
    fun interface Emblem {
        fun draw(canvas: MatrixCanvas, cx: Double, cy: Double, scale: Double, brightness: Int)
    }

    val first: String = clean(first)
    val second: String = clean(second)

    private val lines = listOf(this.first, this.second).filter { it.isNotEmpty() }

    /** Both lines as one ("JOHN DOE"). */
    private val both = lines.joinToString(" ")

    private val small = if (matrixSize < COMPACT_BELOW) SmallNames(this.first, this.second, glide, rtl, initials()) else null

    // How long each look needs to show the text once (0 = it fits and stands still).
    private fun lineMs(text: String) = if (PixelFont.width(text) > LINE_FITS) (PixelFont.width(text) + LINE_ENTERS) * LINE_MS else 0L
    private fun arcMs(text: String) = if (glide && text.isNotEmpty()) ((text.length + ARC_LETTERS + 1) * GLIDE_MS).toLong() else 0L
    private fun scrollStepMs(scale: Int) = if (scale >= 2) 55L else 75L

    /** Orbit: both names once. */
    fun orbitMs() = small?.orbitMs() ?: maxOf(arcMs(first), arcMs(second))

    /** Spotlight, Rain: both lines once. */
    fun linesMs() = small?.linesMs() ?: maxOf(lineMs(first), lineMs(second))

    /** Marquee: both lines once. */
    fun marqueeMs() = small?.marqueeMs() ?: linesMs()

    /** Scroll: one pass of everything at [scale]. */
    fun scrollMs(scale: Int) = small?.scrollMs(scale >= 2) ?: ((25 + PixelFont.width(both) * scale + 6) * scrollStepMs(scale))

    /** Waterfall: one cycle with [gap] rows between items. */
    fun waterfallMs(gap: Int) = small?.waterfallMs() ?: (((lines.size + 1) * gap * FALL_MS).toLong() + 600)

    /** Typewriter: typing everything at [lettersPerS], then holding it a moment. */
    fun typeMs(lettersPerS: Double) = small?.typeMs(lettersPerS) ?: (((both.length + 1) / lettersPerS * 1000).toLong() + 1500)

    /** First on the upper arc, second (dimmer) on the lower, the emblem in the middle; two comets circle the edge, passing behind the letters. */
    fun orbit(canvas: MatrixCanvas, t: Long, emblem: Emblem?, brightness: Int, emblemBrightness: Int) {
        small?.let { return it.orbit(canvas, t, emblem, brightness, emblemBrightness) }
        arcText(canvas, first, upper = true, t, brightness)
        arcText(canvas, second, upper = false, t, (brightness * 0.75).roundToInt())
        orbiting(canvas, t, brightness)
        emblem?.draw(canvas, canvas.center, canvas.center, 0.72, emblemBrightness)
    }

    /** The emblem at the top, both lines stacked below, and with [edge] a soft ring breathing with [pulse] (0..1). */
    fun card(canvas: MatrixCanvas, t: Long, emblem: Emblem?, pulse: Double, edge: Boolean, brightness: Int, emblemBrightness: Int) {
        small?.let { return it.card(canvas, t, emblem, edge, brightness, emblemBrightness) }
        emblem?.draw(canvas, canvas.center, 6.2, 0.62, emblemBrightness)
        stacked(canvas, t, emblem != null, brightness)
        if (edge) canvas.rim((110 + 70 * pulse).roundToInt()) // solid when crisp; the pulse shows in shading
    }

    /** Everything gliding across under the emblem, in large ([scale] 2) or small letters. */
    fun scroll(canvas: MatrixCanvas, t: Long, emblem: Emblem?, scale: Int, brightness: Int, emblemBrightness: Int) {
        small?.let { return it.scroll(canvas, t, emblem, scale >= 2, brightness, emblemBrightness) }
        val text = both.let { if (rtl) it.reversed() else it }
        val w = PixelFont.width(text) * scale
        val span = canvas.size + w + 6
        val h = PixelFont.HEIGHT * scale
        emblem?.draw(canvas, canvas.center, 5.6, 0.62, emblemBrightness)
        val moved = ((t / scrollStepMs(scale)) % span).toInt()
        val y = if (emblem != null) 11 + (10 - h) / 2 else (canvas.size - h) / 2
        canvas.text(text, if (rtl) moved - w else canvas.size - moved, y, brightness, scale = scale)
    }

    /** Up to [letters] initials, large, and with [halo] a ring that breathes and brightens with [pulse] (0..1). */
    fun initials(canvas: MatrixCanvas, t: Long, pulse: Double, letters: Int, halo: Boolean, brightness: Int) {
        small?.let { return it.initials(canvas, letters, halo, brightness) }
        val shown = initials(letters).let { if (rtl) it.reversed() else it }
        val scale = if (shown.length == 1) 3 else 2
        val w = PixelFont.width(shown) * scale
        canvas.text(shown, ((canvas.size - w) / 2.0).roundToInt(), ((canvas.size - PixelFont.HEIGHT * scale) / 2.0).roundToInt(), brightness, scale = scale)
        if (!halo) return
        val breathe = 0.5 + 0.5 * sin(2 * PI * t / 3000.0)
        canvas.rim((90 + 30 * breathe + 110 * pulse).roundToInt()) // solid when crisp; breath and pulse show in shading
    }

    /** The first letter of up to [count] words of the name; "?" if there is none. */
    private fun initials(count: Int = 2) = (if (secondIsName) listOf(first, second) else listOf(first)).flatMap { it.split(' ') }.filter { it.isNotEmpty() }
        .take(count).mapNotNull { p -> p.firstOrNull { it.isLetterOrDigit() } }.joinToString("").ifEmpty { "?" }

    /** Top to bottom, as read: emblem, first, second, then round again, flowing down, [gap] rows apart. */
    fun waterfall(canvas: MatrixCanvas, t: Long, emblem: Emblem?, gap: Int, brightness: Int, emblemBrightness: Int) {
        small?.let { return it.waterfall(canvas, t, emblem, gap, brightness, emblemBrightness) }
        val items = (if (emblem != null) listOf<String?>(null) else emptyList()) + lines
        if (items.isEmpty()) return
        val cycle = items.size * gap
        val off = (t.toDouble() / FALL_MS) % cycle
        val n = canvas.size
        for (k in -items.size * 3..items.size * 3) {
            val top = off + k * gap - cycle
            val mid = top + 2.5
            if (mid < -3 || mid > n + 2) continue
            val edge = (minOf(mid - 1.0, n - 2.0 - mid) / 5.0).coerceIn(0.0, 1.0)
            if (edge <= 0) continue
            val item = items[k.mod(items.size)]
            if (item == null) {
                emblem?.draw(canvas, canvas.center, mid, 0.45, (emblemBrightness * edge).roundToInt())
            } else {
                line(canvas, item, top.roundToInt(), t, (brightness * edge).roundToInt())
            }
        }
    }

    /**
     * Typed out letter by letter ([lettersPerS]), first line then second, with a block [cursor]
     * after the last letter (blinking once all is typed). A line too wide for the circle slides
     * along as it's typed, so the newest letter stays in view.
     */
    fun typewriter(canvas: MatrixCanvas, t: Long, emblem: Emblem?, lettersPerS: Double, cursor: Boolean, brightness: Int, emblemBrightness: Int) {
        small?.let { return it.typewriter(canvas, t, emblem, lettersPerS, cursor, brightness, emblemBrightness) }
        emblem?.draw(canvas, canvas.center, 6.2, 0.62, emblemBrightness)
        val typed = (t / 1000.0 * lettersPerS).toInt()
        val rows = rows(emblem != null)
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
            val x = if (full <= LINE_FITS) (canvas.size - full) / 2 else minOf(4, LINE_ENTERS - now)
            drawTyped(canvas, shown, showCursor, x, rows[i], brightness)
            if (typing) break
        }
    }

    /** A border of chasing bulbs ([bulbs] of them, [chase] steps a second) around both lines. */
    fun marquee(canvas: MatrixCanvas, t: Long, bulbs: Int, chase: Double, brightness: Int) {
        small?.let { return it.marquee(canvas, t, bulbs, chase, brightness) }
        stacked(canvas, t, false, brightness)
        val step = (t / 1000.0 * chase).toInt()
        val r = 11.3
        for (i in 0 until bulbs) {
            val a = 2 * PI * i / bulbs
            val lit = (i + step) % 3 == 0
            val b = if (lit) brightness else brightness / 5
            val x = canvas.center + r * sin(a)
            val y = canvas.center - r * cos(a)
            canvas.disc(0.8, b, x, y)
        }
    }

    /** The lines (and emblem) lit faintly while a soft beam [beam] LEDs wide sweeps across and back, lighting them. */
    fun spotlight(canvas: MatrixCanvas, t: Long, emblem: Emblem?, beam: Double, sweepMs: Long, brightness: Int, emblemBrightness: Int) {
        small?.let { return it.spotlight(canvas, t, emblem, beam, sweepMs, brightness, emblemBrightness) }
        val scratch = MatrixCanvas(canvas.surface)
        emblem?.draw(scratch, scratch.center, 6.2, 0.62, emblemBrightness)
        stacked(scratch, t, emblem != null, brightness)
        val p = (t % (2 * sweepMs)).toDouble() / sweepMs
        val s = if (p < 1) p else 2 - p
        val bx = -4.0 + (canvas.size + 8) * (0.5 - 0.5 * cos(PI * s))
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val v = scratch.get(x, y)
            if (v == 0) continue
            val d = (x - bx) / beam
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
        val rows = rows(underEmblem)
        lines.forEachIndexed { i, text -> line(canvas, text, rows[i], t, if (i == 0) brightness else (brightness * 0.7).roundToInt()) }
    }

    /** [text] then, with [cursor], a block, from [x] (mirrored for right to left). */
    private fun drawTyped(canvas: MatrixCanvas, text: String, cursor: Boolean, x: Int, y: Int, brightness: Int) {
        val glyphs = text.map { PixelFont.glyph(it) to brightness } + if (cursor) listOf(CURSOR to brightness * 2 / 3) else emptyList()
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
            val g = PixelFont.glyph(text[i])
            if (!moving) {
                // Whole LEDs, evenly spaced, on a shallow curve.
                val dx = (slot * (g[0].length + 1)).roundToInt()
                val drop = ARC_ROWS[n][abs(slot).toInt()]
                canvas.sprite(g, canvas.size / 2 + dx - g[0].length / 2, if (upper) drop else canvas.size - drop - g.size, brightness)
                continue
            }
            val a = if (upper) slot * step else PI - slot * step
            val x = canvas.center + ARC_R * sin(a)
            val y = canvas.center - ARC_R * cos(a)
            canvas.sprite(g, (x - g[0].length / 2.0).roundToInt(), (y - g.size / 2.0).roundToInt(), (brightness * fade).roundToInt())
        }
    }

    /** Two comets opposite each other on the edge, hidden near a letter. */
    private fun orbiting(canvas: MatrixCanvas, t: Long, brightness: Int) {
        val edge = canvas.circlePath()
        val open = edge.map { (x, y) -> (y - 2..y + 2).all { yy -> (x - 2..x + 2).all { xx -> canvas.get(xx, yy) == 0 } } }
        val head = (t % ORBIT_MS * edge.size / ORBIT_MS).toInt()
        for (comet in 0..1) for (k in 0 until COMET) {
            val i = Math.floorMod(head + comet * edge.size / 2 - k, edge.size)
            if (open[i]) canvas.light(edge[i].first, edge[i].second, (brightness * (1 - 0.6 * k / COMET)).roundToInt())
        }
    }

    /** [text] centred on row [y], or gliding across if it doesn't fit inside the circle there. */
    private fun line(canvas: MatrixCanvas, text: String, y: Int, t: Long, brightness: Int) {
        val shown = if (rtl) text.reversed() else text
        val w = PixelFont.width(shown)
        if (w <= LINE_FITS) {
            canvas.text(shown, ((canvas.size - w) / 2.0).roundToInt(), y, brightness)
        } else {
            val span = w + LINE_ENTERS
            val moved = ((t / LINE_MS) % span).toInt()
            canvas.text(shown, if (rtl) moved - w + 2 else LINE_ENTERS - moved, y, brightness)
        }
    }

    companion object {
        /** Upper case, single spaces; accents and emoji and other symbols dropped (letters, digits and ' - . & stay). */
        fun clean(s: String) = PixelFont.plain(s).filter { it.isLetterOrDigit() || it.isWhitespace() || it in "'-.&" }
            .trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

        private val CURSOR = listOf("###", "###", "###", "###", "###")
        private const val DIM = 0.25
        private const val ARC_R = 9.9
        /** Letters seen at once on a gliding arc. */
        private const val ARC_LETTERS = 5
        /** The most letters an arc shows standing still. */
        private const val ARC_STILL = 6
        /** How far from the edge's row a still letter stands, by its place from the middle out, for each line length. */
        private val ARC_ROWS = arrayOf(intArrayOf(), intArrayOf(1), intArrayOf(1), intArrayOf(1, 1), intArrayOf(1, 2), intArrayOf(1, 2, 4), intArrayOf(1, 3, 7))
        private const val ORBIT_MS = 3200L
        /** A comet's length, LEDs. */
        private const val COMET = 11
        private const val LETTER_GAP = 4.4
        private const val GLIDE_MS = 380.0
        /** The widest line that stands still, and where a longer one glides in. */
        private const val LINE_FITS = 17
        private const val LINE_ENTERS = 21
        private const val LINE_MS = 70L
        private const val FALL_MS = 95.0
    }
}
