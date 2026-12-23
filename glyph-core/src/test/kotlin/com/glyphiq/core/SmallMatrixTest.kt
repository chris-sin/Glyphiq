package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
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
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertTrue("some are left out", offered.size < RingtoneEffects.all.size)
        assertEquals("all on the Phone (3)", RingtoneEffects.all, RingtoneEffects.on(DeviceProfiles.PHONE_3.surface))
        assertTrue(EffectLooks.on(surface).all { RingtoneEffects.fits(it.effect, surface) })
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
