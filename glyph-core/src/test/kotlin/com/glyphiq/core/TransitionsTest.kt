package com.glyphiq.core

import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.During
import com.glyphiq.core.render.Transition
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** In and out: every transition, both ways, on every kind of light. */
class TransitionsTest(phone: String) : OnEveryPhone(phone) {
    private val icon = IntArray(625) { i -> val x = i % 25; val y = i / 25; if (x in 5..19 && y in 5..19) 220 else 0 }

    /** [look]'s defaults with In and Out set to [t] at its shortest. */
    private fun set(look: Tunable, t: Transition, inToo: Boolean = true, outToo: Boolean = true): EffectValues {
        var v = look.defaults()
        if (inToo) v = v.with(Transitions.IN, t.ordinal.toFloat()).with(Transitions.IN_TIME, 0f)
        if (outToo) v = v.with(Transitions.OUT, t.ordinal.toFloat()).with(Transitions.OUT_TIME, 0f)
        return v
    }

    @Test
    fun `a full frame passes through, an empty one stays dark`() {
        val full = IntArray(surface.channelCount) { if (surface.isLed(it)) 200 else 0 }
        for (t in Transition.entries) for (entering in listOf(true, false)) {
            val shown = full.copyOf().also { Transitions.frame(it, surface, 255, t, 1.0, entering) }
            assertArrayEquals("$t shown whole", full, shown)
            val gone = full.copyOf().also { Transitions.frame(it, surface, 255, t, 0.0, entering) }
            assertEquals("$t gone", 0, gone.sum())
        }
    }

    @Test
    fun `every transition on a moment light stays calm and ends dark`() {
        val bad = mutableListOf<String>()
        for (look in listOf(MomentLooks.iris, MomentLooks.glow, MomentLooks.card)) for (t in Transition.entries) for (kind in MomentKind.entries) {
            val s = MomentScene(look, set(look, t), Moment(kind, "Alexandra", "Messages", icon), surface)
            val name = "${look.id} $t $kind"
            val frames = ScenePlayer.record(s, surface, if (kind == MomentKind.CALL) 4000 else s.durationMs, 16, listOf(GlyphEvent.End(3000)))
            assertTrue("$name shows something", frames.any { it.litCount > share(5) })
            assertEquals("$name ends dark", 0, s.render(surface, s.durationMs).litCount)
            runCatching { assertCalm(name, frames) }.onFailure { bad += it.message!! }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun `every transition on battery and volume lights plays and ends dark`() {
        for (t in Transition.entries) {
            for (look in BatteryLooks.charging + BatteryLooks.low + BatteryLooks.charged) {
                val s = BatteryLooks.scene(look, set(look, t), 60, surface)
                val frames = ScenePlayer.record(s, surface, s.durationMs, 16)
                assertTrue("${look.id} $t shows something", frames.any { it.litCount > share(5) })
                assertEquals("${look.id} $t ends dark", 0, s.render(surface, s.durationMs).litCount)
                assertFlashLimit("${look.id} $t", frames)
            }
            val v = VolumeLooks.ring
            val s = VolumeScene(0.6f, v, set(v, t))
            val frames = ScenePlayer.record(s, surface, s.durationMs, 16)
            assertTrue("volume $t shows something", frames.any { it.litCount > share(5) })
            assertEquals("volume $t ends dark", 0, s.render(surface, s.durationMs).litCount)
            assertCalm("volume $t", frames)
        }
    }

    @Test
    fun `a ringtone's lights come in at the start and go out at the end`() {
        val effect = RingtoneEffects.all.first()
        val rows = List(300) { IntArray(surface.channelCount) { i -> if (surface.isLed(i)) 3000 else 0 } }
        for (t in Transition.entries - Transition.NONE) {
            val copy = rows.map { it.copyOf() }
            with(Transitions) { Transitions.Spec(set(effect, t)).track(copy, surface) }
            assertEquals("$t starts dark", 0, copy.first().sum())
            assertEquals("$t ends dark", 0, copy.last().sum())
            assertArrayEquals("$t leaves the middle alone", rows[150], copy[150])
            assertTrue(copy.all { r -> r.all { it in 0..GlyphTrack.MAX_VALUE } })
        }
        // By default a ringtone starts and ends as it is.
        val plain = rows.map { it.copyOf() }
        with(Transitions) { Transitions.Spec(effect.defaults()).track(plain, surface) }
        assertArrayEquals(rows.first(), plain.first())
    }

    @Test
    fun `transitions are never quicker than their shortest time`() {
        for (t in Transition.entries) {
            val spec = Transitions.Spec(set(MomentLooks.iris, t))
            assertEquals(Transitions.minMs(t), spec.inMs)
            assertEquals(Transitions.minMs(t), spec.outMs)
        }
    }

    private fun during(look: Tunable, d: During) = look.defaults().with(Transitions.DURING, d.ordinal.toFloat()).with(Transitions.DURING_TIME, 0f)

    @Test
    fun `everything a light can do during its run shows, comes back to the picture and never flashes`() {
        val full = IntArray(surface.channelCount) { if (surface.isLed(it)) 220 else 0 }
        for (d in During.entries - During.NONE) {
            val frames = (0..180).map { f -> full.copyOf().also { Transitions.during(it, surface, 255, d, f / 48.0) } } // the quickest: 0.8 s a turn
            assertArrayEquals("$d starts with the picture as it is", full, frames.first())
            assertTrue("$d shows", frames.any { !it.contentEquals(full) })
            val means = frames.map { it.sum() / (surface.leds.size * 255.0) }
            for (i in 3 until means.size) assertTrue("$d flashes at frame $i", means[i] - means[i - 3] <= 0.2)
            assertTrue(frames.all { f -> f.all { it in 0..255 } })
        }
    }

    @Test
    fun `moment, battery and volume lights take a during and still end dark`() {
        for (d in During.entries) {
            val m = MomentScene(MomentLooks.iris, during(MomentLooks.iris, d), Moment(MomentKind.CALL, "Alexandra", "Messages", icon), surface)
            assertCalm("iris $d", ScenePlayer.record(m, surface, 4000, 16, listOf(GlyphEvent.End(3000))))
            assertEquals("iris $d ends dark", 0, m.render(surface, m.durationMs).litCount)
            val look = BatteryLooks.charging.first()
            val b = BatteryLooks.scene(look, during(look, d), 60, surface)
            assertCalm("battery $d", ScenePlayer.record(b, surface, b.durationMs, 16))
            assertEquals("battery $d ends dark", 0, b.render(surface, b.durationMs).litCount)
            val v = VolumeLooks.ring
            val s = VolumeScene(0.6f, v, during(v, d))
            assertCalm("volume $d", ScenePlayer.record(s, surface, s.durationMs, 16))
            assertEquals("volume $d ends dark", 0, s.render(surface, s.durationMs).litCount)
        }
    }

    @Test
    fun `a ringtone's lights keep up their during from start to end`() {
        val effect = RingtoneEffects.all.first()
        val rows = List(300) { IntArray(surface.channelCount) { i -> if (surface.isLed(i)) 3000 else 0 } }
        val copy = rows.map { it.copyOf() }
        with(Transitions) { Transitions.Spec(during(effect, During.BLINK)).track(copy, surface) }
        for (turn in 0 until 6) {
            assertEquals("dark in the middle of blink $turn", 0, copy[24 + turn * 48].sum())
            assertArrayEquals("back after blink $turn", rows[0], copy[(turn + 1) * 48])
        }
    }
}
