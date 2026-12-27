package com.glyphiq.core.ringtone

import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.hash01
import com.glyphiq.core.ringtone.EffectCategory.CITY
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A row of buildings standing on a ground line, each following a band of the music: the city the
 * City effects share. Building widths are [width] LEDs; [offset] scrolls it (for a moving view).
 */
internal class Skyline(private val g: Grid, private val width: Double, private val seed: Int) {
    private val lift = DoubleArray(64)
    private val stamp = IntArray(64) { -1 }

    /**
     * Buildings on [ground], up to [tall] LEDs: [music] of the height follows their band, the rest is
     * their own. Bodies at [body], lit windows at [windows] (more lit with the treble), roofs at [roof].
     */
    fun draw(f: Field, m: MusicPulse, ground: Double, tall: Double, music: Double, body: Double, windows: Double, roof: Double, offset: Double = 0.0) {
        for (x in 0..g.last) {
            val pos = x + offset
            val i = floor(pos / width).toInt()
            if (pos - i * width < 1.0 && width >= 3) continue // the gap between two buildings
            val slot = Math.floorMod(i, lift.size)
            if (stamp[slot] != m.frame) {
                stamp[slot] = m.frame
                lift[slot] += (bandAt(m.bands, hash01(i, 2, seed)) - lift[slot]) * 0.35
            }
            val own = 0.35 + 0.65 * hash01(i, 1, seed)
            val top = ceil(ground - tall * (own * (1 - music) + music * (0.25 + 0.75 * lift[slot]))).toInt()
            for (y in top..ground.toInt()) {
                val lit = (x + y) % 2 == 0 && y > top && hash01(floor(pos).toInt() * 7 + y, m.frame / 8 + i, seed) < 0.2 + 0.6 * m.treble
                f.put(x, y, if (y == top) roof else if (lit) windows else body)
            }
        }
    }
}

/**
 * The City section: the town at night, played by the music. Buildings come from the shared
 * [Skyline]; everything else from the [Field] kit.
 */
