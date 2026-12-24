package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The classic effects drawn for a small matrix (13×13): whole LEDs, lit or dark. The abstract ones
 * keep their idea as a bold shape: Alive thing is a creature, Noise field flowing lines, Shade cycle
 * a turning half, Energy nebula an outlined cloud with a solid heart.
 */
internal object ClassicSmall {
    /** A sixteenth of a turn: the poses turning shapes step through. */
    private const val POSE = PI / 8
    /** Frames the strobe takes to fill in. */
    private const val FILLING = 5.0

    /** 0..1 as a canvas brightness. */
    private fun lit(v: Number): Int = (v.toDouble().coerceIn(0.0, 1.0) * 255).roundToInt()

    /** Follows a value down at once but up by at most [step] a frame, so big shapes grow instead of flashing. */
    private class Rise(private val step: Double) {
        private var at = 0.0
        fun to(v: Double): Double { at = min(v, at + step); return at }
    }

    /** True where [inside] ends: the one-LED outline of a region ([x], [y] in it). */
    private inline fun edge(x: Int, y: Int, inside: (Int, Int) -> Boolean) =
        !(inside(x - 1, y) && inside(x + 1, y) && inside(x, y - 1) && inside(x, y + 1))

    /** The region [inside] without tips that hang on by one LED. */
    private fun trimmed(inside: (Int, Int) -> Boolean): (Int, Int) -> Boolean = { x, y ->
        inside(x, y) && listOf(inside(x - 1, y), inside(x + 1, y), inside(x, y - 1), inside(x, y + 1)).count { it } > 1
    }

    /** True for the LEDs within [radius] (by angle) of the middle. */
    private fun MatrixCanvas.within(radius: (Double) -> Double) = trimmed { x, y ->
        val dx = (x - mid).toDouble(); val dy = (y - mid).toDouble()
        surface.isLed(x, y) && hypot(dx, dy) <= radius(atan2(dy, dx)) + 0.3
    }

    private inline fun MatrixCanvas.each(at: (x: Int, y: Int) -> Unit) {
        for (y in 0 until size) for (x in 0 until size) at(x, y)
    }

    /** A one-LED line outwards at [angle] from [from] to [to] LEDs from the middle. */
    private fun MatrixCanvas.ray(angle: Double, from: Double, to: Double, brightness: Int) {
        fun x(r: Double) = (mid + cos(angle) * r).roundToInt()
        fun y(r: Double) = (mid + sin(angle) * r).roundToInt()
        line(x(from), y(from), x(to), y(to), brightness)
    }

    /** A column's LEDs: its first and last row. */
    private fun MatrixCanvas.column(x: Int): IntRange {
        val rows = (0 until size).filter { surface.isLed(x, it) }
        return rows.first()..rows.last()
    }

    fun beatMonitor(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var phase = 0.0
        val spikes = DoubleArray(4) { 99.0 }
        var next = 0
        val heights = intArrayOf(1, -5, 2) // a heartbeat, column by column: dip, peak, dip
        val rows = IntArray(g.n)
        val joined = if (v["lineThickness"] < 0.2f) 0.4 else 1.0
        val thick = v["lineThickness"] > 0.7f
        return { m ->
            phase += 0.05 * v["waveSpeed"] * (0.4 + m.energy)
            for (i in spikes.indices) spikes[i] += 0.45
            if (m.hit && v["spike"] > 0f) { spikes[next] = 1.0; next = (next + 1) % spikes.size }
            val rest = v["baselineBrightness"].toDouble()
            val line = rest + (1 - rest) * max(m.drive.toDouble(), m.pulse * 0.6)
            val beating = BooleanArray(g.n)
            for (x in 0 until g.n) {
                var y = sin((x / g.last.toDouble() - phase) * TAU) * 2 * v["waveHeight"] * m.drive
                for (s in spikes) heights.getOrNull(floor(s).toInt() - x)?.let { y = it * (0.3 + 0.875 * v["spike"]); beating[x] = true }
                rows[x] = (g.c + y).roundToInt().coerceIn(0, g.last)
            }
            canvas {
                for (x in 0 until g.n) {
                    val y = rows[x]
                    // A step belongs to its higher end, so a beat is one LED wide.
                    val foot = max(rows[max(x - 1, 0)], rows[min(x + 1, g.last)])
                    val b = if (beating[x]) max(line, 0.6 + 0.4 * m.pulse) else line
                    light(x, y, lit(b))
                    for (r in y + 1 until foot) light(x, r, lit(b * joined))
                    if (thick) light(x, y + 1, lit(b))
                }
            }
        }
    }

