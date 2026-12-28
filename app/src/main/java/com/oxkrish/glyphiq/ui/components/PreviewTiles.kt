package com.oxkrish.glyphiq.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.LedLook
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.LiveLights
import com.oxkrish.glyphiq.design.MyPicture
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.Tunable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

// The effect picker's previews: one clock for all, recorded loops or live tiles, drawn on the GPU.
/** What the music sounds like right now, or null when nothing plays (previews then run a demo beat). */
fun interface HeardSource {
    fun heard(): AudioFeatures?
}

/**
 * One clock for every preview on screen, 30 times a second. Recorded tiles ([ClipTile], the
 * default) just show their next frame. Live tiles ([LiveTile], with "Live previews" on) take the
 * current sound once (or [DemoGroove]) and step twice, as the live service does at 60 Hz.
 * Tiles register while composed, so a scrolled-away tile costs nothing.
 */
internal class PreviewHub(val surface: MatrixSurface) {
    val tiles = LinkedHashSet<PreviewTile>()
    val dots = DotLook(surface)
    var hearing by mutableStateOf(false)
}

/**
 * A preview drawn by [HubTile]. [row] is raw 0..4095; [version] changes with it and is read only
 * while drawing, so a new frame redraws the tile without recomposing anything.
 */
internal abstract class PreviewTile {
    var row: IntArray? = null
        protected set
    var version by mutableIntStateOf(0)
        protected set

    /** Live tiles compute a 60 Hz step from the sound; recorded ones ignore it. */
    open val live: Boolean get() = false
    open fun step(features: AudioFeatures) {}

    /** Shows the frame due at 60 Hz step [step]. */
    abstract fun publish(step: Long)
}

/** An effect or show computed on the hub's sound as it plays: exact, but costs CPU per tile. */
internal class LiveTile(private val make: (AudioFeatures) -> IntArray) : PreviewTile() {
    private var pending: IntArray? = null
    override val live get() = true

    override fun step(features: AudioFeatures) {
        pending = make(features)
    }

    override fun publish(step: Long) {
        val r = pending ?: return
        if (row != null && r.contentEquals(row)) return // unchanged: no redraw
        row = r
        version++
    }
}

/** A recorded loop ([PreviewClips]) played back: nearly free once recorded. Blank until it's ready. */
internal class ClipTile : PreviewTile() {
    var clip: PreviewClips.Clip? = null
    private var shown = -1

    override fun publish(step: Long) {
        val c = clip ?: return
        val i = ((step / 2) % c.frames).toInt() // clips hold every second 60 Hz step
        if (i == shown) return
        shown = i
        row = c.frame(i, row)
        version++
    }
}

/**
 * Short loops of every preview, recorded once per process on a background thread: a few seconds
 * warm-up, then [SECONDS] s at 30 fps (whole bars of the demo beat, so the loop seam is on a
 * downbeat). Stored as one byte per channel (raw / 16), ~75 KB a clip.
 */
internal object PreviewClips {
    const val SECONDS = 4.0
    const val WARM_UP_STEPS = 120

    class Clip(private val data: ByteArray, private val channels: Int) {
        val frames = data.size / channels

        /** Frame [i] in raw units, written into [reuse] when it fits. */
        fun frame(i: Int, reuse: IntArray?): IntArray {
            // A fresh array per frame would do, but the tile only keeps the latest: reuse it.
            val out = if (reuse != null && reuse.size == channels) reuse else IntArray(channels)
            val base = i * channels
            for (c in 0 until channels) out[c] = GlyphBrightness.coreToRaw(data[base + c].toInt() and 0xFF)
            return out
        }
    }

