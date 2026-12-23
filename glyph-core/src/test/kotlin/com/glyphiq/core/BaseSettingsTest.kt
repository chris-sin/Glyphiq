package com.glyphiq.core

import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The settings every effect shares: one scale for Contrast, saved values carried over, kept per light by meaning. */
class BaseSettingsTest {
    private val contrast = BaseSettings.CONTRAST.key

    @Test
    fun `contrast's curve round-trips the old music scale, and 50 percent draws as is`() {
        for (gamma in listOf(0.5f, 0.8f, 1f, 1.2f, 2.2f, 3.5f)) assertEquals(gamma, BaseSettings.curve(BaseSettings.levelOfCurve(gamma)), 1e-4f)
        assertEquals(1f, BaseSettings.curve(BaseSettings.AS_DRAWN), 0f)
        assertEquals(0.0, BaseSettings.crispness(BaseSettings.AS_DRAWN), 0.0)
        assertEquals(1.0, BaseSettings.crispness(1f), 0.0)
    }

    @Test
    fun `music effects start where they were tuned`() {
        for (e in RingtoneEffects.all) {
            val p = e.params.first { it.key == contrast }
            // Each effect's default level stands for the curve it was tuned with: as before, so its look is unchanged.
            assertEquals(e.id, BaseSettings.curve(p.default), BaseSettings.curve(BaseSettings.levelOfCurve(BaseSettings.curve(p.default))), 1e-4f)
        }
    }

    @Test
    fun `settings saved in the old form are carried over`() {
        val spiral = RingtoneEffects.byId("spiral")!!
        val music = EffectValues.decoded(spiral, "intensity=0.6;contrast=2.2")
        assertEquals(0.6f, music["brightness"], 1e-4f)
        assertEquals(2.2f, BaseSettings.curve(music[contrast]), 1e-3f)

        val iris = MomentLooks.iris
        assertEquals(BaseSettings.AS_DRAWN, EffectValues.decoded(iris, "contrast=0.0")[contrast], 1e-4f)
        assertEquals(1f, EffectValues.decoded(iris, "contrast=1.0")[contrast], 1e-4f)
        assertEquals(0.75f, EffectValues.decoded(VolumeLooks.ring, "contrast=0.5")[contrast], 1e-4f)

        // A library effect as a moment light reads its settings as the music effect does.
        val fx = EffectLooks.all.first { it.effect.id == "spiral" }
        assertEquals(2.2f, BaseSettings.curve(EffectValues.decoded(fx, "contrast=2.2")[contrast]), 1e-3f)

        // Today's keys win over old ones.
        assertEquals(0.3f, EffectValues.decoded(spiral, "intensity=0.6;brightness=0.3")["brightness"], 1e-4f)
    }

    @Test
    fun `per-light settings are matched by meaning`() {
        val iris = MomentLooks.iris
        val kept = BaseSettings.perLight(iris, iris.defaults().with("brightness", 0.4f).with("speed", 1.5f).with("intro", 4f))
        assertEquals(0.4f, kept["brightness"])
        assertEquals(1.5f, kept["speed"])

        // A library effect's Speed is its "pace"; a text effect's own speed (1..10) is something else.
        val pulse = EffectLooks.all.first { it.effect.id == "pulse" }
        assertEquals(1.5f, BaseSettings.withPerLight(pulse, pulse.defaults(), kept)["pace"])
        val text = EffectLooks.all.first { it.effect.id == "text-scroll" }
        assertNull(BaseSettings.perLightParam(text, "speed"))
        assertEquals(text.defaults()["speed"], BaseSettings.withPerLight(text, text.defaults(), kept)["speed"])
        assertEquals(4f, BaseSettings.withPerLight(text, text.defaults(), kept)["intro"])
        assertEquals(0.4f, BaseSettings.withPerLight(text, text.defaults(), kept)["brightness"])
    }

    @Test
    fun `a light keeps only what the user changed, and forgets a setting set back to default`() {
        val iris = MomentLooks.iris
        val start = iris.defaults()
        var kept = BaseSettings.kept(iris, start.with("brightness", 0.5f).with("size", 1.6f), emptyMap())
        assertEquals(mapOf("brightness" to 0.5f), kept)
        val dim = start.with("brightness", 0.5f)
        kept = BaseSettings.kept(iris, dim.with("intro", 4f), kept)
        assertEquals(mapOf("brightness" to 0.5f, "intro" to 4f), kept)
        kept = BaseSettings.kept(iris, dim.with("brightness", 1f).with("intro", 4f), kept)
        assertEquals(mapOf("intro" to 4f), kept)
        assertEquals(kept, BaseSettings.decodeKept(BaseSettings.encodeKept(kept)))
        assertEquals(emptyMap<String, Float>(), BaseSettings.decodeKept("size=2;junk;brightness=x"))
        // What the effect saves for itself leaves the light's part at defaults.
        assertEquals(1f, BaseSettings.ownPart(iris, dim.with("size", 1.6f))["brightness"])
        assertEquals(1.5f, BaseSettings.ownPart(iris, dim.with("size", 1.5f))["size"])
    }
}
