package com.glyphiq.core.scenes

import com.glyphiq.core.render.DIE_PIPS
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.breathe
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.smooth
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.NEVER
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.scene.ToyScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Chance toys (Nothing's own set has a Magic 8 Ball, Spin the Bottle and Rock Paper Scissors, but
 * no dice or coin). A press (on the phone: a nod) rolls or flips. Results come from a generator
 * seeded with the press's time, so a replay gives the same throw.
 */

/** A deterministic number from a seed, in 0 until [n]. */
private fun pick(seed: Long, n: Int): Int {
    var z = seed + -0x61c8864680b583ebL
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    z = z xor (z ushr 31)
    return ((z ushr 1) % n).toInt()
}

/** One or two six-sided dice. Long press switches between one and two (and rolls). */
class DiceScene : ToyScene() {
    override val id = "dice"
    override val title = "Dice"
    override val frameIntervalMs = 33L
    override val iconAtMs = 1500L
    override val iconPresses = listOf(200L)
    override val lookKey = "dice"
    override val toyOptions = listOf(
        ToyOption("dice", "Dice", listOf("One", "Two")),
        ToyOption("pips", "Dots", listOf("Square", "Round")),
        ToyOption("roll", "Roll", listOf("Tumble", "Quick"), summary = "How long the dice spin before they land"),
        ToyOption.toggle("total", "Show the total", summary = "Their sum under them", needs = "dice" to 1),
    )

    private var rolledAt = NEVER
    private var rolls = 0
    private var faces = intArrayOf(5, 3)

    private val rollMs get() = if (option("roll") == 0) 1000L else 380L

    override val waitsForFirstNod get() = rolledAt == NEVER

    override fun onEvent(event: GlyphEvent) {
        when (event) {
            is GlyphEvent.Press -> if (rolledAt == NEVER || event.timeMs - rolledAt > rollMs) roll(event.timeMs)
            is GlyphEvent.LongPress -> {
                nextLook()
                roll(event.timeMs)
            }
            else -> Unit
        }
    }

    private fun roll(t: Long) {
        rolledAt = t
        rolls++
        faces = intArrayOf(pick(t * 31 + rolls, 6) + 1, pick(t * 17 + rolls * 7 + 3, 6) + 1)
    }

    override fun reset() {
        rolledAt = NEVER
        rolls = 0
        faces = intArrayOf(5, 3)
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        val since = if (rolledAt == NEVER) -1 else timeMs - rolledAt
        val rolling = since in 0 until rollMs
        val two = option("dice") == 1
        val waiting = rolledAt == NEVER
        val bright = if (waiting) (120 + 100 * breathe(timeMs, 2400)).roundToInt() else 255
        val count = if (two) 2 else 1
        for (d in 0 until count) {
            // While rolling the faces change ever more slowly, and the dice shake and hop.
            val p = if (rolling) since.toDouble() / rollMs else 1.0
            val step = (p * p * 9).toInt()
            val face = if (rolling) pick(rolledAt + d * 101 + step * 7, 6) + 1 else faces[d]
            val shake = if (rolling) (1 - p) * 1.6 else 0.0
            val jx = (sin(since * 0.09 + d * 2) * shake).roundToInt()
            val jy = (-abs(sin(since * 0.012 + d)) * shake * 1.5).roundToInt()
            if (two) die(canvas, 2 + d * 12 + jx, 7 + jy, 9, face, bright) else die(canvas, 5 + jx, 5 + jy, 15, face, bright)
        }
        if (!waiting && !rolling) {
            // A soft ring as they land.
            val after = since - rollMs
            if (after < 500) canvas.ring(4 + after / 500.0 * 8, (120 * (1 - after / 500.0)).roundToInt(), 1.2)
            if (two && on("total")) canvas.textCentered((faces[0] + faces[1]).toString(), 18, (255 * smooth(after / 300.0)).roundToInt())
        }
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        val since = if (rolledAt == NEVER) -1 else timeMs - rolledAt
        val rolling = since in 0 until rollMs
        val two = option("dice") == 1
        val p = if (rolling) since.toDouble() / rollMs else 1.0
        // Rolling, the faces change ever more slowly at a calm level; they light up as the dice land.
        val step = (easeOut(p) * rollMs / 140).toInt()
        val bright = when {
            rolledAt == NEVER -> (120 + 100 * breathe(timeMs, 2400)).roundToInt()
            rolling -> 110
            else -> (110 + 145 * smooth((since - rollMs) / 250.0)).roundToInt()
        }
        val total = two && on("total")
        for (d in 0..option("dice")) {
            val face = if (rolling) pick(rolledAt + d * 101 + step * 7, 6) + 1 else faces[d]
            val hop = if (rolling && (step + d) % 2 == 0) 1 else 0
            if (two) smallDie(canvas, 1 + d * 6, (if (total) 2 else 4) - hop, face, bright) else bigDie(canvas, face, hop, bright)
        }
        if (total && !rolling && rolledAt != NEVER) {
            SmallToys.light(canvas, SmallToys.digits(canvas, (faces[0] + faces[1]).toString(), 8, narrow = true), (255 * smooth((since - rollMs) / 300.0)).roundToInt())
        }
        return true
    }

