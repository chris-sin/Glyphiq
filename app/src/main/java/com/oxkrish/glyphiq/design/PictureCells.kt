package com.oxkrish.glyphiq.design

import android.graphics.Bitmap
import com.glyphiq.core.ringtone.VideoCrop
import com.glyphiq.core.ringtone.VideoSampler

/** A picture's centre circle as n × n brightness cells (0..1); see-through parts are dark. Shared by design imports and album art. */
fun Bitmap.cells(n: Int): FloatArray {
    val w = width
    val px = IntArray(w * height).also { getPixels(it, 0, w, 0, 0, w, height) }
    return VideoSampler(w, height, 0, VideoCrop(), n).sample { x, y ->
        val c = px[y * w + x]
        val a = c ushr 24
        val luma = (299 * (c shr 16 and 255) + 587 * (c shr 8 and 255) + 114 * (c and 255)) / 1000
        luma * a / 255
    }
}
