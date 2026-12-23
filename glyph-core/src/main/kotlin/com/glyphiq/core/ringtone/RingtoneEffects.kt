package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.render.hash01
import com.glyphiq.core.render.wrap
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.ringtone.ParamGroup.SHAPE
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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
    TRANSITION("In and out"),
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
) {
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
    fun encoded(): String = toMap().entries.joinToString(";") { "${it.key}=${it.value}" }

    companion object {
        const val MAX_TEXT = 60

        /** Values saved by [encoded]: unknown, outdated or broken entries are skipped. */
        fun decoded(effect: Tunable, stored: String?, text: String? = null): EffectValues {
            var v = EffectValues(effect, text = text?.takeIf { effect.defaultText != null })
            val raw = LinkedHashMap<String, Float>()
            for (pair in stored.orEmpty().split(';')) {
                val key = pair.substringBefore('=', "")
                raw[key] = pair.substringAfter('=', "").toFloatOrNull() ?: continue
            }
            for ((key, value) in effect.migrate(raw)) if (effect.params.any { it.key == key }) v = v.with(key, value)
            return v
        }
    }

    private fun param(key: String): EffectParam =
        effect.params.firstOrNull { it.key == key } ?: throw IllegalArgumentException("${effect.id} has no parameter $key")
}

/**
 * The whole per-frame step the outputs run: write brightness 0..1 per cell into [out]
 * (size × size, row-major). Called once per frame in order.
 */
fun interface FrameRenderer {
    fun render(frame: Int, a: AudioFeatures, out: FloatArray)
}

/**
 * What an effect draws for one frame from the [MusicPulse]: brightness 0..1 per cell into [out]
 * (cleared to 0 before). Called once per frame in order, so it may keep state.
 */
fun interface EffectDraw {
    fun draw(m: MusicPulse, out: FloatArray)
}

/** Grid helpers: on the Phone (3) [n] = 25, [c] = 12, [r] = 12. */
class Grid(val n: Int) {
    val c: Double = (n - 1) / 2.0
    val r: Double = c
    val last: Int = n - 1
    /** Scales 25-wide constants to other sizes. */
    fun s(v: Double): Double = v * n / 25.0
    fun dist(x: Number, y: Number, cx: Double = c, cy: Double = c): Double {
        val dx = x.toDouble() - cx; val dy = y.toDouble() - cy
        return sqrt(dx * dx + dy * dy)
    }
    fun angle(x: Int, y: Int): Double = atan2(y - c, x - c)

    private val surface by lazy { MatrixSurface(n) }

    /** True where the matrix has an LED (the Phone (3)'s circle, for any size). */
    fun isLed(x: Int, y: Int): Boolean = surface.isLed(x, y)
}

/** The sections of the effect picker, in order. */
enum class EffectCategory(val label: String) {
    MUSIC("Music"),
    COVER("Album art"),
    MOTION("Motion"),
    RETRO("Retro"),
    CITY("City"),
    PLAYFUL("Playful"),
    EYES("Eyes"),
    TEXT("Text"),
    CLASSIC("Classic"),
}

/**
 * A light effect. Its settings are its own shape and look settings, then the shared ones:
 * Look (brightness, contrast, background glow) and Music sync (react, follow, sensitivity, fade),
 * whose starting values are tuned per effect ([sync], [look]). Then its own music settings.
 *
 * Every effect runs the same pipeline: [MusicSync] turns the audio into a [MusicPulse], the
 * effect draws from it, and the shared [Look] stage finishes the frame.
 */
abstract class RingtoneEffect(
    override val id: String,
    override val title: String,
    override val description: String,
    own: List<EffectParam>,
    val category: EffectCategory = EffectCategory.CLASSIC,
    /** Non-null for effects that show text: the text they start with. */
    override val defaultText: String? = null,
    sync: SyncDefaults = SyncDefaults(),
    look: LookDefaults = LookDefaults(),
) : Tunable {
    override val section: String get() = category.label

    override val params: List<EffectParam> = own.filter { it.group == ParamGroup.SHAPE } +
        own.filter { it.group == ParamGroup.LOOK } + MusicSync.lookParams(look) +
        MusicSync.syncParams(sync) + own.filter { it.group == ParamGroup.MUSIC }.map { it.needing(MusicSync.REACT.key, 0.5f) } + Transitions.params()

    init {
        require(params.map { it.key }.toSet().size == params.size) { "$id has two settings with the same key" }
    }

    override fun migrate(stored: Map<String, Float>) = BaseSettings.migrate(stored, BaseSettings.Sharpen.CURVE)

    /** The full pipeline for one run of the effect: music sync, drawing, look. */
    fun renderer(grid: Grid, v: EffectValues): FrameRenderer {
        val sync = MusicSync(v)
        val look = Look(v, grid)
        val draw = draw(grid, v)
        return FrameRenderer { frame, a, out ->
            draw.draw(sync.update(frame, a), out)
            look.apply(out)
        }
    }

    protected abstract fun draw(grid: Grid, v: EffectValues): EffectDraw
}

