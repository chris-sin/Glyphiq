package com.glyphiq.core.ringtone

import com.glyphiq.core.render.LetterRain

/**
 * Rain on the music ([LetterRain]): streams falling faster and brighter with the music, each
 * column following its own band (bass at the left) or all of them the followed signal, with a
 * push on every hit. One factory for both entries:
 * - Letter rain (Text): the user's own words, as letters.
 * - Rain (Motion): one LED per drop, following the spectrum, digits if switched to letters.
 */
object RainEffects {
    private const val SIZE_KEY = "size"

    private fun rain(
        id: String, title: String, description: String, category: EffectCategory, text: String?,
        size: LetterRain.Size, spelled: Boolean, spectrum: Boolean,
    ) = object : RingtoneEffect(
        id, title, description,
        listOf(
            EffectParam.choice(SIZE_KEY, "Drops", LetterRain.Size.entries.map { it.label }, size.ordinal),
            EffectParam.choice("order", "Letters", listOf("Mixed", "Spelled"), if (spelled) 1 else 0),
            p("density", "Streams", 0.2f, 1f, 0.65f, unit = "%"),
            p("trail", "Trail", 1f, 8f, 4f, 1f),
            p("speed", "Speed", 0.3f, 2.5f, 1f, unit = "×"),
            EffectParam.toggle("spectrum", "Columns follow their band", spectrum, ParamGroup.MUSIC),
            pct("burst", "Push on hits", 0.5f, ParamGroup.MUSIC),
        ),
        category, text,
        sync = SyncDefaults(Follow.BEAT, fadeMs = 300f),
    ) {
        override fun draw(grid: Grid, v: EffectValues): EffectDraw {
            val rain = LetterRain(
                grid.n, v.text, LetterRain.Size.entries[v[SIZE_KEY].toInt()], spelled = v["order"] >= 0.5f,
                density = v["density"].toDouble(), trail = v["trail"].toInt(),
            )
            val fall = DoubleArray(rain.columns)
            val level = DoubleArray(rain.columns)
            // A small matrix has half the rows: it falls at half the pace, so its letters can be read.
            val scale = if (grid.compact) grid.n / 25.0 else 1.0
            val speed = v["speed"] * ROWS_PER_S / FPS
            val spectrumColumns = v.flag("spectrum")
            val burst = v["burst"]
            // A text effect stays dark without text, as the other text effects do.
            if (text != null && v.text.isBlank()) return EffectDraw { _, _ -> }
            return EffectDraw { m, out ->
                for (c in 0 until rain.columns) {
                    val d = (if (spectrumColumns) bandAt(m.bands, rain.position(c)) else m.drive.toDouble()).coerceIn(0.0, 1.0)
                    fall[c] += (speed * (0.3 + 1.2 * d) + burst * m.pulse * 0.8) * scale
                    level[c] = if (!m.reacting) 1.0 else if (grid.compact) 0.4 + 0.15 * d + 0.45 * m.pulse else 0.2 + 0.35 * d + 0.45 * m.pulse
                }
                rain.draw(out, { fall[it] }, { level[it] })
            }
        }
    }

    /** Rows a second at speed 1 with the music at its middle. */
    private const val ROWS_PER_S = 14.0

    val letterRain = rain(
        "letter-rain", "Letter rain", "Your words fall in streams, faster and brighter with the music",
        EffectCategory.TEXT, TextEffects.DEFAULT_TEXT, LetterRain.Size.LETTERS, spelled = false, spectrum = false,
    )

    val rain = rain(
        "rain", "Rain", "Drops stream down every column, each following its own part of the music",
        EffectCategory.MOTION, null, LetterRain.Size.DOTS, spelled = false, spectrum = true,
    )

    val all: List<RingtoneEffect> = listOf(letterRain, rain)
}
