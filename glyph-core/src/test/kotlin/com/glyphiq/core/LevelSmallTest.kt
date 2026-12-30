package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLook
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The volume and battery lights on a small matrix: every step shows, and none flashes. */
class LevelSmallTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface

    @Test
    fun `every one of 15 volume steps changes every look`() {
        for (look in VolumeLooks.all) {
            val steps = (0..15).map { VolumeScene(it / 15f, look).render(surface, 1000) }
            for (i in 1..15) assertNotEquals("${look.id}: step $i looks like the one before", steps[i - 1], steps[i])
        }
    }

    @Test
    fun `volume looks are fully lit or dark at full contrast`() {
        for (look in VolumeLooks.all) for (i in 1..15) {
            val lit = VolumeScene(i / 15f, look).render(surface, 1000).toIntArray().filter { it > 0 }.toSet()
            // The record's grooves are a shade on purpose (MatrixCanvas.second); its level, the edge, is fully lit.
            assertEquals("${look.id} at step $i", setOf(255), if (look.id == "vinyl") lit.filter { it > 180 }.toSet() else lit)
        }
    }

    @Test
    fun `battery lights stay calm and end dark at any level and setting`() {
        for (light in BatteryLight.entries) for (look in light.own.filterIsInstance<BatteryLook>()) for (level in listOf(1, 50, 100)) {
            for (p in look.params) for (v in setOf(p.min, p.max)) {
                val s = BatteryLooks.scene(look, look.defaults().with(p.key, v), level, surface)
                val frames = ScenePlayer.record(s, surface, s.durationMs, 16)
                val name = "${light.id} ${look.id} ${p.key}=$v at $level%"
                assertTrue("$name shows something", frames.any { it.litCount > 2 })
                assertCalm(name, frames)
                assertEquals("$name ends dark", 0, s.render(surface, s.durationMs).litCount)
            }
        }
    }
}
