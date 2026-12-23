package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The circle of the picture that goes onto the matrix, in the picture as it is shown (rotation
 * applied): centre as fractions of its width and height, [size] = diameter ÷ the picture's
 * shorter side (1 = as big as fits). Always inside the picture: see [fitted].
 */
data class VideoCrop(val cx: Double = 0.5, val cy: Double = 0.5, val size: Double = 1.0) {

    /** Clamped so the circle's square stays inside a [width] × [height] picture. */
    fun fitted(width: Int, height: Int): VideoCrop {
        val short = min(width, height).toDouble()
        val s = size.coerceIn(MIN_SIZE, 1.0)
        val rx = s * short / 2 / width
        val ry = s * short / 2 / height
        return VideoCrop(cx.coerceIn(rx, 1 - rx), cy.coerceIn(ry, 1 - ry), s)
    }

    /** Moved by a drag of ([dx], [dy]) picture pixels and zoomed by [zoom] (> 1 = closer). */
    fun moved(dx: Double, dy: Double, zoom: Double, width: Int, height: Int): VideoCrop =
        VideoCrop(cx + dx / width, cy + dy / height, size / zoom).fitted(width, height)

    companion object {
        /** The closest zoom: a tenth of the shorter side. */
        const val MIN_SIZE = 0.1
    }
}

/**
 * Where to read the picture for each matrix cell. A decoder hands out frames as stored ([width] ×
 * [height], before [rotation]); the crop is chosen on the picture as shown. Each of the n × n
 * cells averages [per] × [per] points spread over it, so fine detail is smoothed rather than
 * aliased (as an area average would, at a fraction of the reads).
 */
class VideoSampler(
    val width: Int,
    val height: Int,
    rotation: Int,
    crop: VideoCrop,
    val n: Int,
    val per: Int = 4,
) {
    private val turn = ((rotation % 360) + 360) % 360 / 90

    /** The picture as shown. */
    val shownWidth = if (turn % 2 == 1) height else width
    val shownHeight = if (turn % 2 == 1) width else height

    /** Stored-picture x, y of every point, cell by cell (row-major), [per]² points a cell. */
    val xs = IntArray(n * n * per * per)
    val ys = IntArray(n * n * per * per)

    init {
        require(width > 0 && height > 0 && n > 0 && per > 0)
        val c = crop.fitted(shownWidth, shownHeight)
        val side = c.size * min(shownWidth, shownHeight)
        val left = c.cx * shownWidth - side / 2
        val top = c.cy * shownHeight - side / 2
        var k = 0
        for (cy in 0 until n) for (cx in 0 until n) for (py in 0 until per) for (px in 0 until per) {
            val sx = (left + (cx + (px + 0.5) / per) / n * side).toInt().coerceIn(0, shownWidth - 1)
            val sy = (top + (cy + (py + 0.5) / per) / n * side).toInt().coerceIn(0, shownHeight - 1)
            // Shown → stored: undo a clockwise turn of `turn` quarters.
            when (turn) {
                1 -> { xs[k] = sy; ys[k] = height - 1 - sx }
                2 -> { xs[k] = width - 1 - sx; ys[k] = height - 1 - sy }
                3 -> { xs[k] = width - 1 - sy; ys[k] = sx }
                else -> { xs[k] = sx; ys[k] = sy }
            }
            k++
        }
    }

    /** Cell brightness 0..1 from a luma reader (0..255 at stored x, y), into [out] (n × n). */
    fun sample(out: FloatArray = FloatArray(n * n), luma: (x: Int, y: Int) -> Int): FloatArray {
        val count = per * per
        var k = 0
        for (cell in 0 until n * n) {
            var sum = 0
            repeat(count) { sum += luma(xs[k], ys[k]); k++ }
            out[cell] = sum / (255f * count)
        }
        return out
    }
}

/**
 * Video lights: a video's picture as matrix lights. Frames come in as cell brightness (from
 * [VideoSampler]) and leave as 0..1 per cell; [track] turns a whole clip into a Glyph ringtone's
 * light data. A [Tunable], so the settings card that tunes the light effects tunes this too.
 *
 * Per frame: auto levels (stretches what the video actually uses, slowly, so a dark scene still
 * lights up without pumping), smoothing over time, the style (Shades, Outline, Two-tone), invert,
 * contrast and gamma, the black level (cuts the faint glow of almost-black areas, which on 489
 * LEDs reads as noise), brightness, and last the shared [FlashGuard]: a video can't strobe either.
 */
object VideoLights : Tunable {
    override val id = "video"
    override val title = "Video"
    override val description = "The video's own picture, framed and tuned for the dots"
    override val defaultText: String? = null
    override val section = "Video"

    private const val OUTLINE = 1
    private const val TWO_TONE = 2

    override val params: List<EffectParam> = listOf(
        EffectParam.choice("style", "Style", listOf("Shades", "Outline", "Two-tone")),
        EffectParam.toggle("invert", "Invert", false),
        p("intensity", "Brightness", 0.1f, 1f, 1f, group = LOOK, unit = "%"),
        p("contrast", "Contrast", 0.5f, 3f, 1.4f, group = LOOK, unit = "×"),
        p("gamma", "Gamma", 0.4f, 2.5f, 1.3f, group = LOOK),
        p("black", "Black level", 0f, 0.8f, 0.12f, group = LOOK, unit = "%"),
        EffectParam.toggle("auto", "Auto levels", true, LOOK),
        p("smooth", "Smoothing", 0f, 0.9f, 0.3f, group = ParamGroup.TIMING, unit = "%"),
    ) + Transitions.params()

