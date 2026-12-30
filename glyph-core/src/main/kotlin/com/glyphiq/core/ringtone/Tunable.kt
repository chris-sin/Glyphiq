package com.glyphiq.core.ringtone

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import kotlin.math.roundToInt

/**
 * Where a setting is shown: the effect's shape, its text (moment lights), how it looks, how it
 * follows the music, or its timing (moment lights). The settings card shows them in this order.
 */
enum class ParamGroup(val label: String) {
    SHAPE("Shape"),
    TEXT("Text"),
    LOOK("Look"),
    MUSIC("Music sync"),
    TIMING("Timing"),

    /** How the light comes on and goes off ([com.glyphiq.core.render.Transitions]). */
    TRANSITION("In, during and out"),
}

/**
 * Anything picked from a list and tuned with [EffectParam]s: the music [RingtoneEffect]s and the
 * moment lights' looks. The effect picker, its browser and the settings card work on these.
 */
interface Tunable {
    val id: String
    val title: String
    val description: String
    val params: List<EffectParam>
    /** Non-null for ones that show text the user types: the text they start with. */
    val defaultText: String?
    /** The picker section it's listed under. */
    val section: String

    fun defaults() = EffectValues(this)

    /** Whether it is offered on [surface]: everything is, but what loses its detail on a small matrix. */
    fun fits(surface: GlyphSurface): Boolean = true

    /** The settings that act with [values]: those whose [EffectParam.needs] is met. What a settings card shows. */
    fun shown(values: EffectValues): List<EffectParam> =
        params.filter { p -> p.needs == null || p.actsWith(values.getOrNull(p.needs)) }

    /** Saved values in today's keys: settings saved before a change of keys or scales are carried over. */
    fun migrate(stored: Map<String, Float>): Map<String, Float> = stored

    /** Defaults, but a text effect keeps the text of [previous] (switching style keeps the message). */
    fun defaults(previous: EffectValues?): EffectValues {
        val text = previous?.text
        return if (defaultText != null && !text.isNullOrBlank()) EffectValues(this, text = text) else defaults()
    }
}

/**
 * Whether [query] finds this in the picker's search: every word of it (any case, accents ignored)
 * starts a word of the title, section or description, or appears inside the title. Blank finds all.
 */
fun Tunable.matches(query: String): Boolean {
    val words = searchWords(query)
    if (words.isEmpty()) return true
    val title = fold(title)
    val text = searchWords("$title $section $description")
    return words.all { w -> w in title || text.any { it.startsWith(w) } }
}

private val MARKS = Regex("\\p{M}+")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

