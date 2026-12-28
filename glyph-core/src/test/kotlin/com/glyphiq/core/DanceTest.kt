package com.glyphiq.core

import com.glyphiq.core.ringtone.DanceEffects
import com.glyphiq.core.ringtone.DancePair
import com.glyphiq.core.ringtone.DanceSmall
import com.glyphiq.core.ringtone.Dancer
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectCategory
import com.glyphiq.core.ringtone.Joint
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.Move
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

/** The dancers: their steps, limbs and timing. */
class DanceTest(private val phone: String) : OnEveryPhone(phone) {
    private val moves = DanceSmall.moves.keys
    private val builds = listOf(DanceEffects.STICKMAN)
    private val dancers = RingtoneEffects.on(surface).filter { it.category == EffectCategory.DANCE }

    /** Every move by every build at a big and a small size, 40 looks a beat over a move and its mirror image. */
    private fun dance(look: (Move, Dancer, Double, Double) -> Unit) {
        for (m in moves) for (b in builds) for (size in listOf(0.2, 1.0)) {
            val d = Dancer(b, listOf(m), DanceEffects.FLOOR, 12.0)
            for (i in 0 until 8 * 40) look(m, d, i / 40.0, size)
        }
    }

    @Test
    fun `limbs keep their length`() {
        val limbs = listOf(
            Joint.HIP_L to Joint.KNEE_L, Joint.KNEE_L to Joint.FOOT_L, Joint.HIP_R to Joint.KNEE_R, Joint.KNEE_R to Joint.FOOT_R, Joint.HIP to Joint.CHEST,
            Joint.SHOULDER_L to Joint.ELBOW_L, Joint.ELBOW_L to Joint.HAND_L, Joint.SHOULDER_R to Joint.ELBOW_R, Joint.ELBOW_R to Joint.HAND_R,
        )
        val first = HashMap<Any, Double>()
        dance { m, d, t, size ->
            val j = d.at(t, size)
            for (l in limbs) {
                val long = j.length(l.first, l.second)
                assertEquals("${m.label} at $t: $l", first.getOrPut(d to l) { long }, long, 1e-6)
            }
        }
    }

    @Test
    fun `standing feet stay where they are, on the floor`() {
        dance { m, d, t, size ->
            fun feet(at: Double) = d.at(at, size).let { listOf(it.leftDown, it.rightDown) to listOf(it.x(Joint.FOOT_L), it.x(Joint.FOOT_R), it.y(Joint.FOOT_L), it.y(Joint.FOOT_R)) }
            val (down, now) = feet(t)
            // Later in the same half beat, as the body moves over them.
            val (_, then) = feet((kotlin.math.floor(t * 2 + 1e-9) + 0.95) / 2)
            for (i in 0..1) if (down[i]) {
                assertEquals("${m.label} at $t slides", now[i], then[i], 1e-6)
                assertEquals("${m.label} at $t floats", DanceEffects.FLOOR, now[i + 2], 0.35)
            }
        }
    }

    @Test
    fun `poses are held on the beat and left between`() {
        fun pose(d: Dancer, t: Double) = d.at(t, 1.0).at.copyOf()
        fun moved(a: DoubleArray, b: DoubleArray) = a.indices.sumOf { abs(a[it] - b[it]) }
        for (m in moves) for (b in builds) {
            val d = Dancer(b, listOf(m), DanceEffects.FLOOR, 12.0)
            var onBeat = 0.0; var between = 0.0; var changes = 0
            for (beat in 1..8) {
                onBeat += moved(pose(d, beat - 0.02), pose(d, beat + 0.04))
                between += moved(pose(d, beat + 0.30), pose(d, beat + 0.36))
                if (moved(pose(d, beat.toDouble()), pose(d, beat + 0.5)) + moved(pose(d, beat.toDouble()), pose(d, beat + 1.0)) > 4) changes++
            }
            // A robot has stopped before the beat and stands still after it.
            assertTrue("${m.label}: $onBeat on the beats, $between between", onBeat < if (m.snap) 1.0 else between * 0.6)
            assertTrue("${m.label} changes pose after $changes of 8 beats", changes == 8)
        }
    }

    @Test
    fun `the stickman stays on the matrix`() {
        if (surface.compact) {
            for ((name, rows) in DanceSmall.poses) {
                assertEquals(name, 12, rows.size)
                rows.forEachIndexed { y, row -> assertEquals("$name row $y", 13, row.length); row.forEachIndexed { x, c -> if (c == '#') assertTrue("$name $x,$y is off the matrix", surface.isLed(x, y)) } }
            }
        } else for (m in DanceSmall.moves.keys) {
            val d = Dancer(DanceEffects.STICKMAN, listOf(m), DanceEffects.FLOOR, 12.0)
            for (i in 0 until 8 * 40) {
                val j = d.at(i / 40.0, 1.0)
                for (k in Joint.entries) assertTrue("${m.label} at ${i / 40.0}: $k", surface.isLed(Math.round(j.x(k)).toInt(), Math.round(j.y(k)).toInt()))
            }
        }
    }

