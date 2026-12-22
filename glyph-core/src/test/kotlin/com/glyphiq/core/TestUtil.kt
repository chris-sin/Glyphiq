package com.glyphiq.core

import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.Fft
import org.junit.Assert.assertTrue
import kotlin.math.roundToInt

/** The flash guard's measure: the circle's mean brightness may not rise by more than 0.2 within 3 frames. */
fun assertCalm(name: String, frames: List<GlyphFrame>) {
    val means = frames.map { f -> f.toIntArray().sum() / (f.surface.leds.size * 255.0) }
    for (i in 3 until means.size) assertTrue("$name flashes at frame $i", means[i] - means[i - 3] <= 0.2)
}

/** The music effects' flash limit (WCAG 2.3.1, as their flash guard keeps it): large flashes at least 20 frames (60 fps) apart. */
fun assertFlashLimit(name: String, frames: List<GlyphFrame>) {
    val means = frames.map { f -> f.toIntArray().sum() / (f.surface.leds.size * 255.0) }
    val flashes = (3 until means.size).filter { i -> means[i] - minOf(means[i - 1], means[i - 2], means[i - 3]) > 0.2 }
    val starts = flashes.filterIndexed { k, i -> k == 0 || i - flashes[k - 1] > 3 }
    for (k in 1 until starts.size) assertTrue("$name flashes twice within 20 frames at ${starts[k]}", starts[k] - starts[k - 1] >= 20)
}

/** [samples] (-1..1) as a Visualizer's packed 8-bit FFT: R0, R(n/2), R1, I1, ..., scaled down by the size as Android does. */
fun packFft(samples: DoubleArray): ByteArray {
    val size = samples.size
    val re = samples.copyOf()
    val im = DoubleArray(size)
    Fft.transform(re, im)
    val scale = 128.0 / (size / 2)
    fun b(v: Double) = (v * scale).roundToInt().coerceIn(-128, 127).toByte()
    val fft = ByteArray(size)
    fft[0] = b(re[0]); fft[1] = b(re[size / 2])
    for (k in 1 until size / 2) { fft[2 * k] = b(re[k]); fft[2 * k + 1] = b(im[k]) }
    return fft
}
