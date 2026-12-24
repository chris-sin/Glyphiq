package com.glyphiq.core.ringtone

import com.glyphiq.core.device.DeviceProfile.Companion.MAX_BRIGHTNESS
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.SmallSprites
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.art
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.easeOut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.icon
import com.glyphiq.core.render.mid
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The [PlayfulEffects] drawn for a small matrix (13×13): whole-LED characters with a few clear poses. */
internal object PlayfulSmall {
    /** 0..1 as canvas brightness. */
    private fun lvl(v: Double) = (v * MAX_BRIGHTNESS).roundToInt()

    /** Shapes glow at [from] and light up fully on hits. */
    private fun MusicPulse.glow(from: Double) = lvl(from + (1 - from) * pulse)

    /** Frames since the last hit. */
    private class SinceHit {
        var frames = 1000; private set
        fun step(m: MusicPulse): Int { frames = if (m.hit) 0 else frames + 1; return frames }
    }

    // ------------------------------------------------------------------ pixel pet

    private val SPROUT_UP = listOf("#...#", "##.##", "..#..")
    private val SPROUT_OPEN = listOf(".....", "##.##", "..#..")
    private val ZED = listOf("##.", ".#.", ".##")

    /** A solid little body with dark eyes, on two feet: squashes on hits, throws its arms up when it hops, lies flat asleep. */
    fun pet(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val creature = v.int("creature")
        val wide = when { v["size"] < 0.72f -> 7; v["size"] < 0.93f -> 9; else -> 11 }
        val tall = wide / 2 + 3 - (if (creature == 2) 1 else 0)
        val gaze = Poser(1.4, 40, seed = 3)
        val blink = Blinker(6)
        val since = SinceHit()
        val sx = Steady(); val sy = Steady()
        var quiet = 0
        return { m ->
            val move = v.int("moves").let { if (it == 0) 1 + (m.clock / 4 + 1) % 4 else it }
            val hit = since.step(m)
            gaze.step(m)
            quiet = if (m.energy < 0.04f) quiet + 1 else 0
            val asleep = quiet > 2 * FPS
            val beat = m.clock + m.phase.toDouble()
            val awake = m.energy >= 0.04f
            val jump = if (move == 3 && hit in SQUASH until SQUASH + HOP) sin(PI * (hit - SQUASH) / HOP) else 0.0
            val x = sx.of(if (move == 2 && awake) cos(beat * PI) * (g.n - wide) / 2 else 0.0)
            val lift = sy.of(jump * 3 + (if (move == 1 && awake) abs(sin(beat * PI)) * 2.4 else 0.0) + (if (creature == 1 && !asleep) 1.0 else 0.0))
            val squashed = !asleep && hit < SQUASH
            val w = wide + (if (squashed || asleep) 2 else 0)
            val h = tall - (if (asleep) 2 else if (squashed) 1 else 0)
            // Wiggle waves one arm, then the other.
            val wave = if (move == 4 && awake) (if (sin(beat * 2 * PI) >= 0) 1 else -1) else 0
            val closed = asleep || blink.step(m, v.flag("blink")) > 0.5
            val b = m.glow(0.6)
            canvas {
                val cx = mid + x
                val floor = g.last - 2 - (if (asleep && creature != 1) -1 else lift) // the feet's row
                val top = floor - h
                for (row in 0 until h) {
                    val inset = when (row) { 0 -> if (w > 9) 3 else 2; 1 -> 1; h - 1 -> if (creature == 1) 0 else 1; else -> 0 }
                    for (dx in -(w / 2 - inset)..w / 2 - inset) light(cx + dx, top + row, b)
                }
                when {
                    // A ghost's hem, waving.
                    creature == 1 -> for (dx in -w / 2..w / 2) if (abs(dx) % 4 != (if (m.frame / 12 % 2 == 0) 2 else 0)) light(cx + dx, floor, b)
                    // Feet, stepping in turn.
                    !asleep -> for (side in listOf(-1, 1)) if (jump > 0 || !awake || (m.clock % 2 == 0) == (side < 0) || m.phase > 0.5f)
                        for (dx in wide / 2 - 2..wide / 2 - 1) light(cx + side * dx, floor, b)
                }
                if (creature == 2) icon(if (jump > 0 || m.pulse > 0.5f) SPROUT_UP else SPROUT_OPEN, cx + wave, top - 2, b)
                for (side in listOf(-1, 1)) if (jump > 0 || side == wave) for (y in 0..2) light(cx + side * (w / 2 + 1), top + y, b)
                // The face: eyes that glance, and a mouth that opens when it hops.
                val look = if (asleep) 0 else gaze.x.roundToInt().coerceIn(-1, 1)
                val eye = wide / 2 - 2
                val ey = top + (h - 3) / 2
                for (side in listOf(-1, 1)) {
                    val ex = cx + look + side * eye
                    if (closed) cut(if (side < 0) ex - 1 else ex, ey + 1, 2) else cut(ex, ey, 1, 2)
                }
                if (!asleep && h >= 6) cut(cx + look - 1, ey + 3, 3)
            }
            if (asleep) canvas {
                val t = m.frame / 25 % 6
                if (t < 5) icon(ZED, mid + 2 + t / 2, 5 - t, lvl(0.7))
            }
        }
    }

