package com.glyphiq.core.ringtone

import com.glyphiq.core.render.art
import com.glyphiq.core.ringtone.EffectCategory.FLAGS
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Flags section: flags that can be told by their shapes alone, as the matrix has no colour. Plain
 * tricolours (France, Germany, Italy...) are left out: in one colour they are all the same three bars.
 * Strong colours are shades: white is brightest, a mid colour half lit, a dark one off. A flag fills the
 * whole round matrix and blows in the wind, harder with the music.
 */
object FlagEffects {
    /** A flag's shade (0..1) at column [x], row [y] of [n] (rows may run past the edge as it waves); [turn] counts beats, for what moves on it. [ey] is the row for an emblem in the middle, which moves as one and keeps its shape. */
    private fun interface Cloth { fun at(x: Int, y: Int, n: Int, turn: Double, beat: Int, ey: Int): Double }

    /** A flag's middle that never moves or changes while the cloth blows: its shade [dx], [dy] LEDs from the middle, below 0 where the cloth shows. */
    private fun interface Emblem { fun at(dx: Int, dy: Int, n: Int): Double }

    private fun flag(id: String, title: String, description: String, vararg own: EffectParam, still: Emblem? = null, cloth: (EffectValues) -> Cloth) = fieldEffect(
        id, title, description, FLAGS, SyncDefaults(Follow.BEAT, fadeMs = 300f), LookDefaults(contrast = 1f),
        pct("wind", "Wind", 0.5f), *own, pct("folds", "Folds of light", 0.6f, LOOK), pct("gust", "Gust on beats", 0.6f, MUSIC),
    ) { g, v ->
        val c = cloth(v)
        var blow = 0.0
        var gust = 0.0;
        { m ->
            gust = gust * 0.93 + (if (m.hit) 0.09 * v["gust"] else 0.0)
            blow += (0.03 + 0.05 * m.energy + gust) * (0.4 + 1.2 * v["wind"])
            val whole = if (g.compact) 0 else (sin(g.c * 0.4 - blow * 2) * v["wind"] * 2.1).roundToInt()
            val turn = m.clock + min(1.0, m.phase * 3.0) // a quick step on each beat
            // Round a fixed emblem, which never dims, the cloth dims little, so the two stay one flag.
            val bright = if (still != null) 0.75 + 0.25 * m.pulse else 0.5 + 0.5 * m.pulse
            // Three bands two LEDs high are told apart by their shades alone, so there the folds stay faint.
            val folds = v["folds"] * if (g.compact && still != null) 0.4 else 1.0
            for (x in 0 until g.n) {
                val out = x / g.last.toDouble() // still at the pole, free at the other end
                val wave = sin(x * (if (g.compact) 0.75 else 0.4) - blow * 2)
                // A small matrix keeps a drawing on the cloth still: there light alone shows the wind. Round a fixed emblem the cloth
                // itself can move, by one LED: it only shows at the sides.
                val high = wave * v["wind"] * 3.4 * (0.25 + 0.75 * out)
                val lift = if (!g.compact) (if (still != null) floor(high).toInt() else high.roundToInt())
                    else if (still != null) (wave * (0.4 + 0.9 * v["wind"])).roundToInt() else 0
                val slope = 0.5 - 0.5 * wave
                val fold = 1 - folds * 0.6 * slope * (0.4 + 0.6 * out) * (0.6 + 0.8 * v["wind"]).coerceAtMost(1.0)
                // Plain bands glide between the LEDs, where whole steps look ragged; a drawing on the cloth would blur, so it steps.
                val between = if (still != null && !g.compact) high - lift else 0.0
                for (y in 0 until g.n) {
                    val e = still?.at(x - g.last / 2, y - g.last / 2, g.n) ?: -1.0
                    put(x, y, if (e >= 0) e else {
                        fun shade(by: Int) = c.at(x, y - by, g.n, turn, m.beats, y - whole)
                        (if (between > 0) shade(lift) * (1 - between) + shade(lift + 1) * between else shade(lift)) * fold * bright
                    })
                }
            }
        }
    }

    private const val DARK = 0.0
    private const val DEEP = 0.2 // a dark colour that must still be seen as cloth
    private const val HALF = 0.42
    private const val WHITE = 1.0