    /** About 75 KB a clip, and every settings change is a new key: keep the most recently used. */
    private const val KEEP = 160
    private val clips = object : LinkedHashMap<String, Deferred<Clip>>(KEEP, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<Clip>>) = size > KEEP
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(2))

    /**
     * The clip for [key], [seconds] long after [warmUp] 60 Hz steps, recording it with [next] (one
     * 60 Hz step per call, in order) the first time.
     */
    suspend fun get(key: String, channels: Int, seconds: Double = SECONDS, warmUp: Int = WARM_UP_STEPS, next: (step: Long) -> IntArray): Clip =
        synchronized(clips) { clips.getOrPut(key) {
            scope.async {
                repeat(warmUp) { next(it.toLong()) }
                val frames = (seconds * 30).toInt().coerceAtLeast(1)
                val data = ByteArray(frames * channels)
                for (f in 0 until frames) {
                    next(warmUp + 2L * f)
                    val row = next(warmUp + 2L * f + 1)
                    for (c in 0 until channels) data[f * channels + c] = GlyphBrightness.rawToCore(row[c]).toByte()
                }
                Clip(data, channels)
            }
        } }.await()
}

@Composable
internal fun rememberPreviewHub(surface: MatrixSurface, source: HeardSource?): PreviewHub {
    val hub = remember(surface) { PreviewHub(surface) }
    val latest by rememberUpdatedState(source)
    LaunchedEffect(hub) {
        stepTicks { steps, due ->
            if (hub.tiles.any { it.live }) {
                val heard = latest?.heard()
                hub.hearing = heard != null
                for (s in 0 until steps) {
                    val features = heard ?: DemoGroove.at(due - steps + s + 1)
                    for (t in hub.tiles) if (t.live) t.step(features)
                }
            } else {
                hub.hearing = false
            }
            for (t in hub.tiles) t.publish(due)
        }
    }
    return hub
}

/**
 * How the effect picker previews its items ([T]): the name of an item's recorded loop, how long
 * the loop is, and a player that steps it at 60 Hz (raw 0..4095 rows), called in order.
 */
interface TilePreviews<T : Tunable> {
    /** Whether the previews can follow the music playing (the sheet then offers "Live previews"). */
    val music: Boolean
    fun key(item: T, values: EffectValues): String
    fun seconds(item: T, values: EffectValues): Double = PreviewClips.SECONDS
    val warmUp: Int get() = PreviewClips.WARM_UP_STEPS
    fun player(item: T, values: EffectValues, surface: MatrixSurface): (AudioFeatures) -> IntArray
}

/** The music effects: on the demo beat, or live on the music playing. */
object EffectTiles : TilePreviews<RingtoneEffect> {
    override val music = true
    override fun key(item: RingtoneEffect, values: EffectValues) = "effect|${item.id}|${values.toMap()}|${values.text}" +
        if (item.ownPicture) "|${System.identityHashCode(MyPicture.cover.value)}" else ""
    override fun player(item: RingtoneEffect, values: EffectValues, surface: MatrixSurface): (AudioFeatures) -> IntArray =
        LiveLights(surface, item, MyPicture.on(item, values))::next
}

/**
 * A preview of [item]: a recorded loop (on the demo beat, for music effects), or with [live]
 * computed as it plays on the hub's sound (the music playing, when there is any).
 */
@Composable
internal fun <T : Tunable> ItemPreview(hub: PreviewHub, previews: TilePreviews<T>, item: T, values: EffectValues, live: Boolean, modifier: Modifier) {
    val tile = if (live) {
        remember(item, values) { LiveTile(previews.player(item, values, hub.surface)) }
    } else {
        val key = previews.key(item, values)
        remember(key) { ClipTile() }.also { t ->
            LaunchedEffect(key) {
                val play = previews.player(item, values, hub.surface)
                // Per matrix size too: a simulated phone records its own clips.
                t.clip = PreviewClips.get("${hub.surface.size}|$key", hub.surface.channelCount, previews.seconds(item, values), previews.warmUp) { play(DemoGroove.at(it)) }
            }
        }
    }
    HubTile(hub, tile, modifier)
}

