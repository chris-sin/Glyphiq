package com.glyphiq.core.scene

import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.Reading
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.render.MatrixCanvas

/** A time that hasn't happened yet ("not since reset"). */
internal const val NEVER = Long.MIN_VALUE

/** Input a scene can react to. [timeMs] is scene time, so reactions are replayable. */
sealed interface GlyphEvent {
    val timeMs: Long

    /** Glyph Button touched. */
    data class Press(override val timeMs: Long) : GlyphEvent

    /** Glyph Button released. */
    data class Release(override val timeMs: Long) : GlyphEvent

    /** Glyph Button long press (the SDK's "change" event). */
    data class LongPress(override val timeMs: Long) : GlyphEvent

    /**
     * How far the phone is tilted, as seen when looking at the matrix: [x] -1 = fully to the left,
     * 0 = level, 1 = fully to the right; [y] -1 = up, 1 = down (relative to how the phone is being
     * held, see `input/TiltPad`). Both are the sine of the angle. Toys get them from the gravity sensor.
     */
    data class Tilt(override val timeMs: Long, val x: Float, val y: Float = 0f) : GlyphEvent

    /** Always-on tick, about once a minute while this is the AOD toy. */
    data class AodTick(override val timeMs: Long) : GlyphEvent

    /**
     * The wall clock, as data: at scene time [timeMs] it was [wallMs] (epoch ms) in a zone
     * [zoneOffsetMs] from UTC. Scenes never read the clock themselves (that would break replay);
     * the app sends this about once a second, and scenes count on from the last one.
     */
    data class Clock(override val timeMs: Long, val wallMs: Long, val zoneOffsetMs: Int = 0) : GlyphEvent

    /**
     * The next alarm the phone will ring, as epoch ms ([atMs]), or null when none is set. [zoneOffsetMs] is the zone's
     * offset then (a clock change may come before it); null = as now.
     */
    data class NextAlarm(override val timeMs: Long, val atMs: Long?, val zoneOffsetMs: Int? = null) : GlyphEvent

    /** The battery: [level] 0..100, and whether it is [charging]. */
    data class Battery(override val timeMs: Long, val level: Int, val charging: Boolean) : GlyphEvent

    /**
     * What is playing: at [timeMs] it was at [positionMs] of [durationMs] (0 = unknown), and it
     * keeps moving while [playing]. [title] may be empty. [active] false = nothing to show.
     */
    data class Media(
        override val timeMs: Long,
        val positionMs: Long,
        val durationMs: Long,
        val playing: Boolean,
        val title: String = "",
        val active: Boolean = true,
    ) : GlyphEvent

    /** A level, 0..1 (the volume while its buttons are pressed, progress), with the time [left] and the [distance] to the next turn where those are known. */
    data class Level(override val timeMs: Long, val level: Float, val left: Reading.Left? = null, val distance: Distance? = null) : GlyphEvent

    /** What the scene shows is over (a call stopped ringing): it fades out and ends. [done]: it got to its end (progress), which is celebrated first. */
    data class End(override val timeMs: Long, val done: Boolean = false) : GlyphEvent
}

/** A scene that plays once (a trigger's light), [durationMs] long and dark at the end. */
interface OneShotScene : GlyphScene {
    val durationMs: Long
}

/**
 * Something that draws on a Glyph surface.
 *
 * Rule that makes previews trustworthy: [render] depends only on [timeMs] and on events received
 * so far. No wall clock, no randomness without a seed. Then the phone, the previews and the
 * snapshot tests all produce identical frames for the same inputs.
 */
interface GlyphScene {
    val id: String
    val title: String

    /** Time between frames while animating. `0` means static: redraw only after events. */
    val frameIntervalMs: Long get() = 40

    /**
     * For a Glyph Toy's icon: the moment (scene time) its picture is taken, and the button presses
     * before it. Pick one that shows the game being played.
     */
    val iconAtMs: Long get() = 1200
    val iconPresses: List<Long> get() = listOf(900L)

    /** Whether this scene can draw on [surface]. Profiles whose surface is unsupported skip it. */
    fun supports(surface: GlyphSurface): Boolean

    fun onEvent(event: GlyphEvent) {}

    fun render(surface: GlyphSurface, timeMs: Long): GlyphFrame

    /** Back to the just-created state (the previewer and tests use this to replay). */
    fun reset() {}
}

/** Base for scenes that draw on a dot matrix of any size. */
abstract class MatrixScene : GlyphScene {

    override fun supports(surface: GlyphSurface) = surface is MatrixSurface

    final override fun render(surface: GlyphSurface, timeMs: Long): GlyphFrame {
        val matrix = surface as? MatrixSurface
            ?: error("$id draws on a matrix, got ${surface::class.simpleName}")
        val canvas = MatrixCanvas(matrix)
        draw(canvas, timeMs)
        lostText = canvas.lostText
        return canvas.toFrame()
    }

    /** Text LEDs the last frame drew outside the circle (see [MatrixCanvas.lostText]). */
    internal var lostText = 0
        private set

    protected abstract fun draw(canvas: MatrixCanvas, timeMs: Long)
}

fun GlyphScene.supports(profile: DeviceProfile) = supports(profile.surface)