/** Brightness 1 inside [edge], 0 outside, with a soft edge [soft] wide (anti-aliased shapes). */
internal fun soft(edge: Double, x: Double, soft: Double = 0.6) = (0.5 - x / soft + edge / soft).coerceIn(0.0, 1.0)

/** Brightness of a ring of radius [r0], [width] wide, at distance [d]. */
internal fun ringAt(d: Double, r0: Double, width: Double) = soft(width / 2, abs(d - r0))

/** An effect drawn by [make], with its own settings [own]. */
internal fun effect(
    id: String, title: String, description: String,
    sync: SyncDefaults, look: LookDefaults, vararg own: EffectParam,
    category: EffectCategory = EffectCategory.CLASSIC,
    make: (Grid, EffectValues) -> EffectDraw,
) = object : RingtoneEffect(id, title, description, own.toList(), category, sync = sync, look = look) {
    override fun draw(grid: Grid, v: EffectValues) = make(grid, v)
}

/** A setting with a range: the shorthand the effect lists use. */
internal fun p(key: String, label: String, min: Float, max: Float, default: Float, step: Float = 0f, group: ParamGroup = SHAPE, unit: String = "") =
    EffectParam(key, label, min, max, default, step, group = group, unit = unit)

/** Per-frame share a fading value keeps, for a fade (release) of [ms]. */
internal fun fadeKeep(ms: Float): Double = exp(-1.0 / (ms / 1000.0 * FPS))

/** The largest value in [range], at least 0. */
internal fun FloatArray.maxIn(range: IntRange): Float {
    var m = 0f
    for (i in range) if (this[i] > m) m = this[i]
    return m
}

internal fun DoubleArray.maxIn(range: IntRange): Double {
    var m = 0.0
    for (i in range) if (this[i] > m) m = this[i]
    return m
}

private fun FloatArray.put(n: Int, x: Int, y: Int, v: Double) {
    if (x in 0 until n && y in 0 until n) this[y * n + x] = v.toFloat()
}

private fun FloatArray.maxPut(n: Int, x: Int, y: Int, v: Double) {
    if (x in 0 until n && y in 0 until n) this[y * n + x] = max(this[y * n + x], v.toFloat())
}

/** Band value at a fractional position 0..1 across the spectrum. */
internal fun bandAt(bands: FloatArray, pos: Double): Double {
    val x = (pos.coerceIn(0.0, 1.0) * (bands.size - 1))
    val i = x.toInt().coerceAtMost(bands.size - 2)
    val f = x - i
    return bands[i] * (1 - f) + bands[i + 1] * f
}

/**
 * The classic presets, rebuilt on [MusicSync]: each keeps its idea,
 * but follows hits and levels the same way as every other effect. Starting values are tuned on a
 * test song (see MusicSyncTest) so each reads clearly on its own.
 */
