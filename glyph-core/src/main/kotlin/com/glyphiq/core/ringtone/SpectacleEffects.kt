package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.art
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.smooth
import com.glyphiq.core.ringtone.EffectCategory.TREND
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.leds
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Big events, drawn happening from start to end, not as their sign. Studied from public films of the real thing. */
internal object SpectacleEffects {

    // ------------------------------------------------------------------ the mushroom cloud

    /** One explosion lasts this long at its own pace; it is stretched to fill the beats until the next. */
    private const val BLAST = 4.0

    /**
     * The cloud on a large matrix [t] seconds in: a fireball grows on the ground and lifts off, cools into a ring of smoke
     * that rolls outwards over its top and in again underneath ([roll] is how far), still white hot below, and draws a
     * stem up after it. [swell] is the beat in its billows, 0..1.
     */
    private fun MatrixCanvas.cloud(t: Double, roll: Double, swell: Double, ring: Double, dust: Double, light: Double) {
        val rise = smooth((t - 0.2) / 1.5)
        val spread = smooth((t - 0.35) / 1.5)
        val cool = smooth((t - 0.5) / 1.2) // from fireball to smoke
        val y0 = 19 - 11 * rise
        val foot = 22.5
        val ball = 2 + 6.2 * (1 - (1 - min(1.0, t / 0.45)).pow(3))
        // Five puffs each side round the core of the smoke ring, and the crown between them.
        val px = DoubleArray(11); val py = DoubleArray(11); val pr = DoubleArray(11)
        for (i in 0 until 10) {
            val side = if (i < 5) -1 else 1
            val a = TAU * (i % 5) / 5 + roll + if (side > 0) 0.6 else 0.0
            px[i] = side * (5.6 * spread + 2.6 * sin(a)); py[i] = y0 + 0.6 - 2.2 * cos(a); pr[i] = 3.2 + 0.5 * hash01(i, 3) + 0.5 * swell
        }
        py[10] = y0 - 3.2; pr[10] = 4.2 + 0.5 * swell
        val wave = smooth((t - 0.35) / 1.3) // the dust running out along the ground
        for (y in 0 until size) for (x in 0 until size) {
            val dx = (x - mid).toDouble()
            var near = 9.0; var next = 9.0
            if (cool > 0) for (i in px.indices) {
                val q = hypot(dx - px[i], y - py[i]) / (pr[i] * (0.6 + 0.4 * cool))
                if (q < near) { next = near; near = q } else if (q < next) next = q
            }
            var v = 0.0
            if (near < 1) {
                val crease = min(1.0, (next - near) * 2.2) // dark where two puffs meet
                val hot = 1 - (dx / 9.5).pow(2) - ((y - y0 - 2.2) / 3.2).pow(2)
                v = min(1.0, 0.2 + (0.3 + 0.2 * swell) * crease * (1 - 0.4 * near) + 1.25 * max(0.0, hot)) * min(1.0, cool * 2)
            }
            val b = hypot(dx, y - y0) / ball
            if (b < 1) v = max(v, (1 - 0.2 * b * b) * (1 - cool))
            val down = (y - y0 - 2) / (foot - y0 - 2)
            if (v < 0.6 && rise > 0.05 && down > 0 && down <= 1.1) {
                val wide = 1.9 + 2.6 * (1 - spread) + 5 * max(0.0, down - 0.6).pow(1.4) + 2.7 * max(0.0, 0.25 - down)
                if (abs(dx) <= wide) v = max(v, 1 - 0.45 * down)
            }
            if (dust > 0) for (i in 0 until 8) {
                val out = (1.5 + 3 * (i / 2)) * wave * if (i % 2 == 0) -1 else 1
                val q = hypot(dx - out, y - 22.3 + 0.35 * (i / 2) - 0.5 * sin(roll + i)) / (2.3 * wave + 0.01)
                if (q < 1) v = max(v, (0.62 - 0.35 * q * q) * dust)
            }
            if (v > 0.05) light(x, y, lv(v * light))
        }
        // The shock ring, seen from just above: its near side crosses in front of the stem.
        val far = (t - 0.6) / 1.9
        if (ring > 0 && far > 0 && far < 1) for (k in 0..180) {
            val a = PI * k / 180
            val r = 3.5 + 9 * far.pow(0.7)
            light((mid + r * cos(a)).roundToInt(), (15.5 + r * 0.17 * sin(a)).roundToInt(), lv(ring * (1 - far).pow(0.35) * light))
        }
    }

