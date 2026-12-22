package com.glyphiq.core.design

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphScene

/** A design looping on the matrix: a pure function of time, like every scene. */
class DesignScene(private val design: GlyphDesign) : GlyphScene {
    override val id = "design"
    override val title = design.meta.title.ifEmpty { "Design" }
    override val frameIntervalMs: Long = if (design.animated) DesignFrame.MIN_MS.toLong() else 0

    override fun supports(surface: GlyphSurface) = surface.channelCount == design.surface.channelCount

    override fun render(surface: GlyphSurface, timeMs: Long) = GlyphFrame(surface, design.frameAt(timeMs).leds)
}
