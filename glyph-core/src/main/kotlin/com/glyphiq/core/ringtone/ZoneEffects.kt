package com.glyphiq.core.ringtone

import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What one LED listens to: the loudest part of [lowHz]..[highHz], mapped through the slice
 * [lowPct]..[highPct] % of that level. Below the slice it is off, above it fully on, in between it
 * ramps. Slices are what draw shapes. Give LEDs along a line rising slices and the line grows with
 * the level; give a cell a dither pattern of slices and the cell fills in. [lowPct] == [highPct] is
 * a hard switch. An LED with [lowHz] = 0 stays dark.
 */
data class Zone(val lowHz: Float, val highHz: Float, val lowPct: Float = 0f, val highPct: Float = 100f) {
    companion object {
        val DARK = Zone(0f, 0f)
    }
}

/**
 * A zone effect: a [layout] gives every LED of an n × n matrix a [Zone], and one shared engine
 * animates them. Layouts are geometry, built per matrix size (so they work on any matrix phone)
 * and per the effect's own shape settings, which the user can change.
 *
 * Engine, per 60 Hz frame:
 * 1. Each distinct frequency range takes the peak of the fine spectrum, scaled by sensitivity and tilt.
 * 2. That value rises instantly and fades exponentially (the shared Fade time).
 * 3. Each LED maps its range's level through its slice, then the beat punch (the followed hits).
 *    Contrast, background glow and brightness are the shared Look stage.
 * 4. With Spin, the picture turns slowly around the centre.
 *
 * Everything is precomputed when the effect starts. Each frame is one pass over the ranges and
 * one over the LEDs, with no allocation.
 */
class ZoneEffect internal constructor(
    id: String,
    title: String,
    description: String,
    /** Old-style fade 0..1 (fraction kept per frame 0.86..0.96), turned into the shared fade time. */
    fade: Float,
    shape: List<EffectParam> = emptyList(),
    /** Its own layout for a small matrix, played by [SmallZones]; null = the same layout reads well there. */
    private val small: SmallLayout?,
    /** How bright it stays between hits, as [ZonePlan.rest]: 1 = the beat only pushes it wider. */
    private val rest: Float = 1f,
    private val layout: (Grid, EffectValues) -> Array<Zone>,
) : RingtoneEffect(
    id, title, description,
    category = EffectCategory.MUSIC,
    own = // The effect's own shape settings first (arms, spokes, cell size...), then the shared ones.
    shape + listOf(
        p("spin", "Spin", -1f, 1f, 0f),
        p("tilt", "Bass ↔ treble", -1f, 1f, 0f, group = ParamGroup.MUSIC),
        pct("punch", "Beat punch", 0.35f, ParamGroup.MUSIC),
    ),
    sync = SyncDefaults(Follow.BEAT, fadeMs = fadeMs(fade)),
    look = LookDefaults(contrast = 2.2f),
) {
    override fun draw(grid: Grid, v: EffectValues): EffectDraw {
        if (grid.compact && small != null) return SmallZones(grid, v, small)
        val zones = layout(grid, v)
        require(zones.size == grid.n * grid.n) { "$id: layout gave ${zones.size} zones" }

        // Distinct ranges -> fine-spectrum bins; each LED -> its range index (-1 = dark).
        val rangeIndex = LinkedHashMap<Long, Int>()
        val ledRange = IntArray(zones.size) { i ->
            val z = zones[i]
            if (z.lowHz <= 0f) -1 else rangeIndex.getOrPut(z.lowHz.toRawBits().toLong() shl 32 or z.highHz.toRawBits().toLong()) { rangeIndex.size }
        }
        val firstBin = IntArray(rangeIndex.size)
        val lastBin = IntArray(rangeIndex.size)
        for (i in zones.indices) {
            val r = ledRange[i]
            if (r < 0) continue
            firstBin[r] = FineSpectrum.binOf(zones[i].lowHz.toDouble())
            lastBin[r] = max(firstBin[r], FineSpectrum.binOf(zones[i].highHz.toDouble()))
        }
        // Tilt: up to ±12 dB across the spectrum, pivoting at about 1 kHz.
        val tilt = v["tilt"]
        val rangeGain = FloatArray(rangeIndex.size) { r ->
            val pos = (firstBin[r] + lastBin[r]) / 2f / FineSpectrum.BINS // 0 = 30 Hz, 1 = 16 kHz
            10f.pow(tilt * (pos - 0.55f) * 1.2f)
        }
        // Slices as subtract-and-scale; an empty slice is a hard switch (infinite scale).
        val sliceLow = FloatArray(zones.size) { min(zones[it].lowPct, zones[it].highPct) / 100f }
        val sliceScale = FloatArray(zones.size) {
            val w = abs(zones[it].highPct - zones[it].lowPct) / 100f
            if (w > 0f) 1f / w else Float.POSITIVE_INFINITY
        }

        val keep = fadeKeep(v[MusicSync.FADE.key]).toFloat() // kept per frame while falling
        val punch = v["punch"]
        val spinPerFrame = v["spin"] * (2 * PI / 600).toFloat() // at most one turn per 10 s
        val n = grid.n
        val mid = grid.c.toFloat()
        val state = FloatArray(rangeIndex.size)
        val lit = FloatArray(zones.size)

        return EffectDraw { m, out ->
            val spec = m.spectrum // sensitivity already applied
            for (r in state.indices) {
                val level = min(1f, spec.maxIn(firstBin[r]..lastBin[r]) * rangeGain[r])
                state[r] = if (level > state[r]) level else keep * state[r] + (1 - keep) * level
            }
            val gain = (rest + (1 - rest) * m.pulse) * (1 + punch * m.pulse * 0.6f)
            for (i in lit.indices) {
                val r = ledRange[i]
                if (r < 0) { lit[i] = 0f; continue }
                val x = (state[r] - sliceLow[i]) * sliceScale[i]
                val on = when {
                    x.isNaN() -> 1f // at a hard switch's threshold
                    x <= 0f -> 0f
                    x >= 1f -> 1f
                    else -> x
                }
                lit[i] = on * gain
            }
            if (spinPerFrame == 0f) {
                lit.copyInto(out)
            } else {
                val angle = m.frame * spinPerFrame
                val c = cos(angle); val s = sin(angle)
                for (y in 0 until n) for (x in 0 until n) {
                    val dx = x - mid; val dy = y - mid
                    val sx = (mid + dx * c + dy * s).roundToInt()
                    val sy = (mid - dx * s + dy * c).roundToInt()
                    out[y * n + x] = if (sx in 0 until n && sy in 0 until n) lit[sy * n + sx] else 0f
                }
            }
        }
    }

    private companion object {
        /** The fade time matching an old per-frame keep of 0.86 + fade / 10. */
        fun fadeMs(fade: Float): Float = (-1000.0 / FPS / ln(0.86 + fade / 10.0) / 10).roundToInt() * 10f
    }
}