    private const val SQUASH = 6
    private const val HOP = 18

    // ------------------------------------------------------------------ emoji face

    private val EYES = mapOf(
        EyeShape.DOT to listOf("##.", "##.", "##."),
        EyeShape.HEART to listOf("#.#", "###", ".#."),
        EyeShape.STAR to listOf(".#.", "###", ".#."),
    )
    private val CHILL_EYE = listOf("...", "##.", "##.")
    private val SHUT_EYE = listOf("...", "###", "...")
    private val WINK = listOf("...", ".#.", "#.#")
    private val SMILE = listOf("#.....#", ".#####.")
    private val SMIRK = listOf("......#", "######.")
    private val WORRY = listOf(".#.#.#.", "#.#.#.#")
    private val GRIN = listOf("#######", ".#####.")
    private val SING = listOf("#######", "#.....#", ".#####.")

    /** The matrix's edge is the head; two bold eyes and a mouth ride up on beats. */
    fun face(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val mood = v.int("mood")
        val gaze = Poser(1.4, if (mood == 2) 8 else 45, if (mood == 2) 50 else 240, seed = 5)
        val blink = Blinker(8)
        val since = SinceHit()
        var starry = 0
        return { m ->
            val bop = if (since.step(m) < (if (mood == 1) 9 else 5)) 1 else 0
            gaze.step(m)
            if (m.hit && m.beats % 8 == 0 && m.energy > 0.7f) starry = FPS
            if (starry > 0) starry--
            val shape = when (v.int("eyes")) {
                1 -> EyeShape.DOT; 2 -> EyeShape.HEART; 3 -> EyeShape.STAR
                else -> if (starry > 0) EyeShape.STAR else EyeShape.DOT
            }
            val closed = blink.step(m, true) > 0.5
            val wink = v.flag("wink") && m.clock % 4 == 3 && m.phase < 0.4f
            // Looks ahead on the beat, glances between.
            val look = if (bop > 0) 0 else gaze.x.roundToInt().coerceIn(-1, 1)
            val open = v["sing"] * m.bass
            canvas {
                rim(m.glow(0.4))
                for (side in 0..1) {
                    val art = when {
                        wink && side == 1 -> WINK
                        closed -> SHUT_EYE
                        shape == EyeShape.DOT && mood == 0 -> CHILL_EYE
                        else -> EYES.getValue(shape)
                    }
                    val mirrored = if (side == 1) art.map { it.reversed() } else art
                    icon(mirrored, mid + (if (side == 0) -2 else 2) + look, 5 - bop)
                }
                val mouth = when {
                    open > 0.45 -> SING
                    open > 0.3 -> GRIN
                    mood == 0 -> SMIRK
                    mood == 2 -> if (m.frame / 8 % 2 == 0) WORRY else WORRY.reversed()
                    else -> SMILE
                }
                sprite(mouth, mid - 3, 8 - bop)
            }
        }
    }

    // ------------------------------------------------------------------ slime