private fun fold(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(MARKS, "")

private fun searchWords(s: String): List<String> = fold(s).split(NOT_WORD).filter { it.isNotEmpty() }

/**
 * One adjustable setting of an effect. [step] 1 means whole numbers. With [options] it is a choice
 * (value = index into the labels), shown as chips; a [toggle] is a switch (0 off, 1 on). [unit]
 * is shown after the value ("%" shows 0..1 as a percentage). With [needs] it only acts, and so is
 * only shown, while that setting is above [needsOver] (a time while its transition isn't None,
 * music settings while "React to music" is on), or with [needsNot] while it isn't that value (how
 * the centrepiece moves while there is one): see [Tunable.shown].
 */
data class EffectParam(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val step: Float = 0f,
    val options: List<String>? = null,
    val group: ParamGroup = ParamGroup.SHAPE,
    val unit: String = "",
    val toggle: Boolean = false,
    val needs: String? = null,
    val needsOver: Float = 0f,
    val needsNot: Float? = null,
    /** A line under the setting saying what it does (toys' switches); empty for none. */
    val summary: String = "",
    /** Only for a big matrix: the small drawing has no such part, so there the setting isn't offered (see [fits]). */
    val bigOnly: Boolean = false,
) {
    /** Whether it is offered on [surface]. */
    fun fits(surface: GlyphSurface) = !bigOnly || (surface as? MatrixSurface)?.compact != true

    /** This setting, left out on a small matrix. */
    fun onBigOnly() = copy(bigOnly = true)

    /** This setting, acting only while [key] is above [over] (see [needs]). */
    fun needing(key: String, over: Float = 0f) = copy(needs = key, needsOver = over, needsNot = null)

    /** This setting, acting only while [key] isn't [value] (see [needs]). */
    fun needingNot(key: String, value: Float) = copy(needs = key, needsNot = value)

    /** Whether this setting acts while the setting it [needs] is at [value] (null: not set, so 0). */
    fun actsWith(value: Float?): Boolean {
        val v = value ?: 0f
        return needs == null || if (needsNot != null) v != needsNot else v > needsOver
    }

    /** The value as shown next to its slider. */
    fun format(value: Float): String = when {
        options != null -> options[value.toInt().coerceIn(0, options.size - 1)]
        toggle -> if (value >= 0.5f) "On" else "Off"
        unit == "%" -> "${(value * 100).roundToInt()}%"
        step >= 1f -> "${value.roundToInt()}$unit"
        else -> "%.2f".format(value) + unit
    }

    companion object {
        /** A choice between [labels], starting at [default]. */
        fun choice(key: String, label: String, labels: List<String>, default: Int = 0, group: ParamGroup = ParamGroup.SHAPE) =
            EffectParam(key, label, 0f, (labels.size - 1).toFloat(), default.toFloat(), 1f, labels, group)

        /** An on/off switch. */
        fun toggle(key: String, label: String, default: Boolean, group: ParamGroup = ParamGroup.SHAPE) =
            EffectParam(key, label, 0f, 1f, if (default) 1f else 0f, 1f, group = group, toggle = true)

        /** A whole number from [min] to [max]. */
        fun count(key: String, label: String, min: Int, max: Int, default: Int, group: ParamGroup = ParamGroup.SHAPE) =
            EffectParam(key, label, min.toFloat(), max.toFloat(), default.toFloat(), 1f, group = group)
    }
}

/**
 * Chosen values for an effect's [EffectParam]s (missing keys use the default) and, for effects
 * that show text ([RingtoneEffect.defaultText] not null), the text.
 */
class EffectValues(
    private val effect: Tunable,
    private val values: Map<String, Float> = emptyMap(),
    text: String? = null,
    /** The picture album-art effects show (the playing song's cover); never saved. Null = their built-in one. */
    val cover: Cover? = null,
) {
    /** The text a text effect shows (as typed, at most [MAX_TEXT] characters); empty for others. */
    val text: String = (text ?: effect.defaultText ?: "").take(MAX_TEXT)

    operator fun get(key: String): Float = values[key] ?: param(key).default

    /** The value, or null if the effect has no such setting. */
    fun getOrNull(key: String): Float? = values[key] ?: effect.params.firstOrNull { it.key == key }?.default

    /** A whole-number setting. */
    fun int(key: String): Int = this[key].roundToInt()

    /** A switch's value. */
    fun flag(key: String): Boolean = this[key] >= 0.5f

    /** A copy with [key] set. Out-of-range values are clamped, whole-number params rounded, NaN ignored. */
    fun with(key: String, value: Float): EffectValues {
        val p = param(key)
        if (value.isNaN()) return this
        val clamped = value.coerceIn(p.min, p.max).let { if (p.step > 0f) p.min + Math.round((it - p.min) / p.step) * p.step else it }
        return EffectValues(effect, values + (key to clamped.coerceIn(p.min, p.max)), text, cover)
    }

    /** Back to the default settings, keeping the text. */
    fun cleared(): EffectValues = EffectValues(effect, emptyMap(), text, cover)

    /** A copy showing [text] (only meaningful for text effects). */
    fun withText(text: String): EffectValues = EffectValues(effect, values, text, cover)

    /** A copy showing [cover] as its album art (only album-art effects use it). */
    fun withCover(cover: Cover?): EffectValues = EffectValues(effect, values, text, cover)

    fun toMap(): Map<String, Float> = effect.params.associate { it.key to get(it.key) }

    /** The settings as `key=value;...`, for saving ([decoded] reads it back). */
    fun encoded(): String = encodeSettings(toMap())

    companion object {
        const val MAX_TEXT = 60

        /** Values saved by [encoded]: unknown, outdated or broken entries are skipped. */
        fun decoded(effect: Tunable, stored: String?, text: String? = null): EffectValues {
            var v = EffectValues(effect, text = text?.takeIf { effect.defaultText != null })
            for ((key, value) in effect.migrate(decodeSettings(stored))) if (effect.params.any { it.key == key }) v = v.with(key, value)
            return v
        }
    }

    private fun param(key: String): EffectParam =
        effect.params.firstOrNull { it.key == key } ?: throw IllegalArgumentException("${effect.id} has no parameter $key")
}

/** Settings as saved text: `key=value;...`. */
internal fun encodeSettings(values: Map<String, Float>): String = values.entries.joinToString(";") { "${it.key}=${it.value}" }

/** Saved `key=value;...` text back, in its order; entries without a number are skipped. */
internal fun decodeSettings(stored: String?): Map<String, Float> {
    val out = LinkedHashMap<String, Float>()
    for (pair in stored.orEmpty().split(';')) out[pair.substringBefore('=', "")] = pair.substringAfter('=', "").toFloatOrNull() ?: continue
    return out
}
