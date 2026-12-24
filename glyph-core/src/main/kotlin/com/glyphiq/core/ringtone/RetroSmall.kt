package com.glyphiq.core.ringtone

import com.glyphiq.core.render.circlePath
import com.glyphiq.core.render.along
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Solid
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.record
import com.glyphiq.core.render.wrap
import kotlin.math.atan2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Retro section on a small matrix (13×13): each object redrawn as a bold icon whose one moving
 * part carries the music. Whole LEDs only; [MID] is the one shade, for a second part.
 */
internal object RetroSmall {
    private const val MID = 105

    /** A level 0..1 as a canvas brightness. */
    private fun lv(v: Double) = (255 * v.coerceIn(0.0, 1.0)).roundToInt()

    /** The brightness of a whole object: [rest] between beats, full on them. */
    private fun beat(m: MusicPulse, rest: Double = 0.55) = lv(rest + (1 - rest) * m.pulse)

    /** The eight LEDs round a 3×3 square, clockwise from the top. */
    private val AROUND = listOf(0 to -1, 1 to -1, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1)

    fun turntable(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val spin = RecordSpin(v)
        val follow = v.flag("grooves")
        val arm = if (v.flag("arm")) 0.4 else null
        val rim = v.flag("rim")
        return { m ->
            val turns = spin.step(m)
            canvas {
                record(
                    turns, { _, _ -> if (follow) 0.25 + 0.75 * max(m.energy, m.pulse) else 1.0 },
                    shine = 0.6 + 0.4 * m.pulse, arm = arm, rim = if (rim) lv(0.4 + 0.45 * m.pulse) else 0,
                )
            }
        }
    }

    /** The cassette: its reels turn with the music; the label strip is whole on side A, split on side B. */
    fun mixtape(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val hop = Spring(stiffness = 0.2, damping = 0.7)
        val row = Steady()
        val spokes = v.int("spokes")
        var spin = 0.0
        return { m ->
            if (m.hit) hop.kick(-0.9 * v["wobble"])
            val top = 2 + row.of(hop.step()).coerceIn(-1, 0)
            spin += v["speed"] * (0.015 + 0.06 * m.energy + 0.05 * m.pulse)
            canvas {
                val shell = beat(m, 0.5)
                rect(1, top, 11, 9, shell, filled = false)
                rect(3, top + 2, 7, 1, shell)
                if ((m.frame / (40 * FPS)) % 2 == 1) cut(6, top + 2)
                val turn = floor(spin).toInt()
                for (x in intArrayOf(4, 8)) for ((k, at) in AROUND.withIndex()) {
                    // Two spokes are a turning bar; more, a ring with a notch for each further one.
                    val step = (k + 8 - turn % 8) % 8
                    val on = if (spokes == 2) step % 4 == 0 else (0 until spokes - 2).none { (it * 8.0 / (spokes - 2)).roundToInt() == step }
                    if (on) light(x + at.first, top + 5 + at.second)
                    if (spokes == 2) light(x, top + 5)
                }
            }
        }
    }

    /** The needle's tips from far left to upright, from its pivot at the bottom; mirrored for the right half. */
    private val NEEDLE = listOf(-5 to -5, -4 to -6, -3 to -6, -2 to -6, -1 to -7, 0 to -7)
    private val SHORT_NEEDLE = listOf(-2 to -2, -2 to -3, -1 to -4, 0 to -4)

    private fun MatrixCanvas.needle(tips: List<Pair<Int, Int>>, at: Int, x: Int, y: Int) {
        val last = tips.size - 1
        val (dx, dy) = tips[last - abs(at - last)]
        line(x, y, if (at > last) x - dx else x + dx, y + dy)
    }