/**
 * Glyphiq's zone layouts. Each is geometry: where an LED sits decides which frequencies it hears
 * and how loud it must get to light. Each has its own shape settings, so the same idea can be
 * many pictures (a 3-arm galaxy for the Phone (3) by default, but 2 to 5 arms).
 */
object ZoneLayouts {

    /** [t] in 0..1 across the musical range, as a log frequency. */
    private fun hz(t: Double, from: Double = 35.0, to: Double = 12_000.0) = (from * (to / from).pow(t.coerceIn(0.0, 1.0))).toFloat()

    /** Band [i] of [count] log-spaced bands between [from] and [to] Hz. */
    private fun band(i: Int, count: Int, from: Double = 35.0, to: Double = 12_000.0, lowPct: Float = 0f, highPct: Float = 100f) =
        Zone(hz(i.toDouble() / count, from, to), hz((i + 1.0) / count, from, to), lowPct, highPct)

    /** A slice that switches on when the level reaches [t] (0..1) with a soft edge [soft] wide. */
    private fun grow(t: Double, soft: Double = 0.12): Pair<Float, Float> {
        val lo = (t.coerceIn(0.0, 1.0) * (1 - soft) * 100).toFloat()
        return lo to (lo + soft * 100).toFloat()
    }

    private fun Grid.build(f: (x: Int, y: Int, d: Double, a: Double) -> Zone): Array<Zone> =
        Array(n * n) { i ->
            val x = i % n; val y = i / n
            val d = dist(x, y) / (r + 0.5)
            if (d > 1.02) Zone.DARK else f(x, y, d, angle(x, y))
        }

    /** This file's own hash seed, so its layouts keep the stars and shuffles they were designed with. */
    private fun hash01(a: Int, b: Int) = com.glyphiq.core.render.hash01(a, b, seed = 0x3c6ef372)