object RingtoneEffects {
    val beatMonitor = effect(
        "beatmonitor", "Beat monitor", "A heart-monitor line: waves grow with the music, a spike runs across on every beat",
        SyncDefaults(Follow.ENERGY, fadeMs = 180f), LookDefaults(),
        p("waveHeight", "Wave height", 0f, 2f, 1f),
        p("waveSpeed", "Wave speed", 0f, 2f, 1f),
        p("lineThickness", "Line thickness", 0f, 1f, 0.35f),
        p("baselineBrightness", "Resting line", 0f, 1f, 0.35f, group = LOOK, unit = "%"),
        p("spike", "Beat spike", 0f, 1f, 0.8f, group = MUSIC, unit = "%"),
    ) { g, v ->
        var phase = 0.0
        val spikes = DoubleArray(4) { -100.0 }
        var next = 0
        val rows = IntArray(g.n)
        EffectDraw { m, out ->
            phase += 0.06 * v["waveSpeed"] * (0.4 + m.energy)
            if (m.hit && v["spike"] > 0f) { spikes[next] = -2.0; next = (next + 1) % spikes.size }
            for (i in spikes.indices) spikes[i] += 0.9
            val amp = g.s(5.0) * v["waveHeight"] * m.drive
            val thick = (v["lineThickness"] * 2.4).roundToInt()
            val rest = v["baselineBrightness"].toDouble()
            val bright = rest + (1 - rest) * max(m.drive.toDouble(), m.pulse * 0.6) // the resting line is the floor
            for (col in 0 until g.n) {
                val x = col / g.last.toDouble()
                var y = (sin((x + phase) * PI * 2) * 0.6 + sin((x + phase) * PI * 5) * 0.25 + sin((x * 3 - phase) * PI * 3) * 0.15) * amp
                for (s in spikes) {
                    val dx = col - s
                    y -= v["spike"] * g.s(7.0) * exp(-dx * dx / 1.2) - v["spike"] * g.s(3.0) * exp(-(dx - 1.6) * (dx - 1.6) / 0.8)
                }
                rows[col] = (g.c + y).roundToInt().coerceIn(0, g.last)
            }
            val restOnly = m.drive < 0.02f && spikes.all { it > g.n + 3 || it < -50 }
            for (col in 0 until g.n) {
                val row = rows[col]
                val prev = if (col > 0) rows[col - 1] else row
                val b = if (restOnly) rest else bright
                for (rr in min(prev, row)..max(prev, row)) out.put(g.n, col, rr, b)
                for (o in 1..thick) { out.maxPut(g.n, col, row + o, b * 0.6); out.maxPut(g.n, col, row - o, b * 0.6) }
            }
        }
    }

