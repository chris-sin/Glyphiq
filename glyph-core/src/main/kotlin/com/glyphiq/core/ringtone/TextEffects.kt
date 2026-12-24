package com.glyphiq.core.ringtone

import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.scenes.TextScene
import com.glyphiq.core.scenes.TextStyle

/**
 * The Text section: the user's own text in each [TextStyle], as effects, so it works everywhere
 * effects do (ringtones, the live visualizer, animations), in a [TextFont] of the user's choice.
 *
 * The letters pulse with the music: "Pulse depth" sets how far they dim between hits of what
 * they follow (the beat by default), never below 15 %. With "React to music" off they stay steady.
 */
object TextEffects {
    const val DEFAULT_TEXT = "GLYPHIQ"

    private val SPEED = EffectParam("speed", "Speed", 1f, 10f, 5f, 1f)
    private val BEAT = pct("beat", "Pulse depth", 0.35f, ParamGroup.MUSIC)
    val FONT = EffectParam.choice("font", "Font", TextFont.entries.map { it.label }, TextFont.SANS.ordinal)

    private fun text(id: String, title: String, style: TextStyle) = object : RingtoneEffect(
        id, title, style.summary, listOf(FONT, SPEED, BEAT), EffectCategory.TEXT, DEFAULT_TEXT,
        sync = SyncDefaults(Follow.BEAT, fadeMs = 240f),
    ) {
        override fun draw(grid: Grid, v: EffectValues): EffectDraw {
            val surface = MatrixSurface(grid.n)
            val scene = TextScene(v.text, style, v["speed"].toInt(), TextFont.entries[v["font"].toInt()])
            // Thin letters on a small matrix need to dim more for the beat to show. Never below 15 %.
            val depth = (v["beat"] * if (grid.compact) 1.2f else 0.85f).coerceAtMost(0.85f)
            return EffectDraw { m, out ->
                val bright = if (m.reacting) 1 - depth * (1 - m.drive) else 1f
                val f = scene.render(surface, m.frame * 1000L / FPS)
                for (i in out.indices) out[i] = f[i] / DeviceProfile.MAX_BRIGHTNESS.toFloat() * bright
            }
        }
    }

    val scroll = text("text-scroll", "Scrolling text", TextStyle.SCROLL)
    val bigScroll = text("text-big-scroll", "Big scrolling text", TextStyle.BIG_SCROLL)
    val oneByOne = text("text-letters", "Letter by letter", TextStyle.ONE_BY_ONE)
    val fourUp = text("text-four", "Four at a time", TextStyle.FOUR_UP)

    val all: List<RingtoneEffect> = listOf(bigScroll, scroll, oneByOne, fourUp)
}
