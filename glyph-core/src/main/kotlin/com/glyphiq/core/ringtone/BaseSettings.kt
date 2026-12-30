package com.glyphiq.core.ringtone

import com.glyphiq.core.events.EndLight
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scene.ToyScene
import kotlin.math.pow

/**
 * The settings every light effect has, defined once: Brightness and Contrast (Look), Speed
 * (Timing, for lights that run on their own clock) and In and out
 * ([com.glyphiq.core.render.Transitions]). Each kind of light finishes its frames through the
 * helpers here, so a setting means the same thing everywhere.
 *
 * **Contrast** is one 0..100 % scale: 50 % draws the effect as it is, lower softens it (dim parts
 * lift), higher sharpens it. How it sharpens depends on the kind ([Sharpen]): drawn looks go
 * crisp (every lit LED as bright as the brightest), music effects follow a steeper curve (their
 * brightness carries the music, so it must not flatten).
 *
 * Brightness, Speed, In and out and how progress ends are kept per light ([PER_LIGHT]): set once, they stay when
 * another effect is picked. Contrast and an effect's own settings stay with the effect.
 */
object BaseSettings {
    val BRIGHTNESS = EffectParam("brightness", "Brightness", 0.1f, 1f, 1f, group = ParamGroup.LOOK, unit = "%")
    val CONTRAST = pct("contrast_level", "Contrast", AS_DRAWN, ParamGroup.LOOK)
    val SPEED = EffectParam("speed", "Speed", 0.5f, 2f, 1f, group = ParamGroup.TIMING, unit = "×")

    /** The keys kept per light rather than per effect. */
    val PER_LIGHT: Set<String> = setOf(BRIGHTNESS.key, SPEED.key, "intro", "intro_s", "during", "during_s", "outro", "outro_s") +
        EndLight.PARAMS.map { it.key }

    /** Contrast as each effect draws it. */
    const val AS_DRAWN = 0.5f

    /** How Contrast above [AS_DRAWN] sharpens a kind of light. */
    enum class Sharpen { CRISP, CURVE }

    /** Contrast with [default] (0..1) as the effect's own starting point. */
    fun contrast(default: Float) = CONTRAST.copy(default = default.coerceIn(0f, 1f))

    /** How far toward crisp (0..1) a [level] of Contrast is: none up to [AS_DRAWN]. */
    fun crispness(level: Float): Double = ((level - AS_DRAWN) / (1 - AS_DRAWN)).toDouble().coerceIn(0.0, 1.0)

    /** The lift below [AS_DRAWN]: a power under 1 (0 % = square root), 1 from [AS_DRAWN] up. */
    fun softness(level: Float): Float = if (level >= AS_DRAWN) 1f else 0.5f + level.coerceAtLeast(0f)

    /** The power curve a [level] of Contrast stands for with [Sharpen.CURVE]: 0 → 0.5, 50 % → 1, 100 % → 3.5. */
    fun curve(level: Float): Float =
        if (level <= AS_DRAWN) softness(level) else 1f + (level - AS_DRAWN) / (1 - AS_DRAWN) * (MAX_CURVE - 1f)

    /** The [level] that stands for an old power curve [gamma] (music effects saved before the 0..100 % scale). */
    fun levelOfCurve(gamma: Float): Float =
        if (gamma <= 1f) ((gamma - 0.5f).coerceAtLeast(0f)) else AS_DRAWN + (gamma - 1f) / (MAX_CURVE - 1f) * (1 - AS_DRAWN)

    /** The [level] that stands for an old crisp amount (moment and volume looks saved before the 0..100 % scale). */
    fun levelOfCrisp(amount: Float): Float = AS_DRAWN + amount.coerceIn(0f, 1f) * (1 - AS_DRAWN)

    /** Contrast on a drawn frame ([Sharpen.CRISP]): crisp above [AS_DRAWN], a lift below. */
    fun sharpen(canvas: MatrixCanvas, level: Float) {
        val soft = softness(level)
        if (soft < 1f) canvas.curve(soft.toDouble()) else canvas.crisp(crispness(level))
    }

    /** One value 0..1 through Contrast as a curve ([Sharpen.CURVE]). */
    fun shape(x: Float, curve: Float): Float = if (curve == 1f || x <= 0f) x else x.pow(curve)

    /**
     * [effect]'s setting that means the per-light setting [key] (one of [PER_LIGHT]), or null if it
     * has none. Matched by meaning, not only key: a library effect's "pace" is Speed, while a text
     * effect's own "speed" (letters per second, 1..10) is not.
     */
    fun perLightParam(effect: Tunable, key: String): EffectParam? {
        val base = canonical[key] ?: return null
        return effect.params.firstOrNull { p ->
            (p.key == key || (key == SPEED.key && p.key == PACE_KEY)) && p.group == base.group && p.min == base.min && p.max == base.max
        }
    }