    @Test
    fun `each dancer looks and moves its own way`() {
        fun play(id: String, vararg set: Pair<String, Float>) = dancers.first { it.id == id }.let { e ->
            val lights = LiveLights(surface, e, set.fold(e.defaults()) { v, (k, x) -> v.with(k, x) })
            (0L until 240).map { lights.next(DemoGroove.at(it)).map { b -> b > 700 } }
        }
        assertEquals(listOf("dance-stickman", "dance-pair"), dancers.map { it.id })
        val shows = dancers.associate { it.id to play(it.id) }
        for (a in shows.keys) for (b in shows.keys) if (a < b) {
            val off = shows.getValue(a).zip(shows.getValue(b)).sumOf { (x, y) -> x.indices.count { x[it] != y[it] } } / 240
            assertTrue("$a and $b differ by $off LEDs", off >= share(60))
        }
        for (e in dancers) {
            val count = e.params.first { it.key == "moves" }.max.toInt()
            val each = (1..count).map { play(e.id, "moves" to it.toFloat()) }
            for (a in each.indices) for (b in 0 until a) assertNotEquals("${e.id} moves ${a + 1} and ${b + 1}", each[a], each[b])
        }
    }

    @Test
    fun `the pair only touch where they hold hands`() {
        if (surface.compact) {
            for ((name, rows) in DancePair.poses) {
                assertEquals(name, 12, rows.size)
                rows.forEachIndexed { y, row ->
                    assertEquals("$name row $y", 7, row.length)
                    row.forEachIndexed { x, c -> if (c == '#') assertTrue("$name $x,$y is off the matrix", surface.isLed(x, y)) }
                }
            }
            // The column between them is only ever lit where both hands are.
            for (move in DancePair.moves) for (half in 0 until Move.PHRASE) {
                val hand = DancePair.poses.getValue(move.small[half]).count { it[6] == '#' }
                assertEquals("${move.label} pose $half", if (move.hands[half] == null) 0 else 1, hand.coerceAtMost(1))
            }
        } else for (move in DancePair.moves) for (late in listOf(0.0, 1.0)) for (size in listOf(0.2, 1.0)) {
            val couple = DancePair.Couple(listOf(move), late)
            for (i in 0 until 8 * 40) {
                val t = i / 40.0
                couple.at(t, size)
                for (j in listOf(couple.left, couple.right)) for (k in Joint.entries) {
                    val x = Math.round(j.x(k)).toInt(); val y = Math.round(j.y(k)).toInt()
                    assertTrue("${move.label} at $t: $k at $x,$y is off the matrix", surface.isLed(x, y))
                    val far = if (couple.holding(t) && (k == Joint.HAND_R)) 12 else 11
                    assertTrue("${move.label} at $t: $k at $x crosses over", x <= far)
                }
                // Hands that are held are in one place.
                val half = (t * 2).toInt()
                if (late == 0.0 && t * 2 == half.toDouble() && move.hands[half % Move.PHRASE] != null) {
                    assertEquals("${move.label} at $t", couple.left.x(Joint.HAND_R), 24 - couple.right.x(Joint.HAND_R), 0.01)
                    assertEquals("${move.label} at $t", couple.left.y(Joint.HAND_R), couple.right.y(Joint.HAND_R), 0.01)
                }
            }
        }
    }

    @Test
    fun `nobody dances on a floor`() {
        // The feet's own row aside, the foot of the matrix stays dark.
        for (e in dancers) offTheFloor(e)
    }

    private fun offTheFloor(e: RingtoneEffect) {
        val lights = LiveLights(surface, e, e.defaults())
        val from = if (surface.compact) 12 else 23
        for (f in 0L until 600) { val row = lights.next(DemoGroove.at(f)); for (led in surface.leds) if (led.y.toInt() >= from) assertEquals("${e.id} frame $f", 0, row[led.channel]) }
    }

    /**
     * A way to judge a dance, not a check: GLYPH_DANCE=dance-stickman:moves=2,dance-stickman:moves=3 draws eight beats of
     * each, eight frames a beat (its first on the beat), two beats a row, in build/dance-strips/<phone>-<n>.png.
     */
    @Test
    fun `draw dances`() {
        val asked = System.getenv("GLYPH_DANCE")?.split(',').orEmpty().filter { it.isNotBlank() }
        assumeTrue("GLYPH_DANCE not set", asked.isNotEmpty())
        val dir = File("build/dance-strips").apply { mkdirs() }
        val cell = if (surface.compact) 7 else 5
        val tile = cell * surface.size + 6
        asked.forEachIndexed { n, ask ->
            val parts = ask.split(':')
            val e = RingtoneEffects.on(surface).first { it.id == parts[0] }
            var from = 0
            val v = parts.drop(1).map { it.split('=') }.fold(e.defaults()) { v, (k, x) -> if (k == "from") { from = x.toInt(); v } else v.with(k, x.toFloat()) }
            val lights = LiveLights(surface, e, v)
            val all = (0L until (from + 10) * 30L).map { lights.next(DemoGroove.at(it)) }
            val img = BufferedImage(16 * tile, 4 * tile, BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            for (k in 0 until 64) for (led in surface.leds) {
                val b = all[(from + k / 8) * 30 + (k % 8) * 30 / 8][led.channel] / 4095f
                val grey = (26 + 229 * Math.pow(b.toDouble(), 0.6)).toInt().coerceIn(0, 255)
                g.color = if (k % 8 == 0) Color(grey, grey, (grey * 0.6).toInt()) else Color(grey, grey, grey)
                g.fillOval(k % 16 * tile + led.x.toInt() * cell, k / 16 * tile + led.y.toInt() * cell, cell - 1, cell - 1)
            }
            g.dispose()
            ImageIO.write(img, "png", File(dir, "$phone-${n + 1}.png"))
        }
    }
}
