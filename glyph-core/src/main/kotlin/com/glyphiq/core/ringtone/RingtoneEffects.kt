package com.glyphiq.core.ringtone

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private fun FloatArray.put(n: Int, x: Int, y: Int, v: Double) {
    if (x in 0 until n && y in 0 until n) this[y * n + x] = v.toFloat()
}

private fun FloatArray.maxPut(n: Int, x: Int, y: Int, v: Double) {
    if (x in 0 until n && y in 0 until n) this[y * n + x] = max(this[y * n + x], v.toFloat())
}

/** Which squares of the Checkerboard are lit (0 or 1): they swap on hits, as often as "Swap on beats" says. */
internal class SquareSwap(v: EffectValues) {
    private val share = v["colorShift"]
    private var parity = 0
    private var since = 999
    fun step(m: MusicPulse): Int {
        since++
        // At most 3 swaps a second: large-area flashing faster than that is unsafe (WCAG 2.3.1).
        if (m.hit && since >= FlashGuard.FLASH_GAP && hash01(m.beats, 41) < share) { parity = 1 - parity; since = 0 }
        return parity
    }
}

/** The Strobe's flash: full on every 1st, 2nd or 4th hit, then it holds for [hold] frames and fades. */
internal class Rally(v: EffectValues) {
    /** The part of a beat the ball takes to cross; then it waits for the next one. */
    private val crossing = 0.5 + 0.45 * v["smoothing"] / 0.95
    private val reach = min(1f, v["movementSpeed"])
    private var now = -1.0
    private var beat = 0
    private var phase = 0.0
    /** The bat that hit last: -1 left, 1 right. */
    var side = 1; private set

    /** Where the ball is, -1 (left bat) .. 1 (right). It always gets to the other bat before it turns, also when the beat jumps. */
    fun at(m: MusicPulse): Double {
        if (m.clock != beat && now * -side >= 0.99) { side = -side; beat = m.clock }
        // Just fast enough to be there in time; late for a beat, it hurries.
        val left = crossing - m.phase
        val step = if (m.clock != beat || left <= 0) FASTEST else (-side - now) * -side * (m.phase - phase).coerceAtLeast(0.0) / (left + m.phase - phase)
        phase = m.phase.toDouble()
        now = (now - side * step.coerceIn(0.0, FASTEST)).coerceIn(-1.0, 1.0)
        return now * reach
    }

    private companion object {
        /** The most it moves in a frame. */
        const val FASTEST = 0.18
    }
}

/** Strobe's flash: at once on a beat, then fading. */
internal class StrobeFlash(v: EffectValues) {
    private val keep = fadeKeep(v[MusicSync.FADE.key])
    private val every = intArrayOf(1, 2, 4)[v["every"].toInt()]
    private var count = 0
    /** Frames since the last flash. */
    private var since = 999
    var level = 0.0; private set
    fun step(m: MusicPulse) {
        since++
        if (m.hit && count++ % every == 0 && since >= FlashGuard.FLASH_GAP) { level = 1.0; since = 0 } else level *= keep
    }
}

/**
 * The classic presets, rebuilt on [MusicSync]: each keeps its idea,
 * but follows hits and levels the same way as every other effect. Starting values are tuned on a
 * test song (see MusicSyncTest) so each reads clearly on its own.
 */