    /**
     * Spiral arms winding out of a round core, thinner to the tips, with dark sky at least as wide between them. Bass runs along
     * their inner half, treble to the tips; louder reaches further out. Few bands and a loose wind: ten bands on tight arms were
     * busy in most songs, as their pieces came and went on their own.
     */
    val dotGalaxy = ZoneEffect(
        "spiral", "Dot galaxy",
        "Spiral arms winding out of a bright core, reaching for the tips as the music gets louder", 0.78f,
        listOf(EffectParam.count("arms", "Arms", 2, 5, 3), EffectParam("twist", "Twist", 0.3f, 1.5f, 0.85f)),
        ZoneLayoutsSmall::dotGalaxy, rest = 0.6f,
    ) { g, v ->
        val arms = v.int("arms")
        val twist = v["twist"] * 0.59
        g.build { _, _, d, a ->
            if (d < 0.19) return@build Zone(35f, 100f, 5f, 30f) // kick core
            val phase = wrap((a + PI / 2) / (2 * PI) * arms + d * twist * arms, 1.0)
            val across = abs(phase - 0.5) * 2 / (0.62 - 0.32 * d) // 0 on an arm's spine, 1 at its edge
            if (across >= 1 || d > 0.963) return@build Zone.DARK // no single LED past an arm's tip
            val (lo, hi) = grow(0.6 * d + 0.35 * max(0.0, across - 0.5), 0.2)
            if (d < 0.6) Zone(35f, 480f, lo, hi) else Zone(480f, 12_000f, lo, hi)
        }
    }

    /** Thin spokes mirrored left/right: angle picks the band, length is the level. */
    val glyphBurst = ZoneEffect(
        "sunburst", "Glyph burst", "Mirrored spokes shoot out from a kick core, one band each", 0.65f,
        listOf(EffectParam.count("spokes", "Spokes per side", 5, 12, 9), EffectParam("core", "Core size", 0.1f, 0.35f, 0.18f)),
        ZoneLayoutsSmall::glyphBurst,
    ) { g, v ->
        val spokes = v.int("spokes")
        val core = v["core"].toDouble()
        g.build { _, _, d, a ->
            if (d < core) return@build Zone(35f, 110f, 10f, 60f)
            val folded = abs(a + PI / 2).let { if (it > PI) 2 * PI - it else it } / PI // 0 top, 1 bottom
            val pos = folded * spokes
            val spoke = pos.toInt().coerceAtMost(spokes - 1)
            // Only the middle of each spoke's angle lights, wider towards the rim where LEDs are sparser.
            if (abs(pos - spoke - 0.5) > 0.2 + 0.15 * d) return@build Zone.DARK
            val (lo, hi) = grow((d - core) / (1 - core), 0.1)
            band(spoke, spokes, 50.0, 12_000.0, lo, hi)
        }
    }

    /** Mirrored petals: bass on the inner ring, air on the rim; chords bloom symmetrically. */
    val roseWindow = ZoneEffect(
        "kaleidoscope", "Rose window", "Mirrored petals in rings, bass inside and air on the rim", 0.75f,
        listOf(EffectParam.count("symmetry", "Symmetry", 3, 8, 4), EffectParam.count("rings", "Rings", 2, 4, 3)),
        ZoneLayoutsSmall::roseWindow,
    ) { g, v ->
        val folds = v.int("symmetry") * 2 // mirrored segments around the circle
        val rings = v.int("rings")
        val perRing = 8
        g.build { _, _, d, a ->
            val seg = wrap(a, 2 * PI / folds) / (2 * PI / folds)
            val petal = (min(seg, 1 - seg) * 2 * perRing).toInt().coerceAtMost(perRing - 1)
            val ring = (d * rings).toInt().coerceIn(0, rings - 1)
            val (lo, hi) = grow(abs(d * rings - ring - 0.5) * 1.6, 0.2) // petals swell from their middle
            band(ring * perRing + petal, rings * perRing, 40.0, 14_000.0, lo, hi)
        }
    }

