package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.art
import com.glyphiq.core.ringtone.EffectCategory.TREND
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.t
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import kotlin.math.floor

/**
 * A T. rex from the side, walking on the spot: a foot lands on the beat, and its jaw is flung open to roar. Drawn in
 * parts (skull, jaw, trunk, tail, arm, legs) that move as whole blocks; the pictures give their places on the matrix.
 */
internal object TRexEffect {
    /** How far the mouth is open. */
    private enum class Mouth { SHUT, OPEN, ROAR }

    private const val SKULL_TOP = 2
    private val SKULL = art("""
        ...............#####
        .............########
        ...........###########
        ..........####..######
        ..........####..#######
        .........##############
        .........##############
        .........########.#.#.#""")
    private const val JAW_TOP = 11
    private val JAW = art("""
        ...................#.#
        .............##########
        .............########""")
    private const val TRUNK_TOP = 9
    private val TRUNK = art("""
        .........#####
        .........#####
        ........######
        .......#######
        .....#########
        ...###########
        ...###########
        ...###########
        .....##########
        .....##########""")
    private const val TAIL_TOP = 14
    private val TAIL = art("""
        ###
        .##""")
    private const val ARM_TOP = 15
    private val ARM = art("""
        ..............###
        ................#""")

    /** Where the snout and the chin begin: they swing further than the back of the jaws. */
    private const val SNOUT = 17

    /**
     * One leg's stride, two beats long: down in front (on the beat), under the body, behind it, on its toe, lifted past
     * the other one, reaching out. The other leg is half a stride on.
     */
    private const val LEG_TOP = 17
    private val LEG = listOf("""
        .........######
        ..........#####
        ...........####
        ............###
        .............##
        .............####""", """
        .......######
        .......######
        ........#####
        .........###
        .........##
        .........####""", """
        ......######
        ......######
        ......#####
        ......####
        .......##
        .......####""", """
        ......######
        ......#####
        ......####
        ......###
        .....##
        ......##""", """
        ........#####
        .........#####
        ..........####
        .........###
        .........####""", """
        .........######
        ...........#####
        ............####
        .............##
        .............####""").map(::art)

    private val SMALL_SKULL = art("""
        .....####
        ....##.####
        ....########
        ....####.#.#""")
    private const val SMALL_TRUNK_TOP = 4
    private val SMALL_TRUNK = art("""
        ....####
        ....####
        ....####
        ...#####
        .#######
        .#######""")
    private const val SMALL_JAW_TOP = 5
    private val SMALL_JAW = art("""
        ....#######
        ....######""")
    private const val SMALL_LEG_TOP = 10
    private val SMALL_NEAR = listOf("""
        ......##
        ......###""", """
        ....##
        ....###""", """
        ...##
        ...###""", """
        ..##
        ..###""", """
        ....###""", """
        ......###""").map(::art)
    private val SMALL_FAR = listOf("""
        .......#
        .......##""", """
        .....#
        .....##""", """
        ....#
        ....##""", """
        ...#
        ...##""", """
        .....##""", """
        .......##""").map(::art)

    /** Draws [rows] from row [top] down, each LED moved by [down] LEDs for its column but never above row [highest]; [flip] mirrors it. */
    private inline fun MatrixCanvas.part(rows: List<String>, top: Int, b: Int, flip: Boolean, highest: Int = 0, down: (x: Int) -> Int) {
        rows.forEachIndexed { dy, row ->
            for (x in row.indices) if (row[x] == '#') set(if (flip) size - 1 - x else x, (top + dy + down(x)).coerceAtLeast(highest), b)
        }
    }

    private fun MatrixCanvas.big(near: Int, mouth: Mouth, dip: Int, wag: Int, b: Int, flip: Boolean) {
        part(LEG[(near + 3) % 6], LEG_TOP, MID, flip) { 0 }
        part(LEG[near], LEG_TOP, b, flip) { 0 }
        part(TRUNK, TRUNK_TOP, b, flip) { dip }
        part(TAIL, TAIL_TOP, b, flip) { dip + wag }
        val roar = mouth == Mouth.ROAR
        part(ARM, ARM_TOP, b, flip) { dip + if (roar) 1 else 0 }
        part(JAW, JAW_TOP, b, flip) { x -> dip + if (roar && x >= SNOUT) 1 else 0 }
        // The skull keeps its height as the body dips under it: the neck takes the step.
        part(SKULL, SKULL_TOP, b, flip, highest = SKULL_TOP) { x -> if (mouth == Mouth.SHUT) 1 else if (roar && x >= SNOUT) -1 else 0 }
    }

    private fun MatrixCanvas.small(near: Int, mouth: Mouth, wag: Int, b: Int, flip: Boolean) {
        part(SMALL_FAR[(near + 3) % 6], SMALL_LEG_TOP, MID, flip) { 0 }
        part(SMALL_NEAR[near], SMALL_LEG_TOP, b, flip) { 0 }
        part(SMALL_TRUNK, SMALL_TRUNK_TOP, b, flip) { 0 }
        val open = mouth != Mouth.SHUT
        // The jaw drops, and for a roar the head goes up and a lower tooth shows; the arm drops to keep a dark line under the jaw.
        part(SMALL_JAW, SMALL_JAW_TOP, b, flip) { if (open) 1 else 0 }
        val roar = mouth == Mouth.ROAR
        part(SMALL_SKULL, 0, b, flip) { if (roar) 0 else 1 }
        if (roar) set(if (flip) size - 11 else 10, 5, b)
        for (x in 8..9) set(if (flip) size - 1 - x else x, if (open) 9 else 8, b)
        set(if (flip) size - 1 else 0, 8 + wag, b)
    }

    private val ROARS = listOf(1, 2, 4)
    private val STEPS = listOf(0.5, 1.0, 2.0)

    val tRex = festive(
        "trend-t-rex", "T. rex", "A T. rex stomps along, a heavy step on the beat, and throws its jaws open to roar",
        TREND,
        choice("roar", "Roars", listOf("Every beat", "Every 2 beats", "Every 4 beats"), 1, MUSIC),
        choice("pace", "Pace", listOf("Stroll", "Walk", "Run"), 1, MUSIC),
        toggle("left", "Faces left", false, LOOK),
    ) { g, v ->
        val every = ROARS[v.int("roar")]
        val steps = STEPS[v.int("pace")]
        val flip = v.flag("left");
        { m ->
            canvas {
                val walk = m.t * steps
                val pose = floor(walk * 3).toInt().mod(6)
                val roaring = m.clock % every == 0
                val mouth = when {
                    roaring && m.phase < 0.62f -> Mouth.ROAR
                    // Closing again, or a snap on a beat without a roar.
                    m.phase < if (roaring) 0.8f else 0.3f -> Mouth.OPEN
                    else -> Mouth.SHUT
                }
                // The tail swings over with each step, a moment after the foot.
                val swing = floor(walk - 0.33).toInt().mod(2)
                val b = beat(m, 0.62)
                if (g.compact) small(pose, mouth, -swing, b, flip) else big(pose, mouth, if (pose % 3 == 0) 1 else 0, if (swing == 0) 0 else -1, b, flip)
            }
        }
    }
}