    /** A dome of jelly: a bright skin over a dim inside, each column a whole number of LEDs high. */
    fun slime(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val half = (3 + (v["size"] - 0.6f) * 7.5f).roundToInt() + 1
        val wobble = v["wobble"].toDouble()
        val squash = Spring(1.0, 0.05, 0.86)
        val slosh = Spring(0.0, 0.03, 0.93)
        val columns = List(g.n) { Steady() }
        val heights = IntArray(g.n)
        val drops = Particles(12)
        val blink = Blinker(8)
        val bed = g.last - 1
        return { m ->
            if (m.hit) {
                squash.kick(-0.1 - 0.06 * m.bass)
                slosh.kick(0.35 * wobble * (if (m.beats % 2 == 0) 1 else -1))
                val n = (4 * v["splash"]).roundToInt()
                for (k in 0 until n) {
                    val side = if ((k + m.beats) % 2 == 0) 1 else -1
                    drops.spawn(g.c + side * (1.0 + k), bed - half - 2.0, side * (0.05 + 0.09 * hash01(m.beats, k)), -0.3 - 0.14 * hash01(k, m.beats))
                }
            }
            squash.step(); slosh.step()
            drops.step(0.012, 0.02)
            val high = (half + 2) * squash.value.coerceIn(0.6, 1.3)
            val r = half + (if (squash.value < 0.88) 1.4 else 0.5)
            for (x in heights.indices) {
                val u = (x - g.c) / r
                heights[x] = if (abs(u) >= 1) 0 else columns[x].of(high * sqrt(1 - u * u) + slosh.value * u * 2.2).coerceAtLeast(0)
            }
            // No lone LED sticking out on top.
            for (x in 1 until g.last) heights[x] = min(heights[x], max(heights[x - 1], heights[x + 1]))
            val skin = m.glow(0.7)
            canvas {
                fun inside(x: Int, y: Int) = x in heights.indices && y > bed - heights[x]
                for (x in heights.indices) for (y in bed - heights[x] + 1..bed) {
                    val edge = !inside(x - 1, y) || !inside(x + 1, y) || !inside(x, y - 1) || !surface.isLed(x - 1, y) || !surface.isLed(x + 1, y)
                    light(x, y, if (edge) skin else lvl(0.38))
                }
                if (v.flag("eyes")) {
                    val closed = blink.step(m, true) > 0.5
                    val lean = slosh.value.roundToInt().coerceIn(-1, 1)
                    val ey = bed - (high * 0.5).roundToInt()
                    for (side in listOf(-1, 1)) {
                        light(mid + lean + side * 2, ey + 1)
                        if (!closed) light(mid + lean + side * 2, ey)
                    }
                }
            }
            drops.forEach { i ->
                val x = drops.x[i].roundToInt()
                if (drops.vy[i] > 0 && drops.y[i] > bed - (heights.getOrNull(x) ?: 0)) drops.kill(i) else put(x, drops.y[i].roundToInt(), 0.9)
            }
        }
    }

    // ------------------------------------------------------------------ bubbles