    /** Bars mirrored around the middle row: bass left, treble right. */
    val mirrorBars = ZoneEffect(
        "mirror-bars", "Mirror bars", "Dot columns mirrored around the middle row, bass left, treble right", 0.75f,
        listOf(EffectParam.count("bars", "Bars", 5, 25, 18)), // 13+ bars leave no dark columns between them
        ZoneLayoutsSmall::mirrorBars,
    ) { g, v ->
        val bars = v.int("bars")
        val gaps = bars * 2 <= g.n // room for a dark column between bars
        g.build { x, y, _, _ ->
            val pos = (x + 0.5) * bars / g.n
            val bar = pos.toInt().coerceAtMost(bars - 1)
            if (gaps && pos - bar > 0.6) return@build Zone.DARK
            val (lo, hi) = grow(abs(y - g.c) / (g.r + 0.5))
            band(bar, bars, lowPct = lo, highPct = hi)
        }
    }

    /** One bass level; the lit disc grows with it, in smooth growth or stepped rings. */
    val bassBloom = ZoneEffect(
        "bass-bloom", "Bass bloom", "A disc that swells with the kick and sub-bass; Steps makes it ring by ring", 0.6f,
        listOf(EffectParam.count("steps", "Steps (0 = smooth)", 0, 8, 0)),
        ZoneLayoutsSmall::bassBloom,
    ) { g, v ->
        val steps = v.int("steps")
        g.build { _, _, d, _ ->
            val t = d.pow(1.3).let { if (steps > 0) floor(it * steps) / steps else it }
            val (lo, hi) = grow(t, if (steps > 0) 0.04 else 0.1)
            Zone(30f, 120f, lo, hi)
        }
    }

    /** Concentric rings, each a band, glowing with it. */
    val ripple = ZoneEffect(
        "ripple", "Ripple", "Rings of bands from the centre out; flip it to put the treble inside", 0.7f,
        listOf(EffectParam.count("rings", "Rings", 3, 13, 7), EffectParam.toggle("inside", "Treble inside", false)),
        small = null, // many soft rings: brightness carries the ripple
    ) { g, v ->
        val rings = v.int("rings")
        val flip = v.flag("inside")
        g.build { _, _, d, _ ->
            val ring = (d * rings).toInt().coerceAtMost(rings - 1)
            band(if (flip) rings - 1 - ring else ring, rings, lowPct = 25f, highPct = 90f)
        }
    }