    /** The meter: an unbroken scale round the top half's edge that lights as far as the needle. */
    fun vuMeter(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val pair = v.int("meters") == 1
        val ticks = v.flag("ticks")
        val needles = List(2) { Spring(0.0, 0.04 + 0.16 * (1 - v["weight"]), 0.78) }
        val steady = List(2) { Steady() }
        return { m ->
            val tips = if (pair) SHORT_NEEDLE else NEEDLE
            val poses = 2 * (tips.size - 1)
            val at = needles.mapIndexed { i, n ->
                n.target = (if (!pair) max(m.energy, m.drive) else if (i == 0) m.bass else m.treble).toDouble()
                if (m.hit) n.kick(0.12 * v["kick"])
                steady[i].of(n.step() * poses).coerceIn(0, poses)
            }
            canvas {
                if (pair) {
                    for ((i, x) in intArrayOf(3, 9).withIndex()) {
                        needle(tips, at[i], x, 8)
                        rect(x - 1, 9, 3, 1, beat(m))
                        if (ticks) for (k in 0..2) light(x - 2 + 2 * k, 2, if (at[i] >= k * 3) 255 else MID)
                    }
                } else {
                    needle(tips, at[0], 6, 10)
                    rect(5, 11, 3, 1, beat(m))
                    rect(4, 12, 5, 1, beat(m))
                    if (ticks) along(circlePath().filter { (_, y) -> y <= 6 }.sortedBy { (x, y) -> atan2(x - 6.0, 6.5 - y) }, at[0].toDouble() / poses, track = MID)
                }
            }
        }
    }

    /** The sun, cut by stripes the bass opens, over a grid rolling in a line per beat. */
    fun synthwave(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val dip = Spring(stiffness = 0.15, damping = 0.75)
        val row = Steady()
        val stripes = Steady()
        val horizon = 8 + ((v["horizon"] - 2) * 0.4).roundToInt()
        // Five rails at most fit; more lines means a second one rolling in.
        val rails = v.int("lines").coerceAtMost(5)
        val rolling = if (v.int("lines") > 6) 2 else 1
        val hills = v.flag("mountains")
        return { m ->
            if (m.hit) dip.kick(2.4 * v["dip"])
            val sunY = horizon - 3 + row.of(dip.step()).coerceIn(0, 1)
            val open = stripes.of(m.bass * 2.0)
            canvas {
                ball(if (m.pulse > 0.4) 9 else 7, beat(m, 0.5), cy = sunY)
                cut(0, horizon - 1, 13, 14 - horizon)
                if (open > 0) cut(0, horizon - 3, 13)
                rect(0, horizon, 13, 1, beat(m, 0.65))
                if (hills) for (x in intArrayOf(0, 12)) { light(x, horizon - 1, MID); light(x, horizon - 2, MID); light(if (x == 0) 1 else 11, horizon - 1, MID) }
                // Rails fanning out towards you, and a line coming in each beat: slow far away, fast up close.
                for (y in horizon + 1 until size) for (i in 0 until rails) {
                    val k = i - (rails - 1) / 2.0
                    light((mid + k * (2 + 0.6 * (y - horizon - 1))).roundToInt(), y, MID)
                }
                for (k in 0 until rolling) {
                    val near = (((m.phase + k * 0.5) % 1.0).pow(1.4) * (size - horizon - 1)).toInt()
                    if (near > 0) rect(0, horizon + 1 + near, 13, 1, beat(m, 0.7))
                }
            }
        }
    }

    /** The lamp's glass, between its cap (row 0) and its base (rows 11 and 12). */
    private val GLASS = art("""
        ...#.....#...
        ..#.......#..
        ..#.......#..
        .#.........#.
        .#.........#.
        .#.........#.
        .#.........#.
        .#.........#.
        ..#.......#..
        ..#.......#..""")

    /** The blobs' widths (3 or 5 LEDs) for each Blobs setting from 3: more blobs, smaller ones. */
    private val WAX = listOf(listOf(5, 5), listOf(5, 3), listOf(5, 3, 3), listOf(3, 3, 3), listOf(3, 3, 3, 3), listOf(3, 3, 3, 3, 3))