    /** The small matrix's cloud from lift-off on: '#' white hot, 'o' smoke. */
    private val RISING = listOf("""
        .............
        .............
        ....ooooo....
        ...o#####o...
        ..o#######o..
        ..o#######o..
        ..#########..
        ...#######...
        ....#####....
        ....#####....
        ....#####....
        ...#######...
        ....#####....""", """
        .............
        ....ooooo....
        ..ooooooooo..
        ..o#######o..
        .o#########o.
        .oo#######oo.
        ....#####....
        .....###.....
        .....###.....
        .....###.....
        ....#####....
        ....#####....
        ....#####....""", """
        ....ooooo....
        ..ooooooooo..
        .ooooooooooo.
        .oo#######oo.
        oo#########oo
        .ooo#####ooo.
        .....###.....
        .....###.....
        .....###.....
        .....###.....
        ....#####....
        .....###.....
        .............""").map { art(it) }

    /** [cloud] in whole LEDs: a round fireball, two poses on the way up, and the cloud, its folds running outwards LED by LED. */
    private fun MatrixCanvas.smallCloud(t: Double, roll: Double, swell: Double, ring: Double, dust: Double, light: Double) {
        if (t < 0.7) {
            val r = 1.5 + 3 * smooth(t / 0.45)
            leds(lv(light)) { dx, dy -> hypot(dx.toDouble(), dy - 3.0) <= r }
            return
        }
        val step = roll.toInt()
        val pose = RISING[if (t < 0.95) 0 else if (t < 1.3) 1 else 2]
        val wave = 3 + 4 * smooth((t - 0.7) / 1.0)
        if (dust > 0) leds(lv(0.45 * dust * light)) { dx, dy -> (dy >= 5 || dy == 4 && abs(dx) in 4..5) && abs(dx) <= wave }
        val far = (t - 0.95) / 1.6
        if (ring > 0 && far > 0 && far < 1) {
            val r = 4 + (2.9 * far.pow(0.7)).toInt()
            leds(lv(0.75 * ring * (1 - far).pow(0.35) * light)) { dx, dy -> dy == 3 && abs(dx) <= r }
        }
        pose.forEachIndexed { y, row ->
            for (x in row.indices) when (row[x]) {
                '#' -> set(x, y, lv((if (y > 5) 1 - 0.06 * (y - 5) else 1.0) * light))
                'o' -> {
                    val out = hypot((x - mid).toDouble(), 1.5 * (y - 5)).roundToInt() // arcs, running from the heart over the top
                    set(x, y, lv((if (Math.floorMod(out - step, 4) < 2) 0.44 + 0.2 * swell else 0.32) * light))
                }
            }
        }
    }

    /** A nuclear test as on the films: fireball, rising stem, rolling cap, shock ring and dust, then it fades and another goes off. */
    private val nuclear = festive(
        "trend-nuclear-explosion", "Nuclear explosion", "A fireball swells on the ground and climbs into a mushroom cloud, billowing with the music, until the next one goes off on a beat",
        TREND, count("every", "Beats between explosions", 4, 16, 8, MUSIC), pct("billow", "Billows on beats", 0.6f, MUSIC),
        pct("shock", "Shock ring", 0.8f, LOOK), pct("dust", "Dust along the ground", 0.7f, LOOK),
    ) { g, v ->
        var start = Int.MIN_VALUE
        var t = 0.0
        var roll = 0.0;
        { m ->
            if (start == Int.MIN_VALUE || m.clock - start >= v.int("every") || m.clock < start) { start = m.clock; t = 0.0 }
            t += (BLAST * m.bpm / 60 / v.int("every")).coerceIn(0.4, 2.2) / 60
            val swell = m.pulse * v["billow"].toDouble()
            roll += 0.02 + 0.10 * swell * if (g.compact) 1.6 else 1.0
            // Bright while it is a fireball, then with the beat, then out.
            val calm = smooth((t - 0.4) / 0.5)
            val light = (1 - calm * ((if (g.compact) 0.3 else 0.38) * (1 - m.pulse) + 0.2 * (1 - m.energy))) * (1 - 0.25 * smooth((t - 2.0) / 1.2)) * (1 - smooth((t - 3.3) / 0.65))
            canvas {
                val ring = v["shock"].toDouble(); val dust = v["dust"].toDouble()
                if (light > 0) if (g.compact) smallCloud(t, roll, swell, ring, dust, light) else cloud(t, roll, swell, ring, dust, light)
            }
        }
    }

    // ------------------------------------------------------------------ the volcano

