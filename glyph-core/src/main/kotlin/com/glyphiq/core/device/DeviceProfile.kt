package com.glyphiq.core.device

/**
 * Everything the app needs to know about one phone model. Adding a phone means adding a profile
 * here and, if it needs a different SDK, a backend in the app module. Scenes and previews don't change.
 */
data class DeviceProfile(
    /**
     * Our stable id, named after the SDK constant (`Glyph.DEVICE_23112`). Not the SDK's value: on a
     * real Phone (3) that constant is the model number "A024". Map ids to SDK constants in the app.
     */
    val id: String,
    val displayName: String,
    val surface: GlyphSurface,
    /** Android `Build.DEVICE` values (case-insensitive) that identify this phone. */
    val codenames: Set<String> = emptySet(),
    /**
     * Raw value sent to the SDK for full brightness. Core code always works in 0..[MAX_BRIGHTNESS].
     * We use the SDK's own raw full scale ([GlyphBrightness.SDK_MAX] = 4095, what render() produces for
     * object brightness 255). The hardware accepts more: see [GlyphBrightness] for the research and
     * the value measured on a real phone.
     */
    val hardwareMaxBrightness: Int = GlyphBrightness.SDK_MAX,
) {
    companion object {
        const val MAX_BRIGHTNESS = 255
    }
}

object DeviceProfiles {

    val PHONE_3 = DeviceProfile(
        id = "23112",
        displayName = "Phone (3)",
        surface = MatrixSurface(size = 25, ledRadius = 12.5),
        codenames = setOf("Metroid"),
        hardwareMaxBrightness = GlyphBrightness.SDK_MAX, // measured max: GlyphBrightness.PHONE_3_MEASURED_MAX
    )

    // Not targeted yet. Kept as notes so adding them is a data change.
    //   Phone (3a) / (3a) Pro: id "24111", codename "Asteroids", strip SDK (GlyphManager), foreground only.
    //     36 channels: 0-19 top left (bottom-left -> top-right), 20-30 middle right (top -> bottom),
    //     31-35 bottom left (bottom-right -> top-left).
    //   Phone (4a) Pro: id "25111p", codename "FroggerPro", MatrixSurface(13, 6.5) = 137 LEDs, AOD toys only.

    val all: List<DeviceProfile> = listOf(PHONE_3)


    fun byCodename(device: String): DeviceProfile? =
        all.firstOrNull { p -> p.codenames.any { it.equals(device, ignoreCase = true) } }

    /** Used by previews when no phone is attached. */
    val default: DeviceProfile = PHONE_3
}
