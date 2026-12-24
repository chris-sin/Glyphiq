package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.DashScene
import com.glyphiq.core.scenes.DodgeScene
import com.glyphiq.core.scenes.SnakeScene
import com.glyphiq.core.scenes.ZapScene
import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The games on the 13×13 matrix, where they have rules of their own: a player with human delays
 * keeps going for a while at every pace, one who does nothing loses, and the picture stays calm
 * and whole.
 */
class SmallGamesTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface

    private fun <S : ToyScene> play(scene: S, ms: Long, player: (S, Long) -> GlyphEvent? = { _, _ -> null }): List<GlyphFrame> =
        (0..ms step 16).map { t ->
            player(scene, t)?.let(scene::onEvent)
            scene.render(surface, t)
        }

    /** What [see] saw [ms] ago: a player's reaction time (16 ms frames). */
    private class Late<T>(private val ms: Int) {
        private val seen = ArrayDeque<T>()
        fun of(now: T): T {
            seen.addLast(now)
            if (seen.size > ms / 16 + 1) seen.removeFirst()
            return seen.first()
        }
    }

    // ------------------------------------------------------------------ Nod Dash

    /** Plays one game jumping up to [late] ms after the best moment; the seconds it lasted. */
    private fun dash(pace: Int, late: Int, seed: Long, ms: Long = 60_000): Pair<Double, Int> {
        val s = DashScene().apply { setOption("pace", pace) }
        val rng = Random(seed)
        var due = -1L
        var end = ms
        play(s, ms) { g, t ->
            if (g.over && end == ms) end = t
            when {
                end < ms -> null
                t == 496L -> GlyphEvent.Press(t)
                due in 0..t -> GlyphEvent.Press(t).also { due = -1 }
                else -> null.also { if (due < 0 && g.playing && g.timeToJump) due = t + if (late == 0) 0 else rng.nextInt(late) }
            }
        }
        return end / 1000.0 to s.best
    }

    @Test
    fun `a dash runner who jumps in time keeps running, a sloppy one trips`() {
        for (pace in 0..2) {
            assertEquals("pace $pace, perfect jumps", 60.0, dash(pace, 0, 1).first, 0.0)
            val good = (1L..9L).map { dash(pace, 80, it).first }.sorted()
            assertTrue("pace $pace, good player: $good", good[4] >= 25)
            val sloppy = (1L..9L).map { dash(pace, 450, it).first }.sorted()
            assertTrue("pace $pace, sloppy player: $sloppy", sloppy[8] < 60)
        }
    }

    // ------------------------------------------------------------------ Tilt Dodge

    /** Steers away from the lowest block it saw [delay] ms ago; the score of the first round and its seconds. */
    private fun dodge(pace: Int, delay: Int, ms: Long = 120_000): Pair<Int, Double> {
        val s = DodgeScene().apply { setOption("pace", pace) }
        val late = Late<IntRange?>(delay)
        var end = ms
        var side = 0
        play(s, ms) { g, t ->
            if (g.over && end == ms) end = t
            late.of(g.threat)?.let { side = if ((it.first + it.last) / 2.0 > 6) 3 else 9 }
            if (t % 48 != 0L) null else GlyphEvent.Tilt(t, if (side == 0) 0f else (side - 6) / 12f, 0f)
        }
        return s.best to end / 1000.0
    }

    @Test
    fun `a dodger who watches the blocks survives a while, a still one is hit`() {
        for (pace in 0..2) {
            val (score, seconds) = dodge(pace, 200)
            assertTrue("pace $pace: $score points in $seconds s", seconds >= 20 && score >= 15)
            val still = DodgeScene().apply { setOption("pace", pace) }
            var hit = false
            play(still, 40_000) { g, _ -> hit = hit || g.over; null }
            assertTrue("pace $pace: a still paddle is never hit", hit)
        }
    }

    // ------------------------------------------------------------------ Tilt Snake

    /** Heads for the fruit, turning aside from itself as [s] shows it. */
    private fun chase(s: SnakeScene): Pair<Int, Int> {
        val (hx, hy) = s.head
        val (fx, fy) = s.fruitAt ?: return s.heading
        val (dx, dy) = s.heading
        return listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
            .filter { (x, y) -> !(x == -dx && y == -dy) && s.free(hx + x, hy + y) }
            .minByOrNull { (x, y) -> abs(hx + x - fx) + abs(hy + y - fy) } ?: s.heading
    }

    @Test
    fun `a snake steered with a human delay eats, and held straight it goes round and round`() {
        for (pace in 0..2) {
            val s = SnakeScene().apply { setOption("pace", pace) }
            val late = Late<Pair<Int, Int>>(80)
            var over = false
            play(s, 90_000) { g, t ->
                over = over || g.over
                val (x, y) = late.of(chase(g))
                if (over) null else if (t < 600) GlyphEvent.Tilt(t, 0f, 0f) else GlyphEvent.Tilt(t, 0.5f * x, 0.5f * y)
            }
            val ate = maxOf(s.best, s.points)
            assertTrue("pace $pace: ate $ate", ate >= 8)
        }
        // No wall, whatever is saved for the Phone (3), and it uses the whole row, edge to edge.
        val s = SnakeScene().apply { setOption("edges", 0) }
        val columns = HashSet<Int>()
        play(s, 12_000) { g, t -> columns += g.head.first; GlyphEvent.Tilt(t, if (t < 600) 0f else 0.5f, 0f) }
        assertTrue("crashed without touching itself", s.playing)
        assertEquals((0..12).toSet(), columns.toSet())
    }

    // ------------------------------------------------------------------ Bug Zap

    private fun zap(pace: Int, ms: Long, delay: Int, aims: Boolean = true): Pair<Int, Boolean> {
        val z = ZapScene().apply { setOption("pace", pace) }
        val late = Late<Pair<Double, Double>?>(delay)
        var over = false
        play(z, ms) { g, t ->
            over = over || g.over
            val (x, y) = late.of(g.bugAt) ?: (0.0 to 0.0)
            if (over) null else GlyphEvent.Tilt(t, if (aims) (x / 13.5).toFloat() else 0f, if (aims) (y / 13.5).toFloat() else 0f)
        }
        return z.best.coerceAtLeast(z.points) to over
    }

    @Test
    fun `a bug zapper with a human delay scores well but not forever, and resting in the middle loses`() {
        for (pace in 0..2) {
            val (score, over) = zap(pace, 180_000, 220)
            assertTrue("pace $pace: $score", score >= 8)
            assertTrue("pace $pace: never over at $score", over)
            val (idle, lost) = zap(pace, 180_000, 0, aims = false)
            assertTrue("pace $pace: idle scored $idle", lost && idle < score)
        }
    }

    @Test
    fun `print small games`() {
        if (System.getenv("GLYPH_PRINT_GAMES") == null) return
        val z = ZapScene()
        val frames = play(z, 30_000) { g, t -> g.bugAt.let { b -> GlyphEvent.Tilt(t, ((b?.first ?: 0.0) / 13.5).toFloat(), ((b?.second ?: 0.0) / 13.5).toFloat()) } }
        for (row in (120 until 600 step 6).chunked(8)) {
            for (y in 0 until 13) println(row.joinToString("   ") { i -> (0 until 13).joinToString("") { x -> frames[i][y * 13 + x].let { v -> if (!surface.isLed(x, y)) " " else if (v == 0) "." else if (v < 80) "-" else if (v < 180) "+" else "#" } } })
            println()
        }
    }

    // ------------------------------------------------------------------ The picture

    @Test
    fun `games stay calm, never flash a score, and replay the same`() {
        val makes = listOf({ DashScene() }, { DashScene(autoplay = true) }, { DodgeScene() }, { SnakeScene() }, { ZapScene() })
        for (make in makes) {
            fun run() = play(make().apply { best = 3 }, 45_000) { _, t ->
                when {
                    t % 2000 == 0L -> GlyphEvent.Press(t)
                    t % 304 == 0L -> GlyphEvent.Tilt(t, ((t / 304 * 7) % 11 - 5) / 10f, ((t / 304 * 3) % 7 - 3) / 6f)
                    else -> null
                }
            }
            val frames = run()
            val id = make().id
            // The nod instructions swap with the waiting game at once; calm is judged once it is played.
            assertCalm(id, frames.drop(130))
            assertEquals(id, frames, run())
        }
    }
}
