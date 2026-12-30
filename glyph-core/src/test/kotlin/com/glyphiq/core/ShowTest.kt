package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.show.heartDrawing
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowPresets
import com.glyphiq.core.show.ShowSpec
import com.glyphiq.core.scenes.TextScene
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.scenes.TextStyle
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowTest(phone: String) : OnEveryPhone(phone) {

    private fun frames(spec: ShowSpec, count: Int = 240) = ShowPlayer(surface, spec).let { p -> List(count) { p.next() } }

    private fun specs() = RingtoneEffects.all.map { ShowSpec.Effect(it, it.defaults()) } +
        RingtoneEffects.all.filter { it.defaultText != null }.map { ShowSpec.Effect(it, it.defaults().withText("ab 3!").with("speed", 10f)) } +
        listOf(ShowSpec.Pulse) + ShowPresets.all.map { it.spec("hi 3") }

    @Test
    fun `presets have unique ids and tune their effect`() {
        assertTrue(ShowPresets.all.map { it.id }.toSet().size == ShowPresets.all.size)
        for (p in ShowPresets.all) {
            val e = p.effect ?: continue
            assertTrue("${p.id} is plain defaults", p.values()!!.toMap() != e.defaults().toMap() || p.id == "words")
        }
    }

    @Test
    fun `tempo changes the speed of the built-in beat`() {
        // At double tempo, frame f sounds like frame 2f at the normal tempo.
        for (f in listOf(0L, 7L, 45L, 300L, 1234L)) {
            val fast = DemoGroove.at(f, DemoGroove.BPM * 2)
            val normal = DemoGroove.at(2 * f, DemoGroove.BPM)
            assertEquals(normal.level, fast.level, 1e-5f)
            assertArrayEquals(normal.bands, fast.bands, 1e-5f)
        }
        // And the effects follow: a beat-driven effect changes more often when faster.
        val e = RingtoneEffects.byId("pulse")!!
        fun onsets(bpm: Double) = (0L until 600L).count { DemoGroove.at(it, bpm).onset }
        assertTrue(onsets(170.0) > onsets(70.0) * 2)
        val a = frames(ShowSpec.Effect(e, e.defaults()), 120)
        val b = ShowPlayer(surface, ShowSpec.Effect(e, e.defaults()), 170.0).let { p -> List(120) { p.next() } }
        assertTrue(a.indices.any { !a[it].contentEquals(b[it]) })
    }

    @Test
    fun `cycle crossfades into the next item and is deterministic`() {
        val items = ShowPresets.rotation.take(3).map { it.spec() }
        val spec = ShowSpec.Cycle(items, 2)
        val a = frames(spec, 400)
        val b = frames(spec, 400)
        for (i in a.indices) assertArrayEquals(a[i], b[i])
        // Before the fade, it is exactly the first item; once the hold is over, exactly the second one's opening.
        val first = frames(items[0], 60)
        for (i in 0 until 60) assertArrayEquals(first[i], a[i])
        val second = frames(items[1], 100)
        assertArrayEquals(second[60], a[120])
        assertTrue(ShowPresets.rotation.none { it.effect?.defaultText != null })
    }

    @Test
    fun `text effects show their text and every style uses the matrix`() {
        for (effect in RingtoneEffects.all.filter { it.defaultText != null }) {
            val blank = frames(ShowSpec.Effect(effect, effect.defaults().withText(" ")), 120)
            assertTrue("${effect.id} draws without text", blank.all { r -> r.all { it == 0 } })
            val lit = frames(ShowSpec.Effect(effect, effect.defaults().withText("GLYPHIQ")), 600)
            assertTrue("${effect.id} is dark", lit.count { r -> r.any { it > 0 } } > 300)
        }
    }

    @Test
    fun `every animation moves, stays in range and inside the circle`() {
        for (spec in specs()) {
            val rows = frames(spec)
            assertTrue("$spec is dark", rows.any { r -> r.any { it > 0 } })
            assertTrue("$spec never changes", rows.distinctBy { it.toList() }.size > 1)
            for (r in rows) for (i in r.indices) {
                assertTrue(r[i] in 0..GlyphTrack.MAX_VALUE)
                if (!surface.isLed(i % surface.size, i / surface.size)) assertTrue("$spec lights a missing LED", r[i] == 0)
            }
        }
    }

    @Test
    fun `animations are deterministic`() {
        for (spec in specs().takeLast(5)) {
            val a = frames(spec, 120)
            val b = frames(spec, 120)
            for (i in a.indices) assertArrayEquals(a[i], b[i])
        }
    }

    @Test
    fun `a short word stays on one line, whole, and the introduction's drawing and clock light every phone`() {
        for (profile in DeviceProfiles.all) {
            val surface = profile.surface as MatrixSurface
            val n = surface.size
            val hi = TextScene("Hi!", TextStyle.FOUR_UP).render(surface, 100)
            val rows = (0 until n).filter { y -> (0 until n).any { hi[y * n + it] > 0 } }
            assertTrue("${profile.id}: one line, no gap", rows.isNotEmpty() && rows.last() - rows.first() == rows.size - 1)
            assertTrue("${profile.id}: in the middle", kotlin.math.abs(rows.first() + rows.last() - (n - 1)) <= 1)
            assertTrue("${profile.id}: three letters side by side", (0 until n).count { x -> rows.any { hi[it * n + x] > 0 } } >= 5)
            val heart = heartDrawing(surface)
            assertEquals(0, heart.frames.first().leds.count { it > 0 })
            assertTrue(heart.frames.zipWithNext().all { (a, b) -> a.leds.indices.all { b.leds[it] >= a.leds[it] } })
            val clock = ShowPlayer(surface, ShowSpec.Scene("clock"))
            assertTrue("${profile.id}: clock", List(30) { clock.next() }.last().any { it > 0 })
        }
    }

    @Test
    fun `four-at-a-time letter boxes fit inside the circle without overlapping`() {
        onlyOnTheLargeMatrix() // SmallTextTest checks the small letters
        val boxes = TextScene.quadrantBoxes(surface.size)
        val used = HashSet<Int>()
        for ((x0, y0) in boxes) for (y in y0 until y0 + 10) for (x in x0 until x0 + 6) {
            assertTrue("($x, $y) is outside the circle", surface.isLed(x, y))
            assertTrue("($x, $y) is in two boxes", used.add(y * surface.size + x))
        }
    }

    @Test
    fun `every font draws every style, four-up letters fit their boxes`() {
        TextRasterizers.platform = AwtTextRasterizer
        try {
            for (font in TextFont.entries) {
                for (style in TextStyle.entries) {
                    val scene = TextScene("GLYPHS 3", style, 5, font)
                    val lit = (0 until 40).map { scene.render(surface, it * 100L) }.count { f -> (0 until surface.channelCount).any { f[it] > 0 } }
                    assertTrue("$font $style is dark", lit > 20)
                }
                val w = TextRasterizers.forFont(font).render("W", font, 10, 6)
                assertTrue("$font W is ${w.width} wide", w.width <= 6 && w.height == 10)
            }
        } finally {
            TextRasterizers.platform = null
        }
    }

    /** Clearing the words to type new ones must not break the preview. */
    @Test
    fun `every text style draws no words, accents and signs`() {
        for (style in TextStyle.entries) for (font in TextFont.entries) for (text in listOf("", " ", "José O’Brien & Zoë")) {
            val s = TextScene(text, style, 5, font)
            for (t in 0L..4000L step 400) s.render(surface, t)
        }
    }
}