    /** Round blobs rising from the base in line and sinking back when it's quiet; two that meet join by a neck. */
    fun lavaLamp(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val lamp = v.int("lamp")
        val wax = WAX[(v.int("blobs") - 3).coerceIn(0, WAX.size - 1)]
        val apart = max(18.0 / wax.size, 5.0)
        val loop = apart * wax.size
        val stretch = (2 * v["goo"]).roundToInt()
        val rows = List(wax.size) { Steady() }
        var rise = 7.0
        var heat = 0.3
        return { m ->
            heat += (m.bass * 1.1 + 0.25 * m.pulse - heat) * 0.08
            rise += (heat - 0.3) * 0.04 + 0.02 * m.pulse
            canvas {
                val glow = beat(m, 0.6)
                // Evenly spaced, each drifting a little, so neighbours meet now and then.
                val y = wax.indices.map { i -> rows[i].of(15 - wrap(rise + i * apart + (apart - 4) / 2 * sin(m.frame * 0.012 + i * 2.1), loop)) }
                val x = wax.indices.map { i -> if (wax[i] == 5) mid else mid + (if (i % 2 == 0) 1 else -1) * (if (lamp == 2) 3 else 1) }
                for (i in wax.indices) {
                    ball(wax[i], glow, x[i], y[i])
                    for (j in 0 until i) {
                        val gap = abs(y[i] - y[j]) - wax[i] / 2 - wax[j] / 2 - 1
                        if (gap in 1..stretch && abs(x[i] - x[j]) <= 2) line(x[i], y[i], x[j], y[j], glow)
                    }
                }
                when (lamp) {
                    0 -> {
                        cut(0, 0, 13); cut(0, 11, 13, 2)
                        sprite(GLASS, 0, 1, MID)
                        rect(4, 0, 5, 1, glow); rect(3, 11, 7, 2, glow)
                    }
                    1 -> { for (yy in 0..12) for (xx in 0..12) if (hypot(xx - 6.0, yy - 6.0) > 4.5) set(xx, yy, 0); rim(MID) }
                }
            }
        }
    }

    /** Half-widths of the mirror ball's rows. */
    private val BALL = intArrayOf(2, 3, 4, 4, 4, 4, 3, 2)

    /** The ball, its mirrors' joints sliding round it: a few mirrors catch the light, specks race round the edge on hits. */
    fun discoBall(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val tile = v.int("tiles")
        val beams = v.flag("beams")
        val specks = ArrayDeque<Double>()
        var turn = 0.0
        return { m ->
            turn += v["spin"] * (0.08 + 0.22 * m.energy)
            val shift = floor(turn).toInt()
            // The light: low when the bass leads, high with the treble.
            val bright = if (m.treble > m.bass) 0 else 1
            canvas {
                rect(mid, 0, 1, 2, MID)
                BALL.forEachIndexed { y, w ->
                    val row = y / (tile + 1)
                    for (x in -w..w) {
                        val u = x + 60 + shift
                        // The joints: a dark LED where four mirrors meet.
                        val joint = u % (tile + 1) == tile
                        if (joint && y % (tile + 1) == tile) continue
                        val col = u / (tile + 1)
                        val spark = hash01(col * 31 + row, m.beats) < 0.35 * v["sparkle"] * (0.4 + 0.6 * m.treble)
                        val near = row == bright && col == (57 + shift) / (tile + 1)
                        light(mid + x, 3 + y, if ((spark || near) && !joint && y % (tile + 1) < tile) beat(m, 0.5) else MID)
                    }
                }
                if (beams) {
                    if (m.hit) { specks.addFirst(hash01(m.beats, 11)); if (specks.size > 4) specks.removeLast() }
                    for (i in specks.indices) {
                        specks[i] += 0.006
                        val a = floor(specks[i] * 32) / 32 * TAU
                        light((mid + 6 * cos(a)).roundToInt(), (mid + 6 * sin(a)).roundToInt(), beat(m, 0.4))
                    }
                }
            }
        }
    }

