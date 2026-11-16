package com.glyphiq.core.device

/**
 * Brightness limits for raw Glyph Matrix frames: the int values passed to `setMatrixFrame(int[])` /
 * `setAppMatrixFrame(int[])`.
 *
 * Don't confuse this with `GlyphMatrixObject.setBrightness()`, which Nothing documents as 0-255. That
 * is the object API's own scale, and `GlyphMatrixFrame.render()` converts it to raw values. Nothing
 * documents no range for raw frames (only "raw color data").
 *
 * Research, 2026-12-12:
 * - The SDK's own render() turns a white pixel at object brightness 255 into raw 4095. **Confirmed on Phone (3)**
 *   (Nothing OS C5.0-260924-2115, 2026-12-12): the app's on-connect probe logged
 *   "SDK render() full scale = 4095". The probe runs on every connect (logcat tag GlyphMatrix).
 * - Glyph ringtone data (Glyph Composer) also uses 0-4095.
 * - Nothing's official example project sends random raw values up to 2047.
 */
object GlyphBrightness {

    /** Raw full brightness as the SDK itself renders it (object brightness 255 -> 4095). Used for real output. */
    const val SDK_MAX = 4095

    /**
     * Highest raw value that still made LEDs brighter on a real Phone (3): 262143 = 2^18 - 1.
     * Undocumented and beyond anything Nothing's own code produces (which may mean overdriving the
     * LEDs), so it's for reference only and never used in production.
     *
     * How it was measured (Nothing OS C5.0-260924-2115, 2026-12-12): app calibration Compare mode
     * sends raw (value / 2) to the left half of the matrix and raw (value) to the right half.
     * At 262143 the right half was brighter (so max > 131071). At 524287 it was not (so max <= 262143).
     * Values above 4095 did not wrap round to dim.
     */
    const val PHONE_3_MEASURED_MAX = 262_143

    /** Highest raw value the calibration UI may send (2^20 - 1), well above the measured saturation point. */
    const val CALIBRATION_MAX = 1_048_575

    /** Core brightness (0..255) as a raw value where [fullScale] is full brightness, rounded. */
    fun coreToRaw(core: Int, fullScale: Int = SDK_MAX): Int =
        ((core.toLong() * fullScale + DeviceProfile.MAX_BRIGHTNESS / 2) / DeviceProfile.MAX_BRIGHTNESS).toInt()

    /** A raw value where [fullScale] is full brightness as core brightness (0..255), rounded and clamped. */
    fun rawToCore(raw: Int, fullScale: Int = SDK_MAX): Int =
        ((raw.coerceIn(0, fullScale).toLong() * DeviceProfile.MAX_BRIGHTNESS + fullScale / 2) / fullScale.coerceAtLeast(1)).toInt()
}
