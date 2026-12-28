package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.Steady
import com.glyphiq.core.render.art
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.circle
import com.glyphiq.core.render.cut
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.mid
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.EffectCategory.PLAYFUL
import com.glyphiq.core.ringtone.EffectCategory.RETRO
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.paint
import com.glyphiq.core.ringtone.Festive.rays
import com.glyphiq.core.ringtone.Festive.stick
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** The plasma ball, the shape that bounces from corner to corner, and the face with the sunglasses. */
internal object NoveltyEffects {
    /** Lightning feeling its way from the middle of a glass ball to the glass, a strike on every beat. */
    val plasma = wholeEffect(
        "plasma-ball", "Plasma ball", "Lightning wanders from the middle of a glass ball to its edge, and every beat strikes a brighter bolt",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.1f),
        count("bolts", "Bolts", 2, 7, 5), pct("jag", "Jaggedness", 0.5f), p("speed", "Wander", 0.3f, 2f, 1f),
        toggle("glass", "Glass", true, LOOK), pct("strike", "Strike on beats", 0.8f, MUSIC),
    ) { g, v ->
        val bolts = if (g.compact) (v.int("bolts") + 1) / 2 + 1 else v.int("bolts")
        var time = 0.0;
        { m ->
            time += (0.006 + 0.012 * m.energy) * v["speed"]
            canvas {
                if (v.flag("glass")) circle(size, beat(m, 0.3) / 2)
                val reach = g.r - if (g.compact) 0.6 else 1.0
                fun bolt(k: Int, a0: Double, b: Int, forks: Boolean) {
                    // Bent at a few joints that jump about; both ends stay put.
                    val joints = if (g.compact) 3 else 6
                    var x = g.c; var y = g.c
                    val shape = m.frame / (if (g.compact) 9 else 5)
                    for (j in 1..joints) {
                        val r = reach * j / joints
                        val bend = if (j == joints) 0.0 else (hash01(k * 17 + j, shape) - 0.5) * v["jag"] * 1.7 * (1 - 0.5 * j / joints)
                        val curl = sin(time * 1.7 + k * 2.1 + j * 0.5) * 0.28
                        val nx = g.c + cos(a0 + bend + curl) * r; val ny = g.c + sin(a0 + bend + curl) * r
                        stick(x, y, nx, ny, b)
                        if (forks && !g.compact && j == 4) { val f = a0 + bend + curl + (if (hash01(k, shape / 3) < 0.5) 0.5 else -0.5); stick(nx, ny, g.c + cos(f) * reach, g.c + sin(f) * reach, b / 2) }
                        x = nx; y = ny
                    }
                    // Where it touches, the glass lights up.
                    val tx = x.roundToInt(); val ty = y.roundToInt()
                    if (!g.compact) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) light(tx + dx, ty + dy, b / 2)
                }
                for (k in 0 until bolts) {
                    val a = TAU * k / bolts + time * (if (k % 2 == 0) 1.0 else 0.7) + 0.5 * sin(time * 1.3 + k * 1.9)
                    bolt(k, a, lv(0.28 + 0.25 * bandAt(m.bands, k / (bolts - 1.0)) + 0.3 * m.pulse), true)
                }
                val hot = m.pulse * v["strike"]
                if (hot > 0.25) bolt(90 + m.beats % 7, m.beats * 2.4, lv(0.3 + hot.toDouble()), false)
                ball(if (g.compact) 3 else if (m.pulse > 0.5f) 7 else 5, lv(0.75 + 0.25 * m.pulse))
            }
        }
    }

    private val DISC = art("""
        ..#####..
        .#######.
        ####-####
        .#######.
        ..#####..""")
    private val SMALL_DISC = art("""
        .###.
        ##-##
        .###.""")
    private val HEART = art("""
        .##.##.
        #######
        #######
        .#####.
        ..###..
        ...#...""")
    private val SMALL_HEART = art("""
        #.#
        ###
        .#.""")
    private val STAR = art("""
        ...#...
        ..###..
        #######
        .#####.
        .##.##.
        ##...##""")
    private val SMALL_STAR = art("""
        .#.
        ###
        #.#""")

    /** Where a bouncing thing is, -1..1: a wall on every whole [p]. */
    private fun bounce(p: Double) = 1 - 2 * abs(wrap(p, 2.0) - 1)

    /**
     * The idle screen of an old player: a logo gliding from wall to wall, and the thrill when it lands
     * right in a corner. Every wall is reached on a beat; the two directions take a different number of
     * beats, so they meet in a corner every so often ([beats]).
     */
    val corners = wholeEffect(
        "corner-bounce", "Corner to corner", "A logo glides across an old TV and bounces off the walls on the beat, until it lands right in a corner and the screen goes wild",
        RETRO, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        choice("logo", "Logo", listOf("Disc", "Heart", "Star"), 0), choice("beats", "Corner every", listOf("6 beats", "12 beats", "20 beats"), 0),
        toggle("screen", "Screen edge", true, LOOK), pct("party", "Corner party", 0.8f, MUSIC),
    ) { g, v ->
        val pic = when (v.int("logo")) { 0 -> if (g.compact) SMALL_DISC else DISC; 1 -> if (g.compact) SMALL_HEART else HEART; else -> if (g.compact) SMALL_STAR else STAR }
        val across = 2 + v.int("beats"); val down = across + 1
        // The widest screen with its corners on the round matrix.
        val w = if (g.compact) 5 else 10; val h = if (g.compact) 4 else 7
        val slow = Steady(0.55); val slowY = Steady(0.55);
        { m ->
            val t = m.t
            val inset = if (v.flag("screen")) 1 else 0
            val fx = bounce(t / across); val fy = bounce(t / down)
            val x = slow.of(fx * (w - inset - pic[0].length / 2)); val y = slowY.of(fy * (h - inset - (pic.size - 1) / 2.0) - (if (pic.size % 2 == 0) 0.5 else 0.0))
            val beats = m.clock
            // Which walls the last whole beat was on.
            val wall = beats % across == 0 || beats % down == 0
            val corner = beats % (across * down) == 0
            canvas {
                val flash = (1 - m.phase) * (0.35 + 0.65 * max(m.energy, m.pulse)).coerceAtMost(1.0)
                if (v.flag("screen")) rect(mid - w, mid - h, 2 * w + 1, 2 * h + 1, if (wall) lv(0.25 + 0.6 * flash) else MID / 2 + 14, filled = false)
                if (corner && v["party"] > 0) {
                    val sx = if ((beats / across) % 2 == 0) -1 else 1; val sy = if ((beats / down) % 2 == 0) -1 else 1
                    val party = v["party"] * flash
                    // Light bursts out of the corner it hit, all over the screen.
                    for (k in 0..2) {
                        val r = (m.phase * 1.4 + k * 0.28) * 2.2 * g.r
                        Festive.run { leds(lv(party * (0.9 - 0.2 * k))) { dx, dy -> abs(kotlin.math.hypot(dx - sx * w + 0.0, dy - sy * h + 0.0) - r) < 0.6 } }
                    }
                }
                val px = mid + x - pic[0].length / 2; val py = mid + y - pic.size / 2
                for (row in pic.indices) cut(px, py + row, pic[0].length)
                paint(pic, px, py, m, if (wall) lv(0.55 + 0.45 * maxOf(flash, m.pulse.toDouble())) else beat(m, 0.5))
            }
        }
    }

    private val SHADES = art("""
        #####################
        .#########.#########.
        .########...########.
        ..#######...#######..
        ...#####.....#####...""")
    private val SMALL_SHADES = art("""
        ###########
        .####.####.
        .###...###.""")

    /** The face with the sunglasses: it nods, light runs over the lenses, and now and then it looks over them. */
    val coolFace = wholeEffect(
        "cool-face", "Cool face", "A face in sunglasses nods to the beat, light glinting across the lenses; now and then it peeks over them",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.1f),
        choice("mouth", "Mouth", listOf("Smile", "Smirk", "Grin"), 0), toggle("peek", "Peeks over them", true),
        toggle("glint", "Glint", true, LOOK), pct("nod", "Nod on beats", 0.6f, MUSIC),
    ) { g, v ->
        val nod = Spring(0.0, stiffness = 0.14, damping = 0.74)
        val slip = Spring(0.0, stiffness = 0.12, damping = 0.72);
        { m ->
            if (m.hit) nod.kick(g.s(1.7) * v["nod"])
            val dy = nod.step().coerceIn(-1.0, g.s(2.0)).roundToInt()
            // For the last two beats of every eight.
            slip.target = if (v.flag("peek") && m.clock % 8 >= 6) 1.0 else 0.0
            val down = (slip.step() * (if (g.compact) 2 else 5)).roundToInt()
            canvas {
                val b = beat(m, 0.5)
                circle(size, b)
                if (!g.compact) circle(size - 2, b / 3)
                val pic = if (g.compact) SMALL_SHADES else SHADES
                val top = (if (g.compact) 3 else 7) + dy
                if (down > 0) for (s in intArrayOf(-1, 1)) if (g.compact) light(mid + s * 3, top, 255) else ball(3, 255, mid + s * 5, top + 1)
                val my = (if (g.compact) 9 else 16) + (if (g.compact) 0 else dy)
                when (v.int("mouth")) {
                    0 -> if (g.compact) { line(mid - 2, my + 1, mid + 2, my + 1, b); light(mid - 3, my, b); light(mid + 3, my, b) }
                    else { rect(mid - 3, my + 3, 7, 1, b); for (s in intArrayOf(-1, 1)) { line(mid + s * 4, my + 2, mid + s * 5, my + 2, b); line(mid + s * 6, my + 1, mid + s * 6, my, b) } }
                    1 -> if (g.compact) { line(mid - 2, my + 1, mid + 1, my + 1, b); light(mid + 2, my, b); light(mid + 3, my - 1 + 0, b) }
                    else { rect(mid - 4, my + 2, 6, 1, b); line(mid + 2, my + 1, mid + 4, my + 1, b); line(mid + 5, my, mid + 5, my - 1, b) }
                    else -> if (g.compact) { rect(mid - 3, my, 7, 1, b); rect(mid - 2, my + 1, 5, 1, b) } else { rect(mid - 5, my, 11, 1, b); rect(mid - 5, my + 1, 11, 1, MID); rect(mid - 4, my + 2, 9, 1, b); rect(mid - 2, my + 3, 5, 1, b) }
                }
                val x = mid - pic[0].length / 2; val y = top + down 
                for (row in pic.indices) cut(x, y + row, pic[0].length)
                paint(pic, x, y, m, lv(0.7 + 0.3 * m.pulse))
                if (v.flag("glint")) {
                    // A dark slash of reflection runs over both lenses after each beat.
                    val at = m.phase * 1.6 * pic[0].length
                    for (row in 1 until pic.size) { val gx = (at - row).roundToInt(); if (gx in 0 until pic[0].length) { cut(x + gx, y + row); if (!g.compact) cut(x + gx - 3, y + row) } }
                }
            }
        }
    }
}