    /** A cone from its crater's row down: how far each row reaches either side of the middle, and where the river down its front runs. */
    private class Cone(val top: Int, val half: List<Int>, val front: List<IntRange>) {
        fun hides(x: Int, y: Int, mid: Int) = y >= top && y - top < half.size && abs(x - mid) <= half[y - top]
    }
    private val CONE = Cone(
        12, listOf(3, 3, 4, 5, 5, 6, 7, 8, 9, 10, 11, 12, 12),
        listOf(0..1, 0..1, -1..0, -1..0, -2..-1, -2..-1, -1..0, -1..0, -2..-1, -2..-1, -3..-2, -3..-2, -3..-2),
    )
    private val SMALL_CONE = Cone(6, listOf(2, 3, 4, 5, 6, 6, 6), listOf(0..0, 0..0, 0..1, 1..1, 0..1, -1..0, -1..-1))

    /** An eruption at night: the cone hardly shows but for its lava, creeping down in bright waves, under a fountain that leaps on the beat. */
    private val volcano = festive(
        "trend-volcano", "Volcano", "Lava leaps from the crater on every beat, glowing rocks arc over the dark cone and rivers of lava creep down its sides",
        TREND, pct("power", "Fountain height", 0.6f, MUSIC), count("bombs", "Rocks on a beat", 0, 12, 8, MUSIC),
        count("rivers", "Lava rivers", 0, 3, 3, LOOK), pct("creep", "Rivers creep", 0.5f), fadeMs = 380f,
    ) { g, v ->
        val cone = if (g.compact) SMALL_CONE else CONE
        val rocks = Particles(40)
        val pull = if (g.compact) 0.0062 else 0.0117
        val each = v.int("bombs").let { if (g.compact) (it + 1) / 2 else it }
        var shot = 0
        var flow = 0.0;
        { m ->
            fun rock(x: Double, up: Double) = rocks.spawn(g.c, cone.top - 1.0, x, -up * if (g.compact) 0.62 else 1.0, tag = shot++)
            if (m.hit) for (i in 0 until each) {
                val side = if (i % 2 == 0) 1 else -1
                rock(side * (0.03 + 0.15 * hash01(shot, 1)) * g.s(1.0), (0.27 + 0.2 * hash01(shot, 2)) * (0.75 + 0.4 * v["power"]))
            }
            rocks.step(0.011, pull)
            flow += (0.03 + 0.09 * m.energy) * v["creep"]
            canvas {
                val river = (if (g.compact) 0.6 else 0.5).let { it + (1 - it) * m.pulse }
                fun lava(d: Int, way: Double) = lv(river * (0.62 + 0.38 * cos(TAU * d / (if (g.compact) 5 else 9) - flow + way).coerceAtLeast(0.0)))
                cone.half.forEachIndexed { d, half ->
                    val y = cone.top + d
                    for (dx in -half..half) set(mid + dx, y, lv(if (g.compact) 0.2 else 0.07))
                    if (v.int("rivers") > 0) for (dx in cone.front[d]) set(mid + dx, y, lava(d, 0.0))
                    for (side in 0..1) if (v.int("rivers") > 1 + side) set(mid + half * (1 - 2 * side), y, lava(d, 2.0 + 2 * side))
                }
                // The fountain: white hot at its foot, torn into tongues at the top.
                val tall = (if (g.compact) 1.6 else 2.5) + (if (g.compact) 5.0 else 10.0) * v["power"] * (0.25 + 0.75 * m.pulse)
                for (up in 0..tall.toInt()) for (dx in -4..4) {
                    val u = up / tall
                    val wide = if (g.compact) (if (u < 0.75) 1.0 else 0.0) else if (up == 0) 1.7 else 2.4 - 0.3 * u
                    val torn = if (g.compact) 0.0 else 0.9 * u * hash01(dx + 9, m.frame / 9 + 31 * up)
                    if (abs(dx) <= wide * (1 - torn)) light(mid + dx, cone.top - up, lv(1 - 0.4 * u * u))
                }
                rocks.forEach { i ->
                    val x = rocks.x[i].roundToInt(); val y = rocks.y[i].roundToInt()
                    if (cone.hides(x, y, mid)) rocks.kill(i) else {
                        light(x, y, lv(1.4 * rocks.life[i]))
                        if (!g.compact) light((rocks.x[i] - 2 * rocks.vx[i]).roundToInt(), (rocks.y[i] - 2 * rocks.vy[i]).roundToInt(), lv(0.5 * rocks.life[i]))
                    }
                }
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(nuclear, volcano)
}
