package com.glyphiq.core.events

import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.Reading
import com.glyphiq.core.progress.Sign
import com.glyphiq.core.progress.SignReader
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.GlyphEvent

/** Progress indicators on samples: for the settings' preview, and for the introduction a timer, a download and the next turn, about 7 s each. */
object ProgressDemo {
    /** What a preview plays: the thing the setting changed last is about. */
    enum class Sample { TIMER, DOWNLOAD, TURN }

    /** [look] as set, on a [sample] with a sample app's [icon]: about 3 s under way, or only its last second with [atEnd], then its end. */
    fun sample(sample: Sample, look: VolumeLook, values: EffectValues, icon: IntArray?, atEnd: Boolean = false): VolumeScene {
        val steps = if (atEnd) 5 else 16
        fun at(i: Int): GlyphEvent.Level {
            val level = 1f - (steps - i) * 0.05f
            return when (sample) {
                Sample.TIMER -> GlyphEvent.Level(i * 200L, level, Reading.Left((steps - i) * 1_000L, ticking = false, exact = true))
                Sample.DOWNLOAD -> GlyphEvent.Level(i * 200L, level)
                Sample.TURN -> GlyphEvent.Level(i * 200L, level, distance = Distance("${(steps - i) * 10}", "M"))
            }
        }
        return VolumeScene(at(0).level, look, values, lasting = true, icon = if (sample == Sample.TURN) SignReader.icon(Sign.LEFT) else icon).apply {
            for (i in 0..steps) onEvent(at(i))
            onEvent(GlyphEvent.End(steps * 200L + 300, done = true))
        }
    }

    /** The sample that shows what changed between two settings of a look, or null if any does; and whether that is its end. */
    fun showing(from: EffectValues, to: EffectValues): Pair<Sample, Boolean>? {
        val before = from.toMap()
        return when (to.toMap().entries.firstOrNull { before[it.key] != it.value }?.key) {
            EndLight.TIME.key -> Sample.TIMER to true
            EndLight.DONE.key -> Sample.DOWNLOAD to true
            VolumeLook.TIME.key, VolumeLook.TIMERS.key -> Sample.TIMER to false
            VolumeLook.PERCENT.key -> Sample.DOWNLOAD to false
            VolumeLook.TURN.key -> Sample.TURN to false
            else -> null
        }
    }

    internal fun timer() = scene(
        "progress-timer", 0.7f,
        (0..3).map { s -> GlyphEvent.Level(s * 1_000L, 0.7f + s * 0.1f, Reading.Left(3_000L - s * 1_000, ticking = true)) } + GlyphEvent.End(3_000, done = true),
    )

    internal fun download() = scene(
        "progress-download", 0.4f,
        (0..10).map { GlyphEvent.Level(it * 280L, 0.4f + it * 0.06f) } + GlyphEvent.End(3_000, done = true),
    )

    internal fun turn() = scene(
        "progress-turn", 0.55f,
        (0..6).map { GlyphEvent.Level(it * 800L, 0.55f + it * 0.01f, distance = Distance("${180 - it * 10}", "M")) },
    )

    private fun scene(id: String, level: Float, script: List<GlyphEvent>) =
        VolumeScene(level, ProgressLooks.digital, lasting = true, icon = SignReader.icon(Sign.LEFT), id = id, script = script)
}