    fun pulse(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val radius = DoubleArray(6) { 99.0 }
        val strength = DoubleArray(6)
        var next = 0
        val width = v["ringThickness"]
        return { m ->
            for (i in radius.indices) radius[i] += v["pulseSpeed"] / 8.0
            if (m.hit) { radius[next] = 3.0; strength[next] = 0.75 + 0.25 * max(m.energy, m.bass); next = (next + 1) % radius.size }
            canvas {
                val core = v["core"]
                if (m.pulse > 0.3f) ball(3, lit(core * 1.5)) else light(mid, mid, lit(core * 0.8))
                var free = 0 // the next ring out leaves a dark ring after the one before it
                for (k in radius.indices) {
                    val i = (next - 1 - k + 2 * radius.size) % radius.size
                    val r = radius[i].toInt()
                    if (r > mid || r < free) continue
                    free = r + 2
                    val b = lit(strength[i] * (0.65 + 0.35 * m.pulse) * (1 - v["fadeIntensity"] * (r - 3) / (mid - 3)))
                    circle(2 * r + 1, b)
                    if (width > 0.75f) circle(2 * r - 1, b)
                    if (width < 0.35f) each { x, y ->
                        // A thin ring: dotted.
                        if (max(abs(x - mid), abs(y - mid)) > 1 && Math.floorMod(if (abs(x - mid) > abs(y - mid)) y - mid else x - mid, 2) != 0) cut(x, y)
                    }
                }
            }
        }
    }

    /** A creature: a solid body whose edge ripples with crossing waves, looking around with dark eyes. */
    fun aliveThing(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var t = 0.0
        val lobes = 1 + v["waveComplexity"].roundToInt()
        val holes = (v["patternDensity"] * 3.2).toInt()
        val size = Rise(0.12)
        val look = Steady()
        return { m ->
            t += 0.05 * v["movementSpeed"] * (0.4 + 1.6 * m.drive)
            val r = size.to(3.7 + 1.3 * m.drive)
            val wave = 0.8 + 1.3 * m.pulse * v["variation"]
            val eyes = look.of(sin(t * 0.5) * 1.4)
            canvas {
                val body = within { a -> r + wave * (0.65 * sin(a * lobes + t) + 0.45 * sin(a * (lobes + 1) - t * 0.7)) }
                each { x, y -> if (body(x, y)) light(x, y, lit(0.65 + 0.35 * m.drive)) }
                if (holes >= 2) { cut(mid - 1 + eyes, mid - 1, 1, 2); cut(mid + 1 + eyes, mid - 1, 1, 2) }
                if (holes % 2 == 1) cut(mid + eyes, mid + if (holes == 3) 2 else 0)
            }
        }
    }

    fun spinny(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var angle = 0.0
        var kick = 0.0
        val blades = v.int("bladeCount")
        val step = min(POSE, TAU / blades / 3)
        val reach = 2.6 + (g.r - 2.1) * v["bladeLength"]
        return { m ->
            if (m.hit) kick += 0.25 * v["kick"]
            kick *= 0.9
            angle += (0.015 + 0.06 * m.drive) * v["rotationSpeed"] + kick
            val turned = floor(angle / step) * step
            canvas {
                val b = lit(0.6 + 0.4 * m.drive)
                each { x, y ->
                    val d = g.dist(x, y)
                    // Blades: wedges a little under half their share of the circle, clear of the hub.
                    if (d in 2.2..reach && wrap((g.angle(x, y) - turned) / TAU * blades + 0.21, 1.0) < 0.42) light(x, y, b)
                }
                val hub = lit(if (v["centerBrightness"] > 0f) 0.5 + 0.5 * v["centerBrightness"] else 0.0)
                light(mid, mid, hub)
                if (m.pulse > 0.4f) for (d in intArrayOf(-1, 1)) { light(mid + d, mid, hub); light(mid, mid + d, hub) }
            }
        }
    }

