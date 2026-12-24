package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// Objects drawn by more than one look, toy or effect: an hourglass, a vinyl record and the record.

private const val SAND = 210
private const val BULB = 9.0

/** The hourglass's inside half-width at [d] rows from its neck. */
private fun glassWidth(d: Double) = 0.9 + 0.7 * d

/**
 * An hourglass in the middle: [bottom] and [top] are how full each bulb is (0..1), the top's sand
 * at [topSand] brightness (0 = not drawn); grains trickle through the neck while [falling]; the
 * glass outline at [glass] (0 = none). [angle] turns it (radians), for a flip. Sand glints.
 */
internal fun MatrixCanvas.hourglass(top: Double, bottom: Double, t: Long, falling: Boolean, glass: Int, topSand: Int = SAND, angle: Double = 0.0) {
    if (surface.compact) return smallHourglass(top, bottom, t, falling, glass, topSand, angle)
    val cs = cos(angle)
    val sn = sin(angle)
    val pile = bottom.coerceIn(0.0, 1.0) * BULB
    val left = top.coerceIn(0.0, 1.0) * BULB
    for (y in 0 until size) for (x in 0 until size) {
        // The point of the upright glass this LED shows.
        val u = cs * (x - center) + sn * (y - center)
        val dy = -sn * (x - center) + cs * (y - center)
        val d = abs(dy)
        val w = glassWidth(minOf(d, BULB))
        val side = abs(u) / glassWidth(BULB)
        val v = when {
            glass > 0 && d <= BULB && abs(abs(u) - w - 0.7) < 0.5 -> glass
            glass > 0 && d in BULB + 0.4..BULB + 1.3 && abs(u) <= w + 1.2 -> glass
            abs(u) >= w || d > BULB -> 0
            // The pile: higher in the middle, like a mound.
            dy > 0.5 && BULB - dy < pile * (1.15 - 0.35 * side) -> SAND
            // What's left on top, sitting on the neck with a dip where it drains.
            dy < -0.5 && topSand > 0 && d < left * (1.1 - 0.25 * (1 - side)) -> topSand
            // Grains falling down the middle, from the neck to the pile.
            falling && abs(u) < 0.6 && dy > -0.5 && BULB - dy > pile * 1.15 - 0.5 ->
                if (((dy - t / 45.0) % 2.4 + 2.4) % 2.4 < 1.2) 255 else 0
            else -> 0
        }
        if (v == 0) continue
        // Sand glints: now and then a grain catches the light.
        val glint = v == SAND && hash01(x * 31 + y, (t / 140).toInt()) > 0.94
        light(x, y, if (glint) 255 else v)
    }
}

/**
 * A clean vinyl record for small lights: a lit rim, [rings] grooves (1..3, evenly spaced) and a
 * round label with its spindle hole. The spin shows as one dark gap in each groove, lined up like
 * a reflection, turned [turns] (whole turns). Grooves are lit from the outside in over [grooves]
 * (0..1, a partial one round from 12 o'clock), the rest at [track] (0 = dark). [arm] (0 = resting
 * at the edge, 1 = near the label) adds a tonearm from the top right; null leaves it out.
 * Every part is one LED wide and one brightness, so it stays whole at full contrast.
 */
internal fun MatrixCanvas.vinyl(turns: Double, grooves: Double, track: Int, arm: Double?, rings: Int = 2) {
    if (surface.compact) return smallVinyl(turns, grooves, track, arm, rings)
    val k = size / 25.0
    val n = rings.coerceIn(1, 3)
    val radii = DoubleArray(n) { i -> if (n == 1) 7.0 else 8.8 - i * (8.8 - 4.8) / (n - 1) }
    val lit = grooves.coerceIn(0.0, 1.0) * n
    rim(VINYL)
    for (y in 0 until size) for (x in 0 until size) {
        val r = hypot(x - center, y - center) / k
        if (r < 0.8) continue // the spindle hole
        if (r < 2.4) { light(x, y, VINYL); continue } // the label
        val i = radii.indexOfFirst { if (k == 1.0) onHoop(x - center, y - center, it) else abs(r - it) < 0.5 }
        if (i < 0) continue
        val at = turnsAt(x, y)
        val gap = abs(wrap(at - turns + 0.5, 1.0) - 0.5) * 2 * PI * radii[i] < 1.1
        if (gap) continue
        val part = (lit - i).coerceIn(0.0, 1.0)
        val v = if (part >= 1 || (part > 0 && at < part)) VINYL else track
        if (v > 0) light(x, y, v)
    }
    if (arm == null) return
    // The tonearm: pivot at the top right, swinging in over the record.
    val pivotX = center + 8.5 * k
    val pivotY = center - 8.5 * k
    val angle = (95 + 45 * arm.coerceIn(0.0, 1.0)) * PI / 180
    val len = 10.5 * k
    var s = 0.0
    while (s <= 1.0) {
        disc(0.4, VINYL, pivotX + len * cos(angle) * s, pivotY + len * sin(angle) * s)
        s += 0.04
    }
    disc(0.9, VINYL, pivotX, pivotY)
}