    /** The trace, one LED a column; its last shape lingers a moment as the afterglow. */
    fun oscilloscope(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val style = v.int("style")
        val width = v["width"]
        val n = if (style == 1) 17 else g.n
        val steady = List(n) { Steady(0.6) }
        var trace = IntArray(n)
        var ghost = trace
        var age = 0
        var peak = 0.05
        /** Draws [t] (LEDs from the middle line or circle): points when thin, joined, or two LEDs thick; only where it is [clearOf] another. */
        fun MatrixCanvas.draw(t: IntArray, level: Int, clearOf: IntArray? = null) {
            fun join(x0: Int, y0: Int, x1: Int, y1: Int) {
                if (width < 1f) { light(x0, y0, level); light(x1, y1, level); return }
                line(x0, y0, x1, y1, level)
                if (width >= 1.8f) line(x0, y0 + 1, x1, y1 + 1, level)
            }
            for (i in 1 until n) if (clearOf != null && abs(t[i] - clearOf[i]) < 2) continue else if (style == 1) {
                // A ring, the same on both sides so it always closes.
                fun at(k: Int) = (PI * k / (n - 1)).let { a -> (sin(a) * (4 + t[k])).roundToInt() to (-cos(a) * (4 + t[k])).roundToInt() }
                val (x0, y0) = at(i - 1); val (x1, y1) = at(i)
                for (s in intArrayOf(-1, 1)) join(mid + s * x0, mid + y0, mid + s * x1, mid + y1)
            } else {
                // One level a column, the step between two drawn on the later one.
                // Mirrored, the two traces part from the middle and never cross.
                val from = if (abs(t[i] - t[i - 1]) <= 1) t[i] else t[i - 1] + (if (t[i] > t[i - 1]) 1 else -1)
                for (s in if (style == 2) intArrayOf(-1, 1) else intArrayOf(-1)) {
                    if (i == 1) join(0, mid + s * t[0], 0, mid + s * t[0])
                    join(i, mid + s * from, i, mid + s * t[i])
                }
            }
        }
        return { m ->
            var top = 0.02
            for (s in m.wave) top = max(top, abs(s.toDouble()))
            peak = max(top, peak * 0.996)
            val reach = if (style == 1) 2.0 else 4.5
            if (++age >= 14) { ghost = trace; age = 0 }
            if (m.frame % 3 == 0) trace = IntArray(n) { i ->
                val k = i * (m.wave.size - 1) / (n - 1)
                val s = (max(0, k - 1)..minOf(m.wave.size - 1, k + 1)).map { m.wave[it] }.average()
                steady[i].of(s / peak * reach * v["gain"]).coerceIn(-6, 6).let { if (style == 2) 1 + abs(it) else it }
            }
            canvas {
                draw(ghost, lv(v["afterglow"] * 0.7 * (1 - age / 14.0)), clearOf = trace)
                draw(trace, lv(0.5 + 0.5 * max(m.pulse, m.energy * 0.5f)))
            }
        }
    }