    /** One die filling a small matrix: the matrix is the die, its dots three LEDs wide. */
    private fun bigDie(canvas: MatrixCanvas, face: Int, hop: Int, bright: Int) {
        for ((sx, sy) in DIE_PIPS[face - 1]) {
            val x = canvas.mid + sx * 4
            val y = canvas.mid + sy * 4 - hop
            canvas.rect(x - 1, y - 1, 3, 3, bright)
            if (option("pips") == 1) for (dy in listOf(-1, 1)) for (dx in listOf(-1, 1)) canvas.cut(x + dx, y + dy)
        }
    }

    /** One of two dice on a small matrix: a lit block 5 LEDs wide with dark dots. */
    private fun smallDie(canvas: MatrixCanvas, x: Int, y: Int, face: Int, bright: Int) {
        canvas.rect(x, y, 5, 5, bright)
        for ((sx, sy) in DIE_PIPS[face - 1]) canvas.cut(x + 2 + sx, y + 2 + sy)
    }

    /** A die [s] LEDs wide at [x], [y]: outline with cut corners, and its pips. */
    private fun die(canvas: MatrixCanvas, x: Int, y: Int, s: Int, face: Int, bright: Int) {
        val edge = (bright * 0.45).roundToInt()
        for (i in 1 until s - 1) {
            canvas.light(x + i, y, edge)
            canvas.light(x + i, y + s - 1, edge)
            canvas.light(x, y + i, edge)
            canvas.light(x + s - 1, y + i, edge)
        }
        val big = s >= 13
        val lo = if (big) 3 else 2
        val mid = s / 2
        val hi = s - 1 - lo
        fun at(step: Int) = when (step) { -1 -> lo; 0 -> mid; else -> hi }
        val round = option("pips") == 1
        for ((sx, sy) in DIE_PIPS[face - 1]) {
            val px = at(sx)
            val py = at(sy)
            if (big) {
                // Round dots: a plus with dim corners.
                canvas.rect(x + px - 1, y + py - 1, 3, 3, if (round) (bright * 0.3).roundToInt() else bright)
                if (round) {
                    canvas.rect(x + px, y + py - 1, 1, 3, bright)
                    canvas.rect(x + px - 1, y + py, 3, 1, bright)
                }
            } else {
                canvas.light(x + px, y + py, bright)
            }
        }
    }

}

/**
 * A coin: a press flips it. It spins up, lands on Heads or Tails, and says which in words (so no
 * one has to guess what a face means). Faces are the letters H and T, or a sun and a moon.
 */
