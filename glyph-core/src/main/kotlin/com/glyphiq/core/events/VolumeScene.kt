package com.glyphiq.core.events

import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.progress.SignReader
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.render.transition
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
    /** Stays until [GlyphEvent.End] (progress), instead of [HOLD_MS] after the last change. */
    private val lasting: Boolean = false,
    /** The app's icon (progress), a square of brightness 0..255. */
    private val icon: IntArray? = null,
    /** Takes over from the same light with another icon (the next turn): it is there at once, without its way in. */
    private val entered: Boolean = false,
    override val id: String = "volume",
    /** Events it plays by itself, from every start (a sample). */
    private val script: List<GlyphEvent> = emptyList(),
) : MatrixScene(), OneShotScene {
    override val title = if (lasting) "Progress" else "Volume"
    override val frameIntervalMs get() = if (lasting && !look.moves && !done) 100L else 33L

    private val levels = mutableListOf(GlyphEvent.Level(0, level))

    private val ends = Transitions.Spec(values, MomentLook.TRANSITIONS)

    private var endAt = NEVER_ENDS
    private var done = false

    /** What got to its end: a countdown, directions, or anything else. */
    private val ended get() = levels[indexAt(endAt)].let { if (it.left?.exact == true) Ended.TIME else if (levels.any { l -> l.distance != null }) Ended.ARRIVED else Ended.DONE }

    /** The icon as a sign of ours, else roughly as it is, for this matrix; over a distance it is as low as the signs, or left out where that is a smudge. */
    private val signs = HashMap<Pair<Boolean, Boolean>, List<String>?>()
    private val sign by lazy { icon?.let(SignReader::read) }
    private fun signFor(small: Boolean, over: Boolean) = signs.getOrPut(small to over) {
        sign?.rows(small) ?: icon?.takeUnless { small && over }?.let { SignReader.rough(it, if (small) 7 else if (over) 8 else 11) }
    }

    init {
        script.forEach(::onEvent)
    }

    override val durationMs: Long get() = (if (lasting) endAt + (if (done) EndLight.ms(ended, values) else 0) else levels.last().timeMs + HOLD_MS) + ends.outMs

    override fun onEvent(event: GlyphEvent) {
        if (event is GlyphEvent.Level) levels += event.copy(timeMs = event.timeMs.coerceAtLeast(levels.last().timeMs), level = event.level.coerceIn(0f, 1f))
        if (event is GlyphEvent.End && endAt == NEVER_ENDS) {
            endAt = event.timeMs
            done = event.done
        }
    }

    override fun reset() {
        levels.subList(1, levels.size).clear()
        endAt = NEVER_ENDS
        done = false
        script.forEach(::onEvent)
    }

    private fun indexAt(t: Long) = levels.indexOfLast { it.timeMs <= t }.coerceAtLeast(0)

    /** The time left at [t]: a countdown runs on from the last event. */
    private fun leftAt(t: Long) = levels[indexAt(t)].let { e -> e.left?.let { if (it.ticking) it.copy(ms = (it.ms - (t - e.timeMs)).coerceAtLeast(0)) else it } }

    /** The level shown at [t]: the last one set, glided to from the one before. */
    private fun levelAt(t: Long): Double {
        val i = indexAt(t)
        val (at, to) = levels[i]
        val from = levels.getOrNull(i - 1)?.level ?: to
        return from + (to - from) * ((t - at) / (if (lasting) SLOW_GLIDE_MS else GLIDE_MS).toDouble()).coerceIn(0.0, 1.0)
    }

    override fun draw(canvas: MatrixCanvas, timeMs: Long) {
        if (done && timeMs >= endAt) {
            look.drawEnd(canvas, ended, timeMs - endAt, levelAt(endAt), leftAt(endAt), values)
        } else {
            val distance = levels[indexAt(timeMs)].distance.takeIf { look.shows(VolumeLook.TURN, values) }
            val over = distance != null && look === ProgressLooks.digital
            val now = VolumeLook.Now(leftAt(timeMs), distance, signFor(canvas.surface.compact, over))
            look.draw(canvas, levelAt(timeMs), timeMs, values, now)
        }
        canvas.transition(ends, if (entered) timeMs + ends.inMs else timeMs, durationMs - timeMs)
    }

    companion object {
        const val HOLD_MS = 2_000L
        private const val NEVER_ENDS = Long.MAX_VALUE / 2
        private const val GLIDE_MS = 60L
        private const val SLOW_GLIDE_MS = 400L
    }
}