    /** The outward normals of a convex solid's faces: every plane through three points with all others behind it. */
    private fun normals(s: Solid): List<DoubleArray> = buildList {
        val p = s.points
        for (a in p.indices) for (b in p.indices) for (c in p.indices) if (a < b && b != c && a < c) {
            val u = DoubleArray(3) { p[b][it] - p[a][it] }; val w = DoubleArray(3) { p[c][it] - p[a][it] }
            val n = doubleArrayOf(u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0])
            val d = dot(n, p[a])
            if (dot(n, n) > 1e-6 && p.all { dot(n, it) <= d + 1e-9 }) add(n)
        }
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    /** The solid seen a little from above, only its near edges, turning in clean steps; the coin is a ring that flips. */
    fun wireframe(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val shape = v.int("shape")
        val solid = listOf(Solid.cube, Solid.pyramid, Solid.diamond).getOrNull(shape)
        // Each edge with the faces it borders: it shows while one of them faces you.
        val faces = solid?.let { s -> normals(s) }.orEmpty()
        val borders = solid?.edges?.map { e -> faces.filter { n -> val d = solid.points.maxOf { dot(n, it) }; e.all { dot(n, solid.points[it]) > d - 1e-6 } } }.orEmpty()
        val width = v["width"]
        val knock = Spring(stiffness = 0.0, damping = 0.9)
        val size = Steady()
        val pitch = if (shape == 2) -0.3 else -0.5
        var yaw = 0.2
        return { m ->
            if (m.hit) knock.kick(0.12 * v["knock"])
            knock.step()
            yaw += v["spin"] * (0.01 + 0.03 * m.energy) + knock.speed
            val pose = floor(yaw / TAU * 16) / 16 * TAU
            val scale = (if (shape == 0) 4.9 else 5.3) + 0.35 * size.of(1.8 * max(m.bass, m.pulse))
            canvas {
                val level = beat(m)
                if (solid == null) {
                    val w = abs(cos(pose)) * 5
                    // The ring squeezed sideways: its outline row by row.
                    fun half(y: Int) = if (abs(y) > 5) -1 else (w * sqrt((30.0 - y * y) / 28).coerceAtMost(1.0)).roundToInt()
                    for (y in -5..5) for (x in 0..half(y)) if (x == half(y) || x > max(half(abs(y) + 1), -1)) for (s in intArrayOf(-1, 1)) {
                        light(mid + s * x, mid + y, level)
                        if (width >= 1.6f) light(mid + s * (x - 1), mid + y, level)
                    }
                    if (w >= 3 && width >= 1f) rect(mid, mid - 1, 1, 3, level)
                    return@canvas
                }
                val pts = solid.turned(pose, pitch).map { (mid + it[0] * scale).roundToInt() to (mid + it[1] * scale).roundToInt() }
                val turned = Solid(faces, emptyList()).turned(pose, pitch)
                solid.edges.forEachIndexed { i, e ->
                    if (borders[i].none { turned[faces.indexOf(it)][2] > 0.02 }) return@forEachIndexed
                    val (x0, y0) = pts[e[0]]; val (x1, y1) = pts[e[1]]
                    line(x0, y0, x1, y1, if (width < 1f) MID else level)
                    light(x0, y0, level); light(x1, y1, level)
                    if (width >= 1.6f) line(x0 + 1, y0, x1 + 1, y1, level)
                }
            }
        }
    }

    /** Two big speakers under a handle: the cones jump out with the bass, a level bar dances along the bottom. */
    fun boombox(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val pump = v["pump"].toDouble()
        val handle = v.flag("handle")
        val meters = v.flag("meters")
        val cones = List(2) { Spring(0.0, 0.25, 0.6) }
        val steady = List(3) { Steady() }
        return { m ->
            canvas {
                val body = beat(m, 0.5)
                if (handle) { rect(4, 0, 5, 1, MID); for (x in intArrayOf(3, 9)) rect(x, 1, 1, 2, MID) }
                rect(1, 3, 11, 1, body)
                for ((i, cone) in cones.withIndex()) {
                    cone.target = pump * m.bass * (1 + (if (i == 0) -0.2 else 0.2) * m.pan)
                    if (m.hit) cone.kick(0.5 * pump)
                    val x = if (i == 0) 3 else 9
                    circle(5, body, x, 7)
                    // The cone: a dot at rest, a cross, then the whole speaker.
                    when (steady[i].of(cone.step() * 2)) {
                        in Int.MIN_VALUE..0 -> light(x, 7)
                        1 -> { rect(x - 1, 7, 3, 1); rect(x, 6, 1, 3) }
                        else -> ball(3, cx = x, cy = 7)
                    }
                }
                val reach = if (meters) steady[2].of(4 * max(m.energy, m.pulse).toDouble()).coerceIn(0, 4) else 4
                rect(mid - reach, 11, 2 * reach + 1, 1, if (meters) 255 else body)
            }
        }
    }

