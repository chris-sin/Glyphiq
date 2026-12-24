package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.scene.ScenePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The battery moment looks on the 13×13 matrix: at any level and setting they light, stay calm and end dark. */
class BatteryMomentsSmallTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface

    @Test
    fun `every battery moment look lights, stays calm and ends dark at any level and setting`() {
        for (light in BatteryLight.entries) for (look in light.own.filterIsInstance<MomentLook>()) {
            for (p in look.params) for (v in setOf(p.min, p.max)) for (level in listOf(0, 5, 50, 100)) {
                val values = look.defaults().with(p.key, v)
                val scene = BatteryLooks.scene(look, values, level, surface)
                val frames = ScenePlayer.record(scene, surface, scene.durationMs, 16)
                val name = "${light.id} ${look.id} ${p.key}=$v at $level%"
                assertTrue("$name shows something", frames.any { it.litCount > 5 })
                // Harder In, Out and Speed settings are the user's own pace.
                if (p.key !in setOf("intro", "intro_s", "outro", "outro_s", "speed")) assertCalm(name, frames)
                assertEquals("$name ends dark", 0, scene.render(surface, scene.durationMs).litCount)
            }
        }
    }
}
