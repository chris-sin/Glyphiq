package com.glyphiq.core.events

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.MatrixScene
import com.glyphiq.core.scene.OneShotScene

/**
 * The volume on the back, drawn by [look] (with its settings [values]). Each [GlyphEvent.Level]
 * moves it (gliding there); it holds [HOLD_MS] after the last one, then fades out.
 */
class VolumeScene(
    level: Float,
    private val look: VolumeLook = VolumeLooks.ring,
    private val values: EffectValues = look.defaults(),
) : MatrixScene(), OneShotScene {
    override val id = "volume"
    override val title = "Volume"
    override val frameIntervalMs = 33L

    private val levels = mutableListOf(0L to level)

    override val durationMs: Long get() = levels.last().first + HOLD_MS + FADE_OUT_MS

    override fun onEvent(event: GlyphEvent) {
        if (event is GlyphEvent.Level) levels += event.timeMs.coerceAtLeast(levels.last().first) to event.level.coerceIn(0f, 1f)
    }

    override fun reset() {
        levels.subList(1, levels.size).clear()
    }

    /** The level shown at [t]: the last one set, glided to from the one before. */
    private fun levelAt(t: Long): Double {
        val i = levels.indexOfLast { it.first <= t }.coerceAtLeast(0)
        val (at, to) = levels[i]
        val from = levels.getOrNull(i - 1)?.second ?: to
        return from + (to - from) * ((t - at) / GLIDE_MS.toDouble()).coerceIn(0.0, 1.0)
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        look.draw(canvas, levelAt(timeMs), timeMs, values)
        val end = levels.last().first + HOLD_MS
        canvas.scale(minOf(timeMs / FADE_IN_MS.toDouble(), 1 - (timeMs - end).toDouble() / FADE_OUT_MS).coerceIn(0.0, 1.0))
    }

    companion object {
        const val HOLD_MS = 2_000L
        private const val FADE_IN_MS = 150L
        private const val FADE_OUT_MS = 400L
        private const val GLIDE_MS = 60L
    }
}