    /** Chunky equaliser bars rising from the bottom of the circle. */
    val dotEq = ZoneEffect(
        "equalizer", "Dot EQ", "Equaliser bars rising from the bottom edge, bass to treble", 0.7f,
        listOf(EffectParam.count("bars", "Bars", 3, 9, 7), EffectParam.toggle("gaps", "Gaps between bars", true)),
        ZoneLayoutsSmall::dotEq,
    ) { g, v ->
        val bars = v.int("bars")
        val gaps = v.flag("gaps")
        val width = g.n / bars.toDouble()
        g.build { x, y, _, _ ->
            val bar = floor(x / width).toInt().coerceAtMost(bars - 1)
            val inBar = x - bar * width
            if (gaps && (inBar < 0.5 || inBar > width - 0.5)) return@build Zone.DARK
            val half = sqrt(max(0.0, (g.r + 0.5).pow(2) - (x - g.c).pow(2))) // column height inside the circle
            val t = ((g.c + half - y) / (2 * half).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
            val (lo, hi) = grow(t, 0.08)
            band(bar, bars, 40.0, 10_000.0, lo, hi)
        }
    }

    /** Cells of a dot screen: each cell's dot swells to solid with its band. Bass in the middle. */
    val halftone = ZoneEffect(
        "halftone", "Halftone", "A print dot screen: each cell's dot swells to solid as its band gets louder", 0.6f,
        listOf(EffectParam.count("cell", "Cell size", 3, 7, 5)),
        ZoneLayoutsSmall::halftone,
    ) { g, v ->
        val cell = v.int("cell")
        // Fill order inside a cell: by distance from its centre, so the dot grows round.
        val fill = (0 until cell * cell).sortedBy { i ->
            val dx = i % cell - (cell - 1) / 2.0; val dy = i / cell - (cell - 1) / 2.0
            dx * dx + dy * dy + 0.01 * i
        }
        val threshold = DoubleArray(cell * cell).also { t -> fill.forEachIndexed { rank, i -> t[i] = rank / (cell * cell - 1.0) } }
        val cells = (g.n + cell - 1) / cell
        // Bands go out from the middle cell: bass in the centre, treble at the edge.
        val order = (0 until cells * cells).sortedBy { c -> g.dist((c % cells + 0.5) * cell - 0.5, (c / cells + 0.5) * cell - 0.5) }
        val rank = IntArray(order.size).also { r -> order.forEachIndexed { k, c -> r[c] = k } }
        g.build { x, y, _, _ ->
            val (lo, hi) = grow(threshold[(y % cell) * cell + x % cell] * 0.92, 0.06)
            band(rank[(y / cell) * cells + x / cell], cells * cells, 40.0, 12_000.0, lo, hi)
        }
    }

    /** A sky of stars, each on its own narrow sliver of the spectrum with its own threshold. */
    val nightSky = ZoneEffect(
        "starfield", "Night sky", "Stars that each answer one sliver of the spectrum; Background glow adds a sky", 0.5f,
        listOf(EffectParam("stars", "Stars", 0.1f, 0.6f, 0.3f)),
        ZoneLayoutsSmall::nightSky,
    ) { g, v ->
        val density = v["stars"]
        g.build { x, y, _, _ ->
            if (hash01(x, y) > density) return@build Zone.DARK
            val lo = hz(hash01(y * 31 + 7, x * 17 + 3), 35.0, 14_000.0)
            val thr = (10 + hash01(x * 5, y * 11) * 40).toFloat()
            Zone(lo, lo * 1.3f, thr, thr + 25)
        }
    }

    /** Horizontal slabs that snap on and off, one band each. */
    val glitch = ZoneEffect(
        "glitch", "Glitch", "Slabs that snap on and off, one band each, in shuffled order", 0.3f,
        listOf(EffectParam.count("height", "Slab height", 1, 4, 2), EffectParam.count("split", "Pieces per slab", 1, 3, 2)),
        ZoneLayoutsSmall::glitch,
    ) { g, v ->
        val height = v.int("height")
        val split = v.int("split")
        val slabs = (g.n + height - 1) / height
        val order = (0 until slabs).sortedBy { hash01(it, 99) }
        g.build { x, y, _, _ ->
            val slab = y / height
            val piece = (x * split / g.n).coerceAtMost(split - 1)
            val thr = 45f + (hash01(slab, 3 + piece) * 20).toFloat()
            band(order[slab] * split + piece, slabs * split, 40.0, 14_000.0, thr, thr + 8) // a short ramp: snaps, yet shaded enough for Contrast and punch
        }
    }

    /** Stripes across the circle at any angle, each a band, glowing with it. */
    val stripes = ZoneEffect(
        "diagonal", "Slant", "Stripes of bands at any angle, bass first", 0.7f,
        listOf(EffectParam("angle", "Angle", 0f, 165f, 45f, step = 15f), EffectParam.count("bands", "Bands", 5, 25, 13)),
        ZoneLayoutsSmall::stripes,
    ) { g, v ->
        val rad = Math.toRadians(v["angle"].toDouble())
        val bands = v.int("bands")
        val ux = sin(rad); val uy = cos(rad) // direction across the stripes; 0° = horizontal rows, bass at the bottom
        g.build { x, y, _, _ ->
            val along = ((x - g.c) * ux + (g.c - y) * uy) / (g.r + 0.5) // -1..1
            band(((along + 1) / 2 * bands).toInt().coerceIn(0, bands - 1), bands, lowPct = 10f, highPct = 75f)
        }
    }

    /** Every LED hears its own random frequency and threshold: a living noise texture. */
    val fizz = ZoneEffect(
        "scatter", "Fizz", "Every LED on its own random frequency and threshold; Pattern reshuffles them", 0.65f,
        listOf(EffectParam.count("pattern", "Pattern", 1, 12, 1)),
        ZoneLayoutsSmall::fizz,
    ) { g, v ->
        val seed = v.int("pattern") * 101
        g.build { x, y, _, _ ->
            val lo = hz(hash01(x * 13 + 1 + seed, y * 7 + 5), 35.0, 14_000.0)
            val thr = (10 + hash01(y * 3 + seed, x * 23) * 60).toFloat()
            Zone(lo, lo * 1.2f, thr, thr + 25)
        }
    }

    /** In picker order. */
    val all: List<RingtoneEffect> = listOf(
        dotGalaxy, glyphBurst, roseWindow, mirrorBars, bassBloom, ripple, dotEq, halftone, nightSky, glitch, stripes, fizz,
    )
}
