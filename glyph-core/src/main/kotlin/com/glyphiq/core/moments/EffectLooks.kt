package com.glyphiq.core.moments

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectCategory
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects

/**
 * A music effect as a moment light, so every light (calls, notifications, phone events, battery)
 * can use the whole library below its own looks. It dances to [DemoGroove] (no music needed): its
 * own Shape and Look settings stay, Music sync is left out, and a text effect shows the name.
 * Its id is the effect's with [PREFIX], so it never clashes with a moment look's.
 */
class EffectLook(val effect: RingtoneEffect) : MomentLook(
    PREFIX + effect.id, effect.title, effect.description, MomentSection.LIBRARY, emptyList(),
    hasCentre = false,
    custom = effect.params.filter { it.group != ParamGroup.MUSIC && it.group != ParamGroup.TRANSITION }
        // A setting that needs a music setting (left out here) goes too: the built-in beat may never set it off.
        .filter { p -> p.needs == null || effect.params.none { it.key == p.needs && it.group == ParamGroup.MUSIC } } +
        (if (effect.params.any { it.key == SPEED.key }) emptyList() else listOf(PACE)) + PLAYS + TRANSITIONS,
) {
    override fun fits(surface: GlyphSurface): Boolean = effect.fits(surface)

    override val section: String get() = effect.section

    override fun passMs(m: MomentFrame) = PASS_MS

    override fun speed(values: EffectValues) = values.getOrNull(PACE.key)?.toDouble() ?: 1.0

    /** The effect already applied its own brightness and contrast: only the fade is left. */
    override val drawnAtDesignSize get() = false

    override fun finishFrame(canvas: MatrixCanvas, values: EffectValues) = 1.0

    /** Its settings are the music effect's, saved in the music effect's old form. */
    override fun migrate(stored: Map<String, Float>) = effect.migrate(stored)

    override fun draw(canvas: MatrixCanvas, t: Long, m: MomentFrame) {
        val frame = WARM_UP + t * 60 / 1000
        val run = (m.state as? Run)?.takeIf { it.frame <= frame } ?: Run(LiveLights(canvas.surface, effect, effectValues(m))).also { m.state = it }
        while (run.frame < frame) run.row = run.lights.next(DemoGroove.at(run.frame++))
        val row = run.row ?: return
        val size = canvas.size
        for (i in row.indices) canvas.set(i % size, i / size, (row[i] * 255 + 2047) / 4095)
    }

    /** The effect's own values (as set here), showing the moment's name if it shows text. */
    private fun effectValues(m: MomentFrame): EffectValues {
        val own = params.filter { p -> effect.params.any { it.key == p.key } }.associate { it.key to m.values[it.key] }
        val name = listOf(m.moment.first, m.moment.second).filter { it.isNotBlank() }.joinToString(" ")
        return EffectValues(effect, own, name.ifBlank { null })
    }

    /** One scene's player: rebuilt when time goes back, so a frame depends only on its time. */
    private class Run(val lights: LiveLights) {
        var frame = 0L
        var row: IntArray? = null
    }

    companion object {
        const val PREFIX = "fx:"

        /** One play: about three seconds, as a notification should be. */
        private const val PASS_MS = 3_000L

        /** Frames played before the first one shown, so the effect is already moving when it appears. */
        private const val WARM_UP = 60L

        /** Speed, for effects without their own: how fast the built-in beat and the effect run. */
        val PACE = EffectParam("pace", "Speed", 0.5f, 2f, 1f, group = ParamGroup.TIMING, unit = "×")
    }
}

/** Every music effect as a moment light, in the picker's order (Album art is left out: there is no picture). */
object EffectLooks {
    val all: List<EffectLook> by lazy { RingtoneEffects.all.filter { it.category != EffectCategory.COVER }.map(::EffectLook) }

    fun byId(id: String): EffectLook? = if (id.startsWith(EffectLook.PREFIX)) all.firstOrNull { it.id == id } else null

    /** The library as offered on [surface] ([RingtoneEffects.on]). */
    fun on(surface: GlyphSurface): List<EffectLook> = all.filter { it.fits(surface) }
}
