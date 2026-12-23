package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.ChargingScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The battery lights' own looks: every setting does something, and none breaks a look. */
class BatteryLooksTest {
    private val surface = DeviceProfiles.PHONE_3.surface
    private val own: List<Pair<BatteryLight, Tunable>> = BatteryLight.entries.flatMap { l -> l.own.map { l to it } }

    private fun frames(look: Tunable, values: EffectValues, level: Int = 50) =
        BatteryLooks.scene(look, values, level).let { ScenePlayer.record(it, surface, it.durationMs, 33) }

    /** The other end of [p] from its default. */
    private fun other(p: EffectParam) = if (p.default - p.min > p.max - p.default) p.min else p.max

    @Test
    fun `every own look at both ends of every setting and at any level lights and ends dark`() {
        for ((light, look) in own) for (p in look.params) for (v in listOf(p.min, p.max)) for (level in listOf(5, 50, 100)) {
            val scene = BatteryLooks.scene(look, look.defaults().with(p.key, v), level)
            val frames = ScenePlayer.record(scene, surface, scene.durationMs, 33)
            val name = "${light.id} ${look.id} ${p.key}=$v at $level%"
            assertTrue("$name shows something", frames.any { it.litCount > 5 })
            assertEquals("$name ends dark", 0, scene.render(surface, scene.durationMs).litCount)
        }
    }

    @Test
    fun `every setting changes the light`() {
        for ((light, look) in own) {
            val base = frames(look, look.defaults())
            for (p in look.params) {
                assertNotEquals("${light.id} ${look.id}: ${p.key} does nothing", base, frames(look, look.defaults().with(p.key, other(p))))
            }
        }
    }

    @Test
    fun `at their defaults the charging looks draw as before they had settings`() {
        for ((i, look) in BatteryLooks.charging.withIndex()) {
            val plain = ChargingScene(64, i)
            val tuned = BatteryLooks.scene(look, look.defaults(), 64)
            assertEquals(plain.durationMs, tuned.durationMs)
            for (t in 0L..plain.durationMs step 200) assertEquals(look.id, plain.render(surface, t), tuned.render(surface, t))
        }
    }

    @Test
    fun `the own moment looks stay calm`() {
        for ((light, look) in own) if (look is MomentLook) for (level in listOf(5, 50, 100)) {
            val scene = BatteryLooks.scene(look, look.defaults(), level)
            assertCalm("${light.id} ${look.id} at $level%", ScenePlayer.record(scene, surface, scene.durationMs, 16))
        }
    }

    @Test
    fun `speed shortens or lengthens the light`() {
        val look = BatteryLooks.charging[3]
        val normal = BatteryLooks.scene(look, look.defaults(), 50).durationMs
        assertEquals(normal / 2, BatteryLooks.scene(look, look.defaults().with("speed", 2f), 50).durationMs)
    }
}