    fun spectrum(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val bars = (g.n + 1) / 2
        val peaks = DoubleArray(bars)
        val age = IntArray(bars)
        val hold = (v["peakHold"] * 45).toInt()
        return { m ->
            canvas {
                val b = lit(1 - 0.55 * v["flash"] * (1 - m.pulse))
                for (i in 0 until bars) {
                    val rows = column(2 * i)
                    val tall = rows.last - rows.first + 1
                    val level = bandAt(m.bands, i / (bars - 1.0) * v["frequencyRange"]) * v["barSensitivity"]
                    val h = (level * tall).roundToInt().coerceIn(1, tall)
                    if (h >= peaks[i]) { peaks[i] = h.toDouble(); age[i] = 0 } else if (++age[i] > hold) peaks[i] = max(h.toDouble(), peaks[i] - 0.2)
                    for (k in 0 until h) light(2 * i, rows.last - k, b)
                    val peak = peaks[i].roundToInt()
                    if (hold > 0 && peak > h + 1) light(2 * i, rows.last - peak + 1)
                }
            }
        }
    }

    fun radialSpokes(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var rot = 0.0
        var kick = 0.0
        val spokes = 4 * (v.int("spokeCount") / 8)
        // Spokes stand on the clean directions and hop from one to the next.
        val step = min(PI / 4, TAU / spokes)
        val from = if (spokes > 8) 3.4 else 2.2
        val far = max(from + 1, g.r * v["spokeLength"])
        return { m ->
            if (m.hit) kick += 0.12 * v["kick"]
            kick *= 0.88
            rot += 0.01 * v["rotationSpeed"] + kick
            val turned = floor(rot / step) * step
            canvas {
                light(mid, mid)
                for (i in 0 until spokes) ray(TAU * i / spokes + turned, from, from + 1 + m.bands[i * m.bands.size / spokes] * (far - from - 1), lit(0.7 + 0.3 * m.pulse))
            }
        }
    }

    fun bassBlobs(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var t = 0.0
        val count = v.int("blobCount")
        val size = Rise(0.1)
        val xs = List(count) { Steady() }
        val ys = List(count) { Steady() }
        val orbit = 4.7 - 1.8 * v["mergeIntensity"]
        return { m ->
            t += 0.015 * v["blobSpeed"] * (0.5 + m.drive)
            val s = size.to(0.35 + 0.65 * v["blobSize"] + 1.0 * m.drive + 0.3 * m.pulse - max(0, count - 3) * 0.4)
            canvas {
                for (i in 0 until count) {
                    val a = t + i * TAU / count
                    // Each grows a moment after the one before.
                    val d = 1 + 2 * (s - i * 0.12 + 0.3).toInt().coerceIn(1, 3)
                    ball(d, lit(0.6 + 0.4 * m.drive), xs[i].of(g.c + cos(a) * orbit), ys[i].of(g.c + sin(a) * orbit))
                }
            }
        }
    }

