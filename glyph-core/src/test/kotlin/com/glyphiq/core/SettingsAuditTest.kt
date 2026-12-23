package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.events.VolumeLook
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Every setting a settings card shows changes the light: for each kind of light, each effect and
 * each setting, the light played at the setting's other values (a slider's ends, every choice)
 * differs from the light at its default. A setting that only acts under another ([EffectParam.needs])
 * is tried with that one turned on, as the card shows it then.
 */
class SettingsAuditTest {
    private val surface = DeviceProfiles.PHONE_3.surface as com.glyphiq.core.device.MatrixSurface
    private val icon = IntArray(625) { i -> val x = i % 25; val y = i / 25; if (x in 5..19 && y in 5..19 && (x + y) % 3 != 0) 220 else 0 }
    private val notify = Moment(MomentKind.NOTIFICATION, "Alex", "Messages", icon)
    private val call = Moment(MomentKind.CALL, "Alex", "Kim", icon) // a calling app's call
    private val event = Moment(MomentKind.NOTIFICATION, "Torch", emblem = Centre.TORCH)

    @Before fun fonts() { TextRasterizers.platform = AwtTextRasterizer }
    @After fun noFonts() { TextRasterizers.platform = null }

    @Test fun musicEffectsSettingsAllAct() = audit(RingtoneEffects.all) { e, v ->
        val p = ShowPlayer(surface, ShowSpec.Effect(e as RingtoneEffect, v))
        val a = List(240) { p.next().contentHashCode() }
        p.leave()
        a + List(60) { p.next().contentHashCode() }
    }

    /** A moment look as a notification, a call and a phone event: some settings act for one only. */
    @Test fun momentLooksSettingsAllAct() = audit(MomentLooks.all) { l, v ->
        scene(MomentScene(l as MomentLook, v, notify)) + scene(MomentScene(l, v, call), 4000) + scene(MomentScene(l, v, event))
    }

    @Test fun libraryLooksSettingsAllAct() = audit(EffectLooks.all) { l, v -> scene(MomentScene(l as MomentLook, v, notify)) }

    @Test fun batteryLooksSettingsAllAct() =
        audit(BatteryLight.entries.flatMap { it.own }) { l, v -> scene(BatteryLooks.scene(l, v, 50)) }

    @Test fun volumeLooksSettingsAllAct() =
        audit(VolumeLooks.all) { l, v -> scene(VolumeScene(0.5f, l as VolumeLook, v), 3500) }

    private fun scene(s: GlyphScene, ms: Long = (s as? OneShotScene)?.durationMs ?: 3500): List<Int> =
        ScenePlayer.record(s, surface, ms, 33).map { it.toIntArray().contentHashCode() } + ms.toInt()

    /** The values a setting is tried at besides its default. */
    private fun others(p: EffectParam): List<Float> {
        val all = if (p.options != null || p.toggle) (0..p.max.toInt()).map { it.toFloat() } else listOf(p.min, p.max)
        return all.distinct().filter { it != p.default }
    }

    private fun audit(looks: List<Tunable>, play: (Tunable, EffectValues) -> List<Int>) {
        val dead = mutableListOf<String>()
        for (look in looks) for (p in look.params) {
            val base = parentsOn(look, p)
            val shown = play(look, base)
            for (v in others(p)) {
                val name = "${look.id}.${p.key}=${p.format(v)}"
                if (name !in SAME_ON_THE_DEMO_BEAT && play(look, base.with(p.key, v)) == shown) dead += name
            }
        }
        assertTrue("Settings that change nothing:\n" + dead.joinToString("\n"), dead.isEmpty())
    }

    private companion object {
        /** Choices that only differ with real music, not on the built-in beat these lights play. */
        val SAME_ON_THE_DEMO_BEAT = setOf(
            "strobe.follow=Bass", // its beats are its kicks
            // The beat is 120 BPM: Tempo spins at 45, the default.
            "turntable.rpm=Tempo", "cover-spin.rpm=Tempo", "fx:turntable.rpm=Tempo",
        )
    }

    /** A value of [parent] that lets [child] act: a choice's first option on (a transition's Fade), a slider's top. */
    private fun on(parent: EffectParam, child: EffectParam): Float {
        val first = if (parent.options != null || parent.toggle) 1f else parent.max
        return if (child.actsWith(first)) first else 0f
    }

    /** Defaults, with whatever [p] needs turned on. */
    private fun parentsOn(look: Tunable, p: EffectParam): EffectValues {
        var values = look.defaults()
        var need = p
        while (true) {
            val key = need.needs ?: return values
            val parent = look.params.first { it.key == key }
            if (!need.actsWith(values[key])) values = values.with(key, on(parent, need))
            need = parent
        }
    }
}
