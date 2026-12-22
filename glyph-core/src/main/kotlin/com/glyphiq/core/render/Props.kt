package com.glyphiq.core.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// Objects drawn by more than one look, toy or effect: an hourglass and a vinyl record.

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
 * A vinyl record turned [turns] (whole turns), its grooves lit from the edge inward over
 * [grooves] (0..1) at up to [shine], the rest at [track] (0 = dark); a label with a notch that
 * shows the spin, a static sheen, and a tonearm from the top right whose stylus is at [arm]
 * (0 = resting at the edge, 1 = near the label).
 */
internal fun MatrixCanvas.vinyl(turns: Double, grooves: Double, track: Int, arm: Double, t: Long, shine: Double = 1.0) {
    val lit = grooves.coerceIn(0.0, 1.0) * RECORD_GROOVES.size
    record(turns, { i, at -> val part = (lit - i).coerceIn(0.0, 1.0); if (part >= 1 || (part > 0 && at < part)) 1.0 else 0.0 }, track, shine, arm = arm, t = t, sharp = true)
}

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
