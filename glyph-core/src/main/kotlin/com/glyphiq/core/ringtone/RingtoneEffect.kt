package com.glyphiq.core.ringtone

import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.ParamGroup.SHAPE
import kotlin.math.roundToInt

/** The sections of the effect picker, in order. */
enum class EffectCategory(val label: String) {
    MUSIC("Music"),
    COVER("Album art and pictures"),
    MOTION("Motion"),
    RETRO("Retro"),
    CITY("City"),
    WHEELS("Car wheels"),
    PLAYFUL("Playful"),
    DANCE("Dancers"),
    TREND("Popular"),
    EYES("Eyes"),
    HOLIDAY("Holidays"),
    INDIA("Festivals of India"),
    FLAGS("Flags"),
    TEXT("Text"),
    CLASSIC("Classic"),
}

/**
 * A light effect. Its settings are its own shape and look settings, then the shared ones:
 * Look (brightness, contrast, background glow) and Music sync (react, follow, sensitivity, fade),
 * whose starting values are tuned per effect ([sync], [look]). Then its own music settings.
 *
 * Every effect runs the same pipeline: [MusicSync] turns the audio into a [MusicPulse], the
 * effect draws from it, the shared [Spin] turns it and the shared [Look] stage finishes the frame.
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
    /** Which way it turns by itself, for the Spin setting. */
    val turn: Turn = if (defaultText == null) Turn.STILL else Turn.NEVER,
) : Tunable {

    override val section: String get() = category.label

    /** Shows a picture the user picked ([EffectValues.cover]) rather than the playing song's cover. */
    open val ownPicture: Boolean get() = false

    /** A flash stays at full for its first frames ([FlashGuard]). */
    internal open val wholeFlash: Boolean get() = false

    /** Its Spin is the shared one ([Spin]), not a setting of its own. */
    internal val sharedSpin: Boolean = turn != Turn.NEVER && own.none { it.key == Spin.KEY }

    override val params: List<EffectParam> = own.filter { it.group == ParamGroup.SHAPE } + (if (sharedSpin) listOf(Spin.PARAM) else emptyList()) +
        own.filter { it.group == ParamGroup.LOOK } + MusicSync.lookParams(look) +
        MusicSync.syncParams(sync) + own.filter { it.group == ParamGroup.MUSIC }.map { it.needing(MusicSync.REACT.key, 0.5f) } + Transitions.params()

    init {
        require(params.map { it.key }.toSet().size == params.size) { "$id has two settings with the same key" }
    }

    override fun migrate(stored: Map<String, Float>) = BaseSettings.migrate(stored, BaseSettings.Sharpen.CURVE)

    /** The full pipeline for one run of the effect: music sync, drawing, spin, look. */
    fun renderer(grid: Grid, v: EffectValues): FrameRenderer {
        val sync = MusicSync(v)
        val look = Look(v, grid, wholeFlash)
        val draw = draw(grid, v)
        val spin = Spin.of(this, grid, v)
        return FrameRenderer { frame, a, out ->
            val pulse = sync.update(frame, a)
            draw.draw(pulse, out)
            spin?.apply(pulse, out)
            look.apply(out)
        }
    }

    protected abstract fun draw(grid: Grid, v: EffectValues): EffectDraw
}

/** An effect drawn by [make], with its own settings [own]. [bigOnly]: not offered on a small matrix. */
internal fun effect(
    id: String, title: String, description: String,
    sync: SyncDefaults, look: LookDefaults, vararg own: EffectParam,
    category: EffectCategory = EffectCategory.CLASSIC,
    small: FieldDraw? = null,
    bigOnly: Boolean = false,
    turn: Turn = Turn.STILL,
    ownPicture: Boolean = false,
    wholeFlash: Boolean = false,
    make: (Grid, EffectValues) -> EffectDraw,
) = object : RingtoneEffect(id, title, description, own.toList(), category, sync = sync, look = look, turn = turn) {
    override val ownPicture = ownPicture
    override val wholeFlash = wholeFlash

    override fun fits(surface: GlyphSurface) = !(bigOnly && surface is MatrixSurface && surface.compact)

    override fun draw(grid: Grid, v: EffectValues) = if (small != null && grid.compact) small.on(grid, v) else make(grid, v)
}

/** A setting with a range: the shorthand the effect lists use. */
internal fun p(key: String, label: String, min: Float, max: Float, default: Float, step: Float = 0f, group: ParamGroup = SHAPE, unit: String = "") =
    EffectParam(key, label, min, max, default, step, group = group, unit = unit)

/** A 0..100 % setting (stored 0..1). */
internal fun pct(key: String, label: String, default: Float, group: ParamGroup = SHAPE) =
    EffectParam(key, label, 0f, 1f, default, group = group, unit = "%")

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

/**
 * Runs a ringtone effect live: one call to [next] per 60 Hz frame gives the matrix row in raw
 * units (0..4095, the ringtone and SDK scale), dark outside the LED circle.
 */
class LiveLights(private val surface: MatrixSurface, effect: RingtoneEffect, values: EffectValues = effect.defaults()) {
    private val renderer = effect.renderer(Grid(surface.size), values)
    private val buf = FloatArray(surface.channelCount)
    private var frame = 0

    fun next(features: AudioFeatures): IntArray {
        buf.fill(0f)
        renderer.render(frame, features, buf)
        frame = if (frame == Int.MAX_VALUE) 0 else frame + 1
        return buf.toRow(surface)
    }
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
        return lightsTrack(rows, surface, values, onProgress)
    }
}

/** Finished rows of lights as a track: [values]' In and out applied at its ends, progress reported done. */
internal fun lightsTrack(rows: List<IntArray>, surface: MatrixSurface, values: EffectValues, onProgress: (Float) -> Unit): GlyphTrack {
    with(Transitions) { Transitions.Spec(values).track(rows, surface) }
    onProgress(1f)
    return GlyphTrack(surface.channelCount, rows)
}

/** Effect output (0..1 per cell) as a row in raw units, dark outside the LED circle. */
internal fun FloatArray.toRow(surface: MatrixSurface): IntArray = IntArray(surface.channelCount) { i ->
    if (surface.isLed(i)) (this[i].coerceIn(0f, 1f) * GlyphTrack.MAX_VALUE).roundToInt() else 0
}
