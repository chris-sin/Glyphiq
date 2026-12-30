package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.mid
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.Festive.lv

/** The stickman's settings and energy. */
internal object DanceKit {
    /** A light's Moves setting: all of them in turn, or one. */
    fun movesSetting(moves: List<Move>) = choice("moves", "Moves", listOf("All in turn") + moves.map { it.label })
    fun picked(v: EffectValues, moves: List<Move>) = v.int("moves").let { if (it == 0) moves else listOf(moves[it - 1]) }

    /** How big the moves are now: the setting, and the music's energy, which comes and goes slowly. */
    class Vigour(private val v: EffectValues) {
        private var energy = 0.6
        fun of(m: MusicPulse): Double { energy += (m.energy - energy) * 0.03; return (v["size"] * (0.65 + 0.5 * energy)).coerceIn(0.0, 1.0) }
    }

    /** On a small matrix, where a pose can't grow, big moves stamp: a spark on each side of the feet as they land. */
    fun MatrixCanvas.stamp(v: EffectValues, m: MusicPulse) {
        val hard = ((v["size"] - 0.85) / 0.15).coerceIn(0.0, 1.0)
        if (m.phase < 0.4f && hard > 0) for (side in listOf(-1, 1)) light(mid + side * 5, 10, lv(hard * m.pulse))
    }
}