    fun trebleSparkles(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        // Sparkles sit on every other LED, so two never touch; a big one keeps the places round it free.
        val spots = (0 until g.n * g.n).filter { it % g.n % 2 == 0 && it / g.n % 2 == 0 && g.isLed(it % g.n, it / g.n) }
        val left = IntArray(spots.size)
        val life = IntArray(spots.size)
        val big = BooleanArray(spots.size)
        var spawned = 0
        fun spawn() {
            val i = (hash01(spawned, 11) * spots.size).toInt().coerceAtMost(spots.size - 1)
            fun near(test: (Int) -> Boolean) = spots.indices.any { left[it] > 0 && test(it) && abs(spots[it] % g.n - spots[i] % g.n) + abs(spots[it] / g.n - spots[i] / g.n) <= 2 }
            if (left[i] == 0 && !near { big[it] }) {
                big[i] = hash01(spawned, 7) < v["sparkleSize"] * 0.8 && !near { true }
                life[i] = (5 + v["sparkleDuration"] * 34 * (0.6 + 0.8 * hash01(spawned, 5))).toInt()
                left[i] = life[i]
            }
            spawned++
        }
        var carry = 0.0
        return { m ->
            if (m.hit) repeat((3 + v["sparkleCount"] * 8).toInt()) { spawn() }
            carry += m.drive * v["sparkleCount"] * 0.4
            while (carry >= 1) { spawn(); carry -= 1 }
            canvas {
                for (i in spots.indices) if (left[i] > 0) {
                    val x = spots[i] % g.n; val y = spots[i] / g.n
                    val part = left[i].toDouble() / life[i]
                    light(x, y, lit(if (part > 0.35) 1.0 else 0.4))
                    if (big[i] && part > 0.6) for (d in intArrayOf(-1, 1)) { light(x + d, y); light(x, y + d) }
                    left[i]--
                }
            }
        }
    }

    fun peakDetectors(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        // Eight places round the ring, a dark LED between them even when full; bass at the top, clockwise.
        val places = listOf(6 to 1, 10 to 2, 11 to 6, 10 to 10, 6 to 11, 2 to 10, 1 to 6, 2 to 2)
        val held = DoubleArray(places.size)
        val sizes = List(places.size) { Rise(0.1) }
        val threshold = 0.1 + v["threshold"] * 0.6
        return { m ->
            canvas {
                val per = m.bands.size / places.size
                places.forEachIndexed { i, (x, y) ->
                    val band = (0 until per).maxOf { m.bands[i * per + it] }
                    held[i] = max(((band - threshold) / (1 - threshold)).coerceIn(0.0, 1.0), held[i] * (0.8 + 0.18 * v["peakHold"]))
                    val s = sizes[i].to(if (held[i] < 0.05) 0.0 else held[i] * (0.4 + 0.8 * v["bloomSize"]) + 0.25 * m.pulse)
                    // A bloom dims as one while its peak falls.
                    val b = lit(0.55 + 0.45 * held[i])
                    if (held[i] >= 0.05) light(x, y, b)
                    if (s > 0.3) for (d in intArrayOf(-1, 1)) { light(x + d, y, b); light(x, y + d, b) }
                    if (s > 0.7) ball(3, b, x, y)
                }
            }
        }
    }

    /** A ball lobbed between two paddles. */
    fun stereoPingPong(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var pos = 0.0
        val sx = Steady(); val sy = Steady()
        val d = 1 + 2 * (v["dotSize"] * 2).roundToInt()
        val reach = (g.r - 2 - d / 2) * min(1f, v["movementSpeed"])
        val path = ArrayDeque<Pair<Int, Int>>()
        val keep = v["smoothing"] * 0.96
        return { m ->
            val side = if (abs(m.pan) > 0.04f) (m.pan * 6.0).coerceIn(-1.0, 1.0) else if (m.beats % 2 == 0) -1.0 else 1.0
            pos = pos * keep + side * (1 - keep)
            val at = sx.of(g.c + pos * reach) to sy.of(g.c - 3.0 * v["movementSpeed"] * (1 - pos * pos))
            path.addFirst(at)
            if (path.size > 10) path.removeLast()
            canvas {
                val paddle = lit(0.45 + 0.55 * m.pulse)
                for (x in intArrayOf(0, g.last)) rect(x, mid - 1, 1, 3, paddle)
                // Where it just was: single dimmer LEDs, clear of the ball.
                if (v["trail"] > 0f) for (k in intArrayOf(5, 9).take(if (v["trail"] > 0.6f) 2 else 1)) path.getOrNull(k)?.let { (x, y) ->
                    if (max(abs(x - at.first), abs(y - at.second)) > d / 2) light(x, y, lit(0.25 + 0.4 * v["trail"]))
                }
                ball(d, lit(0.75 + 0.25 * max(m.energy, m.pulse)), at.first, at.second)
            }
        }
    }