    /**
     * Turns frames into lights, in order (levels, smoothing and the flash guard keep state).
     * Use a fresh one per clip.
     */
    class Renderer(v: EffectValues, private val n: Int) {
        private val style = v["style"].toInt()
        private val invert = v.flag("invert")
        private val intensity = v["intensity"]
        private val contrast = v["contrast"]
        private val gamma = v["gamma"]
        private val black = v["black"]
        private val auto = v.flag("auto")
        private val smooth = v["smooth"]
        private val guard = FlashGuard(n)
        private val surface = MatrixSurface(n)
        private var held: FloatArray? = null
        private var lo = 0f
        private var hi = 1f
        private var first = true

        /** One frame: [cells] (n × n, 0..1) in, lights (0..1, dark outside the circle) out. */
        fun next(cells: FloatArray): FloatArray {
            val x = cells.copyOf()
            if (auto) levels(x)
            val prev = held
            if (prev != null && smooth > 0f) for (i in x.indices) x[i] = prev[i] * smooth + x[i] * (1 - smooth)
            held = x.copyOf()
            val shaped = if (style == OUTLINE) outline(x) else x
            for (i in shaped.indices) {
                if (!surface.isLed(i)) { shaped[i] = 0f; continue }
                var b = shaped[i].coerceIn(0f, 1f)
                if (invert) b = 1 - b
                b = ((b - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                if (gamma != 1f && b > 0f) b = b.pow(gamma)
                b = if (b <= black) 0f else (b - black) / (1 - black)
                if (style == TWO_TONE) b = if (b >= 0.5f) 1f else 0f
                shaped[i] = b * intensity
            }
            guard.apply(shaped)
            return shaped
        }

        /** Stretches the circle's darkest..brightest to 0..1, following the video slowly. */
        private fun levels(x: FloatArray) {
            var a = 1f
            var b = 0f
            for (i in x.indices) if (surface.isLed(i)) { a = min(a, x[i]); b = max(b, x[i]) }
            if (first) { lo = a; hi = b; first = false } else { lo += (a - lo) * FOLLOW; hi += (b - hi) * FOLLOW }
            val range = max(hi - lo, MIN_RANGE)
            for (i in x.indices) x[i] = ((x[i] - lo) / range).coerceIn(0f, 1f)
        }

        private fun outline(x: FloatArray): FloatArray = pictureEdges(x, n)

        private companion object {
            /** How fast auto levels follow a new scene: about half a second at 60 fps. */
            const val FOLLOW = 0.04f
            /** A nearly flat picture isn't stretched into noise. */
            const val MIN_RANGE = 0.25f
        }
    }

    /** One picture on its own (the framing step's preview), as raw 0..4095 row. */
    fun still(cells: FloatArray, surface: MatrixSurface, values: EffectValues): IntArray =
        Renderer(values, surface.size).next(cells).toRow(surface)

    /**
     * A clip's lights: [frames] (cell brightness, any rate) shown at [times] (ms from the clip's
     * start), resampled to the ringtone's 60 fps: each row holds the latest frame at its time.
     * [rows] = the audio's length in rows, so lights and sound end together.
     */
    fun track(
        frames: List<FloatArray>,
        times: DoubleArray,
        rows: Int,
        surface: MatrixSurface,
        values: EffectValues,
        onProgress: (Float) -> Unit = {},
    ): GlyphTrack {
        require(frames.size == times.size)
        if (frames.isEmpty()) return GlyphTrack(surface.channelCount, List(rows) { IntArray(surface.channelCount) }).also { onProgress(1f) }
        val renderer = Renderer(values, surface.size)
        val out = ArrayList<IntArray>(rows)
        var f = 0
        for (r in 0 until rows) {
            val t = r * GlyphTrack.FRAME_MS
            while (f + 1 < frames.size && times[f + 1] <= t) f++
            out += renderer.next(frames[f]).toRow(surface)
            if (r % 120 == 0) onProgress(r / rows.toFloat())
        }
        with(Transitions) { Transitions.Spec(values).track(out, surface) }
        onProgress(1f)
        return GlyphTrack(surface.channelCount, out)
    }
}

/** Edge strength (Sobel) of an n × n picture, scaled so a sharp black-to-white edge is full brightness. Shared by video lights and album art. */
internal fun pictureEdges(x: FloatArray, n: Int): FloatArray {
    fun at(cx: Int, cy: Int) = x[cy.coerceIn(0, n - 1) * n + cx.coerceIn(0, n - 1)]
    return FloatArray(n * n) { i ->
        val cx = i % n
        val cy = i / n
        val gx = at(cx + 1, cy - 1) + 2 * at(cx + 1, cy) + at(cx + 1, cy + 1) -
            at(cx - 1, cy - 1) - 2 * at(cx - 1, cy) - at(cx - 1, cy + 1)
        val gy = at(cx - 1, cy + 1) + 2 * at(cx, cy + 1) + at(cx + 1, cy + 1) -
            at(cx - 1, cy - 1) - 2 * at(cx, cy - 1) - at(cx + 1, cy - 1)
        (sqrt(gx * gx + gy * gy) / 2.5f).coerceIn(0f, 1f)
    }
}
