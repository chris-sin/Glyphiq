package com.glyphiq.core.render

import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface

/**
 * One frame of brightness values (0..255), one per channel of [surface]. Channels without a
 * physical LED are always 0. This is the single format every output (phone, preview, test) reads.
 */
class GlyphFrame(val surface: GlyphSurface, channels: IntArray) {

    private val values: IntArray = channels.copyOf().also {
        require(it.size == surface.channelCount) {
            "Frame has ${it.size} channels, surface needs ${surface.channelCount}"
        }
        for (i in it.indices) it[i] = it[i].coerceIn(0, DeviceProfile.MAX_BRIGHTNESS)
    }

    operator fun get(channel: Int): Int = values[channel]

    /**
     * This frame for a matrix of another size: LED for LED in the middle of a bigger one
     * ([MatrixSurface.fit]), shrunk onto a smaller one (with less detail). Itself at the same size.
     */
    fun on(target: MatrixSurface): GlyphFrame {
        val from = surface as MatrixSurface
        if (from.size == target.size) return this
        target.fit(values)?.let { return GlyphFrame(target, it) }
        val source = MatrixCanvas(from)
        for (led in from.leds) source.light(led.channel % from.size, led.channel / from.size, values[led.channel])
        return MatrixCanvas(target).also { it.resampleFrom(source) }.toFrame()
    }

    fun toIntArray(): IntArray = values.copyOf()

    /** Values scaled to what the phone expects; this is what gets sent to the SDK. */
    fun toHardware(profile: DeviceProfile): IntArray = toHardware(profile.hardwareMaxBrightness)

    /** Values scaled linearly (rounded) so 255 becomes [fullScale]. Used directly by the calibration slider. */
    fun toHardware(fullScale: Int): IntArray = IntArray(values.size) { GlyphBrightness.coreToRaw(values[it], fullScale) }

    val litCount: Int get() = surface.leds.count { values[it.channel] > 0 }

    /**
     * Text dump used by snapshot tests, so a diff shows exactly which LEDs changed.
     * ` ` no LED, `.` off, then `1`..`9`, `#` for brightness buckets.
     */
    fun toAscii(): String {
        val matrix = surface as? MatrixSurface
            ?: return values.joinToString(",") // strip surfaces: plain channel list
        return buildString {
            for (y in 0 until matrix.size) {
                for (x in 0 until matrix.size) {
                    val v = values[y * matrix.size + x]
                    append(
                        when {
                            !matrix.isLed(x, y) -> ' '
                            v == 0 -> '.'
                            v >= 250 -> '#'
                            else -> ('0' + (v * 10 / 256).coerceIn(1, 9))
                        }
                    )
                }
                append('\n')
            }
        }
    }

    override fun equals(other: Any?) =
        other is GlyphFrame && other.surface === surface && other.values.contentEquals(values)

    override fun hashCode() = values.contentHashCode()

    companion object {
        fun blank(surface: GlyphSurface) = GlyphFrame(surface, IntArray(surface.channelCount))
    }
}
