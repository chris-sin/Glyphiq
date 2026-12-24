package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphScene
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Circles and shapes come out clean on the Phone (3): no single LED sticking out of a straight edge
 * (a soft edge just reaching the next row, once made crisp).
 */
class CleanShapesTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    /** A round app icon with three bars, as many music apps have. */
    private val icon = IntArray(625) { i ->
        val dx = i % 25 - 12.0
        val dy = i / 25 - 12.0
        val bar = (dx == 0.0 && abs(dy) <= 4) || (abs(dx) == 4.0 && abs(dy) <= 2)
        if (bar) 255 else (255 * (1.0 - abs(hypot(dx, dy) - 7.8)).coerceIn(0.0, 1.0)).roundToInt()
    }

    /** LEDs sticking out alone from five or more in a row. */
    private fun strayDots(f: GlyphFrame): List<Pair<Int, Int>> {
        val n = surface.size
        val v = f.toIntArray()
        val peak = v.max()
        fun lit(x: Int, y: Int) = x in 0 until n && y in 0 until n && v[y * n + x] * 2 > peak
        return (0 until n * n).map { it % n to it / n }.filter { (x, y) ->
            lit(x, y) && listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0).any { (a, b) ->
                (-2..2).all { k -> lit(x + a + k * b, y + b + k * a) } &&
                    listOf(-1, 1).none { k -> lit(x + k * b, y + k * a) } && (-1..1).none { k -> lit(x - a + k * b, y - b + k * a) }
            }
        }
    }

    @Test
    fun `no light has stray dots`() {
        val scenes = mutableListOf<Pair<String, GlyphScene>>()
        // Letters are drawn LED by LED: looks that show words are left out.
        for (l in MomentLooks.all.filterNot { it.named }) for (kind in MomentKind.entries) scenes += "$kind ${l.id}" to MomentScene(l, l.defaults(), Moment(kind, "", icon = icon))
        for (e in PhoneEvent.entries) for (l in e.own.filterNot { "word" in it.id }) {
            scenes += "${e.id} ${l.id}" to MomentScene(l, l.defaults(), Moment(MomentKind.NOTIFICATION, e.title, emblem = e.emblem))
        }
        for (l in VolumeLooks.all) scenes += "volume ${l.id}" to VolumeScene(0.6f, l)
        for ((name, scene) in scenes) for (t in 0L..4000L step 50) assertEquals("$name at $t ms", emptyList<Any>(), strayDots(scene.render(surface, t)))
    }
}
