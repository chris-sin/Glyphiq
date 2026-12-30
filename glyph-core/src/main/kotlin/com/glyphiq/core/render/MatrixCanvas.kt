package com.glyphiq.core.render

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.device.MatrixSurface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Drawing surface for a dot matrix of any size. Anything drawn where there is no LED is dropped,
 * so what you see in a preview is exactly what the phone can show.
 *
 * Overlapping draws keep the brighter value (LEDs add light, they don't paint over each other).
 */
class MatrixCanvas(val surface: MatrixSurface) {

    val size: Int get() = surface.size
    val center: Double get() = (size - 1) / 2.0

    private val pixels = IntArray(surface.channelCount)

    /** The frame being drawn, for stages that rework it whole ([transition]). */
    internal val raw: IntArray get() = pixels

    /** LEDs of letters and sprites: placed one by one, so [crisp] never takes one for a stray dot. */
    private val placed = BooleanArray(surface.channelCount)

    /** LEDs drawn as a second level on purpose ([second]). */
    private val seconds = IntArray(surface.channelCount)

    fun clear() {
        pixels.fill(0)
        seconds.fill(0)
        placed.fill(false)
    }

    fun set(x: Int, y: Int, brightness: Int) {
        if (!surface.isLed(x, y)) return
        pixels[y * size + x] = brightness.coerceIn(0, MAX_BRIGHTNESS)
    }

    fun light(x: Int, y: Int, brightness: Int = MAX_BRIGHTNESS) {
        if (!surface.isLed(x, y)) return
        val i = y * size + x
        val v = brightness.coerceIn(0, MAX_BRIGHTNESS)
        if (v > pixels[i]) pixels[i] = v
    }

    /** Text LEDs that fell outside the circle since the canvas was made (tests check faces lose none). */
    internal var lostText = 0
        private set

    /** Lights an LED of a letter, digit or sprite, counting it in [lostText] if there is no LED there. */
    internal fun lightText(x: Int, y: Int, brightness: Int) {
        if (surface.isLed(x, y)) placed[y * size + x] = true else lostText++
        light(x, y, brightness)
    }

    /** Lights a dark LED at a second level that is part of the drawing (a beam, the unfilled part of a gauge): [crisp] leaves it as it is. */
    internal fun second(x: Int, y: Int, brightness: Int) {
        if (get(x, y) > 0 || !surface.isLed(x, y)) return
        light(x, y, brightness)
        seconds[y * size + x] = brightness
    }

    fun get(x: Int, y: Int): Int = if (surface.isLed(x, y)) pixels[y * size + x] else 0

    fun fill(brightness: Int) {
        for (y in 0 until size) for (x in 0 until size) light(x, y, brightness)
    }

    fun rect(x: Int, y: Int, w: Int, h: Int, brightness: Int = MAX_BRIGHTNESS, filled: Boolean = true) {
        for (yy in y until y + h) for (xx in x until x + w) {
            if (filled || yy == y || yy == y + h - 1 || xx == x || xx == x + w - 1) light(xx, yy, brightness)
        }
    }

    /** Bresenham line. */
    fun line(x0: Int, y0: Int, x1: Int, y1: Int, brightness: Int = MAX_BRIGHTNESS) {
        var x = x0
        var y = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            light(x, y, brightness)
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
    }

    /** Anti-aliased ring of [radius] around ([cx], [cy]); defaults to the matrix centre. */
    fun ring(
        radius: Double,
        brightness: Int = MAX_BRIGHTNESS,
        thickness: Double = 1.0,
        cx: Double = center,
        cy: Double = center,
    ) {
        for (y in 0 until size) for (x in 0 until size) {
            val coverage = ringCoverage(x, y, radius, thickness, cx, cy)
            if (coverage > 0) light(x, y, (brightness * coverage).roundToInt())
        }
    }

    /** A [ring] of whole LEDs, [wide] of them thick: unbroken, with no doubled corners or stray dots. For lights shown crisp. */
    fun hoop(radius: Double, brightness: Int = MAX_BRIGHTNESS, wide: Double = 1.0) {
        if (brightness > 0) for (y in 0 until size) for (x in 0 until size) if (onHoop(x - center, y - center, radius, wide)) light(x, y, brightness)
    }

    /** How much of LED ([x], [y]) a ring of [radius], [thickness] wide, covers (0..1). */
    internal fun ringCoverage(x: Int, y: Int, radius: Double, thickness: Double, cx: Double = center, cy: Double = center): Double =
        (thickness / 2 + 0.5 - abs(hypot(x - cx, y - cy) - radius)).coerceIn(0.0, 1.0)

    /** The matrix's outline, or the ring [inset] LEDs inside it: whole and one LED wide, where a [ring] near the edge would break. */
    fun rim(brightness: Int = MAX_BRIGHTNESS, inset: Int = 0) {
        val depth = surface.depth
        for (i in pixels.indices) if (depth[i] == inset) pixels[i] = maxOf(pixels[i], brightness.coerceIn(0, MAX_BRIGHTNESS))
    }

    fun disc(radius: Double, brightness: Int = MAX_BRIGHTNESS, cx: Double = center, cy: Double = center) {
        for (y in 0 until size) for (x in 0 until size) {
            val coverage = (radius + 0.5 - hypot(x - cx, y - cy)).coerceIn(0.0, 1.0)
            if (coverage > 0) light(x, y, (brightness * coverage).roundToInt())
        }
    }

    /** Draws [rows] ('#' = lit, '.' or ' ' = off) at [x], [y]; each sprite pixel becomes [scale] x [scale] LEDs. */
    fun sprite(rows: List<String>, x: Int, y: Int, brightness: Int = MAX_BRIGHTNESS, scale: Int = 1) {
        rows.forEachIndexed { dy, row ->
            row.forEachIndexed { dx, c ->
                if (c == '.' || c == ' ') return@forEachIndexed
                for (sy in 0 until scale) for (sx in 0 until scale) lightText(x + dx * scale + sx, y + dy * scale + sy, brightness)
            }
        }
    }

    /** Draws [text] in [PixelFont] at [scale]; returns its width in LEDs. */
    fun text(text: String, x: Int, y: Int, brightness: Int = MAX_BRIGHTNESS, scale: Int = 1): Int {
        var cx = x
        for (ch in text.uppercase()) {
            val glyph = PixelFont.glyph(ch)
            val marks = letters
            if (marks != null) marks += Letter(ch, cx, y, glyph[0].length * scale, glyph.size * scale, brightness)
            else sprite(glyph, cx, y, brightness, scale)
            cx += (glyph[0].length + PixelFont.TRACKING) * scale
        }
        return cx - x - PixelFont.TRACKING * scale
    }

    /** Draws [text] in [PixelFont], centred across the matrix. */
    fun textCentered(text: String, y: Int, brightness: Int = MAX_BRIGHTNESS) {
        text(text, ((size - PixelFont.width(text)) / 2.0).roundToInt(), y, brightness)
    }

    /**
     * Crisp lights: at [contrast] 1 every LED is lit at the frame's peak or dark; lower values blend
     * back to the shading as drawn.
     * - Soft edges go dark: an LED under [CRISP_EDGE] of its brightest neighbour. So a ring beside
     *   a brighter centrepiece stays whole.
     * - The rest form parts: neighbours within [CRISP_EDGE] of each other, so a trail belongs to
     *   its head but a faint ring beside a bright centrepiece is a part of its own.
     * - Faint trails go dark: an LED whose brightest neighbour is under [CRISP_TAIL] of its part's
     *   brightest (the neighbour, so small dips don't cut holes).
     * - A part under [CRISP_FULL] of the peak is fading in or out: all of it ramps together, so
     *   nothing pops on or breaks into dots. A faint part only joins a bright one once it is bright
     *   enough to be fully lit itself, so joining never pops either.
     */
    fun crisp(contrast: Double) {
        // Second levels step aside, unless something brighter was drawn over them.
        val aside = pixels.indices.filter { seconds[it] > 0 && pixels[it] == seconds[it] }
        for (i in aside) pixels[i] = 0
        sharpen(contrast)
        for (i in aside) pixels[i] = seconds[i]
    }

    private fun sharpen(contrast: Double) {
        val peak = pixels.max()
        if (contrast <= 0 || peak == 0) return
        val k = contrast.coerceAtMost(1.0)
        fun neighbours(p: Int, each: (Int) -> Unit) {
            val px = p % size
            val py = p / size
            for (y in maxOf(0, py - 1)..minOf(size - 1, py + 1)) for (x in maxOf(0, px - 1)..minOf(size - 1, px + 1)) each(y * size + x)
        }
        val near = IntArray(pixels.size)
        for (p in pixels.indices) if (pixels[p] > 0) neighbours(p) { q -> near[p] = maxOf(near[p], pixels[q]) }
        val kept = BooleanArray(pixels.size) { pixels[it] > 0 && pixels[it] >= near[it] * CRISP_EDGE }
        val target = IntArray(pixels.size)
        val part = IntArray(pixels.size)
        val seen = BooleanArray(pixels.size)
        for (start in pixels.indices) {
            if (!kept[start] || seen[start]) continue
            var n = 0
            var top = 0
            part[n++] = start
            seen[start] = true
            var i = 0
            while (i < n) {
                val p = part[i++]
                top = maxOf(top, pixels[p])
                neighbours(p) { q ->
                    if (kept[q] && !seen[q] && minOf(pixels[p], pixels[q]) >= maxOf(pixels[p], pixels[q]) * CRISP_EDGE) {
                        seen[q] = true
                        part[n++] = q
                    }
                }
            }
            val level = (peak * minOf(1.0, top / (peak * CRISP_FULL))).roundToInt()
            for (j in 0 until n) if (near[part[j]] >= top * CRISP_TAIL) target[part[j]] = level
        }
        if (!surface.compact) strayDots(target).forEach { target[it] = 0 }
        for (p in pixels.indices) pixels[p] = (pixels[p] + (target[p] - pixels[p]) * k).roundToInt()
    }

    /**
     * Single LEDs sticking out of a straight edge ([STRAY_EDGE] LEDs or more): where a circle's soft
     * edge just reaches the next row, not part of any drawing. Letters and sprites are left alone.
     */
    private fun strayDots(v: IntArray): List<Int> {
        fun lit(x: Int, y: Int) = x in 0 until size && y in 0 until size && v[y * size + x] > 0
        return v.indices.filter { i ->
            val x = i % size
            val y = i / size
            v[i] > 0 && !placed[i] && SIDES.any { (a, b) ->
                (-STRAY_EDGE / 2..STRAY_EDGE / 2).all { lit(x + a + it * b, y + b + it * a) } &&
                    !lit(x + b, y + a) && !lit(x - b, y - a) && (-1..1).none { lit(x - a + it * b, y - b + it * a) }
            }
        }
    }

    /** Raises every LED to the power [gamma] of its share of full (under 1 lifts dim parts): Contrast below "as drawn". */
    fun curve(gamma: Double) {
        if (gamma == 1.0) return
        for (i in pixels.indices) if (pixels[i] > 0) pixels[i] = (MAX_BRIGHTNESS * (pixels[i].toDouble() / MAX_BRIGHTNESS).pow(gamma)).roundToInt()
    }

    /** Multiplies every LED by [k] (0..1): for fades. */
    fun scale(k: Double) {
        if (k >= 1.0) return
        val f = k.coerceAtLeast(0.0)
        for (i in pixels.indices) pixels[i] = (pixels[i] * f).roundToInt()
    }

    fun toFrame(): GlyphFrame = GlyphFrame(surface, pixels)

    /**
     * Draws [draw] as if this were a [DESIGN_SIZE] matrix, then fits it to this one: for drawings
     * written in the Phone (3)'s LED units (moment and volume looks), so they keep their
     * proportions on a smaller matrix. Each LED takes the share of its area the drawing covers,
     * boosted by [RESAMPLE_GAIN] so a 1-LED line stays lit; the looks' own Contrast (crisp) then
     * makes the edges sharp again. On a matrix [DESIGN_SIZE] or bigger it draws directly.
     */
    fun drawnAtDesignSize(draw: (MatrixCanvas) -> Unit) {
        if (size >= DESIGN_SIZE) return draw(this)
        val big = design ?: MatrixCanvas(MatrixSurface(DESIGN_SIZE)).also { design = it; it.letters = ArrayList() }
        big.clear()
        big.letters!!.clear()
        draw(big)
        resampleFrom(big)
        relayLetters(big.letters!!, big.size)
    }

    private var design: MatrixCanvas? = null

    /** A letter drawn while laying out at design size: kept as a letter, so it can be set again sharp. */
    internal class Letter(val ch: Char, val x: Int, val y: Int, val w: Int, val h: Int, val brightness: Int)

    /** Where letters go instead of being lit, on a canvas drawing at design size; null = lit as drawn. */
    internal var letters: MutableList<Letter>? = null

    /**
     * Sets [marks] (letters drawn on a [from]-wide matrix) again sharp in [PixelFont]: letters whose
     * rows overlap form a line, kept in order and centred where it was (in proportion), and a
     * letter's own lift or drop (a hop, a jitter) carries over, scaled. Letters can't be resampled:
     * at 13 LEDs a 5x7 digit or a 3x5 letter would blur into a blob.
     */
    private fun relayLetters(marks: List<Letter>, from: Int) {
        if (marks.isEmpty()) return
        val k = size.toDouble() / from
        val lines = ArrayList<MutableList<Letter>>()
        for (m in marks.sortedBy { it.y }) {
            val line = lines.lastOrNull()
            if (line != null && m.y < line.maxOf { it.y + it.h } && m.y + m.h > line.minOf { it.y }) line += m else lines += mutableListOf(m)
        }
        for (line in lines) {
            val sorted = line.sortedBy { it.x }
            val cx = (sorted.minOf { it.x } + sorted.maxOf { it.x + it.w }) / 2.0 * k
            val ys = sorted.map { it.y + it.h / 2.0 }.sorted()
            val mid = ys[ys.size / 2]
            // A colon between two lines of a split time goes: the rows themselves part hours and minutes.
            val letters = if (lineWidth(sorted) > size) sorted.filter { it.ch != ':' } else sorted
            if (lineWidth(letters) <= size) {
                val top = (mid * k - PixelFont.HEIGHT / 2.0).roundToInt().coerceIn(0, size - PixelFont.HEIGHT)
                setLine(letters, cx, top, mid, k)
            } else {
                // Too wide for the matrix (a 5-letter word on 13 LEDs): two rows, around the middle.
                val half = (letters.size + 1) / 2
                val top = (size - 2 * PixelFont.HEIGHT - 1) / 2
                setLine(letters.take(half), center, top, mid, k)
                setLine(letters.drop(half), center, top + PixelFont.HEIGHT + 1, mid, k)
            }
        }
    }

    private fun lineWidth(line: List<Letter>) = line.sumOf { PixelFont.glyph(it.ch)[0].length } + (line.size - 1) * PixelFont.TRACKING

    /** [line] set in [PixelFont] centred on column [cx] at row [top]; each letter's lift from [mid] carries over. */
    private fun setLine(line: List<Letter>, cx: Double, top: Int, mid: Double, k: Double) {
        val w = lineWidth(line)
        var x = (cx - w / 2.0).roundToInt().coerceIn(0, maxOf(0, size - w))
        for (m in line) {
            val g = PixelFont.glyph(m.ch)
            sprite(g, x, top + ((m.y + m.h / 2.0 - mid) * k).roundToInt(), m.brightness)
            x += g[0].length + PixelFont.TRACKING
        }
    }

    /** [src] (a bigger matrix) fitted to this one by area, keeping the brighter of what is here and the result. */
    internal fun resampleFrom(src: MatrixCanvas, gain: Double = RESAMPLE_GAIN) {
        val w = areaWeights(size, src.size)
        for (y in 0 until size) for (x in 0 until size) {
            if (!surface.isLed(x, y)) continue
            var sum = 0.0
            for ((sy, wy) in w[y]) {
                var line = 0.0
                for ((sx, wx) in w[x]) line += src.pixels[sy * src.size + sx] * wx
                sum += line * wy
            }
            val v = (sum * gain).roundToInt().coerceAtMost(MAX_BRIGHTNESS)
            val i = y * size + x
            if (v > pixels[i]) pixels[i] = v
        }
    }

    companion object {
        /** The matrix size drawings in LED units are written for: the Phone (3)'s 25. */
        const val DESIGN_SIZE = 25

        /** How much [resampleFrom] brightens covered area, so a line half an LED wide still lights its LEDs. */
        const val RESAMPLE_GAIN = 1.6

        /** For each of [n] cells, the source cells of an [m]-wide row it covers and by how much (shares sum to 1). */
        private fun areaWeights(n: Int, m: Int): Array<List<Pair<Int, Double>>> = weightCache.getOrPut(n * 1000 + m) {
            val k = m.toDouble() / n
            Array(n) { i ->
                val from = i * k
                val to = (i + 1) * k
                (kotlin.math.floor(from).toInt() until kotlin.math.ceil(to).toInt()).map { j ->
                    j to (minOf(to, j + 1.0) - maxOf(from, j.toDouble())) / k
                }
            }
        }

        private val weightCache = java.util.concurrent.ConcurrentHashMap<Int, Array<List<Pair<Int, Double>>>>()

        /** In [crisp], the share of its brightest neighbour an LED needs to stay lit, and to belong to its part. */
        const val CRISP_EDGE = 0.5
        /** How long a straight edge a single LED must stick out of to be a stray dot. */
        const val STRAY_EDGE = 5
        private val SIDES = listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)
        /** In [crisp], the share of its part's brightest an LED's brightest neighbour needs to stay lit. */
        const val CRISP_TAIL = 0.25
        /** In [crisp], a shape from this share of the frame's peak is lit fully; dimmer ones are fading. */
        const val CRISP_FULL = 0.3
    }
}
