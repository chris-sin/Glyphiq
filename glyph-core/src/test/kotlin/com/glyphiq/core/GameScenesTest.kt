package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.input.TiltPad
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scenes.SnakeScene
import com.glyphiq.core.scenes.ZapScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tilt Snake, Bug Zap and the two-way tilt they are steered by. */
class GameScenesTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
    private val g = 9.81f

    // ------------------------------------------------------------------ TiltPad

    /** Gravity for the phone at [pitch] degrees (90 = upright) and [roll] sideways (sine units). */
    private fun pad(ms: Long, roll: Float = 0f, pitchAt: (Long) -> Double): List<TiltPad.Tilt> {
        val p = TiltPad()
        return (0..ms step 20).map { t ->
            val a = pitchAt(t) * PI / 180
            p.update(t, roll * g, (g * sin(a)).toFloat(), (g * cos(a)).toFloat())
        }
    }

    @Test
    fun `tilt pad reads the hold as level, a tip of the top edge away as up and toward as down`() {
        assertEquals(0f, pad(2000) { 70.0 }.last().y, 0.001f)
        val away = pad(1500) { if (it < 300) 70.0 else 92.0 }.last()
        val toward = pad(1500) { if (it < 300) 70.0 else 48.0 }.last()
        assertTrue("away ${away.y}", away.y < -0.3f)
        assertTrue("toward ${toward.y}", toward.y > 0.3f)
        assertEquals(0.5f, pad(500, roll = 0.5f) { 70.0 }.last().x, 0.001f)
    }

    @Test
    fun `tilt pad settles on a new way of holding the phone`() {
        // Drifting 6 degrees over 4 s and staying there is a new hold, not a tip.
        val drift = pad(8000) { (70 + 6 * (it / 4000.0).coerceAtMost(1.0)) }
        assertTrue("drift ${drift.maxOf { abs(it.y) }}", drift.maxOf { abs(it.y) } < 0.1f)
        assertTrue(abs(drift.last().y) < 0.02f)
    }

    // ------------------------------------------------------------------ Snake

    /** Plays [scene] for [ms], asking [steer] for a tilt every frame. */
    private fun <S : GlyphScene> play(
        scene: S,
        ms: Long,
        steer: (S, Long) -> GlyphEvent? = { _, _ -> null },
    ): List<GlyphFrame> = (0..ms step 33).map { t ->
        steer(scene, t)?.let(scene::onEvent)
        scene.render(surface, t)
    }

    private fun tilt(t: Long, x: Float, y: Float) = GlyphEvent.Tilt(t, x, y)

    @Test
    fun `the snake goes the way the phone is tipped`() {
        for ((x, y, dx, dy) in listOf(listOf(1, 0, 1, 0), listOf(0, 1, 0, 1), listOf(0, -1, 0, -1), listOf(-1, 0, -1, 0))) {
            val s = SnakeScene()
            var start: Pair<Int, Int>? = null
            play(s, 2000) { sc, t ->
                if (t == 600L) tilt(t, 0f, 0f) else if (t > 600) tilt(t, 0.5f * x, 0.5f * y) else null
            }.also { start = s.head }
            assertTrue("$x,$y not playing", s.playing || s.over)
            val (hx, hy) = start!!
            assertTrue("tilt $x,$y went to $hx,$hy", (hx - 12) * dx + (hy - 12) * dy >= 3 && (if (dx == 0) hx == 12 else hy == 12))
        }
    }

    @Test
    fun `a snake that eats grows its score, and its best outlives a restart`() {
        val s = SnakeScene()
        var score = 0
        play(s, 40_000) { sc, t ->
            score = maxOf(score, sc.points)
            if (t < 600) tilt(t, 0f, 0f) else chase(sc, t)
        }
        assertTrue("ate $score", score >= 5)
        // Straight into the wall.
        play(s, 6000) { _, t -> tilt(t, 0f, -0.5f) }
        assertTrue(s.best >= score)
        val best = s.best
        s.reset()
        assertEquals(best, s.best)
    }

    /** A simple autopilot: head for the fruit, never straight back. */
    private fun chase(s: SnakeScene, t: Long): GlyphEvent {
        val (hx, hy) = s.head
        val (fx, fy) = s.fruitAt ?: return tilt(t, 0f, 0f)
        val (dx, dy) = s.heading
        // Towards the fruit on the axis we're not moving along; when it's straight behind, turn aside.
        val want = when {
            dx != 0 && fy != hy -> 0 to (if (fy > hy) 1 else -1)
            dy != 0 && fx != hx -> (if (fx > hx) 1 else -1) to 0
            dx != 0 && (fx - hx) * dx < 0 -> 0 to (if (hy < 12) 1 else -1)
            dy != 0 && (fy - hy) * dy < 0 -> (if (hx < 12) 1 else -1) to 0
            else -> dx to dy
        }
        return tilt(t, 0.5f * want.first, 0.5f * want.second)
    }

    @Test
    fun `a snake held straight hits the wall and the score shows, then it waits`() {
        val s = SnakeScene()
        var crashed = false
        play(s, 9000) { sc, t ->
            crashed = crashed || sc.over
            if (t < 600) tilt(t, 0f, 0f) else if (t < 5000) tilt(t, 0.5f, 0f) else tilt(t, 0f, 0f)
        }
        assertTrue("never crashed", crashed)
        assertTrue("not waiting again", !s.playing && !s.over)
    }

    @Test
    fun `with wrapping edges the snake comes back in on the other side`() {
        val s = SnakeScene().apply { setOption("edges", 1) }
        play(s, 12_000) { _, t -> if (t < 600) tilt(t, 0f, 0f) else tilt(t, 0.5f, 0f) }
        assertTrue("crashed with wrap on", s.playing)
    }

    // ------------------------------------------------------------------ Bug Zap

    /** Aims the crosshair at the bug (normal aim: 3 × the tilt × 11 LEDs reach the edge). */
    private fun aim(z: ZapScene, t: Long): GlyphEvent {
        val (bx, by) = z.bugAt ?: return tilt(t, 0f, 0f)
        return tilt(t, (bx / 33).toFloat(), (by / 33).toFloat())
    }

    @Test
    fun `zapping bugs scores, and each one crawls faster`() {
        val z = ZapScene()
        val crawls = ArrayList<Double>()
        play(z, 40_000) { sc, t ->
            sc.crawlSeconds?.let { if (crawls.lastOrNull() != it) crawls += it }
            aim(sc, t)
        }
        // The first round: each bug faster than the last, for a good few zaps.
        val round = crawls.take(1 + crawls.zipWithNext().takeWhile { (a, b) -> b < a }.size)
        assertTrue("crawls $crawls", round.size >= 8 && round.last() < round.first() * 0.6)
    }

    @Test
    fun `missed bugs cost lives and the round ends with the best kept`() {
        val z = ZapScene()
        var sawOver = false
        // Zap a few, then stop aiming.
        play(z, 60_000) { sc, t ->
            sawOver = sawOver || sc.over
            if (t < 12_000) aim(sc, t) else tilt(t, 0f, 0f)
        }
        assertTrue("never over", sawOver)
        assertTrue("best ${z.best}", z.best >= 2)
    }

    @Test
    fun `games replay the same from the same tilts`() {
        val ev = (0 until 200).map { tilt(it * 150L, sin(it * 0.7f) * 0.5f, cos(it * 0.4f) * 0.5f) }
        for (make in listOf({ SnakeScene() }, { ZapScene() })) {
            val a = play(make(), 30_000) { _, t -> ev.firstOrNull { it.timeMs == t } }
            val b = play(make(), 30_000) { _, t -> ev.firstOrNull { it.timeMs == t } }
            for (i in a.indices) for (c in 0 until surface.channelCount) assertEquals(a[i][c], b[i][c])
        }
    }

    @Test
    fun `print games`() {
        if (System.getenv("GLYPH_PRINT_GAMES") == null) return
        val s = SnakeScene()
        val sf = play(s, 20_000) { sc, t -> if (t < 600) tilt(t, 0f, 0f) else chase(sc, t) }
        val z = ZapScene()
        val zf = play(z, 20_000) { sc, t -> aim(sc, t) }
        for ((name, frames) in listOf("snake" to sf, "zap" to zf)) {
            for (i in listOf(15, 60, 200, 400, 590)) {
                println("$name frame $i")
                val f = frames[i]
                for (y in 0 until 25) println((0 until 25).joinToString("") { x ->
                    val v = f[y * 25 + x]
                    when { !surface.isLed(x, y) -> " "; v == 0 -> "."; v < 80 -> "-"; v < 180 -> "+"; else -> "#" }
                })
            }
        }
    }
}
