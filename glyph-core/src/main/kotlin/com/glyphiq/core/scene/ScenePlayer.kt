package com.glyphiq.core.scene

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.render.GlyphFrame

/** Where frames go: the phone, an on-screen preview, a GIF, a test. */
fun interface GlyphOutput {
    fun show(frame: GlyphFrame)
}

/**
 * Drives a scene with an external clock. Platform code (Android Handler, Swing Timer, a test loop)
 * calls [tick] with the elapsed time; the player renders and pushes the frame to [output].
 * Frames identical to the last one are not resent, which keeps the SDK quiet for static scenes.
 */
class ScenePlayer(
    val scene: GlyphScene,
    /** What the next frame is drawn for; may change while playing (another phone simulated). */
    var surface: GlyphSurface,
    private val output: GlyphOutput,
) {
    init {
        require(scene.supports(surface)) { "${scene.id} cannot draw on ${surface::class.simpleName}" }
    }

    var timeMs: Long = 0
        private set

    var lastFrame: GlyphFrame? = null
        private set

    fun tick(nowMs: Long): GlyphFrame {
        timeMs = nowMs
        val frame = scene.render(surface, nowMs)
        if (frame != lastFrame) {
            lastFrame = frame
            output.show(frame)
        }
        return frame
    }

    /** Delivers an event at the current time and redraws immediately. */
    fun send(event: (Long) -> GlyphEvent) = send(event(timeMs))

    /** Delivers [event] and redraws at its time (never going back in time). */
    fun send(event: GlyphEvent) {
        scene.onEvent(event)
        tick(maxOf(timeMs, event.timeMs))
    }

    fun restart() {
        scene.reset()
        lastFrame = null
        tick(0)
    }

    companion object {
        /** Renders [durationMs] of a scene offline: used for GIF export and snapshot tests. */
        fun record(
            scene: GlyphScene,
            surface: GlyphSurface,
            durationMs: Long,
            stepMs: Long = scene.frameIntervalMs.coerceAtLeast(1),
            events: List<GlyphEvent> = emptyList(),
        ): List<GlyphFrame> {
            scene.reset()
            val pending = events.sortedBy { it.timeMs }.toMutableList()
            val frames = mutableListOf<GlyphFrame>()
            var t = 0L
            while (t <= durationMs) {
                while (pending.isNotEmpty() && pending.first().timeMs <= t) scene.onEvent(pending.removeAt(0))
                frames += scene.render(surface, t)
                t += stepMs
            }
            return frames
        }
    }
}