    fun checkerboard(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var rot = 0.0
        var parity = 0
        var sinceSwap = 999
        val square = (2 + v["squareSize"] * 2.0).roundToInt()
        return { m ->
            sinceSwap++
            if (m.hit && sinceSwap >= FlashGuard.FLASH_GAP && hash01(m.beats, 41) < v["colorShift"]) { parity = 1 - parity; sinceSwap = 0 }
            // The board circles without tilting, so its squares stay whole.
            rot += 0.015 * v["rotationSpeed"] * (0.5 + m.energy)
            val dx = (cos(rot) * square).roundToInt() - g.n / 2 + square / 2
            val dy = (sin(rot) * square).roundToInt() - g.n / 2 + square / 2
            canvas {
                val on = lit(0.6 + 0.4 * max(m.energy * 0.8f, m.pulse))
                each { x, y ->
                    if (Math.floorMod(Math.floorDiv(x + dx, square) + Math.floorDiv(y + dy, square) + parity, 2) == 0) light(x, y, on)
                }
            }
        }
    }

    /** Light and shade: a lit half turning round the circle, the shaded half a screen of dots. */
    fun hueCycle(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var turn = 0.0
        val bright = Rise(0.03)
        val shade = if (v["saturation"] < 1f) 0.3 + 0.7 * (1 - v["saturation"]) else 0.0
        return { m ->
            turn = (turn + v["cycleSpeed"] * (0.015 * (0.3 + 2 * m.drive) + 0.05 * m.pulse)) % TAU
            val a = floor(turn / POSE) * POSE
            val b = bright.to(0.5 + 0.5 * m.drive)
            canvas {
                each { x, y ->
                    val across = (x - mid) * cos(a) + (y - mid) * sin(a)
                    if (across > 0.5) light(x, y, lit(b)) else if (across < -0.9 && x % 2 == 0 && y % 2 == 0) light(x, y, lit(b * shade))
                }
            }
        }
    }

    fun ambisonicRadial(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val sectors = v.int("octantCount")
        val soft = v["smoothing"]
        val far = g.r * v["radiusMultiplier"]
        return { m ->
            fun band(s: Int) = m.bands[wrap(s.toDouble(), sectors.toDouble()).toInt() * m.bands.size / sectors]
            // Softness also evens each sector out with its neighbours, so no single LED sticks out.
            fun r(s: Int) = 2.0 + (band(s) * (1 - soft * 0.6) + (band(s - 1) + band(s + 1)) * soft * 0.3) * (far - 2.0)
            canvas {
                val ring = within { a ->
                    val pos = wrap(a) / TAU * sectors
                    val s = pos.toInt() % sectors
                    // Softness: from a step between neighbours to a smooth blend.
                    val f = ((pos - floor(pos) - 0.5) / soft + 0.5).coerceIn(0.0, 1.0)
                    r(s) * (1 - f) + r(s + 1) * f
                }
                each { x, y -> if (ring(x, y) && edge(x, y, ring)) light(x, y, lit(0.65 + 0.35 * m.pulse)) }
                light(mid, mid, lit(m.pulse))
            }
        }
    }