    /** The wheel of India's flag: a round rim, a hub and 8 clean spokes. */
    private val WHEEL = art("""
        ..#####..
        .#..#..#.
        #.#.#.#.#
        #..###..#
        #########
        #..###..#
        #.#.#.#.#
        .#..#..#.
        ..#####..""")
    /** For a small matrix 8 spokes that meet in a solid hub, so that eight even gaps show them: 5 LEDs wide has no room for any, 9 hides the flag. */
    private val SMALL_WHEEL = art("""
        ..###..
        .#.#.#.
        #.###.#
        #######
        #.###.#
        .#.#.#.
        ..###..""")

    /**
     * Saffron, white and green from edge to edge as three shades, the white brightest and the green deepest, waving; in the middle
     * the wheel, the brightest thing, which never moves or changes: a faint light between its spokes stands for the real one's 24.
     */
    private val india = flag(
        "flag-india", "Flag of India", "Independence Day and Republic Day: the saffron, white and green wave in the wind behind the wheel, which stands still in the middle",
        still = Emblem { dx, dy, n ->
            val small = n < 21
            val wheel = if (small) SMALL_WHEEL else WHEEL
            when {
                wheel.getOrNull(dy + wheel.size / 2)?.getOrNull(dx + wheel.size / 2) == '#' -> WHITE
                // Between the spokes a faint light, for the many more the real wheel has.
                hypot(dx.toDouble(), dy.toDouble()) < wheel.size / 2 -> if (small) 0.14 else 0.07
                else -> -1.0
            }
        },
    ) { _ ->
        Cloth { _, y, n, _, _, _ ->
            val small = n < 21
            val band = if (small) 2 else 4 // LEDs from the middle to the white's edge: three equal bands
            val dy = y - n / 2
            // The white stays well under the wheel's light, so that the rim is a clear circle with nothing dark round it.
            // A small matrix drops the faintest light, so its green is brighter.
            if (dy < -band) (if (small) 0.27 else 0.2) else if (dy > band) (if (small) 0.18 else 0.08) else 0.66
        }
    }

    /** Thirteen stripes, one or two LEDs each, and a dark corner of stars. */
    private val usa = flag(
        "flag-usa", "Stars and stripes", "Fourth of July: the stars and stripes blow in the wind, stars twinkling on the beat",
        toggle("stars", "Twinkling stars", true),
    ) { v ->
        Cloth { x, y, n, _, beat, _ ->
            val row = if (n < 21) y else (y + 1).floorDiv(2)
            val wide = if (n < 21) 6 else 13
            if (x < wide && row < 7) {
                val star = if (n < 21) x % 2 == 0 && y % 2 == 1 else y % 3 == 1 && (x + (y / 3) % 2 * 2) % 4 == 2
                val on = !v.flag("stars") || com.glyphiq.core.render.hash01(x * 31 + y, beat) < 0.65
                if (!star || y < 0) DARK else if (on) WHITE else HALF / 2
            } else if (row.mod(2) == 0) 0.75 else DARK
        }
    }

    /** The crosses: white bright, red half lit, the blue ground dark. */
    private val uk = flag("flag-uk", "Union flag", "The United Kingdom's crosses, one over the other, blowing in the wind") { _ ->
        Cloth { x, y, n, _, _, _ ->
            val mid = n / 2
            val dx = abs(x - mid); val dy = abs(y - mid); val near = min(dx, dy); val slant = abs(dx - dy)
            if (n < 21) when { near == 0 -> HALF; near == 1 -> WHITE; slant == 0 -> WHITE; else -> DARK }
            else when { near <= 1 -> HALF; near == 2 -> WHITE; near == 3 -> DARK; slant == 0 -> HALF; slant <= 2 -> WHITE; else -> DARK }
        }
    }

    private val scotland = flag("flag-scotland", "Flag of Scotland", "The Saltire: Scotland's white diagonal cross on a deep ground, blowing in the wind") { _ ->
        Cloth { x, y, n, _, _, _ -> if (abs(abs(x - n / 2) - abs(y - n / 2)) <= (if (n < 21) 0 else 2)) WHITE else DEEP }
    }