object CityEffects {
    /** A skyline whose buildings and windows follow the music, a band each; a train crosses every few beats. */
    val nightCity = fieldEffect(
        "night-city", "Night city", "A skyline where every building is a part of the music: windows flicker with the treble and a train runs past on the beat",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 280f), LookDefaults(contrast = 1.2f),
        count("buildings", "Buildings", 5, 10, 7),
        toggle("moon", "Moon", true, LOOK),
        toggle("train", "Train on the beat", true, MUSIC),
        small = WholeLeds.nightCity(fewest = 5),
    ) { g, v ->
        val count = v.int("buildings")
        val edges = IntArray(count + 1) { (it * g.n / count.toDouble()).toInt() }
        val height = DoubleArray(count)
        var train = -100.0;
        { m ->
            val ground = g.last - g.s(3.0)
            if (v.flag("moon")) dot(g.c - g.s(5.0), g.s(5.0), g.s(2.0), 0.35)
            for (b in 0 until count) {
                val level = bandAt(m.bands, b / (count - 1.0))
                height[b] += (g.s(3.0) + g.s(9.0) * level + g.s(3.0) * m.pulse - height[b]) * 0.35
                val top = ground - height[b]
                for (x in edges[b] until edges[b + 1] - 1) for (y in top.toInt()..ground.toInt()) {
                    val roof = y == top.toInt()
                    val window = (x + y) % 2 == 0 && hash01(x * 7 + y, m.frame / 6) < 0.25 + 0.6 * m.treble
                    put(x, y, if (roof) 0.4 + 0.6 * m.pulse else if (window) 0.3 + 0.5 * m.pulse else 0.1)
                }
            }
            line(0.0, ground + 1, g.last.toDouble(), ground + 1, 0.3)
            if (v.flag("train")) {
                if (m.hit && m.beats % 4 == 0 && train > g.n + 10) train = -g.s(9.0)
                if (train < g.n + 12) train += 0.9
                for (k in 0 until 3) line(train + k * g.s(3.2), ground + 2.5, train + k * g.s(3.2) + g.s(2.4), ground + 2.5, 0.8, 1.6)
            }
        }
    }

    /** Dark towers under a crescent whose windows light floor by floor. A small matrix has this drawing as its [nightCity]. */
    val nightCity2 = fieldEffect(
        "night-city-2", "Night city 2", "Dark towers under the moon: each lights its windows, floor by floor, with its part of the music, and a train runs past on the beat",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 280f), LookDefaults(contrast = 1.2f),
        count("buildings", "Buildings", 3, 6, 5),
        toggle("moon", "Moon", true, LOOK),
        toggle("train", "Train on the beat", true, MUSIC),
        bigOnly = true, make = WholeLeds.nightCity(fewest = 3),
    )

    /** A road into town at night: lane lines rush at you, lamps fly past, the car ahead brakes on the kick. */
    val nightDrive = fieldEffect(
        "night-drive", "Night drive", "A road into the city at night: lane lines rush at you with the beat, street lamps fly past and the car ahead brakes on the kick",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.15f),
        p("speed", "Speed", 0.3f, 2f, 1f),
        toggle("lamps", "Street lamps", true, LOOK),
        toggle("car", "Car ahead", true, LOOK),
        small = CitySmall::nightDrive,
    ) { g, v ->
        val city = Skyline(g, g.s(3.0), 7)
        val speed = v["speed"].toDouble()
        val lamps = v.flag("lamps")
        val car = v.flag("car")
        var z = 0.0;
        { m ->
            val horizon = g.s(10.0)
            val depth = g.n - horizon
            city.draw(this, m, horizon, g.s(7.0), 0.7, 0.16, 0.45 + 0.45 * m.pulse, 0.4)
            z += speed * (0.015 + 0.03 * m.energy + 0.08 * m.pulse)
            line(g.c - 1, horizon + 1, -g.s(3.0), g.n.toDouble(), 0.3)
            line(g.c + 1, horizon + 1, g.last + g.s(3.0), g.n.toDouble(), 0.3)
            for (k in 0 until 5) {
                val d = ((k + z) % 5) / 5.0 // 0 far .. 1 near
                val y0 = horizon + depth * d * d
                val y1 = horizon + depth * min(1.0, d + 0.09).let { it * it }
                line(g.c, y0, g.c, y1, 0.3 + 0.6 * d, 0.6 + 1.3 * d)
            }
            if (lamps) for (k in 0 until 3) {
                val d = ((k + z * 0.6) % 3) / 3.0
                val y = horizon + depth * d * d - g.s(5.0) * d
                for (side in listOf(-1, 1)) dot(g.c + side * (1 + g.s(12.0) * d * d), y, 0.3 + 1.1 * d, 0.3 + 0.6 * d)
            }
            if (car) for (side in listOf(-1, 1)) dot(g.c + side * g.s(1.8), horizon + g.s(4.5), 0.7, 0.35 + 0.65 * max(m.bass, m.pulse))
        }
    }

    /** The town from a train window: far towers drift, near posts streak past, the carriage rocks on the beat. */
    val lateTrain = fieldEffect(
        "late-train", "Late train", "The city at night from a train window: far towers drift by, near posts streak past and the carriage rocks on the beat",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.15f),
        p("speed", "Speed", 0.3f, 2f, 1f),
        toggle("window", "Window frame", true, LOOK),
        pct("rock", "Rock on beats", 0.6f, MUSIC),
        small = CitySmall::lateTrain,
    ) { g, v ->
        val far = Skyline(g, g.s(3.0), 11)
        val speed = v["speed"].toDouble()
        val rockOn = v["rock"].toDouble()
        val window = v.flag("window")
        val rock = Spring(0.0, 0.12, 0.75)
        val lo = g.s(3.5); val hi = g.s(20.5)
        var travel = 0.0;
        { m ->
            travel += speed * (0.15 + 0.35 * m.energy + 0.8 * m.pulse)
            if (m.hit) rock.kick(0.7 * rockOn)
            val dy = rock.step()
            far.draw(this, m, g.s(17.0) + dy, g.s(10.0), 0.8, 0.15, 0.45 + 0.5 * m.pulse, 0.45, offset = travel * 0.3)
            line(0.0, g.s(18.5) + dy, g.last.toDouble(), g.s(18.5) + dy, 0.25)
            val gap = g.s(10.0)
            val shift = (travel * 1.5) % gap
            for (k in 0..3) {
                val x = k * gap - shift
                line(x, g.s(5.0) + dy, x, g.s(21.0) + dy, 0.2 + 0.35 * m.pulse, 0.8)
                line(x, g.s(7.0) + dy, x + g.s(2.5) * speed, g.s(7.0) + dy, 0.25)
            }
            if (window) {
                for (y in 0 until g.n) for (x in 0 until g.n) if (x < lo || x > hi || y < lo || y > hi) out[y * g.n + x] = 0f
                box(lo, lo, hi, hi, 0.4)
            }
        }
    }

    /** Beams sweep the sky over the skyline, crossing as they go and fanning wide with the bass. */
    val searchlights = fieldEffect(
        "searchlights", "Searchlights", "Beams sweep the night sky over a dark skyline, crossing as they go, flaring on the beat and fanning wide with the bass",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 300f), LookDefaults(contrast = 1.1f),
        count("beams", "Beams", 1, 4, 2),
        p("sweep", "Sweep", 0.2f, 1f, 0.6f, unit = "%"),
        toggle("skyline", "Skyline", true, LOOK),
        small = CitySmall::searchlights,
    ) { g, v ->
        val beams = v.int("beams")
        val sweep = v["sweep"].toDouble()
        val skyline = v.flag("skyline")
        val city = Skyline(g, g.s(2.6), 3)
        var t = 0.0;
        { m ->
            t += 0.004 + 0.012 * m.energy + 0.02 * m.pulse
            val ground = g.last - g.s(3.0)
            val half = 0.05 + 0.1 * m.bass + 0.04 * m.pulse
            for (k in 0 until beams) {
                val ox = if (beams == 1) g.c else g.s(5.0) + g.s(15.0) * k / (beams - 1)
                val aim = -PI / 2 + sweep * 1.1 * sin(TAU * t + k * 2.1)
                area(g.c, g.c, g.n.toDouble()) { x, y ->
                    if (y >= ground) return@area 0.0
                    val off = abs(((atan2(y - ground, x - ox) - aim + 3 * PI) % TAU) - PI)
                    val fade = 1 - hypot(x - ox, y - ground) / (g.n * 1.1)
                    (0.25 + 0.5 * m.pulse) * fade * soft(half, off, 0.05)
                }
                dot(ox, ground, 1.0, 0.5 + 0.5 * m.pulse)
            }
            if (skyline) city.draw(this, m, ground + g.s(2.0), g.s(6.0), 0.6, 0.06, 0.25 + 0.35 * m.pulse, 0.3)
        }
    }

    /** A city grid from above: cars stream along the streets, the lights change every two beats. */
    val traffic = fieldEffect(
        "traffic", "Traffic", "A city grid seen from above: cars stream along the streets, stop at red and go again when the lights change on the beat",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        count("blocks", "Blocks", 2, 4, 3),
        count("cars", "Cars", 4, 16, 10),
        toggle("trails", "Tail lights", true, LOOK),
        small = CitySmall::traffic,
    ) { g, v ->
        val blocks = v.int("blocks")
        val streets = DoubleArray(blocks - 1) { floor((it + 1) * g.n / blocks.toDouble()) }
        val cars = v.int("cars")
        val trails = v.flag("trails")
        // Each car: which way it runs (0 across, 1 down), its street, its direction and how far along.
        val across = IntArray(cars) { it % 2 }
        val street = IntArray(cars) { (hash01(it, 1, 5) * streets.size).toInt().coerceAtMost(streets.size - 1) }
        val dir = IntArray(cars) { if (hash01(it, 2, 5) < 0.5) 1 else -1 }
        val along = DoubleArray(cars) { hash01(it, 3, 5) * g.n };
        { m ->
            for (s in streets) {
                line(s, 0.0, s, g.last.toDouble(), 0.15, 2.0)
                line(0.0, s, g.last.toDouble(), s, 0.15, 2.0)
            }
            val greenAcross = (m.beats / 2) % 2 == 0
            for (sx in streets) for (sy in streets) dot(sx, sy, 0.7, 0.15 + 0.6 * m.pulse)
            val speed = 0.06 + 0.15 * m.energy + 0.45 * m.pulse
            for (c in 0 until cars) {
                val red = (across[c] == 0) != greenAcross
                val ahead = streets.any { s -> val d = (s - along[c]) * dir[c]; d in 1.0..2.2 }
                if (!(red && ahead)) along[c] += speed * dir[c]
                val lane = streets[street[c]] + if (dir[c] > 0) 1 else -1
                val reach = kotlin.math.sqrt(max(0.0, g.r * g.r - (lane - g.c) * (lane - g.c))) + 1 // where the road leaves the circle
                if (along[c] > g.c + reach) along[c] = g.c - reach
                if (along[c] < g.c - reach) along[c] = g.c + reach
                val (x, y) = if (across[c] == 0) along[c] to lane else lane to along[c]
                dot(x, y, 0.45, 1.0)
                if (trails) {
                    val (tx, ty) = if (across[c] == 0) x - 1.5 * dir[c] to y else x to y - 1.5 * dir[c]
                    dot(tx, ty, 0.3, 0.45)
                }
            }
        }
    }

    /** A block of flats: each column of windows is a band, lit floor by floor; TVs flicker, a beacon blinks. */
    val apartments = fieldEffect(
        "apartments", "Apartments", "A block of flats at night: each column of windows is a part of the music, lighting floor by floor, with TVs flickering and a beacon on the roof",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.15f),
        count("columns", "Columns", 4, 8, 6),
        toggle("tv", "TV flicker", true, MUSIC),
        toggle("beacon", "Roof beacon", true, LOOK),
        small = CitySmall::apartments,
    ) { g, v ->
        val cols = v.int("columns")
        val tv = v.flag("tv")
        val beacon = v.flag("beacon")
        val x0 = g.s(5.0); val x1 = g.s(19.0); val y0 = g.s(6.0); val y1 = g.s(22.0)
        val floors = ((y1 - y0 - 1) / 2).toInt()
        val level = DoubleArray(cols);
        { m ->
            line(x0, y0, x1, y0, 0.3); line(x0, y0, x0, y1, 0.3); line(x1, y0, x1, y1, 0.3)
            for (c in 0 until cols) {
                level[c] += (bandAt(m.bands, c / (cols - 1.0)) - level[c]) * 0.4
                val x = (x0 + 2 + c * (x1 - x0 - 4) / (cols - 1)).toInt()
                val lit = (0.15 + 0.85 * level[c]) * (0.6 + 0.4 * m.pulse) * floors
                for (f in 0 until floors) {
                    val y = (y1 - 2 - f * 2).toInt()
                    val on = f < lit
                    val telly = tv && !on && hash01(c * 31 + f, m.frame / 5, 9) < 0.12 + 0.3 * m.treble
                    put(x, y, when { on && f + 1 >= lit -> 0.7 + 0.3 * m.pulse; on -> 0.6; telly -> 0.35; else -> 0.08 })
                }
            }
            if (beacon) {
                line(g.c, y0, g.c, y0 - g.s(3.0), 0.3)
                dot(g.c, y0 - g.s(3.5), 0.8, 0.15 + 0.85 * m.pulse)
            }
        }
    }

    /** A lattice mast on a hill sends rings out on every hit, its beacon blinking with the beat. */
    val radioTower = fieldEffect(
        "radio-tower", "Radio tower", "A lattice mast on a hill sends rings out into the night on every hit, its beacon blinking with the beat",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 280f), LookDefaults(contrast = 1.1f),
        count("rings", "Rings", 2, 6, 4),
        p("height", "Height", 0.5f, 1f, 0.8f, unit = "%"),
        toggle("hill", "Hill", true, LOOK),
        small = CitySmall::radioTower,
    ) { g, v ->
        val most = v.int("rings")
        val hill = v.flag("hill")
        val ground = g.last - g.s(4.0)
        val top = ground - g.s(15.0) * v["height"]
        val rings = DoubleArray(most) { -1.0 };
        { m ->
            if (hill) ring(g.c, ground + g.s(19.0), g.s(19.5), 0.3)
            // The mast: two legs closing in to the top, braced in a zigzag.
            val legAt = { y: Double -> 0.4 + g.s(2.4) * (y - top) / (ground - top) }
            val steel = 0.3 + 0.25 * m.pulse
            line(g.c - legAt(ground), ground, g.c - 0.4, top, steel)
            line(g.c + legAt(ground), ground, g.c + 0.4, top, steel)
            var y = ground
            var side = 1
            while (y - g.s(2.5) > top) {
                line(g.c - side * legAt(y), y, g.c + side * legAt(y - g.s(2.5)), y - g.s(2.5), 0.25)
                y -= g.s(2.5); side = -side
            }
            if (m.hit) rings.indexOfFirst { it < 0 }.takeIf { it >= 0 }?.let { rings[it] = 1.0 }
            for (i in rings.indices) if (rings[i] >= 0) {
                rings[i] += 0.04 + 0.22 * m.pulse // a hit sends them on, between hits they hang; several are out at once, up to Rings
                val fade = 1 - rings[i] / g.s(20.0)
                if (fade <= 0) rings[i] = -1.0 else ring(g.c, top, rings[i], (0.3 + 0.6 * m.pulse) * fade)
            }
            dot(g.c, top - 0.5, 1.0, 0.2 + 0.8 * m.pulse)
        }
    }

    /** A buzzing neon tube that flickers in the quiet and blazes on the beat; a second tube follows the bass. */
    val neonSign = fieldEffect(
        "neon-sign", "Neon sign", "A buzzing neon tube that flickers in the quiet and blazes on the beat; a second tube inside it follows the bass",
        CITY, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        choice("shape", "Shape", listOf("Heart", "Star", "Circle", "Infinity"), 0),
        pct("flicker", "Flicker", 0.5f),
        toggle("inner", "Inner tube", true, LOOK),
        small = CitySmall::neonSign,
    ) { g, v ->
        val shape = listOf(PathShape.HEART, PathShape.STAR, PathShape.CIRCLE, PathShape.INFINITY)[v.int("shape")]
        val flicker = v["flicker"].toDouble()
        val inner = v.flag("inner")
        fun Field.tube(scale: Double, v: Double, dark: (segment: Int) -> Boolean) {
            var last = shape.at(0.0)
            for (k in 1..120) {
                val now = shape.at(k / 120.0)
                if (!dark(k / 10)) line(g.c + last.first * scale, g.c + last.second * scale, g.c + now.first * scale, g.c + now.second * scale, v, 1.1)
                last = now
            }
        };
        { m ->
            val quiet = (1 - m.energy) * flicker
            tube(g.s(10.0), 0.4 + 0.6 * m.pulse) { s -> hash01(s, m.frame / 4, 21) < quiet * 0.45 }
            if (inner) tube(g.s(5.5) * (0.85 + 0.25 * m.bass), 0.2 + 0.6 * m.bass) { false }
        }
    }

    val all: List<RingtoneEffect> = listOf(nightCity, nightCity2, nightDrive, lateTrain, searchlights, traffic, apartments, radioTower, neonSign)
}