    /** Clean rings 1 to 7 LEDs wide that never touch; hits burst the highest into a few drops. */
    fun bubbles(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val bubbles = Particles(10)
        val pops = Particles(6)
        val fizz = Particles(6)
        val most = 1 + (v["amount"] * 5).roundToInt()
        val every = (20 - 14 * v["amount"]).roundToInt()
        var made = 0
        /** Room for a ring [d] wide at ([x], [y]), one dark LED from the others. */
        fun free(x: Double, y: Double, d: Double, but: Int = -1): Boolean {
            bubbles.forEach { i -> if (i != but && hypot(bubbles.x[i] - x, bubbles.y[i] - y) < (bubbles.size[i] + d) / 2 + 1.5) return false }
            return true
        }
        fun blow(m: MusicPulse, y: Double?) {
            made++
            val d = (v["size"] * (2.7 + 0.8 * m.bass + 2.4 * hash01(made, 3)) / 2).toInt() * 2 + 1.0
            val from = y ?: (g.last + d / 2 + 1)
            for (k in 0 until 4) {
                val x = g.c + ((hash01(made, 5 + k) - 0.5) * 9).roundToInt()
                if (!free(x, from, d)) continue
                bubbles.spawn(x, from, 0.0, -0.05 - 0.03 * hash01(made, 4), d.coerceIn(1.0, 7.0))
                return
            }
        }
        return { m ->
            if (m.frame == 0) for (y in listOf(3.0, 7.0, 10.0)) blow(m, y)
            if (m.frame % every == 0 && bubbles.count() < most) blow(m, null)
            if (m.treble > 0.25f && m.frame % 40 == 0) fizz.spawn(g.c + ((hash01(m.frame, 24) - 0.5) * 11).roundToInt(), g.last.toDouble(), 0.0, -0.22)
            if (m.hit) repeat((v["pop"] * 2).roundToInt()) {
                var top = -1
                bubbles.forEach { i -> if (bubbles.y[i] < 8 && (top < 0 || bubbles.y[i] < bubbles.y[top])) top = i }
                if (top >= 0) {
                    pops.spawn(bubbles.x[top], bubbles.y[top], size = bubbles.size[top])
                    bubbles.kill(top)
                }
            }
            val surge = 0.7 + 2.2 * m.pulse
            bubbles.forEach { i ->
                val y = bubbles.y[i] + bubbles.vy[i] * surge
                if (free(bubbles.x[i], y, bubbles.size[i], i)) bubbles.y[i] = y
                if (y < -bubbles.size[i] / 2 - 1) bubbles.kill(i)
            }
            pops.step(0.07)
            fizz.step(0.02)
            canvas {
                bubbles.forEach { i -> bubble(bubbles.x[i].roundToInt(), bubbles.y[i].roundToInt(), bubbles.size[i].toInt(), m.glow(0.6)) }
                // A pop: four drops flying off where the ring was.
                pops.forEach { i ->
                    val r = pops.size[i] / 2 + 0.5 + 1.5 * (1 - pops.life[i])
                    for (k in 0 until 4) light((pops.x[i] + cos((k + 0.5) * PI / 2) * r).roundToInt(), (pops.y[i] + sin((k + 0.5) * PI / 2) * r).roundToInt(), lvl(0.4 + 0.6 * pops.life[i]))
                }
                fizz.forEach { i -> if (free(fizz.x[i], fizz.y[i], 1.0)) light(fizz.x[i].roundToInt(), fizz.y[i].roundToInt(), lvl(0.45)) }
            }
        }
    }

    /** A bubble [d] LEDs wide: a dot, a diamond, or a ring with a glint when there is room. */
    private fun MatrixCanvas.bubble(x: Int, y: Int, d: Int, b: Int) {
        if (d == 3) for ((dx, dy) in listOf(0 to -1, -1 to 0, 1 to 0, 0 to 1)) light(x + dx, y + dy, b) else circle(d, b, x, y)
        if (d >= 7) light(x - 1, y - 1, b)
    }

    // ------------------------------------------------------------------ heartbreak

    private val BIG_HEART = art("""
        ..##...##..
        .####.####.
        ###########
        ###########
        ###########
        .#########.
        ..#######..
        ...#####...
        ....###....
        .....#.....""")

    /** Where the crack runs, row by row from the notch: off the middle by so many LEDs. */
    private val CRACK = intArrayOf(0, 0, -1, 0, 1, 0, -1, 0, 0, 0)

    /** A heart in two sizes, swelling on the beat; the crack runs down LED by LED, then the halves part, hang and mend. */
    fun heart(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val outline = v.int("style") == 1
        val every = v.int("breakEvery")
        val since = SinceHit()
        var cracks = 0
        var broken = BREAK
        var level = 0.0
        return { m ->
            val hit = since.step(m)
            broken++
            if (m.hit) {
                cracks = (cracks + 1) % every
                if (cracks == 0) broken = 0
            }
            // The light follows the size a moment later, so a beat isn't a flash.
            level += (max(m.pulse.toDouble(), m.energy * 0.5) - level) * 0.12
            val apart = when { broken < 5 -> 1; broken < BREAK - 6 -> 2; broken < BREAK -> 1; else -> 0 }
            val art = if (apart == 0 && hit < 16 * v["beat"]) BIG_HEART else SmallSprites.HEART
            val c = art[0].length / 2
            val deep = if (apart > 0) art.size else (cracks * (art.size - 1.0) / (every - 1)).roundToInt()
            val b = lvl(0.6 + 0.4 * level)
            canvas {
                val top = mid - art.size / 2 + (if (art.size > 8) 0 else 1)
                fun half(x: Int, y: Int) = if (x < c + CRACK[y]) -1 else 1
                fun on(x: Int, y: Int, side: Int) = art.getOrNull(y)?.getOrNull(x) == '#' && (apart == 0 || half(x, y) == side)
                for (y in art.indices) for (x in art[y].indices) {
                    val side = half(x, y)
                    if (!on(x, y, side)) continue
                    val crack = apart == 0 && y in 1..deep && x == c + CRACK[y]
                    val edge = !on(x - 1, y, side) || !on(x + 1, y, side) || !on(x, y - 1, side) || !on(x, y + 1, side)
                    if (if (outline) edge || crack else !crack) light(mid - c + x + side * apart, top + y + (if (apart == 2 && side > 0) 1 else 0), b)
                }
            }
        }
    }

