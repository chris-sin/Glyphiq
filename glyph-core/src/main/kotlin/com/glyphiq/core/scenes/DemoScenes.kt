package com.glyphiq.core.scenes

import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene

import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.render.PixelRasterizer
import com.glyphiq.core.render.TextBitmap
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.MatrixScene
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Breathing dot; each Glyph Button press sends out a ripple. Long press inverts. */
class PulseScene : MatrixScene() {
    override val id = "pulse"
    override val title = "Pulse"

    private val ripples = mutableListOf<Long>()
    private var inverted = false

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Press -> ripples += event.timeMs
            is GlyphEvent.LongPress -> inverted = !inverted
            else -> Unit
        }
    }

    override fun reset() {
        ripples.clear()
        inverted = false
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val breath = 0.5 + 0.5 * sin(2 * PI * timeMs / 2400.0)
        if (inverted) canvas.fill(60)
        canvas.disc(radius = 2.0 + 1.5 * breath, brightness = (140 + 115 * breath).roundToInt())

        ripples.removeAll { timeMs - it > RIPPLE_MS }
        for (start in ripples) {
            val p = (timeMs - start).toDouble() / RIPPLE_MS
            canvas.ring(radius = 3 + p * 11, brightness = (255 * (1 - p)).roundToInt(), thickness = 1.4)
        }
    }

    private companion object {
        const val RIPPLE_MS = 900L
    }
}

/** Counts Glyph Button presses. Handy for checking events arrive on a real phone. Long press resets. */
class CounterScene : MatrixScene() {
    override val id = "counter"
    override val title = "Press counter"
    override val frameIntervalMs = 0L

    private var count = 0
    private var aodTicks = 0

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Press -> count++
            is GlyphEvent.LongPress -> count = 0
            is GlyphEvent.AodTick -> aodTicks++
            else -> Unit
        }
    }

    override fun reset() {
        count = 0
        aodTicks = 0
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        canvas.ring(radius = 11.0, brightness = 70)
        canvas.textCentered(count.toString(), y = 10)
        // One dot per AOD tick along the bottom, so AOD delivery is visible too.
        for (i in 0 until aodTicks.coerceAtMost(7)) canvas.light(9 + i, 19, 120)
    }
}

/**
 * Scrolling text across the middle of the matrix: one LED every [stepMs], letters [scale] LEDs
 * per font pixel (2 = 6x10 letters, easier to read from a distance).
 */
class MarqueeScene(
    private val message: String = "GLYPHIQ",
    private val stepMs: Long = SPEED_MS,
    private val scale: Int = 1,
) : MatrixScene() {
    override val id = "marquee"
    override val title = "Marquee"
    override val frameIntervalMs = stepMs

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val width = PixelFont.width(message) * scale
        val travel = canvas.size + width
        val offset = ((timeMs / stepMs) % travel).toInt()
        canvas.text(message, canvas.size - offset, (canvas.size - PixelFont.HEIGHT * scale) / 2, scale = scale)
    }

    companion object {
        const val SPEED_MS = 90L
    }
}

/**
 * Calibration pattern: brightness rises column by column from left (dim) to right (full), with a
 * full-brightness bar across the top for reference. Used with the app's full-scale slider: once
 * the right-hand columns all look the same, the hardware is saturated.
 */
class LevelsScene : MatrixScene() {
    override val id = "levels"
    override val title = "Levels"
    override val frameIntervalMs = 0L

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        val n = canvas.size
        for (x in 0 until n) {
            val level = (x + 1) * 255 / n
            for (y in 6 until n) canvas.light(x, y, level)
        }
        canvas.rect(0, 0, n, 5, brightness = 255)
    }
}

/** All scenes, created fresh because scenes hold state. Register new scenes here. */
object Scenes {
    private val factories: Map<String, () -> GlyphScene> = linkedMapOf(
        "pulse" to ::PulseScene,
        "counter" to ::CounterScene,
        "marquee" to { MarqueeScene() },
        "levels" to ::LevelsScene,
        "dash" to { DashScene() },
        "dash-demo" to { DashScene(autoplay = true) },
        "dodge" to ::DodgeScene,
        "snake" to ::SnakeScene,
        "zap" to ::ZapScene,
        "battery" to ::BatteryScene,
        "clock" to ::ClockScene,
        "focus" to ::FocusTimerScene,
        "now-playing" to ::NowPlayingScene,
        "dice" to ::DiceScene,
        "coin" to ::CoinScene,
        "charging" to { ChargingScene() },
        "battery-alert" to { BatteryAlertScene() },
        "notify" to { MomentLooks.default(MomentKind.NOTIFICATION).let { MomentScene(it, it.defaults(), Moment(MomentKind.NOTIFICATION, "Alex", "Messages")) } },
        "call" to { MomentLooks.default(MomentKind.CALL).let { MomentScene(it, it.defaults(), Moment(MomentKind.CALL, "John", "Doe")) } },
    )

    /** Scenes that are also Glyph Toys (each has a toy service in the app and an exported icon). */
    val toyIds: List<String> = listOf("dash", "dodge", "snake", "zap", "battery", "clock", "focus", "now-playing", "dice", "coin")

    val ids: List<String> get() = factories.keys.toList()

    fun create(id: String): GlyphScene = factories[id]?.invoke() ?: error("Unknown scene '$id'")