    /** The per-light settings [values] holds, under their [PER_LIGHT] keys: what a light keeps when its effect changes. */
    fun perLight(effect: Tunable, values: EffectValues): Map<String, Float> =
        PER_LIGHT.mapNotNull { key -> perLightParam(effect, key)?.let { key to values[it.key] } }.toMap()

    /** [values] with a light's kept per-light settings ([perLight]) put in, wherever [effect] has a matching setting. */
    fun withPerLight(effect: Tunable, values: EffectValues, kept: Map<String, Float>): EffectValues =
        kept.entries.fold(values) { v, (key, value) -> perLightParam(effect, key)?.let { v.with(it.key, value) } ?: v }

    /**
     * A light's kept per-light settings once its effect shows [values]: each per-light setting the
     * effect has is kept where it differs from the effect's default, and forgotten where it
     * doesn't (so effects keep their own tuned starting points). Settings the effect doesn't have
     * stay as they were.
     */
    fun kept(effect: Tunable, values: EffectValues, kept: Map<String, Float>): Map<String, Float> {
        val out = kept.toMutableMap()
        for (key in PER_LIGHT) {
            val p = perLightParam(effect, key) ?: continue
            if (values[p.key] == p.default) out.remove(key) else out[key] = values[p.key]
        }
        return out
    }

    /** [values] without its per-light settings (at the effect's defaults): what an effect saves for itself, the light keeping the rest. */
    fun ownPart(effect: Tunable, values: EffectValues): EffectValues =
        PER_LIGHT.fold(values) { v, key -> perLightParam(effect, key)?.let { v.with(it.key, it.default) } ?: v }

    /** Kept per-light settings as saved text (`key=value;...`) and back; bad entries are skipped. */
    fun encodeKept(kept: Map<String, Float>): String = encodeSettings(kept)
    fun decodeKept(stored: String?): Map<String, Float> = decodeSettings(stored).filterKeys { it in PER_LIGHT }

    /**
     * The cards a settings screen shows, in order: the effect's own settings first, then the
     * shared ones. Every screen with light settings uses this one layout ([cardOf]).
     */
    enum class Card(val label: String) {
        /** Titled after the effect: "Iris settings". */
        OWN("Settings"),
        END("At the end"),
        LOOK("Look"),
        MUSIC("Music sync"),
        TIMING("Timing"),
        IN_OUT("In, during and out"),
    }

    /** Which card [p] is shown in. */
    fun cardOf(p: EffectParam): Card = when {
        p.group == ParamGroup.TRANSITION -> Card.IN_OUT
        p.group == ParamGroup.MUSIC -> Card.MUSIC
        p in EndLight.PARAMS -> Card.END
        p.key == BRIGHTNESS.key || p.key == CONTRAST.key || p.key == GLOW_KEY || p.key == ToyScene.BRIGHTNESS.key -> Card.LOOK
        p.key == PACE_KEY || p.key == PLAYS_KEY || (p.key == SPEED.key && p.min == SPEED.min && p.max == SPEED.max) -> Card.TIMING
        else -> Card.OWN
    }

    private const val GLOW_KEY = "glow"
    private const val PLAYS_KEY = "plays"

    /** A library effect's Speed as a moment light ([com.glyphiq.core.moments.EffectLook]): saved under its own key. */
    private const val PACE_KEY = "pace"

    private val canonical: Map<String, EffectParam> by lazy {
        (listOf(BRIGHTNESS, SPEED) + EndLight.PARAMS + com.glyphiq.core.render.Transitions.params()).associateBy { it.key }
    }

    /**
     * Saved values from before the base settings, in today's keys: music's `intensity` becomes
     * Brightness, and the old `contrast` becomes Contrast on the 0..100 % scale ([sharpen] says
     * which old meaning it had). Keys already in today's form win.
     */
    fun migrate(stored: Map<String, Float>, sharpen: Sharpen): Map<String, Float> {
        val out = stored.toMutableMap()
        stored["intensity"]?.let { if (BRIGHTNESS.key !in stored) out[BRIGHTNESS.key] = it.coerceAtLeast(BRIGHTNESS.min) }
        stored["contrast"]?.let {
            if (CONTRAST.key !in stored) out[CONTRAST.key] = if (sharpen == Sharpen.CURVE) levelOfCurve(it) else levelOfCrisp(it)
        }
        return out
    }

    private const val MAX_CURVE = 3.5f
}