    val pulse = effect(
        "pulse", "Pulse", "A ring bursts from the centre on every beat",
        SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(),
        p("pulseSpeed", "Ring speed", 0.3f, 2f, 1f),
        p("ringThickness", "Ring width", 0.2f, 1f, 0.5f),
        p("fadeIntensity", "Fade towards the rim", 0f, 1f, 0.5f, group = LOOK, unit = "%"),
        p("core", "Centre glow", 0f, 1f, 0.6f, group = LOOK, unit = "%"),
    ) { g, v ->
        val radius = DoubleArray(8) { 99.0 }
        val strength = DoubleArray(8)
        var next = 0
        EffectDraw { m, out ->
            if (m.hit) {
                radius[next] = 0.0
                strength[next] = 0.65 + 0.35 * max(m.energy, m.bass)
                next = (next + 1) % radius.size
            }
            val speed = g.r / 34 * v["pulseSpeed"] // edge in about 0.6 s
            for (i in radius.indices) radius[i] += speed
            val width = 0.8 + v["ringThickness"] * 2.4
            val coreR = g.s(1.2) + g.s(2.0) * m.pulse
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                var b = v["core"] * (0.25 + 0.75 * m.pulse) * soft(coreR, d, 1.6)
                for (i in radius.indices) {
                    if (radius[i] > g.r + 2) continue
                    b = max(b, ringAt(d, radius[i], width) * strength[i] * (1 - v["fadeIntensity"] * radius[i] / g.r * 0.8))
                }
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    val aliveThing = effect(
        "alivething", "Alive thing", "Interfering waves that breathe and quicken with the music",
        SyncDefaults(Follow.ENERGY, fadeMs = 260f), LookDefaults(contrast = 1.6f),
        p("waveComplexity", "Complexity", 0f, 2f, 1f),
        p("movementSpeed", "Speed", 0f, 2f, 1f),
        p("patternDensity", "Density", 0f, 1f, 0.8f),
        p("variation", "Beat wobble", 0f, 1f, 0.5f, group = MUSIC, unit = "%"),
    ) { g, v ->
        var t = 0.0
        EffectDraw { m, out ->
            t += 0.05 * v["movementSpeed"] * (0.4 + 1.6 * m.drive)
            val k = (0.1 + v["waveComplexity"] * 0.4) * 25.0 / g.n
            val jitter = m.pulse * v["variation"] * 0.9
            val bright = (0.15 + 0.85 * m.drive) * (0.5 + v["patternDensity"] * 0.5)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                val w1 = sin((y + x) * k + t + jitter) * 0.5 + 0.5
                val w2 = sin((y - x) * k * 1.3 + t * 0.7 - jitter) * 0.5 + 0.5
                val w3 = sin(d * k * 1.6 - t * 1.2 + jitter * 2) * 0.5 + 0.5
                out[y * g.n + x] = ((w1 + w2 + w3) / 3 * bright).toFloat()
            }
        }
    }

    val spinny = effect(
        "spinny", "Spinny", "A spinning star that speeds up with the music and kicks on beats",
        SyncDefaults(Follow.ENERGY, fadeMs = 200f), LookDefaults(contrast = 1.4f),
        p("rotationSpeed", "Rotation speed", 0f, 2f, 1f),
        p("bladeCount", "Blades", 3f, 8f, 4f, step = 1f),
        p("bladeLength", "Blade length", 0.3f, 1f, 1f),
        p("centerBrightness", "Centre glow", 0f, 1f, 0.3f, group = LOOK, unit = "%"),
        p("kick", "Beat kick", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
    ) { g, v ->
        var angle = 0.0
        var kick = 0.0
        val blades = v.int("bladeCount")
        EffectDraw { m, out ->
            if (m.hit) kick += 0.25 * v["kick"]
            kick *= 0.9
            angle += (0.02 + 0.08 * m.drive) * v["rotationSpeed"] + kick
            val reach = g.r * v["bladeLength"]
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                val ang = g.angle(x, y)
                val falloff = max(0.0, 1 - d / (reach + 0.5))
                val star = (sin(ang * blades + angle - d * 0.12) * 0.5 + 0.5).pow(1.5)
                var b = star * falloff.pow(0.6) * (0.35 + 0.65 * m.drive)
                b += v["centerBrightness"] * soft(g.s(1.5) + g.s(1.5) * m.pulse, d, 1.5)
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    val spectrum = effect(
        "spectrum", "Spectrum", "Frequency bars, bass to treble, with falling peaks that flash on beats",
        SyncDefaults(Follow.BEAT, fadeMs = 140f), LookDefaults(),
        p("barSensitivity", "Bar height", 0.5f, 2f, 1f),
        p("frequencyRange", "Range", 0.3f, 1f, 1f),
        p("peakHold", "Peak hold", 0f, 1f, 0.3f, group = LOOK, unit = "%"),
        p("flash", "Beat flash", 0f, 1f, 0.6f, group = MUSIC, unit = "%"),
    ) { g, v ->
        val peaks = DoubleArray(g.n)
        val peakAge = IntArray(g.n)
        EffectDraw { m, out ->
            val holdFrames = (v["peakHold"] * 45).toInt()
            val accent = 1 - 0.55 * v["flash"] * (1 - m.pulse)
            for (col in 0 until g.n) {
                val h = (bandAt(m.bands, col / g.last.toDouble() * v["frequencyRange"]) * v["barSensitivity"] * g.n).coerceAtMost(g.n.toDouble())
                if (h >= peaks[col]) { peaks[col] = h; peakAge[col] = 0 }
                else if (++peakAge[col] > holdFrames) peaks[col] = max(h, peaks[col] - 0.35)
                val full = floor(h).toInt()
                for (k in 0 until full) out.put(g.n, col, g.last - k, (0.45 + 0.55 * (1 - k.toDouble() / max(1, full))) * accent)
                if (full < g.n) out.put(g.n, col, g.last - full, (h - full) * 0.9 * accent)
                val pk = peaks[col].roundToInt()
                if (holdFrames > 0 && pk > full + 1 && pk <= g.n) out.put(g.n, col, g.n - pk, 0.6 + 0.4 * m.pulse)
            }
        }
    }

    val radialSpokes = effect(
        "radialspokes", "Radial spokes", "Spokes from the centre, one per frequency band, as long as the band is loud",
        SyncDefaults(Follow.BEAT, fadeMs = 160f), LookDefaults(),
        p("spokeCount", "Spokes", 8f, 32f, 16f, step = 1f),
        p("spokeLength", "Spoke length", 0.3f, 1f, 0.95f),
        p("rotationSpeed", "Rotation speed", 0f, 2f, 0.6f),
        p("kick", "Beat kick", 0f, 1f, 0.5f, group = MUSIC, unit = "%"),
    ) { g, v ->
        var rot = 0.0
        var kick = 0.0
        val spokes = v.int("spokeCount")
        EffectDraw { m, out ->
            if (m.hit) kick += 0.12 * v["kick"]
            kick *= 0.88
            rot += 0.01 * v["rotationSpeed"] + kick
            val maxR = g.r * v["spokeLength"]
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                if (d > maxR + 1) continue
                val pos = wrap((g.angle(x, y) + rot) / (2 * PI), 1.0) * spokes
                val spoke = pos.toInt() % spokes
                val across = abs(pos - spoke - 0.5) * 2 // 0 on the spoke's centre line
                val len = g.s(1.5) + m.bands[spoke * m.bands.size / spokes] * (maxR - g.s(1.5))
                val b = soft(len, d, 1.2) * soft(0.55, across, 0.5) * (0.5 + 0.5 * (1 - d / (maxR + 1)))
                out[y * g.n + x] = b.toFloat()
            }
        }
    }

    val bassBlobs = effect(
        "bassblobs", "Bass blobs", "Blobs circling the centre that swell with the bass",
        SyncDefaults(Follow.BASS, fadeMs = 260f), LookDefaults(),
        p("blobCount", "Blobs", 2f, 5f, 3f, step = 1f),
        p("blobSize", "Blob size", 0f, 2f, 1f),
        p("blobSpeed", "Blob speed", 0f, 2f, 1f),
        p("mergeIntensity", "Merge", 0f, 1f, 0.5f, group = LOOK, unit = "%"),
    ) { g, v ->
        var t = 0.0
        val count = v.int("blobCount")
        val sum = FloatArray(g.n * g.n)
        EffectDraw { m, out ->
            t += 0.012 * v["blobSpeed"] * (0.5 + m.drive)
            val size = g.s(2.0 + v["blobSize"] * 2.5) * (0.5 + 0.8 * m.drive + 0.25 * m.pulse)
            val merge = v["mergeIntensity"]
            sum.fill(0f)
            for (blob in 0 until count) {
                val a = t + blob * 2 * PI / count
                val orbit = g.s(5.5) + g.s(1.5) * sin(t * 1.7 + blob)
                val bx = g.c + cos(a) * orbit
                val by = g.c + sin(a) * orbit
                for (y in 0 until g.n) for (x in 0 until g.n) {
                    val d = g.dist(x, y, bx, by)
                    if (d >= size) continue
                    val i = (1 - d / size).pow(0.8) * (0.2 + 0.8 * m.drive)
                    out.maxPut(g.n, x, y, i)
                    sum[y * g.n + x] += i.toFloat()
                }
            }
            // Merge: from "brightest blob wins" towards overlapping blobs adding up.
            for (k in out.indices) out[k] = out[k] * (1 - merge) + min(1f, sum[k]) * merge
        }
    }

    val trebleSparkles = effect(
        "treblesparkles", "Treble sparkles", "Sparkles burst on hi-hats and cymbals",
        SyncDefaults(Follow.TREBLE, fadeMs = 150f), LookDefaults(),
        p("sparkleCount", "Count", 0f, 1f, 0.6f, unit = "%"),
        p("sparkleDuration", "Duration", 0f, 1f, 0.4f, unit = "%"),
        p("sparkleSize", "Size", 0f, 1f, 0.5f, unit = "%"),
    ) { g, v ->
        val pool = 96
        val sx = DoubleArray(pool); val sy = DoubleArray(pool)
        val age = IntArray(pool) { Int.MAX_VALUE }
        val life = IntArray(pool)
        val power = DoubleArray(pool)
        var next = 0
        var spawned = 0
        fun spawn(strength: Double) {
            val i = next; next = (next + 1) % pool
            val a = hash01(spawned, 11) * 2 * PI
            val r = sqrt(hash01(spawned, 23)) * (g.r - 0.5)
            sx[i] = g.c + cos(a) * r; sy[i] = g.c + sin(a) * r
            age[i] = 0
            life[i] = (6 + v["sparkleDuration"] * 34 * (0.6 + 0.8 * hash01(spawned, 5))).toInt()
            power[i] = strength * (0.7 + 0.3 * hash01(spawned, 7))
            spawned++
        }
        var carry = 0.0
        EffectDraw { m, out ->
            if (m.hit) repeat((4 + v["sparkleCount"] * 12).toInt()) { spawn(1.0) }
            carry += m.drive * v["sparkleCount"] * 1.5
            while (carry >= 1) { spawn(0.5 + 0.5 * m.drive); carry -= 1 }
            val size = 0.6 + v["sparkleSize"] * 1.6
            for (i in 0 until pool) {
                if (age[i] >= life[i]) continue
                val fade = (1 - age[i].toDouble() / life[i]).pow(1.5) * power[i]
                age[i]++
                val reach = ceil(size).toInt()
                val cx = sx[i].roundToInt(); val cy = sy[i].roundToInt()
                for (dy in -reach..reach) for (dx in -reach..reach) {
                    val d = hypot(cx + dx - sx[i], cy + dy - sy[i])
                    out.maxPut(g.n, cx + dx, cy + dy, soft(size * 0.5, d, 0.9) * fade)
                }
            }
        }
    }

    val peakDetectors = effect(
        "peakdetectors", "Peak detectors", "Blooms around the ring where a band peaks, bass at the top",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(),
        p("threshold", "Threshold", 0f, 1f, 0.4f, unit = "%"),
        p("bloomSize", "Bloom size", 0f, 2f, 1f),
        p("peakHold", "Peak hold", 0f, 1f, 0.3f, group = LOOK, unit = "%"),
    ) { g, v ->
        val held = DoubleArray(AudioAnalysis.BANDS)
        EffectDraw { m, out ->
            val thr = 0.1 + v["threshold"] * 0.6
            val bloom = g.s(1.8 + v["bloomSize"] * 2.2)
            val orbit = g.r - bloom * 0.6 - 0.5
            for (b in m.bands.indices) {
                val over = ((m.bands[b] - thr) / (1 - thr)).coerceIn(0.0, 1.0)
                held[b] = max(over, held[b] * (0.8 + 0.18 * v["peakHold"]))
                if (held[b] < 0.02) continue
                val a = -PI / 2 + 2 * PI * b / m.bands.size
                val px = g.c + cos(a) * orbit; val py = g.c + sin(a) * orbit
                val r = bloom * (0.6 + 0.4 * held[b] + 0.25 * m.pulse)
                for (y in 0 until g.n) for (x in 0 until g.n) {
                    val d = g.dist(x, y, px, py)
                    if (d < r + 1) out.maxPut(g.n, x, y, soft(r * 0.55, d, r * 0.9) * (0.35 + 0.65 * held[b]))
                }
            }
        }
    }

    val stereoPingPong = effect(
        "stereopingpong", "Ping-pong", "A ball batted left and right on beats; with stereo sound it follows the balance",
        SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(),
        p("dotSize", "Ball size", 0f, 1f, 0.65f),
        p("movementSpeed", "Swing", 0f, 1.5f, 1f),
        p("smoothing", "Smoothing", 0f, 0.95f, 0.75f),
        p("trail", "Trail", 0f, 1f, 0.5f, group = LOOK, unit = "%"),
    ) { g, v ->
        var pos = 0.0
        val trail = FloatArray(g.n * g.n)
        EffectDraw { m, out ->
            // Real stereo moves the ball; with mono sound (the live tap) each beat bats it to the other side.
            val target = if (abs(m.pan) > 0.04f) (m.pan * 3.0).coerceIn(-1.0, 1.0) else if (m.beats % 2 == 0) -0.7 else 0.7
            val keep = v["smoothing"].toDouble() * 0.9
            pos = pos * keep + target * (1 - keep)
            val bx = g.c + pos * g.r * 0.75 * v["movementSpeed"]
            val by = g.c
            val size = g.s(1.5 + v["dotSize"] * 3.0) * (0.75 + 0.35 * max(m.energy, m.pulse))
            val fade = 0.55f + 0.4f * v["trail"]
            for (i in trail.indices) trail[i] *= fade
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val b = soft(size * 0.6, g.dist(x, y, bx, by), size * 0.8) * (0.45 + 0.55 * max(m.energy, m.pulse))
                val k = y * g.n + x
                trail[k] = max(trail[k], b.toFloat())
                out[k] = max(b.toFloat(), trail[k] * v["trail"])
            }
        }
    }

    val checkerboard = effect(
        "checkerboard", "Checkerboard", "A turning checkerboard that swaps its squares on beats",
        SyncDefaults(Follow.BEAT, fadeMs = 200f), LookDefaults(),
        p("squareSize", "Square size", 0f, 1f, 0.5f),
        p("rotationSpeed", "Rotation speed", 0f, 2f, 0.6f),
        p("colorShift", "Swap on beats", 0f, 1f, 0.7f, group = MUSIC, unit = "%"),
    ) { g, v ->
        var rot = 0.0
        var parity = 0
        var sinceSwap = 999
        EffectDraw { m, out ->
            sinceSwap++
            // At most 3 swaps a second: large-area flashing faster than that is unsafe (WCAG 2.3.1).
            if (m.hit && sinceSwap >= FlashGuard.FLASH_GAP && hash01(m.beats, 41) < v["colorShift"]) { parity = 1 - parity; sinceSwap = 0 }
            rot += 0.006 * v["rotationSpeed"] * (0.5 + m.energy)
            val sq = g.s(2 + v["squareSize"] * 4.0).coerceAtLeast(1.0)
            val on = 0.3 + 0.7 * max(m.energy * 0.8f, m.pulse)
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val ang = g.angle(x, y) + rot
                val d = g.dist(x, y)
                val even = Math.floorMod(floor(cos(ang) * d / sq).toInt() + floor(sin(ang) * d / sq).toInt() + parity, 2) == 0
                out[y * g.n + x] = (if (even) on else 0.06).toFloat()
            }
        }
    }

    val hueCycle = effect(
        "huecycle", "Shade cycle", "A brightness sweep around the circle that turns faster with the music",
        SyncDefaults(Follow.ENERGY, fadeMs = 300f), LookDefaults(),
        p("cycleSpeed", "Cycle speed", 0f, 2f, 1f),
        p("saturation", "Depth", 0f, 1f, 0.8f, group = LOOK, unit = "%"),
    ) { g, v ->
        var offset = 0.0
        EffectDraw { m, out ->
            offset = (offset + 0.015 * v["cycleSpeed"] * (0.3 + 2 * m.drive) + 0.05 * m.pulse * v["cycleSpeed"]) % (2 * PI)
            val bright = 0.2 + 0.8 * m.drive
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val hue = wrap((g.angle(x, y) + offset) / (2 * PI), 1.0)
                out[y * g.n + x] = ((1 - v["saturation"] + v["saturation"] * hue) * bright).toFloat()
            }
        }
    }