    fun createAll(): List<GlyphScene> = factories.values.map { it() }
}

/** How [TextScene] lays text on the matrix. */
enum class TextStyle(val label: String, val summary: String) {
    SCROLL("Scroll", "Small letters sliding across"),
    BIG_SCROLL("Big scroll", "Large letters, about one in view"),
    ONE_BY_ONE("One by one", "One big letter at a time"),
    FOUR_UP("Four at a time", "Four letters, one in each quarter"),
}

/**
 * Custom text on the matrix in one of the [TextStyle]s and a [TextFont]. [speed] 1..10: for the
 * scrolls the LEDs moved per second, for the others how long each letter or group stays (with a
 * short dark gap between them, so a repeated letter still reads as two). Letters come from
 * [TextRasterizers] once and are cached.
 */
class TextScene(
    text: String,
    private val style: TextStyle,
    speed: Int = 5,
    private val font: TextFont = TextFont.PIXEL,
) : MatrixScene() {
    override val id = "text"
    override val title = "Text"
    /** As typed: real fonts keep lower case, the Pixel font draws capitals only. */
    private val text = text.ifBlank { " " }
    private val s = speed.coerceIn(1, 10)
    private val raster = TextRasterizers.forFont(font)
    private val pixel = raster === PixelRasterizer

    /** Scrolls: ms per LED step, 150 → 24. */
    private val stepMs = (150 - (s - 1) * 14).toLong()
    /** Letters and groups: ms each one shows, 1600 → 400. */
    private val holdMs = (1600 - (s - 1) * 133).toLong()
    override val frameIntervalMs = if (style == TextStyle.SCROLL || style == TextStyle.BIG_SCROLL) stepMs else 50L

    private var line: TextBitmap? = null
    private val letters = HashMap<Char, TextBitmap>()

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        when (style) {
            TextStyle.SCROLL -> scroll(canvas, timeMs, if (pixel) PixelFont.HEIGHT else SMALL_HEIGHT)
            TextStyle.BIG_SCROLL -> scroll(canvas, timeMs, BIG_HEIGHT)
            TextStyle.ONE_BY_ONE -> {
                val chars = text.filter { it != ' ' }.ifEmpty { " " }
                val (index, visible) = slot(timeMs, chars.length)
                if (!visible) return
                val b = letter(chars[index], BIG_HEIGHT, canvas.size - 6)
                blit(canvas, b, (canvas.size - b.width) / 2, (canvas.size - b.height) / 2)
            }
            TextStyle.FOUR_UP -> {
                val groups = (text.length + 3) / 4
                val (index, visible) = slot(timeMs, groups)
                if (!visible) return
                val group = text.drop(index * 4).take(4).padEnd(4)
                // Reading order: top left, top right, bottom left, bottom right. Each letter gets a
                // box in its quarter, placed so the round edge never cuts it (checked in ShowTest).
                val boxes = quadrantBoxes(canvas.size)
                for (i in 0 until 4) {
                    if (group[i] == ' ') continue
                    val (x, y) = boxes[i]
                    val b = letter(group[i], BOX_H, BOX_W)
                    blit(canvas, b, x + (BOX_W - b.width) / 2, y + (BOX_H - b.height) / 2)
                }
            }
        }
    }

    private fun scroll(canvas: MatrixCanvas, timeMs: Long, height: Int) {
        val b = line ?: raster.render(text, font, height, null).also { line = it }
        val travel = canvas.size + b.width
        val offset = ((timeMs / stepMs) % travel).toInt()
        blit(canvas, b, canvas.size - offset, (canvas.size - b.height) / 2)
    }

    private fun letter(c: Char, height: Int, maxWidth: Int): TextBitmap =
        letters.getOrPut(c) { raster.render(c.toString(), font, height, maxWidth) }

    /** Which of [count] items shows at [timeMs], and whether it is lit (false in the gap after it). */
    private fun slot(timeMs: Long, count: Int): Pair<Int, Boolean> {
        val index = ((timeMs / holdMs) % count).toInt()
        val within = timeMs % holdMs
        return index to (within < holdMs - GAP_MS)
    }

    private fun blit(canvas: MatrixCanvas, b: TextBitmap, x0: Int, y0: Int) {
        for (y in 0 until b.height) for (x in 0 until b.width) {
            val c = b[x, y]
            if (c > MIN_COVERAGE) canvas.light(x0 + x, y0 + y, (c * DeviceProfile.MAX_BRIGHTNESS).toInt())
        }
    }

    companion object {
        private const val GAP_MS = 120L
        private const val SMALL_HEIGHT = 8
        private const val BIG_HEIGHT = 15
        private const val BOX_W = 6
        private const val BOX_H = 10
        private const val MIN_COVERAGE = 0.06f

        /**
         * Top-left corners of the four 6x10 letter boxes: two columns either side of a 3-LED gap,
         * two rows either side of a 1-LED gap, centred on the matrix (on the Phone (3): x 5 and
         * 14, y 2 and 13, all inside the circle).
         */
        fun quadrantBoxes(size: Int): List<Pair<Int, Int>> {
            val left = (size - 15) / 2
            val top = (size - 21) / 2
            return listOf(left to top, left + 9 to top, left to top + 11, left + 9 to top + 11)
        }
    }
}
