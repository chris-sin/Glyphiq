package com.glyphiq.core

import com.glyphiq.core.ringtone.Cover
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectCategory
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The user's own picture, what pictures do on a beat, and drawings whose parts can be counted. */
class PictureEffectsTest(phone: String) : OnEveryPhone(phone) {
    private fun effect(id: String) = RingtoneEffects.on(surface).first { it.id == id }

    private fun play(e: RingtoneEffect, v: EffectValues, frames: Int = 90): List<IntArray> {
        val lights = LiveLights(surface, e, v)
        return (0 until frames).map { lights.next(DemoGroove.at(it.toLong())).copyOf() }
    }

    /** A picture lit on the left half only. */
    private val half = Cover.of(FloatArray(Cover.SIZE * Cover.SIZE) { if (it % Cover.SIZE < Cover.SIZE / 2) 1f else 0f })

    @Test
    fun `my picture shows the picture picked, or the sample`() {
        val e = effect("my-picture")
        assertTrue(e.ownPicture)
        assertEquals("only it shows the user's picture", listOf(e), RingtoneEffects.on(surface).filter { it.ownPicture })
        val still = e.defaults().with("picMove", 0f)
        val c = (surface.size - 1) / 2.0
        val row = play(e, still.withCover(half)).last()
        val left = surface.leds.filter { it.x < c - 1 }.sumOf { row[it.channel] }
        val right = surface.leds.filter { it.x > c + 1 }.sumOf { row[it.channel] }
        assertTrue("left $left, right $right", left > 5 * right.coerceAtLeast(1))
        assertTrue("the sample is lit", play(e, still).last().count { it > 0 } > share(100))
    }

    @Test
    fun `every picture effect can move its picture on the beat, and leaves it alone by default`() {
        for (e in RingtoneEffects.on(surface).filter { it.category == EffectCategory.COVER }) {
            val move = e.params.first { it.key == "picMove" }
            assertEquals(e.id, if (e.ownPicture) 1f else 0f, move.default)
            val rows = move.options!!.indices.map { k -> play(e, e.defaults().with("picMove", k.toFloat())).map { it.toList() } }
            assertEquals("${e.id}: every choice differs", rows.size, rows.toSet().size)
        }
    }

    @Test
    fun `the spider has eight legs`() {
        val e = effect("halloween-spider")
        val row = play(e, e.defaults().with("web", 0f), 1).last()
        // Leave the body out: what stays are the legs, each a piece of its own.
        val mid = surface.size / 2
        val body = if (surface.compact) 1 else 4
        val lit = surface.leds.filter { row[it.channel] > 0 }.map { it.x.toInt() to it.y.toInt() }.filter { (x, _) -> x < mid - body || x > mid + body }.toMutableSet()
        var legs = 0
        while (lit.isNotEmpty()) {
            legs++
            val next = ArrayDeque(listOf(lit.first().also { lit -= it }))
            while (next.isNotEmpty()) {
                val (x, y) = next.removeFirst()
                for (dx in -1..1) for (dy in -1..1) (x + dx to y + dy).let { if (lit.remove(it)) next += it }
            }
        }
        val drawn = (0 until surface.size).joinToString("\n") { y -> (0 until surface.size).joinToString("") { x -> if (surface.leds.any { it.x.toInt() == x && it.y.toInt() == y && row[it.channel] > 0 }) "#" else "." } }
        assertEquals(drawn, 8, legs)
    }
}