    /**
     * The whole circle flashes as a checkerboard of LEDs, then thins to a screen of dots: half the
     * LEDs can be bright right on the beat, where all of them at once would be held back as a flash.
     */
    fun strobe(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var flash = 0.0
        var count = 0
        var since = 999
        val keep = fadeKeep(v[MusicSync.FADE.key])
        val every = intArrayOf(1, 2, 4)[v["every"].toInt()]
        return { m ->
            since++
            if (m.hit && count++ % every == 0 && since >= FlashGuard.FLASH_GAP) { flash = 1.0; since = 0 } else if (since > FILLING) flash *= keep
            val full = min(1.0, since / FILLING)
            val b = 0.5 + 0.5 * flash
            canvas {
                if (flash > 0.15) each { x, y ->
                    if (x % 2 == 0 && y % 2 == 0) light(x, y, lit(b * (0.8 + 0.2 * full)))
                    else if (x % 2 == 1 && y % 2 == 1 && flash > 0.45) light(x, y, lit(b * full))
                }
            }
        }
    }

    /** Lines of flow: the same wave, carried along, as high as the music is loud. */
    fun noiseField(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var flow = 0.0
        val lines = 2 + v["noiseScale"].roundToInt()
        val gap = if (lines == 2) 5 else if (lines == 3) 4 else 3
        val wave = 14 - 2 * v["noiseScale"]
        return { m ->
            flow += 0.14 * v["flowSpeed"] * (0.3 + 1.5 * m.drive)
            val along = floor(flow).toInt()
            val high = 0.6 + 1.7 * m.drive
            canvas {
                for (i in 0 until lines) {
                    val base = g.c + (i - (lines - 1) / 2.0) * gap
                    fun y(x: Int) = (base + high * sin((x - along) * TAU / wave)).roundToInt()
                    for (x in 0 until size) {
                        val y = y(x); val before = y(x - 1)
                        for (r in if (before < y) min(before + 1, y)..y else y..max(before - 1, y)) light(x, r, lit(0.6 + 0.4 * m.drive))
                    }
                }
            }
        }
    }

    fun noteMap(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val held = DoubleArray(4)
        return { m ->
            val threshold = v["threshold"]
            canvas {
                for (i in held.indices) {
                    val per = m.bands.size / held.size
                    val band = (0 until per).maxOf { m.bands[i * per + it] }.toDouble()
                    val h = if (band > threshold) (band - threshold) / (1 - threshold) * size * v["noteRange"] else 0.0
                    held[i] = max(h, held[i] * (1 - (1 - v["noteHold"]) * 0.12))
                    val tall = held[i].roundToInt().coerceIn(1, size)
                    rect(1 + 3 * i, size - tall, 2, tall, lit(0.65 + 0.35 * m.drive))
                }
            }
        }
    }

    /** Clouds that run together: a solid heart where they are dense, one line round them where they thin out. */
    fun energyNebula(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        var t = 0.0
        val clouds = (v.int("blobCount") + 1) / 2
        val rim = 0.9 - 0.5 * v["softness"]
        val swell = Rise(0.08)
        val density = DoubleArray(g.n * g.n)
        return { m ->
            t += 0.012 * v["flowIntensity"] * (0.5 + m.drive)
            val s = swell.to(0.7 * m.drive + 0.3 * m.pulse)
            val spread = (2.5 + s) * (2.5 + s)
            density.fill(0.0)
            canvas {
                for (i in 0 until clouds) {
                    val a = i * TAU / clouds
                    val cx = g.c + 2.8 * cos(a + t); val cy = g.c + 2.8 * sin(a + t * 0.8)
                    val dense = 1 - v["colorShift"] * 0.7 * i / clouds
                    each { x, y -> density[y * size + x] += dense * exp(-((x - cx) * (x - cx) + (y - cy) * (y - cy)) / spread) }
                }
                val cloud = trimmed { x, y -> surface.isLed(x, y) && density[y * size + x] > rim }
                val outline = { x: Int, y: Int -> cloud(x, y) && edge(x, y, cloud) }
                each { x, y ->
                    if (outline(x, y)) light(x, y, lit(0.65 + 0.35 * m.drive))
                    // The heart keeps a dark LED to the line.
                    else if (cloud(x, y) && density[y * size + x] > 1.15 - 0.35 * s && (-1..1).none { v -> (-1..1).any { u -> outline(x + u, y + v) } }) light(x, y)
                }
            }
        }
    }
}