private const val VINYL = 230

/** Groove radii of a record on the 25-wide matrix, outermost first (scaled for other sizes). */
internal val RECORD_GROOVES = doubleArrayOf(10.4, 8.9, 7.4, 5.9, 4.4)

/**
 * The record every look, toy and effect draws. Turned [turns] (whole turns: the label's notch and
 * the grooves' texture). Each groove i (0 = outermost) is lit by [lit] (0..1, given the groove and
 * how far round the point is, in turns from 12 o'clock) up to [shine], between [track] and full.
 * The sheen sits at [sheen] turns (two opposite highlights; turn it for a spinning shine).
 * [label] draws the label with its notch; [arm] (0 = resting at the edge, 1 = near the label)
 * adds the tonearm from the top right, null leaves it out; [rim] lights the outline. [sharp] draws
 * one-LED grooves with no soft edges or faint dips (for crisp lights, where a soft sliver would stand alone).
 * A small matrix gets its own drawing ([smallRecord]).
 */
internal fun MatrixCanvas.record(
    turns: Double,
    lit: (groove: Int, at: Double) -> Double,
    track: Int = 0,
    shine: Double = 1.0,
    sheen: Double = 0.0,
    arm: Double? = null,
    t: Long = 0,
    label: Boolean = true,
    rim: Int = 0,
    sharp: Boolean = false,
) {
    if (surface.compact) return smallRecord(turns, lit(2, 0.0), shine, arm != null, label, rim)
    val spin = 2 * PI * turns
    val k = size / 25.0
    for (y in 0 until size) for (x in 0 until size) {
        val r = hypot(x - center, y - center) / k
        val a = atan2(y - center, x - center)
        when {
            r < 0.8 -> {} // the spindle hole
            r < 3.3 -> if (label) {
                // The label, with a dark notch that turns with the record.
                val off = abs(wrap(a - spin + PI) - PI)
                if (off >= 0.55 || r <= 1.4) light(x, y, 200)
            }
            else -> RECORD_GROOVES.forEachIndexed { i, ring ->
                val cover = (0.95 - abs(r - ring)).coerceIn(0.0, 1.0).let { if (sharp) if (it >= 0.5) 1.0 else 0.0 else it }
                if (cover <= 0) return@forEachIndexed
                // A lit groove: its sheen stays where the light is, while its texture turns with the record.
                val texture = 0.62 + 0.38 * cos(3 * (a - spin))
                val glare = exp(-(wrap(a + PI / 4 - 2 * PI * sheen, PI) - PI / 2).let { it * it } / 0.12)
                val bright = (shine * (150 * texture + 105 * glare)).coerceIn(if (sharp) 80 * shine else 0.0, 255.0)
                val l = lit(i, turnsAt(x, y)).coerceIn(0.0, 1.0)
                val v = when { l >= 1 -> bright; l <= 0 -> track.toDouble(); else -> track + (bright - track) * l }
                if (v > 0) light(x, y, (v * cover).roundToInt())
            }
        }
    }
    if (rim > 0) rim(rim)
    if (arm == null) return
    // The tonearm: pivot top right, swinging inward; a bright head where the stylus sits, twinkling.
    val pivotX = center + 8.5 * k
    val pivotY = center - 7.5 * k
    val angle = (80 + 60 * arm.coerceIn(0.0, 1.0)) * PI / 180
    val sx = pivotX + 11 * k * cos(angle)
    val sy = pivotY + 11 * k * sin(angle)
    var s = 0.0
    while (s <= 1.0) {
        disc(0.45, 235, pivotX + (sx - pivotX) * s, pivotY + (sy - pivotY) * s)
        s += 0.05
    }
    disc(1.0, 255, pivotX, pivotY)
    disc(0.9, (200 + 55 * sin(t / 90.0)).roundToInt(), sx, sy)
}

/**
 * The record on a small matrix: the outline, a round label with its spindle hole and, between
 * them, one groove whose two opposite glints turn in 16 clean steps, longer the more it is [lit]
 * (0..1). The [arm] comes down the right side with its head on the groove, dark round it.
 */
private fun MatrixCanvas.smallRecord(turns: Double, lit: Double, shine: Double, arm: Boolean, label: Boolean, rim: Int) {
    val level = (255 * shine).roundToInt()
    val pose = floor(turns * 16) / 16
    val half = 0.08 + 0.06 * lit.coerceIn(0.0, 1.0)
    circle(9, level)
    for (y in 0 until size) for (x in 0 until size) if (abs(wrap(turnsAt(x, y) - pose + 0.25, 0.5) - 0.25) > half) set(x, y, 0)
    if (label) { ball(5, level); cut(mid, mid) }
    if (rim > 0) rim(rim)
    if (!arm) return
    cut(9, 2, 2, 9)
    rect(10, 2, 2, 2)
    rect(10, 4, 1, 4)
    light(9, 8)
    light(9, 9)
}
