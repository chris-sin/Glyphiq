package com.oxkrish.glyphiq.ringtone

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.VideoCrop
import com.glyphiq.core.ringtone.VideoLights
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Frame step of a video: a still of the trimmed part, the circle over it ([crop]) and the
 * video look ([values]), with [stillFrame] showing what the matrix makes of it. The look is tuned
 * here before the whole part is read, and stays tunable in Lights. Main thread only.
 */
class FrameStep internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    /** The connected phone's matrix (read each time: it is known only once connected). */
    private val surface: () -> MatrixSurface,
    private val onError: (String) -> Unit,
    /** The still as raw matrix values, for mirroring while framing. */
    private val onRow: (IntArray) -> Unit,
    /** The look changed: lights already made from the video follow it. */
    private val onValues: () -> Unit,
) {
    var crop by mutableStateOf(VideoCrop())
        private set
    /** A still of the video to frame (upright); null while loading or when the phone gives none. */
    var still by mutableStateOf<Bitmap?>(null)
        private set
    /** Where in the video [still] is from (ms in the file). */
    var stillMs by mutableDoubleStateOf(0.0)
        private set
    /** [still] under [crop] as the matrix shows it. */
    var stillFrame by mutableStateOf(GlyphFrame.blank(surface()))
        private set
    var values by mutableStateOf(VideoLights.defaults())
        private set

    private var luma: VideoDecoder.Luma? = null
    private var job: Job? = null

    /** Shows the still at [ms] of [uri]. A newer request wins. */
    internal fun load(uri: Uri, info: VideoDecoder.Info, ms: Double) {
        stillMs = ms
        job?.cancel()
        job = scope.launch {
            delay(DEBOUNCE_MS)
            val (bmp, l) = withContext(Dispatchers.IO) {
                val b = VideoDecoder.still(context, uri, info, ms)
                b to b?.let { VideoDecoder.Luma.of(it) }
            }
            still = bmp
            luma = l
            if (bmp != null) crop = crop.fitted(bmp.width, bmp.height)
            else onError("This phone couldn't show a still of the video here. Framing still works.")
            show()
        }
    }

    /** Drag ([dx], [dy] in still pixels) and pinch ([zoom] > 1 = closer) the circle. */
    fun moveCrop(dx: Double, dy: Double, zoom: Double) {
        val s = still ?: return
        crop = crop.moved(dx, dy, zoom, s.width, s.height)
        show()
    }

    /** Back to the biggest centred circle. */
    fun resetCrop() {
        val s = still
        crop = if (s != null) VideoCrop().fitted(s.width, s.height) else VideoCrop()
        show()
    }

    fun setParam(key: String, value: Float) {
        values = values.with(key, value)
        show()
        onValues()
    }

    fun resetParams() {
        values = values.cleared()
        show()
        onValues()
    }

    /** Redraws [stillFrame] (and the mirror) from the still, crop and look. */
    internal fun show() {
        val l = luma ?: return
        val s = surface()
        val row = VideoLights.still(l.cells(crop, s.size), s, values)
        stillFrame = GlyphTrack.preview(s, row)
        onRow(row)
    }

    internal fun clear() {
        job?.cancel()
        still = null
        luma = null
        crop = VideoCrop()
        values = VideoLights.defaults()
        stillFrame = GlyphFrame.blank(surface())
    }

    private companion object {
        const val DEBOUNCE_MS = 150L
    }
}