    /** A set with its aerial; on the beat the picture collapses to a line and the next channel comes up. */
    fun channelSurf(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val every = 1 shl v.int("every")
        val snow = v["snow"].toDouble()
        val scan = v.flag("scanlines")
        var channel = 0
        var switching = 0
        var ballY = 0.0
        var ballV = 0.0
        // The picture: columns 3..9, rows 5..9.
        val steady = List(7) { Steady() }
        fun MatrixCanvas.speckle(share: Double, m: MusicPulse, level: Int) {
            for (y in 5..9) for (x in 3..9) if (hash01(x * 29 + y, m.frame / 5, 17) < share) light(x, y, level)
        }
        return { m ->
            if (m.hit && m.beats % every == 0) { channel = (channel + 1) % 4; switching = 12 }
            canvas {
                val level = beat(m, 0.7)
                if (switching > 0) {
                    val w = 3 * switching / 12
                    rect(mid - w, 7, 2 * w + 1, 1)
                    switching--
                } else {
                    when (channel) {
                        0 -> for (k in 0..3) { val h = 1 + steady[k].of(4 * bandAt(m.bands, k / 3.0)).coerceIn(0, 4); rect(3 + 2 * k, 10 - h, 1, h, level) }
                        1 -> {
                            ballV += 0.025
                            if (m.hit) ballV = -0.3 - 0.15 * m.energy
                            ballY = (ballY + ballV).coerceIn(0.0, 3.0)
                            if (ballY >= 3.0 && ballV > 0) ballV *= -0.75
                            val step = (m.frame / 8) % 10
                            rect(3 + (if (step > 5) 10 - step else step), 5 + ballY.roundToInt(), 2, 2, level)
                        }
                        2 -> {
                            val y = List(7) { k -> 7 + steady[k].of(4.0 * m.wave[k * (m.wave.size - 1) / 6]).coerceIn(-2, 2) }
                            for (k in 1..6) line(2 + k, y[k - 1], 3 + k, y[k], level)
                        }
                        else -> speckle(0.25 + 0.2 * m.pulse, m, level)
                    }
                    if (channel != 3) speckle(0.12 * snow, m, MID)
                    // A dark line rolling down the picture.
                    if (scan) cut(3, 5 + (m.frame / 9) % 14, 7)
                }
                rect(1, 3, 11, 9, beat(m, 0.45), filled = false)
                for (k in 0..1) { light(4 + k, k + 1, MID); light(8 - k, k + 1, MID) }
            }
        }
    }

    /** The shape as one piece, filled on the beat; its trail is the line it came along. */
    fun screensaver(g: Grid, v: EffectValues): Field.(MusicPulse) -> Unit {
        val shape = v.int("shape")
        val trail = v.int("trail")
        val past = ArrayDeque<Pair<Int, Int>>()
        val sx = Steady(); val sy = Steady()
        val reach = if (shape == 0) 3.6 else 4.0
        var x = -1.5; var y = 1.0
        var vx = 0.71; var vy = -0.7
        var flash = 0.0
        return { m ->
            val step = v["speed"] * (0.05 + 0.1 * m.energy + 0.16 * m.pulse)
            x += vx * step; y += vy * step
            val d = hypot(x, y)
            if (d > reach) {
                // Off the round edge, as a ball would, a little askew so it never settles on one path.
                val nx = x / d; val ny = y / d
                val dot = vx * nx + vy * ny
                val a = kotlin.math.atan2(vy - 2 * dot * ny, vx - 2 * dot * nx) + 0.12
                vx = cos(a); vy = sin(a)
                x = nx * reach; y = ny * reach
                flash = 1.0
            }
            val cx = mid(sx, x); val cy = mid(sy, y)
            val last = past.firstOrNull()
            if (last == null || max(abs(cx - last.first), abs(cy - last.second)) >= 2) { past.addFirst(cx to cy); while (past.size > 8) past.removeLast() }
            canvas {
                val level = lv(0.6 + 0.4 * max(m.pulse.toDouble(), flash))
                past.take(trail).zipWithNext { (ax, ay), (bx, by) -> line(ax, ay, bx, by, MID) }
                cut(cx - 3, cy - 3, 7, 7) // the trail stays clear of the shape
                when (shape) {
                    0 -> rect(cx - 2, cy - 2, 5, 5, level, filled = false)
                    1 -> circle(5, level, cx, cy)
                    else -> for (k in 0..1) for (s in intArrayOf(-1, 1)) { line(cx + s * 2, cy, cx, cy + s * 2, level); line(cx + s * 2, cy, cx, cy - s * 2, level) }
                }
                if (max(m.pulse.toDouble(), flash) > 0.45) light(cx, cy, level)
            }
            flash *= 0.88
        }
    }

    private fun mid(s: Steady, v: Double) = 6 + s.of(v)
}