    val ambisonicRadial = effect(
        "ambisonicradial", "Band ring", "A ring whose radius in each sector follows a band",
        SyncDefaults(Follow.BEAT, fadeMs = 180f), LookDefaults(),
        p("octantCount", "Sectors", 4f, 16f, 8f, step = 1f),
        p("radiusMultiplier", "Radius", 0.4f, 1.2f, 0.95f),
        p("smoothing", "Softness", 0.05f, 1f, 0.45f),
    ) { g, v ->
        val sectors = v.int("octantCount")
        EffectDraw { m, out ->
            val maxR = g.r * v["radiusMultiplier"]
            val width = 0.8 + maxR * v["smoothing"] * 0.5
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val d = g.dist(x, y)
                val pos = wrap(g.angle(x, y)) / (2 * PI) * sectors
                val s0 = pos.toInt() % sectors
                val f = pos - floor(pos)
                // Blend neighbouring sectors so the outline is a smooth closed shape.
                fun r(s: Int) = g.s(2.0) + m.bands[(s % sectors) * m.bands.size / sectors] * (maxR - g.s(2.0))
                val target = r(s0) * (1 - f) + r(s0 + 1) * f
                out[y * g.n + x] = (ringAt(d, target, width) * (0.55 + 0.45 * m.pulse)).toFloat()
            }
        }
    }

    val strobe = effect(
        "strobe", "Strobe", "The whole circle flashes on the beat (at most 3 flashes a second)",
        SyncDefaults(Follow.BEAT, fadeMs = 110f), LookDefaults(brightness = 0.85f),
        EffectParam.choice("every", "Flash on", listOf("Every beat", "Every 2nd", "Every 4th"), 0, MUSIC),
    ) { _, v ->
        var flash = 0.0
        var count = 0
        var since = 999
        val keep = fadeKeep(v[MusicSync.FADE.key])
        val every = intArrayOf(1, 2, 4)[v["every"].toInt()]
        EffectDraw { m, out ->
            since++
            if (m.hit && count++ % every == 0 && since >= FlashGuard.FLASH_GAP) { flash = 1.0; since = 0 } else flash *= keep
            out.fill(flash.toFloat())
        }
    }

    val noiseField = effect(
        "noisefield", "Noise field", "A flowing field that breathes with loudness",
        SyncDefaults(Follow.ENERGY, fadeMs = 260f), LookDefaults(contrast = 1.5f),
        p("noiseScale", "Detail", 0f, 2f, 1f),
        p("flowSpeed", "Flow speed", 0f, 2f, 1f),
    ) { g, v ->
        var t = 0.0
        EffectDraw { m, out ->
            t += 0.03 * v["flowSpeed"] * (0.3 + 1.5 * m.drive)
            val k = (0.1 + v["noiseScale"] * 0.3) * 25.0 / g.n
            val bright = 0.15 + 0.85 * m.drive
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val n = (sin(x * k + t) * cos(y * k * 1.1 - t * 0.7) + sin((x - y) * k * 0.6 + t * 0.5) * 0.5 + 1.5) / 3
                out[y * g.n + x] = (n * bright).toFloat()
            }
        }
    }

    val noteMap = effect(
        "notemap", "Peak columns", "Columns rise where bands are strong and fall slowly",
        SyncDefaults(Follow.ENERGY, fadeMs = 180f), LookDefaults(),
        p("noteRange", "Height", 0.3f, 1f, 1f),
        p("threshold", "Threshold", 0f, 0.8f, 0.3f, unit = "%"),
        p("noteHold", "Hold", 0f, 1f, 0.4f, group = LOOK, unit = "%"),
    ) { g, v ->
        val held = DoubleArray(g.n)
        EffectDraw { m, out ->
            val thr = v["threshold"]
            for (col in 0 until g.n) {
                val band = m.bands[col * m.bands.size / g.n].toDouble()
                val h = if (band > thr) (band - thr) / (1 - thr) * g.n * v["noteRange"] else 0.0
                held[col] = max(h, held[col] * (1 - (1 - v["noteHold"]) * 0.25))
                val rows = floor(held[col]).toInt().coerceAtMost(g.n)
                for (k in 0 until rows) out.put(g.n, col, g.last - k, 0.5 + 0.5 * m.drive)
            }
        }
    }

    val energyNebula = effect(
        "nebula", "Energy nebula", "Soft glowing clouds drifting around, swelling with the bass",
        SyncDefaults(Follow.BASS, fadeMs = 350f), LookDefaults(contrast = 1.3f),
        p("blobCount", "Clouds", 3f, 8f, 5f, step = 1f),
        p("flowIntensity", "Flow", 0f, 2f, 1f),
        p("softness", "Softness", 0f, 1f, 0.6f),
        p("colorShift", "Variation", 0f, 1f, 0.5f, group = LOOK, unit = "%"),
    ) { g, v ->
        var t = 0.0
        val blobs = v.int("blobCount")
        EffectDraw { m, out ->
            t += 0.012 * v["flowIntensity"] * (0.5 + m.drive)
            val size = g.s(3.5 + v["softness"] * 5.0) * (0.8 + 0.3 * m.drive + 0.2 * m.pulse)
            for (blob in 0 until blobs) {
                val bx = g.c + sin(t + blob * 2.1) * g.s(7.0) * cos(t * 0.31 + blob)
                val by = g.c + cos(t * 0.9 + blob * 2.1) * g.s(7.0)
                val shade = 1 - blob * v["colorShift"] * 0.6 / blobs
                for (y in 0 until g.n) for (x in 0 until g.n) {
                    val d = g.dist(x, y, bx, by)
                    if (d < size * 2) out.maxPut(g.n, x, y, exp(-(d * d) / (size * size)) * shade * (0.2 + 0.8 * m.drive))
                }
            }
        }
    }

    /** The classic presets, in their original order. */
    val classic: List<RingtoneEffect> = listOf(
        beatMonitor, pulse, aliveThing, spinny, spectrum, radialSpokes, bassBlobs, trebleSparkles,
        peakDetectors, stereoPingPong, checkerboard, hueCycle, ambisonicRadial, strobe, noiseField,
        noteMap, energyNebula,
    )

    /** Every effect, grouped by [EffectCategory] in its order. */
    val all: List<RingtoneEffect> = (ZoneLayouts.all + CoverEffects.all + MotionEffects.all + RetroEffects.all + CityEffects.all + PlayfulEffects.all + EyeEffects.all + TextEffects.all + RainEffects.all + classic).sortedBy { it.category.ordinal }

    fun byId(id: String): RingtoneEffect? = all.firstOrNull { it.id == id }
}

/** Runs an effect over a whole analysed clip and produces the ringtone light track. */
object TrackGenerator {
    fun generate(
        analysis: AudioAnalysis,
        surface: MatrixSurface,
        effect: RingtoneEffect,
        values: EffectValues = effect.defaults(),
        onProgress: (Float) -> Unit = {},
    ): GlyphTrack {
        val lights = LiveLights(surface, effect, values)
        val rows = List(analysis.frameCount) { f ->
            if (f % FPS == 0) onProgress(f / analysis.frameCount.toFloat())
            lights.next(analysis[f])
        }
        with(Transitions) { Transitions.Spec(values).track(rows, surface) }
        onProgress(1f)
        return GlyphTrack(surface.channelCount, rows)
    }
}

/** Effect output (0..1 per cell) as a row in raw units, dark outside the LED circle. */
internal fun FloatArray.toRow(surface: MatrixSurface): IntArray = IntArray(surface.channelCount) { i ->
    if (surface.isLed(i)) (this[i].coerceIn(0f, 1f) * GlyphTrack.MAX_VALUE).roundToInt() else 0
}