    /** Frames a broken heart stays apart. */
    private const val BREAK = 55

    // ------------------------------------------------------------------ fireworks

    /** One firework: climbs to ([x], [y]) and waits there for the next beat to burst [reach] LEDs wide. */
    private class Shell(val x: Int, val y: Int, val reach: Double, val seed: Int) {
        var age = 0
        var burst = -1
    }

    /** Every beat sends up a rocket and bursts the one before: a few whole sparks flying out evenly, with short tails. */
    fun fireworks(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val shells = ArrayDeque<Shell>()
        val kind = v.int("burst")
        val sparks = v.int("sparks") / 4 * 4
        val tail = (v["trail"] * 3).roundToInt()
        return { m ->
            if (m.hit || m.frame == 0) {
                // One burst at a time: the next one hurries the last out.
                if (shells.any { it.burst < 0 && it.age > 8 }) for (s in shells) s.burst = if (s.burst < 0) 0 else max(s.burst, LASTS - 6)
                val loud = max(m.energy, 0.4f).toDouble()
                val side = if (m.beats % 2 == 0) -1 else 1
                shells += Shell(mid(g) + side * (hash01(m.beats, 31) * 2.9).toInt(), (6.6 - 2.6 * loud).roundToInt(), 3 + 2.2 * loud, m.beats)
            }
            for (s in shells) {
                s.age++
                if (s.burst >= 0) s.burst++ else if (s.age > 45) s.burst = 0
            }
            shells.removeAll { it.burst > LASTS }
            canvas {
                for (s in shells) if (s.burst < 0) {
                    val y = (g.last - (g.last - s.y) * easeOut(s.age / 24.0)).roundToInt()
                    light(s.x, y)
                    if (s.age < 20) for (k in 1..1 + tail) light(s.x, y + k, lvl(0.5))
                } else {
                    // The tail is where the sparks were a few frames ago.
                    for (k in (if (kind == 2) tail + 2 else tail) downTo 0) if (s.burst > k * 4) sparks(s, s.burst - k * 4, kind, sparks) { x, y, i ->
                        val fade = min(1.0, (LASTS - s.burst) / 12.0)
                        val crackles = s.burst > 12 && hash01(i + s.seed, m.frame / 4) < 0.35 * m.treble
                        if (!crackles || k > 0) light(x, y, lvl((if (k == 0) 1.0 else 0.45) * fade))
                    }
                }
            }
        }
    }

    private fun mid(g: Grid) = g.n / 2

    /** The [n] sparks of [s] at frame [t] of its burst: rays, then fuller ones (Peony), one ring (Ring), or drooping strands (Willow). */
    private inline fun sparks(s: Shell, t: Int, kind: Int, n: Int, at: (x: Int, y: Int, i: Int) -> Unit) {
        val out = s.reach * easeOut(t / 20.0)
        for (i in 0 until (if (kind == 2) n / 4 + 1 else n)) {
            val x: Double; val y: Double
            if (kind == 2) {
                val u = 2.0 * i / (n / 4) - 1
                x = u * out * 1.1
                y = -out * 0.6 * (1 - u * u) + 0.0045 * t * t
            } else {
                val shell = if (kind == 1) 0 else i / 8
                val a = if (kind == 1) TAU * i / n else TAU * (i % 8) / 8 + (if (shell == 2) TAU / 16 else 0.0)
                val r = out * (if (shell == 0) 1.0 else if (shell == 1) 0.45 else 0.75)
                x = cos(a) * r; y = sin(a) * r
            }
            at(s.x + x.roundToInt(), s.y + y.roundToInt(), i)
        }
    }

    /** Frames a burst lasts. */
    private const val LASTS = 36
}
