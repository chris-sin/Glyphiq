package com.glyphiq.core.design

import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.MatrixSurface

/**
 * A still picture or an animation for the matrix: what the user draws, imports or shares.
 * Frames hold one value per channel of [surface] (0..255, cells without an LED are 0), each
 * shown for its own time. Saved, imported and shared in one format: [DesignFormat].
 */
class GlyphDesign(val surface: MatrixSurface, frames: List<DesignFrame>, val meta: DesignMeta = DesignMeta()) {
    val frames: List<DesignFrame> = frames.map { it.masked(surface) }

    init {
        require(frames.isNotEmpty()) { "A design has at least one frame" }
        require(frames.all { it.leds.size == surface.channelCount }) { "Frames must match the surface" }
    }

    val animated: Boolean get() = frames.size > 1

    /** One pass of every frame, ms. */
    val durationMs: Long = this.frames.sumOf { it.ms.toLong() }

    /** The frame showing [timeMs] into the loop. */
    fun frameAt(timeMs: Long): DesignFrame = frames[indexAt(timeMs)]

    fun indexAt(timeMs: Long): Int {
        if (!animated) return 0
        var t = Math.floorMod(timeMs, durationMs)
        frames.forEachIndexed { i, f ->
            if (t < f.ms) return i
            t -= f.ms
        }
        return frames.lastIndex
    }

    fun copy(frames: List<DesignFrame> = this.frames, meta: DesignMeta = this.meta) = GlyphDesign(surface, frames, meta)

    override fun equals(other: Any?) =
        other is GlyphDesign && other.surface.size == surface.size && other.frames == frames && other.meta == meta

    override fun hashCode() = 31 * frames.hashCode() + meta.hashCode()

    companion object {
        /** One dark frame: where a new drawing starts. */
        fun blank(surface: MatrixSurface) = GlyphDesign(surface, listOf(DesignFrame.blank(surface)))
    }
}

/** One frame: [leds] 0..255 per channel, shown for [ms]. */
class DesignFrame(leds: IntArray, ms: Int = DEFAULT_MS) {
    val leds: IntArray = IntArray(leds.size) { leds[it].coerceIn(0, DeviceProfile.MAX_BRIGHTNESS) }
    val ms: Int = ms.coerceIn(MIN_MS, MAX_MS)

    /** Dark where there is no LED. The same frame when it already is: undo keeps many designs, which then share their frames. */
    internal fun masked(surface: MatrixSurface) =
        if (leds.indices.all { leds[it] == 0 || surface.isLed(it) }) this
        else DesignFrame(IntArray(leds.size) { if (surface.isLed(it)) leds[it] else 0 }, ms)

    fun withMs(ms: Int) = DesignFrame(leds, ms)

    override fun equals(other: Any?) = other === this || other is DesignFrame && other.ms == ms && other.leds.contentEquals(leds)
    override fun hashCode() = 31 * leds.contentHashCode() + ms

    companion object {
        /** The format's common default. */
        const val DEFAULT_MS = 100
        /** The fastest frame the matrix shows cleanly (50 fps). */
        const val MIN_MS = 20
        const val MAX_MS = 60_000

        fun blank(surface: MatrixSurface, ms: Int = DEFAULT_MS) = DesignFrame(IntArray(surface.channelCount), ms)
    }
}

/**
 * Who made a design and where it came from. [postId] is the stable reference to a published post
 * (trusted over [url]); [remixOf] credits the original. Kept as is when a design is saved again.
 */
data class DesignMeta(
    val title: String = "",
    val description: String = "",
    val author: String = "",
    val postId: String = "",
    val url: String = "",
    val remixOf: String = "",
) {
    /** "by @author", or empty: shown wherever a design from someone else appears. */
    val credit: String get() = if (author.isEmpty()) "" else "by @$author"

    companion object {
        const val TITLE_MAX = 18
        const val DESCRIPTION_MAX = 255
    }
}
