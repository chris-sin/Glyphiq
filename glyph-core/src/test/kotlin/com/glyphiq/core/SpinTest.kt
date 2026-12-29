package com.glyphiq.core

import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectCategory
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The Spin setting every effect shares (-1 anticlockwise, 0 as designed, 1 clockwise), and the festivals' effects. */
class SpinTest(phone: String) : OnEveryPhone(phone) {
    private val effects = RingtoneEffects.on(surface)

    private fun play(e: RingtoneEffect, frames: Int, spin: Float? = null): List<IntArray> {
        val lights = LiveLights(surface, e, spin?.let { e.defaults().with("spin", it) } ?: e.defaults())
        return (0 until frames).map { lights.next(DemoGroove.at(it.toLong())) }
    }

    @Test
    fun `every effect that can turn has one Spin setting from -1 to 1`() {
        val without = effects.filter { e -> e.params.none { it.key == "spin" } }.map { it.id }.toSet()
        // Letters must stay upright; a flash and plain rings look the same however they are turned.
        val allowed = effects.filter { it.category == EffectCategory.TEXT }.map { it.id } + listOf("strobe", "pulse")
        assertEquals(emptySet<String>(), without - allowed.toSet())
        for (e in effects) e.params.filter { it.key == "spin" }.forEach {
            assertEquals(e.id, -1f, it.min); assertEquals(e.id, 1f, it.max)
        }
    }

    @Test
    fun `balance swims head first, whichever way it is spun`() {
        val balance = effects.first { it.id == "balance" }
        assertTrue("anticlockwise by default", turned(play(balance, FRAMES)) < 0)
        assertTrue("clockwise at 1", turned(play(balance, FRAMES, 1f)) > 0)
        // The two directions are mirror images, so what leads one way leads the other.
        val left = play(balance, 60, -0.5f); val right = play(balance, 60, 0.5f)
        var off = 0.0; var all = 0.0
        val at = surface.leds.associate { (it.x.toInt() to it.y.toInt()) to it.channel }
        for (f in left.indices) for (led in surface.leds) {
            val mirror = at.getValue(surface.size - 1 - led.x.toInt() to led.y.toInt())
            off += abs(left[f][led.channel] - right[f][mirror]); all += left[f][led.channel]
        }
        assertTrue("mirrored but for ${off / all}", off / all < 0.12)
    }

    /** Radians the brighter side travelled round the middle; y is down, so clockwise is positive. */
    private fun turned(rows: List<IntArray>): Double {
        val c = (surface.size - 1) / 2.0
        val at = rows.drop(60).map { row -> atan2(surface.leds.sumOf { row[it.channel] * (it.y - c) }, surface.leds.sumOf { row[it.channel] * (it.x - c) }) }
        return at.zipWithNext { a, b -> atan2(sin(b - a), cos(b - a)) }.sum()
    }

    @Test
    fun `every festival has at least three effects`() {
        val festive = effects.filter { it.category == EffectCategory.HOLIDAY || it.category == EffectCategory.INDIA }
        val by = festive.groupBy { it.description.substringBefore(':') }
        assertTrue(by.keys.toString(), by.keys.size >= 18)
        // A flag may be one of them (the Fourth of July's).
        val flags = effects.filter { it.category == EffectCategory.FLAGS }.groupingBy { it.description.substringBefore(':') }.eachCount()
        // Hanukkah has two: the owner had its spinning top removed. Dussehra has two while its effigy is taken out.
        assertEquals(mapOf("Hanukkah" to 2, "Dussehra" to 2), by.mapValues { it.value.size + (flags[it.key] ?: 0) }.filter { it.value < 3 })
    }

    private companion object { const val FRAMES = 400 }
}
