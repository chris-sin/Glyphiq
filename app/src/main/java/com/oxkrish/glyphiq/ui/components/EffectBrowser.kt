@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.components

import com.glyphiq.core.device.GlyphBrightness
import androidx.compose.runtime.setValue
import androidx.compose.material3.Switch
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import com.glyphiq.core.render.LedLook
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.LocalAppSettings
import com.oxkrish.glyphiq.ui.PickerView
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.ringtone.matches
import androidx.compose.material3.AssistChip
import kotlinx.coroutines.launch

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
    override fun key(item: RingtoneEffect, values: EffectValues) = "effect|${item.id}|${values.toMap()}|${values.text}"
    override fun player(item: RingtoneEffect, values: EffectValues, surface: MatrixSurface): (AudioFeatures) -> IntArray =
        LiveLights(surface, item, values)::next
}

/**
 * A preview of [item]: a recorded loop (on the demo beat, for music effects), or with [live]
 * computed as it plays on the hub's sound (the music playing, when there is any).
 */
@Composable
private fun <T : Tunable> ItemPreview(hub: PreviewHub, previews: TilePreviews<T>, item: T, values: EffectValues, live: Boolean, modifier: Modifier) {
    val tile = if (live) {
        remember(item, values) { LiveTile(previews.player(item, values, hub.surface)) }
    } else {
        val key = previews.key(item, values)
        remember(key) { ClipTile() }.also { t ->
            LaunchedEffect(key) {
                val play = previews.player(item, values, hub.surface)
                t.clip = PreviewClips.get(key, hub.surface.channelCount, previews.seconds(item, values), previews.warmUp) { play(DemoGroove.at(it)) }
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
                        gpu.draw(drawContext.canvas.nativeCanvas, row)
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
 * Tiles draw their dots on the GPU ([GpuDots]): one draw call a tile. Drawing every LED as its own circle
 * kept the render thread busy for ~5-10 ms a frame with a dozen tiles on screen (each circle is prepared
 * on the CPU), which is what made the sheet lag.
 */
internal class DotLook(private val surface: MatrixSurface) {
    /** Colour of each raw value 0..4095, through the shared [LedLook] curve. */
    val colors: Array<Color> = Array(GlyphTrack.MAX_VALUE + 1) { raw ->
        val g = LedLook.grey(GlyphBrightness.rawToCore(raw)) / 255f
        Color(g, g, g)
    }
    val offColor: Color = Color(LedLook.OFF_GREY / 255f, LedLook.OFF_GREY / 255f, LedLook.OFF_GREY / 255f)

    /** [GpuDots] texel of each raw value: red = grey, green = lit, alpha = an LED is here. */
    private val texels = IntArray(GlyphTrack.MAX_VALUE + 1) { raw ->
        if (raw == 0) OFF_TEXEL else {
            val g = LedLook.grey(GlyphBrightness.rawToCore(raw))
            (0xFF shl 24) or (g shl 16) or (0xFF shl 8)
        }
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
    fun gpuDots(layout: Layout): GpuDots? = runCatching { GpuDots(layout) }.getOrNull()

    /**
     * One tile's dots in one draw call: the LEDs' greys go into a tiny n×n bitmap (one texel per LED), and a
     * shader draws an anti-aliased dot in each cell from it, unlit ones in the off grey.
     */
    inner class GpuDots(private val layout: Layout) {
        private val n = surface.size
        private val pixels = IntArray(n * n)
        private val ledTexel = IntArray(surface.leds.size) { surface.leds[it].y.toInt() * n + surface.leds[it].x.toInt() }
        private val bitmap = androidx.core.graphics.createBitmap(n, n)
        private val paint = android.graphics.Paint().apply {
            shader = android.graphics.RuntimeShader(DOTS_SHADER).apply {
                setInputShader(
                    "leds",
                    android.graphics.BitmapShader(bitmap, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                        .apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_NEAREST },
                )
                setFloatUniform("cell", layout.cell)
                setFloatUniform("n", n.toFloat())
                setFloatUniform("radius", layout.radius)
                val off = LedLook.OFF_GREY / 255f
                setFloatUniform("off", off, off, off)
            }
        }
        /** Called only when the tile has a new frame (or is re-recorded): refreshes the n×n texels and draws. */
        fun draw(canvas: android.graphics.Canvas, row: IntArray?) {
            for (i in ledTexel.indices) {
                pixels[ledTexel[i]] = if (row == null) OFF_TEXEL else texels[row[layout.channels[i]].coerceIn(0, GlyphTrack.MAX_VALUE)]
            }
            bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
            canvas.drawRect(0f, 0f, layout.width, layout.width, paint)
        }
    }

    private companion object {
        /** An unlit LED: alpha = an LED is here, green = 0 (not lit). */
        const val OFF_TEXEL = 0xFF shl 24

        /** AGSL: an anti-aliased dot per cell (one-cell margin), grey from the texel, or the off grey. */
        const val DOTS_SHADER = """
            uniform shader leds;
            uniform float cell;
            uniform float n;
            uniform float radius;
            uniform half3 off;
            half4 main(float2 p) {
                float2 c = floor(p / cell) - 1.0;
                if (c.x < 0.0 || c.y < 0.0 || c.x >= n || c.y >= n) return half4(0.0);
                half4 t = leds.eval(c + 0.5);
                if (t.a < 0.5) return half4(0.0);
                float d = distance(p, (c + 1.5) * cell);
                half a = half(clamp(radius + 0.5 - d, 0.0, 1.0));
                half3 g = t.g > 0.5 ? half3(t.r) : off;
                return half4(g * a, a);
            }
        """
    }
}

/**
 * Every light effect at once, each previewed as a recorded loop (or, with "Live previews" on,
 * live on the music playing or a demo beat), as a grid or a list (the choice is kept in Settings). Picking one selects it and closes the sheet.
 */
@Composable
fun <T : Tunable> EffectBrowserSheet(
    current: T,
    values: EffectValues,
    surface: MatrixSurface,
    heard: HeardSource?,
    all: List<T>,
    previews: TilePreviews<T>,
    title: String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    saved: ((T) -> EffectValues)? = null,
    /** The light effects library, below [all]: folded away until opened, always searched. */
    more: List<T> = emptyList(),
) {
    val settings = LocalAppSettings.current
    val hub = rememberPreviewHub(surface, heard)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val pick: (T) -> Unit = { e ->
        onSelect(e)
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }
    // Stable per effect, so a recomposition never restarts a tile's animation. Text tiles show the current text.
    val defaults = remember(values.text) { (all + more).associate { it.id to (saved?.invoke(it) ?: it.defaults(values)) } }
    val valuesOf = { e: T -> if (e.id == current.id) values else defaults.getValue(e.id) }
    // Search: the list follows the query once typing pauses. It always looks through the library too.
    var query by remember { mutableStateOf("") }
    val searched = rememberDebounced(query)
    var expanded by remember { mutableStateOf(more.any { it.id == current.id }) }
    val searching = searched.isNotBlank()
    val shown = remember(all, searched) { all.filter { it.matches(searched) } }
    val shownMore = remember(more, searched, expanded) { if (expanded || searching) more.filter { it.matches(searched) } else emptyList() }
    // Sections: a heading per category, then its effects; the library's under its own row. Rows = headings and effects, in order.
    val sections = remember(shown, shownMore) {
        shown.groupBy { Heading(it.section) } + shownMore.groupBy { Heading(it.section, library = true) }
    }
    val libraryRow = more.isNotEmpty() && (!searching || shownMore.isNotEmpty())
    val rows = remember(sections, libraryRow) {
        fun rowsOf(library: Boolean) = sections.filterKeys { it.library == library }.flatMap { (heading, items) -> listOf<Any>(heading) + items }
        rowsOf(false) + (if (libraryRow) listOf(LibraryRow) else emptyList()) + rowsOf(true)
    }
    val selectedRow = remember { rows.indexOfFirst { it is Tunable && it.id == current.id }.coerceAtLeast(0) }

    var jumpTo: suspend (Int) -> Unit = {}
    var toTop: suspend () -> Unit = {}
    // A new search starts at the top of what it found (not on opening: that shows the current pick).
    var searchedBefore by remember { mutableStateOf(false) }
    LaunchedEffect(searched) {
        if (searchedBefore) toTop()
        searchedBefore = true
    }
    val live = settings.livePreviews && previews.music
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(settings.title(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                SegmentedChoice(PickerView.entries, settings.pickerView, { it.label }, Modifier.width(150.dp), check = false) {
                    settings.pickerView = it
                }
            }
            if (previews.music) GroupPanel { LivePreviewsRow(hub, live) { settings.livePreviews = it } }
            SearchField(query, { query = it }, "Search ${title.lowercase()}")
            // Jump to a section.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                for ((heading, items) in sections) {
                    AssistChip(
                        onClick = { scope.launch { jumpTo(rows.indexOf(heading)) } },
                        label = { Text("${heading.label} ${items.size}") },
                    )
                }
                if (more.isNotEmpty() && !expanded && !searching) {
                    AssistChip(
                        onClick = { expanded = true; scope.launch { jumpTo(rows.indexOf(LibraryRow)) } },
                        label = { Text("More ${more.size}") },
                    )
                }
            }
        }
        // The list keeps every scroll and fling: a fast swipe never closes the sheet (drag the handle for that).
        // It fills the sheet, so the sheet keeps its height while a search narrows the list.
        Box(Modifier.fillMaxWidth().weight(1f).nestedScroll(KeepScrolls)) {
            if (rows.isEmpty()) {
                NoteText("Nothing matches \u201c${searched.trim()}\u201d. Try another word, like beat, ring or retro.", Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
                return@Box
            }
            val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp)
            when (settings.pickerView) {
                PickerView.GRID -> {
                    val state = rememberLazyGridState(initialFirstVisibleItemIndex = selectedRow)
                    jumpTo = { state.animateScrollToItem(it) }
                    toTop = { state.scrollToItem(0) }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(100.dp),
                        state = state,
                        contentPadding = padding,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(rows, key = ::rowKey, span = { if (it !is Tunable) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { row ->
                            @Suppress("UNCHECKED_CAST")
                            when (row) {
                                is Heading -> SectionHeading(row.label, sections.getValue(row).size)
                                LibraryRow -> LibraryToggle(more.size, expanded || searching, !searching) { expanded = !expanded }
                                else -> (row as T).let { GridTile(hub, previews, it, valuesOf(it), live, it.id == current.id) { pick(it) } }
                            }
                        }
                    }
                }
                PickerView.LIST -> {
                    val state = rememberLazyListState(initialFirstVisibleItemIndex = selectedRow)
                    jumpTo = { state.animateScrollToItem(it) }
                    toTop = { state.scrollToItem(0) }
                    LazyColumn(state = state, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(rows, key = ::rowKey) { row ->
                            @Suppress("UNCHECKED_CAST")
                            when (row) {
                                is Heading -> SectionHeading(row.label, sections.getValue(row).size)
                                LibraryRow -> LibraryToggle(more.size, expanded || searching, !searching) { expanded = !expanded }
                                else -> (row as T).let { ListTile(hub, previews, it, valuesOf(it), live, it.id == current.id) { pick(it) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T : Tunable> GridTile(hub: PreviewHub, previews: TilePreviews<T>, effect: T, values: EffectValues, live: Boolean, selected: Boolean, onClick: () -> Unit) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ItemPreview(
            hub, previews, effect, values, live,
            Modifier.fillMaxWidth().border(BorderStroke(2.dp, ring), CircleShape).padding(3.dp),
        )
        Text(
            effect.title,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun <T : Tunable> ListTile(hub: PreviewHub, previews: TilePreviews<T>, effect: T, values: EffectValues, live: Boolean, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        leadingContent = { ItemPreview(hub, previews, effect, values, live, Modifier.size(64.dp)) },
        headlineContent = { Text(effect.title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { NoteText(effect.description) },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * The "Live previews" switch, saying where the previews' sound comes from. Its own scope: the
 * hub's hearing flag recomposes only this row.
 */
@Composable
private fun LivePreviewsRow(hub: PreviewHub, live: Boolean, onChange: (Boolean) -> Unit) {
    val hearing = live && hub.hearing
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Live previews", style = MaterialTheme.typography.titleMedium)
                if (hearing) LiveDot()
            }
        },
        supportingContent = {
            NoteText(
                when {
                    hearing -> "Following the music that's playing. Can make the phone slower and warmer."
                    live -> "On a demo beat until music plays. Can make the phone slower and warmer."
                    else -> "Off: recorded loops on a demo beat. Turn on to see every effect follow the music."
                },
                Modifier.padding(top = 2.dp),
            )
        },
        trailingContent = { Switch(checked = live, onCheckedChange = onChange) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** Eats what the list leaves over, so the sheet never sees a scroll or fling from it. */
private val KeepScrolls = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

/** A section heading's row in the sheet's list ([library] = one of the library's sections). */
private data class Heading(val label: String, val library: Boolean = false)

/** The row that opens the light effects library. */
private data object LibraryRow

private fun rowKey(row: Any): Any = when (row) {
    is Heading -> "section-${row.library}-${row.label}"
    LibraryRow -> "library"
    is Tunable -> row.id
    else -> row
}

/** Opens or folds the light effects library ([count] effects); while searching it only heads what was found. */
@Composable
private fun LibraryToggle(count: Int, open: Boolean, enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text("More light effects · $count", style = MaterialTheme.typography.titleMedium) },
        supportingContent = { NoteText("Every effect from the Music visualizer, played to a built-in beat") },
        trailingContent = {
            if (enabled) Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, if (open) "Fold" else "Open")
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.padding(top = 16.dp).clip(MaterialTheme.shapes.large).clickable(enabled = enabled, onClick = onClick),
    )
}

/** A section's name over its items. */
@Composable
private fun SectionHeading(label: String, count: Int) {
    Text(
        "$label · $count",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
    )
}