object RingtoneEffects {
    val beatMonitor = effect(
        "beatmonitor", "Beat monitor", "A heart-monitor line: waves grow with the music, a spike runs across on every beat",
        SyncDefaults(Follow.ENERGY, fadeMs = 180f), LookDefaults(),
        p("waveHeight", "Wave height", 0f, 2f, 1f),
        p("waveSpeed", "Wave speed", 0f, 2f, 1f),
        p("lineThickness", "Line thickness", 0f, 1f, 0.35f),
        pct("baselineBrightness", "Resting line", 0.35f, LOOK),
        pct("spike", "Beat spike", 0.8f, MUSIC),
        small = ClassicSmall::beatMonitor,
    ) { g, v ->
        var phase = 0.0
        val spikes = DoubleArray(4) { -100.0 }
        var next = 0
        val rows = IntArray(g.n)
        EffectDraw { m, out ->
            phase += 0.06 * v["waveSpeed"] * (0.4 + m.energy)
            if (m.hit && v["spike"] > 0f) { spikes[next] = -2.0; next = (next + 1) % spikes.size }
            for (i in spikes.indices) spikes[i] += 0.9
            val amp = g.s(5.0) * v["waveHeight"] * m.drive
            val thick = (v["lineThickness"] * 2.4).roundToInt()
            val rest = v["baselineBrightness"].toDouble()
            val bright = rest + (1 - rest) * max(m.drive.toDouble(), m.pulse * 0.6) // the resting line is the floor
            for (col in 0 until g.n) {
                val x = col / g.last.toDouble()
                var y = (sin((x + phase) * PI * 2) * 0.6 + sin((x + phase) * PI * 5) * 0.25 + sin((x * 3 - phase) * PI * 3) * 0.15) * amp
                for (s in spikes) {
                    val dx = col - s
                    y -= v["spike"] * g.s(7.0) * exp(-dx * dx / 1.2) - v["spike"] * g.s(3.0) * exp(-(dx - 1.6) * (dx - 1.6) / 0.8)
                }
                rows[col] = (g.c + y).roundToInt().coerceIn(0, g.last)
            }
            val restOnly = m.drive < 0.02f && spikes.all { it > g.n + 3 || it < -50 }
            for (col in 0 until g.n) {
                val row = rows[col]
                val prev = if (col > 0) rows[col - 1] else row
                val b = if (restOnly) rest else bright
                for (rr in min(prev, row)..max(prev, row)) out.put(g.n, col, rr, b)
                for (o in 1..thick) { out.maxPut(g.n, col, row + o, b * 0.6); out.maxPut(g.n, col, row - o, b * 0.6) }
            }
        }
    }

