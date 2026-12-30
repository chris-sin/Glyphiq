package com.glyphiq.core.render

import com.glyphiq.core.device.COMPACT_BELOW
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Letter rain: streams of letters falling down the matrix, the lowest (newest) brightest and the
 * rest fading above it, columns side by side, each at its own pace, resting now and then.
 * Glyphiq's own take on falling code: the letters are the user's (a word, a caller's name), in
 * the 3x5 [PixelFont], or [Size.DOTS] for one LED per letter (a denser rain at LED resolution).
 *
 * Pure: [draw] depends only on how far each column has fallen, so a scene passes time and a music
 * effect passes the motion it accumulated (faster with the music). Shared by the music effects
 * (`RainEffects`: Letter rain, Rain) and the moment look (`MomentLooks.rain`).
 */
class LetterRain(
    private val n: Int,
    text: String,
    private val size: Size = Size.LETTERS,
    /** Each stream spells the text top to bottom (else its letters are picked from the text at random). */
    private val spelled: Boolean = false,
    /** About how many columns have a stream at a time, 0..1. */
    private val density: Double = 0.65,
    /** Letters (dots: ×3) above the lowest one. */
    private val trail: Int = 4,
    private val seed: Int = 0,
) {
    enum class Size(val label: String) { LETTERS("Letters"), DOTS("Dots") }

    /** The text it rains: letters and digits the font has, single spaces between words ("01" if none). */
    val letters: String = PixelFont.plain(text).filter { (it.isLetterOrDigit() && PixelFont.has(it)) || it.isWhitespace() }
        .trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "01" }

    /** What a random pick chooses from: the letters without spaces. */
    private val picks = letters.replace(" ", "")

    private val letterMode = size == Size.LETTERS
    /** A small matrix (13×13): whole columns of letters only, drops a dark column apart, one dim level above the lowest. */
    private val compact = n < COMPACT_BELOW
    private val pitch = if (letterMode) 4 else if (compact) 2 else 1
    /** How many columns of streams fit across. */
    val columns: Int = if (compact) (n + 1) / pitch else if (letterMode) (n + 3) / pitch else n
    private val x0 = if (letterMode) (n - (columns * pitch - 1)) / 2 else 0
    /** Rows per letter, its gap included. */
    private val cell = if (letterMode) PixelFont.HEIGHT + 1 else 1
    /** Letters in a stream: the whole text when spelled (up to 12), else the trail and the lowest. */
    private val length = when {
        letterMode && spelled -> letters.length.coerceIn(2, if (compact) SMALL_SPELLED else 12)
        compact -> if (letterMode) 1 + (trail + 1) / 2 else trail + 1
        letterMode -> trail + 1
        else -> trail * 3 + 1
    }
    /** Three columns of letters on a small matrix rest less, or it would often be empty. */
    private val busy = if (compact && letterMode) density * 1.25 else density
    /** How much dimmer each letter is than the one below it. */
    private val fade = if (spelled) 0.86 else 0.75
    /** A stream's whole journey in rows: in from above, out below, then a pause. */
    private val span = n + length * cell + cell * 3

    /** Column [c]'s middle as a fraction 0..1 across (bass at the left, for per-band music). */
    fun position(c: Int): Double = (c + 0.5) / columns

    /** How fast column [c] falls compared with the others (0.7 .. 1.3). */
    fun pace(c: Int): Double = 0.7 + 0.6 * hash01(seed + c, 11)

    /** Draws the rain onto [canvas] at up to [brightness] (0..255), as [draw] does into an array. */
    fun draw(canvas: MatrixCanvas, fall: (Int) -> Double, brightness: Double) {
        val out = FloatArray(n * n)
        draw(out, fall)
        for (i in out.indices) if (out[i] > 0f) canvas.light(i % n, i / n, (out[i] * brightness).roundToInt())
    }

    /**
     * Adds the rain to [out] (n × n, 0..1, keeping the brighter value). [fall] = how far column
     * c's streams have fallen, in rows; [level] = its brightness 0..1.
     */
    fun draw(out: FloatArray, fall: (Int) -> Double, level: (Int) -> Double = { 1.0 }) {
        for (c in 0 until columns) {
            val lv = level(c).coerceIn(0.0, 1.0)
            if (lv <= 0) continue
            val x = x0 + c * pitch
            // On a small matrix the two streams keep half a journey apart, so their letters never overlap.
            for (s in 0 until STREAMS) {
                val travelled = fall(c) * pace(c) + hash01(seed + c, if (compact) 23 else 23 + s) * span + s * span / 2.0
                val cycle = floor(travelled / span).toInt()
                if (hash01(c * 31 + s, cycle * 7 + seed) > busy) continue // this column rests this time
                val head = floor(travelled - cycle.toDouble() * span).toInt() - cell // top row of the lowest letter
                for (j in 0 until length) {
                    val top = head - j * cell
                    if (top >= n || top + cell <= 0) continue
                    // The lowest letter is brightest; the rest fade upward, the last ones softly.
                    val b = if (compact) lv * (if (j == 0 || spelled) 1.0 else SMALL_TRAIL)
                    else lv * (if (j == 0) 1.0 else 0.6 * fade.pow(j - 1)) * (if (j == length - 1 && !spelled) 0.5 else 1.0)
                    if (letterMode) {
                        letter(out, charAt(c, s, cycle, j, travelled).takeIf { it != ' ' }?.let(PixelFont::glyph), x, top, b)
                    } else {
                        put(out, x, top, b)
                    }
                }
            }
        }
    }

    /** The letter [j] places up from the bottom of stream [s] in column [c], this [cycle]. */
    private fun charAt(c: Int, s: Int, cycle: Int, j: Int, travelled: Double): Char {
        val l = letters.length
        if (spelled && compact && l > length) {
            // A longer text runs on from one stream to the next.
            val i = ((2 * cycle - s) * length + length - 1 - j).mod(l + 1)
            return if (i == l) ' ' else letters[i]
        }
        if (spelled) {
            // Top to bottom reads the text; each stream starts at a word boundary, so names read whole.
            return letters[(length - 1 - j).mod(l)]
        }
        val p = picks.length
        // Picked at random; the fading letters change now and then as they fall.
        val flicker = if (j > 0 && hash01(c * 13 + j, cycle) > 0.6) floor(travelled / (cell * 2)).toInt() else 0
        return picks[(hash01(c * 7 + s * 101 + j, cycle * 17 + flicker + seed) * p).toInt().coerceAtMost(p - 1)]
    }

    private fun letter(out: FloatArray, rows: List<String>?, x: Int, y: Int, b: Double) {
        if (rows == null) return // a space
        rows.forEachIndexed { dy, row ->
            row.forEachIndexed { dx, ch -> if (ch != '.' && ch != ' ') put(out, x + dx, y + dy, b) }
        }
    }

    private fun put(out: FloatArray, x: Int, y: Int, b: Double) {
        if (x !in 0 until n || y !in 0 until n) return
        val i = y * n + x
        out[i] = max(out[i], b.toFloat())
    }

    private companion object {
        const val STREAMS = 2
        const val SMALL_TRAIL = 0.5
        /** Letters in a spelled stream on a small matrix: two streams still fit a column without touching. */
        const val SMALL_SPELLED = 5
    }
}
