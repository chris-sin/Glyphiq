package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.DashScene
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The Phone (4a) Pro's 13×13 matrix: every light still lights, reads and ends there. */
class SmallMatrixTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface

    @Test
    fun `the phone 4a pro matrix is compact and the phone 3 is not`() {
        assertTrue(surface.compact)
        assertFalse((DeviceProfiles.PHONE_3.surface as MatrixSurface).compact)
    }

    @Test
    fun `every moment look plays as a notification and ends dark`() {
        val looks = MomentLooks.all + PhoneEvent.entries.flatMap { it.own }
        for (look in looks) for (kind in listOf(MomentKind.NOTIFICATION, MomentKind.CALL)) {
            val s = MomentScene(look, look.defaults(), Moment(kind, "Alexandra", "Lopez"), surface)
            val end = if (kind == MomentKind.CALL) listOf(GlyphEvent.End(4000)) else emptyList()
            val frames = ScenePlayer.record(s, surface, s.durationMs.coerceAtMost(6000), 16, end)
            val name = "${look.id} as $kind"
            assertTrue("$name shows something", frames.any { it.litCount >= 3 })
            assertEquals("$name ends dark", 0, s.render(surface, s.durationMs).litCount)
            assertCalm(name, frames)
        }
    }

    @Test
    fun `wordless looks stay calm at every setting's ends`() {
        val flashes = ArrayList<String>()
        for (look in MomentLooks.all.filterNot { it.named }) for (p in look.params) for (x in listOf(p.min, p.max)) for (kind in MomentKind.entries) {
            val s = MomentScene(look, look.defaults().with(p.key, x), Moment(kind, "Alexandra", "Lopez"), surface)
            val end = if (kind == MomentKind.CALL) listOf(GlyphEvent.End(3000)) else emptyList()
            runCatching { assertCalm("${look.id} ${p.key}=$x as $kind", ScenePlayer.record(s, surface, s.durationMs.coerceAtMost(4500), 16, end)) }.onFailure { flashes += it.message!! }
        }
        assertTrue(flashes.joinToString("\n"), flashes.isEmpty())
    }

    /** Whether every LED [steps] in from the edge is lit, or every one dark. */
    private fun ring(f: com.glyphiq.core.render.GlyphFrame, steps: Int, lit: Boolean) =
        surface.depth.indices.filter { surface.depth[it] == steps }.all { (f[it] > 0) == lit }

    @Test
    fun `a halo is the whole edge with a dark ring inside it, whatever the centrepiece does`() {
        for (id in listOf("iris", "breathe")) for (centre in Centre.entries.filter { it != Centre.AUTO && it != Centre.ICON && it != Centre.NONE }) {
            val look = MomentLooks.byId(id)!!
            val s = MomentScene(look, look.defaults(), Moment(MomentKind.NOTIFICATION, "", emblem = centre), surface)
            for (t in 1300L..2300L step 20) {
                val f = s.render(surface, t)
                assertTrue("$id $centre at $t: the edge is whole", ring(f, 0, true))
                assertTrue("$id $centre at $t: nothing touches it", ring(f, 1, false))
            }
        }
    }

    @Test
    fun `the rose window's edge is whole all the time, at every setting`() {
        val rose = RingtoneEffects.all.single { it.id == "kaleidoscope" }
        for (rings in listOf(2f, 3f, 4f)) for (symmetry in listOf(3f, 8f)) {
            val player = ShowPlayer(surface, ShowSpec.Effect(rose, rose.defaults().with("rings", rings).with("symmetry", symmetry)))
            val frames = List(240) { com.glyphiq.core.ringtone.GlyphTrack.preview(surface, player.next()) }
            frames.drop(60).forEachIndexed { i, f -> assertTrue("$rings rings, $symmetry petals, frame $i", ring(f, 0, true)) }
        }
    }

    @Test
    fun `the full moon is solid and the ground unbroken`() {
        val look = BatteryLooks.byId(BatteryLight.CHARGED, "full-moon")!!
        val moon = BatteryLooks.scene(look, look.defaults(), 100, surface).render(surface, 1700)
        for (y in -4..4) for (x in -4..4) if (hypot(x.toDouble(), y.toDouble()) <= 4.5) assertTrue("moon at $x, $y", moon[(6 + y) * 13 + 6 + x] > 200)
        val run = DashScene(autoplay = true)
        for (t in 0L..4000L step 40) run.render(surface, t).let { f -> for (x in 2..10) assertTrue("ground at $x, $t ms", f[10 * 13 + x] > 0) }
    }

    @Test
    fun `every volume look shows the level`() {
        for (look in VolumeLooks.all) {
            val s = VolumeScene(0.6f, look)
            val frames = ScenePlayer.record(s, surface, 1000, 16)
            assertTrue("${look.id} shows something", frames.any { it.litCount >= 3 })
        }
    }

    @Test
    fun `the effects offered on a small matrix all light it, within the flash limit`() {
        val offered = RingtoneEffects.on(surface)
        assertEquals("only a second Night city is left out", listOf("night-city-2"), (RingtoneEffects.all - offered.toSet()).map { it.id })
        for (effect in offered) {
            val player = ShowPlayer(surface, ShowSpec.Effect(effect, effect.defaults()))
            val frames = List(240) { com.glyphiq.core.ringtone.GlyphTrack.preview(surface, player.next()) }
            assertTrue("${effect.id} lights the matrix", frames.drop(60).any { it.litCount >= 3 })
            assertFlashLimit(effect.id, frames.drop(60))
        }
    }

    @Test
    fun `drawings in design units keep their proportions`() {
        val c = MatrixCanvas(surface)
        c.drawnAtDesignSize { it.disc(6.0, 255) }
        // A disc of radius 6 on 25 LEDs is one of about 3 on 13: some 30 LEDs.
        val lit = c.toFrame().litCount
        assertTrue("disc keeps its share of the matrix ($lit)", lit in 20..45)
    }

    @Test
    fun `text drawn in design units is set again sharp`() {
        val c = MatrixCanvas(surface)
        c.drawnAtDesignSize { BigDigits.draw(it, "60", 9) }
        val expected = MatrixCanvas(surface).apply { textCentered("60", 4) }.toFrame().litCount
        assertEquals("the digits as sharp 3x5 letters", expected, c.toFrame().litCount)
        assertEquals("one brightness", setOf(255), c.toFrame().toIntArray().filter { it > 0 }.toSet())
        assertTrue(PixelFont.width("60") <= surface.size)
    }
}
