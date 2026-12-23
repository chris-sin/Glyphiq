package com.glyphiq.core.show

import com.glyphiq.core.design.DesignScene
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.FPS
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scenes.PulseScene
import com.glyphiq.core.scenes.Scenes
import kotlin.math.roundToInt

/**
 * What the "Animations" mode shows on the matrix until the user stops it. One description, so the
 * app's preview and the background service draw the same thing from it.
 */
sealed interface ShowSpec {
    /** Any effect (music, eyes, text...) dancing to [DemoGroove] (no music needed). */
    data class Effect(val effect: RingtoneEffect, val values: EffectValues) : ShowSpec

    /** The breathing dot, with a ripple every 3 beats. */
    data object Pulse : ShowSpec

    /**
     * A glyph-core scene left to play on its own (no button, no motion), e.g. Nod Dash's
     * self-playing demo. [sceneId] is a [com.glyphiq.core.scenes.Scenes] id.
     */
    data class Scene(val sceneId: String) : ShowSpec

    /** A user's design, looping. */
    data class Design(val design: GlyphDesign) : ShowSpec

    /** [items] in turn, each for [holdSeconds], crossfading into the next over a second. */
    data class Cycle(val items: List<ShowSpec>, val holdSeconds: Int) : ShowSpec {
        init {
            require(items.isNotEmpty()) { "Nothing to cycle through" }
            require(holdSeconds >= 2) { "Hold at least 2 s" }
        }
    }
}

/**
 * Plays a [ShowSpec]: [next] gives the following frame at 60 Hz in raw units (0..4095, the
 * Glyph SDK's and ringtones' scale). [tempo] is the built-in beat's BPM. Deterministic: frame n
 * is the same every time.
 */
class ShowPlayer(private val surface: MatrixSurface, spec: ShowSpec, private val tempo: Double = DemoGroove.BPM) {
    private val source: Source = source(spec)

    /** An effect's In and out: In as it starts, Out after [leave]. */
    private val ends = Transitions.Run(Transitions.Spec((spec as? ShowSpec.Effect)?.values), surface)
    private var played = 0L
    private val ms get() = played * 1000 / FPS

    fun next(): IntArray {
        val row = source.next().let { if (ends.active) it.copyOf() else it }
        ends.apply(row, ms)
        played++
        return row
    }

    /** Starts the Out; [done] once it has played (at once without one). */
    fun leave() = ends.leave(ms)
    val done: Boolean get() = ends.done(ms)

    private fun interface Source {
        fun next(): IntArray
    }

    private fun source(spec: ShowSpec): Source = when (spec) {
        is ShowSpec.Effect -> {
            val lights = LiveLights(surface, spec.effect, spec.values)
            var frame = 0L
            Source { lights.next(DemoGroove.at(frame++, tempo)) }
        }
        ShowSpec.Pulse -> {
            val scene = PulseScene()
            val rippleEvery = (3 * 3600 / tempo).roundToInt().coerceAtLeast(20)
            var frame = 0L
            Source {
                val timeMs = frame * 1000 / FPS
                // No Glyph Button here: the pulse gets a ripple every 3 beats instead.
                if (frame % rippleEvery == 0L) scene.onEvent(GlyphEvent.Press(timeMs))
                frame++
                scene.render(surface, timeMs).toHardware(GlyphBrightness.SDK_MAX)
            }
        }
        is ShowSpec.Scene -> scene(Scenes.create(spec.sceneId))
        is ShowSpec.Design -> scene(DesignScene(spec.design))
        is ShowSpec.Cycle -> cycle(spec)
    }

    private fun scene(scene: GlyphScene): Source {
        var frame = 0L
        return Source { scene.render(surface, frame++ * 1000 / FPS).toHardware(GlyphBrightness.SDK_MAX) }
    }

    /** Each item for its hold; over the last [FADE] frames of a hold, the next one fades in. */
    private fun cycle(spec: ShowSpec.Cycle): Source {
        val hold = spec.holdSeconds * FPS
        var frame = 0L
        var slot = 0
        var current = source(spec.items[0])
        var upcoming: Source? = null
        val out = IntArray(surface.channelCount)
        return Source {
            val pos = frame % hold
            val a = current.next()
            if (pos >= hold - FADE) {
                val up = upcoming ?: source(spec.items[(slot + 1) % spec.items.size]).also { upcoming = it }
                val b = up.next()
                val x = (pos - (hold - FADE) + 1).toFloat() / FADE
                val t = x * x * (3 - 2 * x) // smoothstep
                for (i in out.indices) out[i] = (a[i] * (1 - t) + b[i] * t).roundToInt()
            } else {
                a.copyInto(out)
            }
            frame++
            if (frame % hold == 0L) {
                slot++
                current = upcoming ?: source(spec.items[slot % spec.items.size])
                upcoming = null
            }
            out.copyOf()
        }
    }

    private companion object {
        /** Crossfade frames between [ShowSpec.Cycle] items: one second. */
        const val FADE = 60L
    }
}