    /** The leaf of the real flag: three points on top, two on each side, and under them an almost straight edge with only the stalk below it. */
    private val LEAF = art("""
        .......#.......
        ......###......
        ....#.###.#....
        ....#######....
        .....#####.....
        .#...#####...#.
        .##.#######.##.
        ###############
        ###############
        .#############.
        ..###########..
        ...#########...
        ....#######....
        ...#########...
        .......#.......
        .......#.......
        .......#.......""")
    /** From further away: eight LEDs high, so the bars at its sides are bars and there is cloth between. */
    private val SMALL_LEAF = art("""
        ...#...
        ..###..
        #.###.#
        #######
        .#####.
        ..###..
        ...#...
        ...#...""")

    private val canada = flag("flag-canada", "Flag of Canada", "Canada's maple leaf between its two bars, blowing in the wind and glowing on the beat") { _ ->
        Cloth { x, y, n, _, _, ey ->
            val leaf = if (n < 21) SMALL_LEAF else LEAF
            val lx = x - n / 2 + leaf[0].length / 2; val ly = ey - n / 2 + leaf.size / 2
            val bar = if (n < 21) 2 else 4
            if (x < bar || x >= n - bar) 0.6 else if (leaf.getOrNull(ly)?.getOrNull(lx) == '#') WHITE else DARK
        }
    }

    /** Solid: two crossing outlines one LED wide read as a box. */
    private val SMALL_STAR = art("""
        ...#...
        ..###..
        #######
        .#####.
        #######
        ..###..
        ...#...""")

    private val israel = flag("flag-israel", "Flag of Israel", "Israel's six-pointed star between two stripes, blowing in the wind") { _ ->
        Cloth { x, y, n, _, _, ey ->
            val dx = x - n / 2; val dy = ey - n / 2
            if (n < 21) return@Cloth if (abs(dy) == 5 || SMALL_STAR.getOrNull(dy + 3)?.getOrNull(dx + 3) == '#') WHITE else DARK
            // Two triangles, a LED and a bit wide.
            val star = listOf(1, -1).any { s ->
                val px = dx.toDouble(); val py = (dy * s).toDouble()
                // Distances to the three sides of a triangle pointing up, its middle 3 LEDs from each side.
                val far = max(py, max(-py / 2 + px * 0.866, -py / 2 - px * 0.866))
                abs(far - 3.1) < 0.56
            }
            if (star || abs(y - n / 2) in 8..9) WHITE else DARK
        }
    }

    private val switzerland = flag("flag-switzerland", "Flag of Switzerland", "Switzerland's bold white cross, blowing in the wind and glowing on the beat") { _ ->
        Cloth { x, y, n, _, _, ey ->
            val dx = abs(x - n / 2); val dy = abs(ey - n / 2)
            val wide = if (n < 21) 1 else 2; val long = if (n < 21) 4 else 8
            if (min(dx, dy) <= wide && max(dx, dy) <= long) WHITE else 0.26
        }
    }

    private val sweden = flag("flag-sweden", "Flag of Sweden", "Sweden's Nordic cross, its upright towards the pole, blowing in the wind") { _ ->
        Cloth { x, y, n, _, _, _ ->
            val half = if (n < 21) 0 else 2
            if (abs(y - n / 2) <= half + (if (n < 21) 1 else 0) || (if (n < 21) x in 3..5 else abs(x - 8) <= half)) WHITE else DEEP
        }
    }

    private val greece = flag("flag-greece", "Flag of Greece", "Greece's nine stripes and the white cross in the corner, blowing in the wind") { _ ->
        Cloth { x, y, n, _, _, _ ->
            if (n < 21) {
                if (x < 7 && y < 7) (if (x == 3 || y == 3) WHITE else DARK) else if (y.mod(2) == 1) 0.75 else DARK
            } else {
                val row = ((y + 1) / 3.0).let { kotlin.math.floor(it) }.toInt()
                if (x < 14 && y < 14) (if (abs(x - 7) <= 1 || abs(y - 7) <= 1) WHITE else DARK) else if (row.mod(2) == 1) 0.75 else DARK
            }
        }
    }

    private val japan = flag("flag-japan", "Flag of Japan", "Japan's rising sun disc on a pale ground, blowing in the wind and glowing on the beat") { _ ->
        Cloth { x, y, n, _, _, ey -> if (hypot(x - n / 2.0 + 0.5, ey - n / 2.0 + 0.5) <= (if (n < 21) 3.5 else 7.5)) WHITE else 0.16 }
    }

    val all: List<RingtoneEffect> = listOf(india, usa, uk, scotland, canada, israel, switzerland, sweden, greece, japan)
}