class CoinScene : ToyScene() {
    override val id = "coin"
    override val title = "Coin flip"
    override val frameIntervalMs = 33L
    override val iconAtMs = 1800L
    override val iconPresses = listOf(200L)
    override val toyOptions = listOf(
        ToyOption("faces", "Faces", listOf("H and T", "Sun and moon"), summary = "Heads is H or the sun"),
        ToyOption.toggle("words", "Say the result", summary = "Heads or Tails in words after it lands"),
        ToyOption.toggle("streak", "Count streaks", summary = "x2, x3... when the same side comes up again"),
    )

    private var flippedAt = NEVER
    private var flips = 0
    private var heads = true
    private var streak = 0

    override val waitsForFirstNod get() = flippedAt == NEVER

    override fun onEvent(event: GlyphEvent) {
        if (event is GlyphEvent.Press && (flippedAt == NEVER || event.timeMs - flippedAt > FLIP_MS)) {
            flippedAt = event.timeMs
            flips++
            val next = pick(event.timeMs * 13 + flips, 2) == 0
            streak = if (flips > 1 && next == heads) streak + 1 else 1
            heads = next
        }
    }

    override fun reset() {
        flippedAt = NEVER
        flips = 0
        heads = true
        streak = 0
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        if (flippedAt == NEVER) {
            // Waiting: a slow wobble hints that it turns.
            coin(canvas, 0.75 + 0.25 * cos(timeMs / 700.0), -1.0, true, 170)
            return
        }
        val since = timeMs - flippedAt
        if (since < FLIP_MS) {
            val p = since.toDouble() / FLIP_MS
            // Half-turns while it rises and falls: an even count lands on heads, odd on tails.
            val turn = cos(p * PI * (if (heads) 6 else 7))
            val lift = sin(PI * p) * 5
            coin(canvas, abs(turn), -lift, turn >= 0, 255)
            return
        }
        val after = since - FLIP_MS
        val words = on("words")
        if (!words || after < SETTLE_MS) {
            // Landed: a little bounce on the result, then (with words) it makes way for the answer.
            val bounce = if (after < SETTLE_MS) abs(sin(after / 130.0)) * (1 - after.toDouble() / SETTLE_MS) * 1.5 else 0.0
            val fade = if (words) 1 - smooth((after - SETTLE_MS * 0.6) / (SETTLE_MS * 0.4)) else 1.0
            coin(canvas, 1.0, -bounce, heads, (255 * fade).roundToInt())
            if (!words) streakBadge(canvas, 21, after)
            return
        }
        // The answer in words, a small coin above it and the streak below.
        val p = smooth((after - SETTLE_MS) / 350.0)
        val b = (255 * p).roundToInt()
        if (after - SETTLE_MS < 600) {
            val q = (after - SETTLE_MS) / 600.0
            canvas.ring(3 + q * 9, (150 * (1 - q)).roundToInt(), 1.3)
        }
        canvas.ring(3.3, (b * 0.7).roundToInt(), 1.0, cy = 4.6)
        when {
            option("faces") == 0 -> canvas.text(if (heads) "H" else "T", 11, 2, b)
            heads -> canvas.disc(1.3, b, cy = 4.6)
            else -> for ((x, y) in listOf(11 to 3, 10 to 4, 10 to 5, 10 to 6, 11 to 7)) canvas.light(x, y, b)
        }
        canvas.textCentered(if (heads) "HEADS" else "TAILS", 11, b)
        streakBadge(canvas, 18, after - SETTLE_MS)
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        if (flippedAt == NEVER) {
            smallCoin(canvas, if (timeMs % 2400 < 1800) canvas.size else 9, canvas.size, 0, true, 190)
            return true
        }
        val since = timeMs - flippedAt
        if (since < FLIP_MS) {
            val p = since.toDouble() / FLIP_MS
            val turn = cos(p * PI * (if (heads) 4 else 5))
            smallCoin(canvas, 1 + 2 * (abs(turn) * 4).roundToInt(), 9, (sin(PI * p) * 2).roundToInt(), turn >= 0, 255)
            return true
        }
        // Landed: the coin, then the streak and the word pass by once, and the coin stays.
        val word = if (heads) "HEADS" else "TAILS"
        val after = since - FLIP_MS - SHOW_MS
        val badge = if (on("streak") && streak > 1) SHOW_MS else 0
        val wordMs = if (on("words")) SmallToys.passMs(canvas, word) else 0
        when (after) {
            in 0 until badge -> SmallToys.light(canvas, SmallToys.digits(canvas, "X$streak", 4, narrow = false), 255)
            in badge until badge + wordMs -> SmallToys.pass(canvas, word, after - badge)
            else -> {
                val from = if (after < 0) -SHOW_MS else badge + wordMs
                smallCoin(canvas, canvas.size, canvas.size, 0, heads, (80 + 175 * smooth((after - from) / 250.0)).roundToInt())
            }
        }
        return true
    }

