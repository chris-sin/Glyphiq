package com.glyphiq.core.ringtone

import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.TextCrawl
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

    /** Thin letters on a small matrix need to dim more for the beat to show. Never below 15 %. */
    private fun depth(grid: Grid, v: EffectValues) = (v["beat"] * if (grid.compact) 1.2f else 0.85f).coerceAtMost(0.85f)

    private fun text(id: String, title: String, style: TextStyle) = object : RingtoneEffect(
        id, title, style.summary, listOf(FONT, SPEED, BEAT), EffectCategory.TEXT, DEFAULT_TEXT,
        sync = SyncDefaults(Follow.BEAT, fadeMs = 240f),
    ) {
        override fun draw(grid: Grid, v: EffectValues): EffectDraw {
            val surface = MatrixSurface(grid.n)
            val scene = TextScene(v.text, style, v["speed"].toInt(), TextFont.entries[v["font"].toInt()])
            val depth = depth(grid, v)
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

    /** Opening words that climb away into the distance. */
    val crawl: RingtoneEffect = object : RingtoneEffect(
        "text-crawl", "Space crawl", "Your words climb from the bottom and shrink away into the distance, like the opening of a space film",
        listOf(FONT, SPEED, pct("tilt", "Tilt", 0.5f), BEAT),
        EffectCategory.TEXT, "ONE DAY FAR OUT IN THE SKY", sync = SyncDefaults(Follow.BEAT, fadeMs = 240f),
    ) {
        override fun draw(grid: Grid, v: EffectValues): EffectDraw {
            val crawl = TextCrawl(v.text, TextFont.entries[v["font"].toInt()], grid.n, v["tilt"].toDouble())
            val pace = (1.0 + v["speed"]) * (if (grid.compact) 1.3 else 1.0) / FPS // LEDs a frame, at the foot
            val depth = depth(grid, v)
            return EffectDraw { m, out ->
                val bright = if (m.reacting) 1 - depth * (1 - m.drive) else 1f
                out.fill(0f)
                // It opens with the first line on its way in.
                crawl.draw((m.frame * pace + 2) % crawl.length) { x, y, b -> if (x in 0 until grid.n && y in 0 until grid.n) out[y * grid.n + x] = b.toFloat() * bright }
            }
        }
    }

    val all: List<RingtoneEffect> = listOf(bigScroll, scroll, crawl, oneByOne, fourUp)
}