    val pulse = effect(
        "pulse", "Pulse", "A ring bursts from the centre on every beat",
        SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(),
        p("pulseSpeed", "Ring speed", 0.3f, 2f, 1f),
        p("ringThickness", "Ring width", 0.2f, 1f, 0.5f),
        pct("fadeIntensity", "Fade towards the rim", 0.5f, LOOK),
        pct("core", "Centre glow", 0.6f, LOOK),
        small = ClassicSmall::pulse, turn = Turn.NEVER,
    ) { g, v ->
        val radius = DoubleArray(8) { 99.0 }
        val strength = DoubleArray(8)
        var next = 0
        EffectDraw { m, out ->
            if (m.hit) {
                radius[next] = 0.0
                strength[next] = 0.65 + 0.35 * max(m.energy, m.bass)
                next = (next + 1) % radius.size
            }
            val speed = g.r / 34 * v["pulseSpeed"] // edge in about 0.6 s
            for (i in radius.indices) radius[i] += speed
            val width = 0.8 + v["ringThickness"] * 2.4
            val coreR = g.s(1.2) + g.s(2.0) * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                var b = v["core"] * (0.25 + 0.75 * m.pulse) * soft(coreR, d, 1.6)
                for (i in radius.indices) {
                    if (radius[i] > g.r + 2) continue
                    b = max(b, ringAt(d, radius[i], width) * strength[i] * (1 - v["fadeIntensity"] * radius[i] / g.r * 0.8))
                }
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    val aliveThing = effect(
        "alivething", "Alive thing", "Interfering waves that breathe and quicken with the music",
        SyncDefaults(Follow.ENERGY, fadeMs = 260f), LookDefaults(contrast = 1.6f),
        p("waveComplexity", "Complexity", 0f, 2f, 1f),
        p("movementSpeed", "Speed", 0f, 2f, 1f),
        p("patternDensity", "Density", 0f, 1f, 0.8f),
        pct("variation", "Beat wobble", 0.5f, MUSIC),
        small = ClassicSmall::aliveThing,
    ) { g, v ->
        var t = 0.0
        EffectDraw { m, out ->
            t += 0.05 * v["movementSpeed"] * (0.4 + 1.6 * m.drive)
            val k = (0.1 + v["waveComplexity"] * 0.4) * 25.0 / g.n
            val jitter = m.pulse * v["variation"] * 0.9
            val bright = (0.15 + 0.85 * m.drive) * (0.5 + v["patternDensity"] * 0.5)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                val w1 = sin((y + x) * k + t + jitter) * 0.5 + 0.5
                val w2 = sin((y - x) * k * 1.3 + t * 0.7 - jitter) * 0.5 + 0.5
                val w3 = sin(d * k * 1.6 - t * 1.2 + jitter * 2) * 0.5 + 0.5
                out[y * g.n + x] = ((w1 + w2 + w3) / 3 * bright).toFloat()
            }
        }
    }

    val spinny = effect(
        "spinny", "Spinny", "A spinning star that speeds up with the music and kicks on beats",
        SyncDefaults(Follow.ENERGY, fadeMs = 200f), LookDefaults(contrast = 1.4f),
        p("rotationSpeed", "Rotation speed", 0f, 2f, 1f),
        p("bladeCount", "Blades", 3f, 8f, 4f, step = 1f),
        p("bladeLength", "Blade length", 0.3f, 1f, 1f),
        pct("centerBrightness", "Centre glow", 0.3f, LOOK),
        pct("kick", "Beat kick", 0.6f, MUSIC),
        small = ClassicSmall::spinny, turn = Turn.ANTICLOCKWISE,
    ) { g, v ->
        var angle = 0.0
        var kick = 0.0
        val blades = v.int("bladeCount")
        EffectDraw { m, out ->
            if (m.hit) kick += 0.25 * v["kick"]
            kick *= 0.9
            angle += ((0.02 + 0.08 * m.drive) * v["rotationSpeed"] + kick) * v.spinRate
            val reach = g.r * v["bladeLength"]
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                val ang = g.angle(x, y)
                val falloff = max(0.0, 1 - d / (reach + 0.5))
                val star = (sin(ang * blades + angle - d * 0.12) * 0.5 + 0.5).pow(1.5)
                var b = star * falloff.pow(0.6) * (0.35 + 0.65 * m.drive)
                b += v["centerBrightness"] * soft(g.s(1.5) + g.s(1.5) * m.pulse, d, 1.5)
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    val spectrum = effect(
        "spectrum", "Spectrum", "Frequency bars, bass to treble, with falling peaks that flash on beats",
        SyncDefaults(Follow.BEAT, fadeMs = 140f), LookDefaults(),
        p("barSensitivity", "Bar height", 0.5f, 2f, 1f),
        p("frequencyRange", "Range", 0.3f, 1f, 1f),
        pct("peakHold", "Peak hold", 0.3f, LOOK),
        pct("flash", "Beat flash", 0.6f, MUSIC),
        small = ClassicSmall::spectrum,
    ) { g, v ->
        val peaks = DoubleArray(g.n)
        val peakAge = IntArray(g.n)
        EffectDraw { m, out ->
            val holdFrames = (v["peakHold"] * 45).toInt()
            val accent = 1 - 0.55 * v["flash"] * (1 - m.pulse)
            for (col in 0 until g.n) {
                val h = (bandAt(m.bands, col / g.last.toDouble() * v["frequencyRange"]) * v["barSensitivity"] * g.n).coerceAtMost(g.n.toDouble())
                if (h >= peaks[col]) { peaks[col] = h; peakAge[col] = 0 }
                else if (++peakAge[col] > holdFrames) peaks[col] = max(h, peaks[col] - 0.35)
                val full = floor(h).toInt()
                for (k in 0 until full) out.put(g.n, col, g.last - k, (0.45 + 0.55 * (1 - k.toDouble() / max(1, full))) * accent)
                if (full < g.n) out.put(g.n, col, g.last - full, (h - full) * 0.9 * accent)
                val pk = peaks[col].roundToInt()
                if (holdFrames > 0 && pk > full + 1 && pk <= g.n) out.put(g.n, col, g.n - pk, 0.6 + 0.4 * m.pulse)
            }
        }
    }

    val radialSpokes = effect(
        "radialspokes", "Radial spokes", "Spokes from the centre, one per frequency band, as long as the band is loud",
        SyncDefaults(Follow.BEAT, fadeMs = 160f), LookDefaults(),
        p("spokeCount", "Spokes", 8f, 32f, 16f, step = 1f),
        p("spokeLength", "Spoke length", 0.3f, 1f, 0.95f),
        p("rotationSpeed", "Rotation speed", 0f, 2f, 0.6f),
        pct("kick", "Beat kick", 0.5f, MUSIC),
        small = ClassicSmall::radialSpokes, turn = Turn.ANTICLOCKWISE,
    ) { g, v ->
        var rot = 0.0
        var kick = 0.0
        val spokes = v.int("spokeCount")
        EffectDraw { m, out ->
            if (m.hit) kick += 0.12 * v["kick"]
            kick *= 0.88
            rot += (0.01 * v["rotationSpeed"] + kick) * v.spinRate
            val maxR = g.r * v["spokeLength"]
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                if (d > maxR + 1) continue
                val pos = wrap((g.angle(x, y) + rot) / (2 * PI), 1.0) * spokes
                val spoke = pos.toInt() % spokes
                val across = abs(pos - spoke - 0.5) * 2 // 0 on the spoke's centre line
                val len = g.s(1.5) + m.bands[spoke * m.bands.size / spokes] * (maxR - g.s(1.5))
                val b = soft(len, d, 1.2) * soft(0.55, across, 0.5) * (0.5 + 0.5 * (1 - d / (maxR + 1)))
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    val bassBlobs = effect(
        "bassblobs", "Bass blobs", "Blobs circling the centre that swell with the bass",
        SyncDefaults(Follow.BASS, fadeMs = 260f), LookDefaults(),
        p("blobCount", "Blobs", 2f, 5f, 3f, step = 1f),
        p("blobSize", "Blob size", 0f, 2f, 1f),
        p("blobSpeed", "Blob speed", 0f, 2f, 1f),
        pct("mergeIntensity", "Merge", 0.5f, LOOK),
        small = ClassicSmall::bassBlobs, turn = Turn.CLOCKWISE,
    ) { g, v ->
        var t = 0.0
        val count = v.int("blobCount")
        val sum = FloatArray(g.n * g.n)
        EffectDraw { m, out ->
            t += 0.012 * v["blobSpeed"] * (0.5 + m.drive) * v.spinRate
            val size = g.s(2.0 + v["blobSize"] * 2.5) * (0.5 + 0.8 * m.drive + 0.25 * m.pulse)
            val merge = v["mergeIntensity"]
            sum.fill(0f)
            for (blob in 0 until count) {
                val a = t + blob * 2 * PI / count
                val orbit = g.s(5.5) + g.s(1.5) * sin(t * 1.7 + blob)
                val bx = g.c + cos(a) * orbit
                val by = g.c + sin(a) * orbit
                for (y in 0 until g.n) for (x in 0 until g.n) {
                    val d = g.dist(x, y, bx, by)
                    if (d >= size) continue
                    val i = (1 - d / size).pow(0.8) * (0.2 + 0.8 * m.drive)
                    out.maxPut(g.n, x, y, i)
                    sum[y * g.n + x] += i.toFloat()
                }
            }
            // Merge: from "brightest blob wins" towards overlapping blobs adding up.
            for (k in out.indices) out[k] = out[k] * (1 - merge) + min(1f, sum[k]) * merge
        }
    }

    val trebleSparkles = effect(
        "treblesparkles", "Treble sparkles", "Sparkles burst on hi-hats and cymbals",
        SyncDefaults(Follow.TREBLE, fadeMs = 150f), LookDefaults(),
        pct("sparkleCount", "Count", 0.6f),
        pct("sparkleDuration", "Duration", 0.4f),
        pct("sparkleSize", "Size", 0.5f),
        small = ClassicSmall::trebleSparkles,
    ) { g, v ->
        val pool = 96
        val sx = DoubleArray(pool); val sy = DoubleArray(pool)
        val age = IntArray(pool) { Int.MAX_VALUE }
        val life = IntArray(pool)
        val power = DoubleArray(pool)
        var next = 0
        var spawned = 0
        fun spawn(strength: Double) {
            val i = next; next = (next + 1) % pool
            val a = hash01(spawned, 11) * 2 * PI
            val r = sqrt(hash01(spawned, 23)) * (g.r - 0.5)
            sx[i] = g.c + cos(a) * r; sy[i] = g.c + sin(a) * r
            age[i] = 0
            life[i] = (6 + v["sparkleDuration"] * 34 * (0.6 + 0.8 * hash01(spawned, 5))).toInt()
            power[i] = strength * (0.7 + 0.3 * hash01(spawned, 7))
            spawned++
        }
        var carry = 0.0
        EffectDraw { m, out ->
            if (m.hit) repeat((4 + v["sparkleCount"] * 12).toInt()) { spawn(1.0) }
            carry += m.drive * v["sparkleCount"] * 1.5
            while (carry >= 1) { spawn(0.5 + 0.5 * m.drive); carry -= 1 }
            val size = 0.6 + v["sparkleSize"] * 1.6
            for (i in 0 until pool) {
                if (age[i] >= life[i]) continue
                val fade = (1 - age[i].toDouble() / life[i]).pow(1.5) * power[i]
                age[i]++
                val reach = ceil(size).toInt()
                val cx = sx[i].roundToInt(); val cy = sy[i].roundToInt()
                for (dy in -reach..reach) for (dx in -reach..reach) {
                    val d = hypot(cx + dx - sx[i], cy + dy - sy[i])
                    out.maxPut(g.n, cx + dx, cy + dy, soft(size * 0.5, d, 0.9) * fade)
                }
            }
        }
    }

    val peakDetectors = effect(
        "peakdetectors", "Peak detectors", "Blooms around the ring where a band peaks, bass at the top",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(),
        pct("threshold", "Threshold", 0.4f),
        p("bloomSize", "Bloom size", 0f, 2f, 1f),
        pct("peakHold", "Peak hold", 0.3f, LOOK),
        small = ClassicSmall::peakDetectors,
    ) { g, v ->
        val held = DoubleArray(AudioAnalysis.BANDS)
        EffectDraw { m, out ->
            val thr = 0.1 + v["threshold"] * 0.6
            val bloom = g.s(1.8 + v["bloomSize"] * 2.2)
            val orbit = g.r - bloom * 0.6 - 0.5
            for (b in m.bands.indices) {
                val over = ((m.bands[b] - thr) / (1 - thr)).coerceIn(0.0, 1.0)
                held[b] = max(over, held[b] * (0.8 + 0.18 * v["peakHold"]))
                if (held[b] < 0.02) continue
                val a = -PI / 2 + 2 * PI * b / m.bands.size
                val px = g.c + cos(a) * orbit; val py = g.c + sin(a) * orbit
                val r = bloom * (0.6 + 0.4 * held[b] + 0.25 * m.pulse)
                for (y in 0 until g.n) for (x in 0 until g.n) {
                    val d = g.dist(x, y, px, py)
                    if (d < r + 1) out.maxPut(g.n, x, y, soft(r * 0.55, d, r * 0.9) * (0.35 + 0.65 * held[b]))
                }
            }
        }
    }

    val stereoPingPong = effect(
        "stereopingpong", "Ping-pong", "A game of table tennis in time with the music: the ball is hit on every beat",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(),
        p("dotSize", "Ball size", 0f, 1f, 0.65f),
        p("movementSpeed", "Swing", 0f, 1.5f, 1f),
        p("smoothing", "Smoothing", 0f, 0.95f, 0.75f),
        pct("trail", "Trail", 0.5f, LOOK),
        small = ClassicSmall::stereoPingPong,
    ) { g, v ->
        // The same game as on a small matrix, with a table to bounce on: whole LEDs, no soft blob.
        val rally = Rally(v)
        val d = 2 + 2 * (v["dotSize"] * 2).roundToInt()
        val path = ArrayDeque<Pair<Int, Int>>()
        val field = Field(g)
        EffectDraw { m, out ->
            field.out = out
            val pos = rally.at(m)
            // From bat to bat: over the net, down on the far half of the table, and up again.
            val way = (1 - rally.side * pos / max(0.01f, min(1f, v["movementSpeed"]))) / 2
            val y = if (way < BOUNCE) (way / BOUNCE).let { 11 + 6 * it - 22 * v["movementSpeed"] * it * (1 - it) } else ((way - BOUNCE) / (1 - BOUNCE)).let { 17 - 6 * it * (2 - it) }
            val left = (4 + (pos + 1) / 2 * (17 - d)).roundToInt(); val top = (y - d + 1).roundToInt()
            path.addFirst(left to top)
            if (path.size > 7) path.removeLast()
            field.canvas {
                fun ball(at: Pair<Int, Int>, b: Int) {
                    val round = if (d > 2) 1 else 0
                    for (r in 0 until d) { val cut = if (r == 0 || r == d - 1) round else 0; for (c in cut until d - cut) light(at.first + c, at.second + r, b) }
                }
                val beat = (90 + 165 * m.pulse).roundToInt()
                rect(3, 18, 19, 1, beat)
                rect(12, 15, 1, 3, beat)
                for (x in listOf(2, 21)) rect(x, 7, 2, 7, beat)
                // The ball as it just was, fading: a blur behind it, never loose dots.
                if (v["trail"] > 0f) for (k in listOf(6, 4, 2)) path.getOrNull(k)?.let { ball(it, (120 * v["trail"] * (1 - k / 8.0)).roundToInt()) }
                cut(left, top, d, d)
                ball(path.first(), 255)
            }
        }
    }

    /** The part of the ball's way after which it bounces on the table. */
    private const val BOUNCE = 0.72

    val checkerboard = effect(
        "checkerboard", "Checkerboard", "A turning checkerboard that swaps its squares on beats",
        SyncDefaults(Follow.BEAT, fadeMs = 200f), LookDefaults(),
        p("squareSize", "Square size", 0f, 1f, 0.5f),
        p("rotationSpeed", "Rotation speed", 0f, 2f, 0.6f),
        pct("colorShift", "Swap on beats", 0.7f, MUSIC),
        small = ClassicSmall::checkerboard, turn = Turn.ANTICLOCKWISE,
    ) { g, v ->
        var rot = 0.0
        val swap = SquareSwap(v)
        EffectDraw { m, out ->
            val parity = swap.step(m)
            rot += 0.006 * v["rotationSpeed"] * (0.5 + m.energy) * v.spinRate
            val sq = g.s(2 + v["squareSize"] * 4.0).coerceAtLeast(1.0)
            val on = 0.3 + 0.7 * max(m.energy * 0.8f, m.pulse)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val ang = g.angle(x, y) + rot
                val d = g.dist(x, y)
                val even = Math.floorMod(floor(cos(ang) * d / sq).toInt() + floor(sin(ang) * d / sq).toInt() + parity, 2) == 0
                out[y * g.n + x] = (if (even) on else 0.06).toFloat()
            }
        }
    }

    val hueCycle = effect(
        "huecycle", "Shade cycle", "A brightness sweep around the circle that turns faster with the music",
        SyncDefaults(Follow.ENERGY, fadeMs = 300f), LookDefaults(),
        p("cycleSpeed", "Cycle speed", 0f, 2f, 1f),
        pct("saturation", "Depth", 0.8f, LOOK),
        small = ClassicSmall::hueCycle, turn = Turn.ANTICLOCKWISE,
    ) { g, v ->
        var offset = 0.0
        EffectDraw { m, out ->
            offset = (offset + v.spinRate * v["cycleSpeed"] * (0.015 * (0.3 + 2 * m.drive) + 0.05 * m.pulse)) % (2 * PI)
            val bright = 0.2 + 0.8 * m.drive
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val hue = 1 - wrap((g.angle(x, y) + offset) / (2 * PI), 1.0) // brightest at the front, fading behind it
                out[y * g.n + x] = ((1 - v["saturation"] + v["saturation"] * hue) * bright).toFloat()
            }
        }
    }

    val ambisonicRadial = effect(
        "ambisonicradial", "Band ring", "A ring whose radius in each sector follows a band",
        SyncDefaults(Follow.BEAT, fadeMs = 180f), LookDefaults(),
        p("octantCount", "Sectors", 4f, 16f, 8f, step = 1f),
        p("radiusMultiplier", "Radius", 0.4f, 1.2f, 0.95f),
        p("smoothing", "Softness", 0.05f, 1f, 0.45f),
        small = ClassicSmall::ambisonicRadial,
    ) { g, v ->
        val sectors = v.int("octantCount")
        EffectDraw { m, out ->
            val maxR = g.r * v["radiusMultiplier"]
            val width = 0.8 + maxR * v["smoothing"] * 0.5
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                val pos = wrap(g.angle(x, y)) / (2 * PI) * sectors
                val s0 = pos.toInt() % sectors
                val f = pos - floor(pos)
                // Blend neighbouring sectors so the outline is a smooth closed shape.
                fun r(s: Int) = g.s(2.0) + m.bands[(s % sectors) * m.bands.size / sectors] * (maxR - g.s(2.0))
                val target = r(s0) * (1 - f) + r(s0 + 1) * f
                out[y * g.n + x] = (ringAt(d, target, width) * (0.55 + 0.45 * m.pulse)).toFloat()
            }
        }
    }

    val strobe = effect(
        "strobe", "Strobe", "The whole circle flashes on the beat (at most 3 flashes a second)",
        SyncDefaults(Follow.BEAT, fadeMs = 110f), LookDefaults(brightness = 0.85f),
        EffectParam.choice("every", "Flash on", listOf("Every beat", "Every 2nd", "Every 4th"), 0, MUSIC),
        turn = Turn.NEVER, wholeFlash = true,
    ) { _, v ->
        val strobe = StrobeFlash(v)
        EffectDraw { m, out ->
            strobe.step(m)
            out.fill(strobe.level.toFloat())
        }
    }

    val noiseField = effect(
        "noisefield", "Noise field", "A flowing field that breathes with loudness",
        SyncDefaults(Follow.ENERGY, fadeMs = 260f), LookDefaults(contrast = 1.5f),
        p("noiseScale", "Detail", 0f, 2f, 1f),
        p("flowSpeed", "Flow speed", 0f, 2f, 1f),
        small = ClassicSmall::noiseField,
    ) { g, v ->
        var t = 0.0
        EffectDraw { m, out ->
            t += 0.03 * v["flowSpeed"] * (0.3 + 1.5 * m.drive)
            val k = (0.1 + v["noiseScale"] * 0.3) * 25.0 / g.n
            val bright = 0.15 + 0.85 * m.drive
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val n = (sin(x * k + t) * cos(y * k * 1.1 - t * 0.7) + sin((x - y) * k * 0.6 + t * 0.5) * 0.5 + 1.5) / 3
                out[y * g.n + x] = (n * bright).toFloat()
            }
        }
    }

    val noteMap = effect(
        "notemap", "Peak columns", "Columns rise where bands are strong and fall slowly",
        SyncDefaults(Follow.ENERGY, fadeMs = 180f), LookDefaults(),
        p("noteRange", "Height", 0.3f, 1f, 1f),
        p("threshold", "Threshold", 0f, 0.8f, 0.3f, unit = "%"),
        pct("noteHold", "Hold", 0.4f, LOOK),
        small = ClassicSmall::noteMap,
    ) { g, v ->
        val held = DoubleArray(g.n)
        EffectDraw { m, out ->
            val thr = v["threshold"]
            for (col in 0 until g.n) {
                val band = m.bands[col * m.bands.size / g.n].toDouble()
                val h = if (band > thr) (band - thr) / (1 - thr) * g.n * v["noteRange"] else 0.0
                held[col] = max(h, held[col] * (1 - (1 - v["noteHold"]) * 0.25))
                val rows = floor(held[col]).toInt().coerceAtMost(g.n)
                for (k in 0 until rows) out.put(g.n, col, g.last - k, 0.5 + 0.5 * m.drive)
            }
        }
    }

    val energyNebula = effect(
        "nebula", "Energy nebula", "Soft glowing clouds drifting around, swelling with the bass",
        SyncDefaults(Follow.BASS, fadeMs = 350f), LookDefaults(contrast = 1.3f),
        p("blobCount", "Clouds", 3f, 8f, 5f, step = 1f),
        p("flowIntensity", "Flow", 0f, 2f, 1f),
        p("softness", "Softness", 0f, 1f, 0.6f),
        pct("colorShift", "Variation", 0.5f, LOOK),
        small = ClassicSmall::energyNebula,
    ) { g, v ->
        var t = 0.0
        val blobs = v.int("blobCount")
        EffectDraw { m, out ->
            t += 0.012 * v["flowIntensity"] * (0.5 + m.drive)
            val size = g.s(3.5 + v["softness"] * 5.0) * (0.8 + 0.3 * m.drive + 0.2 * m.pulse)
            for (blob in 0 until blobs) {
                val bx = g.c + sin(t + blob * 2.1) * g.s(7.0) * cos(t * 0.31 + blob)
                val by = g.c + cos(t * 0.9 + blob * 2.1) * g.s(7.0)
                val shade = 1 - blob * v["colorShift"] * 0.6 / blobs
                for (y in 0 until g.n) for (x in 0 until g.n) {
                    val d = g.dist(x, y, bx, by)
                    if (d < size * 2) out.maxPut(g.n, x, y, exp(-(d * d) / (size * size)) * shade * (0.2 + 0.8 * m.drive))
                }
            }
        }
    }

    /** The classic presets, in their original order. */
    val classic: List<RingtoneEffect> = listOf(
        beatMonitor, pulse, aliveThing, spinny, spectrum, radialSpokes, bassBlobs, trebleSparkles,
        peakDetectors, stereoPingPong, checkerboard, hueCycle, ambisonicRadial, strobe, noiseField,
        noteMap, energyNebula,
    )

    /** Every effect, grouped by [EffectCategory] in its order. */
    val all: List<RingtoneEffect> = (listOf(SoundCircle.circle) + ZoneLayouts.all + CoverEffects.all + MotionEffects.all + RetroEffects.all + CityEffects.all + PlayfulEffects.all + DanceEffects.all + TrendEffects.all + EyeEffects.all + HolidayEffects.all + LunarFestivalEffects.all + IndianFestivalEffects.all + FlagEffects.all + WheelEffects.all + TextEffects.all + RainEffects.all + classic).sortedBy { it.category.ordinal }

    fun byId(id: String): RingtoneEffect? = all.firstOrNull { it.id == id }

    /** The effects offered on [surface]: all of them on every phone so far. */
    fun on(surface: GlyphSurface): List<RingtoneEffect> = all.filter { it.fits(surface) }
}