    /** The coin on a small matrix, [w] by [h] LEDs, raised by [lift]; its face shows while it is turned to us. */
    private fun smallCoin(canvas: MatrixCanvas, w: Int, h: Int, lift: Int, headsUp: Boolean, bright: Int) {
        val cy = canvas.mid - lift
        SmallToys.oval(canvas, w, h, cy, bright)
        val big = h > 9
        if (w < 7) return
        val faces = if (big && w > 9) BIG_FACES else SMALL_FACES
        canvas.icon(faces[option("faces") * 2 + if (headsUp) 0 else 1], cy = cy, brightness = bright)
    }

    private fun streakBadge(canvas: MatrixCanvas, y: Int, ms: Long) {
        if (!on("streak") || streak < 2 || ms < 0) return
        canvas.textCentered("X$streak", y, (170 * smooth(ms / 400.0)).roundToInt())
    }

    /** The coin squeezed to [width] (0..1) as it turns, raised by [dy], showing heads or tails. */
    private fun coin(canvas: MatrixCanvas, width: Double, dy: Double, headsUp: Boolean, bright: Int) {
        val c = canvas.center
        val r = 9.0
        val w = width.coerceAtLeast(0.08)
        for (y in 0 until canvas.size) for (x in 0 until canvas.size) {
            val ex = (x - c) / (r * w)
            val ey = (y - c - dy) / r
            val d = hypot(ex, ey)
            if (d > 1.05 || d <= 0.86) continue
            canvas.light(x, y, bright) // the rim; the face stays dark so the mark reads
        }
        if (w < 0.6) return
        val cy = c + dy
        if (option("faces") == 0) {
            // A big H or T, twice the small font's size.
            canvas.text(if (headsUp) "H" else "T", (c - 2.5).roundToInt(), (cy - 4.5).roundToInt(), bright, scale = 2)
        } else if (headsUp) {
            canvas.disc(2.4 * w, bright, c, cy)
            for (k in 0 until 8) {
                val a = k * PI / 4
                canvas.light((c + 5 * w * cos(a)).roundToInt(), (cy + 5 * sin(a)).roundToInt(), bright)
            }
        } else {
            Bits.crescent(canvas, c, cy, 4.2, 3.6, 2.2, -1.0, bright, w)
        }
    }

    private companion object {
        const val FLIP_MS = 1400L
        const val SETTLE_MS = 700L

        /** On a small matrix: how long the coin and the streak show. */
        const val SHOW_MS = 1000L

        /** Heads and tails as letters, then as a sun and a moon. */
        val BIG_FACES = listOf(
            listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
            listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
            listOf("...#...", ".#...#.", "..###..", "#.###.#", "..###..", ".#...#.", "...#..."),
            listOf("..##.", ".##..", "##...", "##...", "##..#", ".####", "..##."),
        )
        val SMALL_FACES = listOf(
            listOf("#.#", "#.#", "###", "#.#", "#.#"),
            listOf("###", ".#.", ".#.", ".#.", ".#."),
            listOf(".#.", "###", ".#."),
            listOf(".##", "##.", "##.", "##.", ".##"),
        )
    }
}
