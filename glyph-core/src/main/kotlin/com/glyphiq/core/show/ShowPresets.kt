package com.glyphiq.core.show

import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects

/**
 * A ready-made animation for Shuffle and the introduction: an effect with settings tuned to look good
 * on its own (on the built-in beat), the pulse, or a scene playing itself ([scene]). A starting
 * point the user can customise (scenes have nothing to customise).
 */
class ShowPreset(
    val id: String,
    /** The effect and its tuned values; null for the pulse and for scenes. */
    val effect: RingtoneEffect?,
    private val tune: Map<String, Float> = emptyMap(),
    /** A [com.glyphiq.core.scenes.Scenes] id shown as is (no effect). */
    val scene: String? = null,
) {
    /** The tuned values (for an effect preset). A text effect keeps [text] when given. */
    fun values(text: String? = null): EffectValues? {
        val e = effect ?: return null
        var v = if (text != null && e.defaultText != null && text.isNotBlank()) e.defaults().withText(text) else e.defaults()
        for ((k, x) in tune) v = v.with(k, x)
        return v
    }

    fun spec(text: String? = null): ShowSpec = when {
        effect != null -> ShowSpec.Effect(effect, values(text)!!)
        scene != null -> ShowSpec.Scene(scene)
        else -> ShowSpec.Pulse
    }
}

/** The presets, in order. Every preset is checked by ShowTest (draws, moves, deterministic). */
object ShowPresets {
    private fun e(id: String) = requireNotNull(RingtoneEffects.byId(id)) { "No effect $id" }

    val all: List<ShowPreset> = listOf(
        // Also the introduction's first page: few, sharp rays, a big pupil and a full rim, to catch the eye.
        ShowPreset(
            "watcher", e("iris-eye"),
            mapOf(
                "gaze" to 0.9f, "blink" to 0.6f, "fibres" to 10f, "pupil" to 0.8f, "collarette" to 0f, "rim" to 1f, "iris" to 0f,
                "contrast_level" to 0.85f, "sensitivity" to 0.7f, "response" to 420f,
            ),
        ),
        ShowPreset("whirl", e("tomoe"), mapOf("whirl" to 0.85f, "orbit" to 0.25f)),
        ShowPreset("hypnosis", e("spiral-eye"), mapOf("arms" to 3f, "rim" to 0f, "twist" to 1.1f)),
        ShowPreset("night-cat", e("slit-eye"), mapOf("iris" to 0f, "rim" to 0.25f, "gaze" to 0.6f, "blink" to 0.8f)),
        ShowPreset("heartbeat", e("beatmonitor"), mapOf("waveHeight" to 0.35f, "spike" to 1f)),
        ShowPreset("drops", e("pulse"), mapOf("pulseSpeed" to 0.7f, "core" to 0.8f)),
        ShowPreset("galaxy", e("spiral"), mapOf("spin" to 0.35f, "glow" to 0.04f)),
        ShowPreset("starlight", e("treblesparkles"), mapOf("sparkleCount" to 0.9f, "sparkleDuration" to 0.6f)),
        ShowPreset("breathe", null),
        ShowPreset("lava", e("nebula"), mapOf("blobCount" to 4f, "flowIntensity" to 0.6f)),
        ShowPreset("pinwheel", e("pinwheel-eye"), mapOf("blades" to 6f, "spin" to 0.5f)),
        ShowPreset("radar", e("radar"), mapOf("trail" to 0.65f, "blips" to 0.9f)),
        ShowPreset("halo", e("halo"), mapOf("comets" to 3f)),
        ShowPreset("spin-up", e("turntable"), mapOf("rpm" to 3f, "scratch" to 0.7f)),
        ShowPreset("outrun", e("synthwave"), mapOf("lines" to 7f, "dip" to 0.8f)),
        ShowPreset("mirror-ball", e("disco-ball"), mapOf("sparkle" to 0.8f)),
        ShowPreset("hyperspace", e("warp"), mapOf("stars" to 32f, "jump" to 0.8f)),
        ShowPreset("buddy", e("pixel-pet"), mapOf("creature" to 2f)),
        ShowPreset("finale", e("fireworks"), mapOf("burst" to 2f)),
        ShowPreset("words", e("text-four")),
        ShowPreset("dash", null, scene = "dash-demo"),
    )

    fun byId(id: String?): ShowPreset? = all.firstOrNull { it.id == id }

    /** What Shuffle rotates through: every preset but the text one (its words may be private). */
    val rotation: List<ShowPreset> get() = all.filter { it.effect?.defaultText == null }
}
