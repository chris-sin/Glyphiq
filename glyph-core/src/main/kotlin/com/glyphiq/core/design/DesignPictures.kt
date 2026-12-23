package com.glyphiq.core.design

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.ringtone.VideoLights
import kotlin.math.roundToInt

/**
 * Pictures (a photo, or a GIF's frames) as a design, through the same look stage as video lights
 * (levels, style, contrast, flash guard), so imports are tuned with the same settings card.
 * [cells] come from a `VideoSampler` over the picture; each is shown for its [ms]. Repeats merge.
 */
object DesignPictures {
    fun frames(cells: List<FloatArray>, ms: List<Int>, surface: MatrixSurface, values: EffectValues = PictureLook.defaults()): List<DesignFrame> {
        require(cells.size == ms.size)
        val renderer = VideoLights.Renderer(values, surface.size)
        return merged(cells.mapIndexed { i, c -> DesignFrame(renderer.next(c).toLeds(), ms[i]) })
    }

    /** Runs of identical frames as one longer frame (a GIF sampled at a fixed step repeats a lot). */
    fun merged(frames: List<DesignFrame>): List<DesignFrame> = frames.fold(mutableListOf()) { out, f ->
        val last = out.lastOrNull()
        if (last != null && last.leds.contentEquals(f.leds)) out[out.lastIndex] = last.withMs(last.ms + f.ms) else out += f
        out
    }

    /** Video lights' settings, named for pictures, without smoothing: a GIF's frames are meant as drawn. */
    object PictureLook : Tunable {
        override val defaultText: String? = null
        override val id = "picture"
        override val title = "Picture"
        override val description = "How the picture is turned into dots"
        override val section = "Picture"
        override val params = VideoLights.params.filter { it.group != ParamGroup.TRANSITION }.map { if (it.key == "smooth") it.copy(default = 0f) else it }
    }

    private fun FloatArray.toLeds() = IntArray(size) { (this[it] * 255).roundToInt() }
}