/** Draws [tile] (registered with [hub] while composed) as dots on the matrix face. */
@Composable
private fun HubTile(hub: PreviewHub, tile: PreviewTile, modifier: Modifier) {
    DisposableEffect(tile) {
        hub.tiles += tile
        onDispose { hub.tiles -= tile }
    }
    val dots = hub.dots
    Spacer(
        modifier.aspectRatio(1f)
            .graphicsLayer() // its own layer: a new frame re-records only this tile
            .drawWithCache {
                val layout = dots.layout(size.width)
                val gpu = dots.gpuDots(layout) // null if the shader can't be made: then circles, as before
                onDrawBehind {
                    tile.version // read here, so a new frame invalidates only the drawing
                    drawPath(layout.face, Color.Black)
                    val row = tile.row
                    if (gpu != null) {
                        dots.draw(gpu, drawContext.canvas.nativeCanvas, layout, row)
                    } else {
                        drawPath(layout.off, dots.offColor)
                        if (row != null) for (i in layout.channels.indices) {
                            val v = row[layout.channels[i]]
                            if (v > 0) drawCircle(dots.colors[v], layout.radius, layout.centres[i])
                        }
                    }
                }
            },
    )
}

/**
 * What every tile shares: LED positions per drawn size, and LED colours by raw value. Tiles don't
 * use [com.oxkrish.glyphiq.ui.GlyphSurfacePreview]: they draw raw rows as they come, with no
 * [com.glyphiq.core.render.GlyphFrame] per frame.
 *
 * Tiles draw their dots on the GPU ([MatrixDots]): one draw call a tile. Drawing every LED as its own
 * circle kept the render thread busy for ~5-10 ms a frame with a dozen tiles on screen, which is what
 * made the sheet lag.
 */
internal class DotLook(private val surface: MatrixSurface) {
    /** Colour of each raw value 0..4095, through the shared [LedLook] curve. */
    val colors: Array<Color> = Array(GlyphTrack.MAX_VALUE + 1) { raw ->
        val g = LedLook.grey(GlyphBrightness.rawToCore(raw)) / 255f
        Color(g, g, g)
    }
    val offColor: Color = Color(LedLook.OFF_GREY / 255f, LedLook.OFF_GREY / 255f, LedLook.OFF_GREY / 255f)

    /** [MatrixDots] texel of each raw value. */
    private val texels = IntArray(GlyphTrack.MAX_VALUE + 1) { raw ->
        if (raw == 0) MatrixDots.OFF else MatrixDots.lit(LedLook.grey(GlyphBrightness.rawToCore(raw)))
    }

    class Layout(
        val width: Float, val face: Path, val off: Path, val channels: IntArray, val centres: Array<Offset>,
        val radius: Float, val cell: Float,
    )

    private val layouts = HashMap<Float, Layout>()

    fun layout(width: Float): Layout = layouts.getOrPut(width) {
        val leds = surface.leds
        val cell = width / (surface.size + 2)
        val radius = cell * 0.41f
        val centres = Array(leds.size) { Offset((leds[it].x + 1.5f) * cell, (leds[it].y + 1.5f) * cell) }
        val off = Path()
        for (c in centres) off.addOval(Rect(c, radius))
        val face = Path().apply { addOval(Rect(0f, 0f, width, width)) }
        Layout(width, face, off, IntArray(leds.size) { leds[it].channel }, centres, radius, cell)
    }

    /** A tile's GPU drawing for [layout], or null where runtime shaders aren't available. */
    fun gpuDots(layout: Layout): MatrixDots? = runCatching { MatrixDots(surface, layout.cell, layout.radius, layout.radius) }.getOrNull()

    /** Draws [row] (raw 0..4095, null = all unlit) with [dots]. */
    fun draw(dots: MatrixDots, canvas: android.graphics.Canvas, layout: Layout, row: IntArray?) =
        dots.draw(canvas, layout.width) { ch -> if (row == null) MatrixDots.OFF else texels[row[ch].coerceIn(0, GlyphTrack.MAX_VALUE)] }
}
