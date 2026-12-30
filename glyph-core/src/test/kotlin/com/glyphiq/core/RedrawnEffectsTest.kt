package com.glyphiq.core

import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectCategory
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Defects once seen on a phone, each held off by what can be measured of it: a missing leg, a wheel that turns into a cross... */
class RedrawnEffectsTest(phone: String) : OnEveryPhone(phone) {
    private val n = surface.size
    private val mid = n / 2
    private val small = surface.compact

    /** The frames of [id] with [set]tings, from its second second on. */
    private fun play(id: String, frames: Int, vararg set: Pair<String, Float>): List<IntArray> {
        val e = RingtoneEffects.on(surface).first { it.id == id }
        val lights = LiveLights(surface, e, set.fold(e.defaults()) { v, (k, x) -> v.with(k, x) })
        return (0 until 120 + frames).map { lights.next(DemoGroove.at(it.toLong())) }.drop(120)
    }

    private fun IntArray.at(x: Int, y: Int) = if (surface.isLed(x, y)) this[y * n + x] else 0

    /** The unbroken runs of lit LEDs in row [y]. */
    private fun IntArray.runs(y: Int, from: Int = 0): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = -1
        for (x in from..n) {
            val lit = x < n && at(x, y) > LIT
            if (lit && start < 0) start = x
            if (!lit && start >= 0) { out += start until x; start = -1 }
        }
        return out
    }

    @Test
    fun `the snowman's head is whole when his hat is off`() {
        if (small) {
            // His hat stays on: it leans with a whole head, over a body that stands still.
            for (f in play("christmas-snowman", 240, "snow" to 0f)) for (y in 3..5) assertEquals("row $y is broken", if (y == 4) 3 else 1, f.runs(y).size)
            return
        }
        val top = 3 // the hat's first row in the air
        val head = 8
        val off = play("christmas-snowman", 240, "snow" to 0f).filter { f -> f.runs(top).any { it.count() >= 3 } }
        assertTrue("the hat never comes off", off.size > 20)
        for (f in off) {
            assertTrue("no top to the head", f.runs(head).any { it.count() >= 7 })
            assertTrue("no air under the hat", f.runs(head - 1).none { it.count() >= 5 })
        }
    }

    @Test
    fun `the elephant has four legs and stands in the middle`() {
        for (f in play("dussehra-elephant", 240, "lamps" to 0f)) {
            assertEquals(4, f.runs(if (small) 9 else 18, from = if (small) 3 else 6).size)
            val lit = surface.leds.filter { f[it.channel] > LIT }
            val left = lit.minOf { it.x }.toInt(); val right = n - 1 - lit.maxOf { it.x }.toInt()
            assertTrue("$left dark columns on the left, $right on the right", abs(left - right) <= 1 && right <= 1)
        }
    }

    @Test
    fun `the wheel of India's flag stands still and has its spokes`() {
        val r = if (small) 3.5 else 4.5
        val wheel = surface.leds.filter { hypot(it.x - mid, it.y - mid) <= r }
        val looks = play("flag-india", 400, "wind" to 1f, "gust" to 1f).map { f -> wheel.map { f[it.channel] } }.toSet()
        assertEquals("the wheel changes", 1, looks.size)
        val lit = wheel.zip(looks.first()).associate { (led, light) -> (led.x.toInt() - mid to led.y.toInt() - mid) to (light > LIT) }
        if (small) {
            // Eight spokes from the hub to the rim, a dark gap between each two.
            for (dx in -1..1) for (dy in -1..1) for (k in 0..2) assertTrue("spoke $dx,$dy stops at $k", lit.getValue(k * dx to k * dy))
            assertEquals(8, lit.count { (at, on) -> !on && setOf(abs(at.first), abs(at.second)) == setOf(1, 2) })
        } else {
            // Round a ring between hub and rim: the spokes, dark between them.
            val ring = lit.filterKeys { (x, y) -> hypot(x.toDouble(), y.toDouble()).roundToInt() == 3 }
                .entries.sortedBy { atan2(it.key.second.toDouble(), it.key.first.toDouble()) }.map { it.value }
            assertEquals(8, ring.indices.count { ring[it] && !ring[(it + 1) % ring.size] })
            for (k in ring.indices) assertTrue("two spokes touch", !(ring[k] && ring[(k + 1) % ring.size]))
        }
        // A closed rim, and the same on every side.
        assertTrue("the rim is open", lit.filterKeys { (x, y) -> listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).any { (a, b) -> hypot(a.toDouble(), b.toDouble()) > r } }.values.all { it })
        for ((at, on) in lit) for (twin in listOf(-at.first to at.second, at.first to -at.second)) assertEquals(on, lit[twin])
        // The cloth round it does move.
        val cloth = surface.leds.filter { hypot(it.x - mid, it.y - mid) > if (small) 3.5 else 4.5 }
        assertTrue("the cloth stands still", play("flag-india", 400).map { f -> cloth.map { f[it.channel] / 20 } }.toSet().size > 10)
    }

    @Test
    fun `the wheel of India's flag is a bright circle on the cloth, with nothing dark in or round it`() {
        val wheelR = if (small) 3.5 else 4.5
        fun reach(x: Double, y: Double) = hypot(x - mid, y - mid)
        val beside = surface.leds.filter { reach(it.x.toDouble(), it.y.toDouble()).let { r -> r > wheelR && r < wheelR + 1.5 } }
        val white = surface.leds.filter { it.y.toInt() == mid && reach(it.x.toDouble(), it.y.toDouble()) > wheelR }
        val frames = play("flag-india", 400).drop(60)
        for (f in frames) {
            val wheel = f.at(mid, mid)
            assertTrue("an LED is off", surface.leds.all { f[it.channel] > 0 })
            assertTrue("the rim runs into the cloth", beside.all { f[it.channel] < wheel * 0.7 })
            // Between the spokes: seen, but fainter than any band.
            val gap = f.at(mid + 1, mid + 2)
            assertTrue("the gaps are at $gap of $wheel", gap > 0 && gap < wheel * 0.2)
        }
        val mean = frames.map { f -> white.map { f[it.channel] }.average() / f.at(mid, mid) }.average()
        assertTrue("white band at $mean of the wheel", mean > 0.4)
    }

    @Test
    fun `the space crawl comes in at the foot and leaves small and dim at the top`() {
        // One line on its own (a letter on a small matrix), all the way up.
        val crawl = com.glyphiq.core.render.TextCrawl(if (small) "O" else "ONE", com.glyphiq.core.render.TextFont.SANS, n, 0.5)
        class Seen(val top: Int, val wide: Int, val light: Double)
        val seen = generateSequence(0.5) { it + 0.5 }.takeWhile { it < crawl.length }.mapNotNull { at ->
            val lit = ArrayList<Triple<Int, Int, Double>>()
            crawl.draw(at) { x, y, b -> if (y in 0 until n && b > 0.1) lit += Triple(x, y, b) }
            if (lit.isEmpty()) null else Seen(lit.minOf { it.second }, lit.maxOf { it.first } - lit.minOf { it.first } + 1, lit.maxOf { it.third })
        }.toList()
        assertTrue("does not start at the foot", seen.first().top > mid)
        assertTrue("sinks back", seen.zipWithNext().all { (a, b) -> b.top <= a.top })
        val read = seen.maxOf { it.wide }; val last = seen.last { it.top == 0 }
        assertTrue("${last.wide} wide at the top, $read before", last.wide <= read * 0.6)
        assertTrue("as bright at the top", last.light < 0.8)
    }

    @Test
    fun `an even letter stays even at every size of the small space crawl`() {
        if (!small) return
        for (c in "AHIMOTUVWXY08") for (at in 0..16) {
            val lit = HashSet<Pair<Int, Int>>()
            com.glyphiq.core.render.TextCrawl("$c", com.glyphiq.core.render.TextFont.SANS, n, 0.5).draw(at.toDouble()) { x, y, _ -> lit += x to y }
            // The smallest M and W are a pair of strokes that lean on each other.
            if (lit.maxOf { it.first } - lit.minOf { it.first } < 4) continue
            assertEquals("$c at $at", lit, lit.map { (x, y) -> 2 * mid - x to y }.toSet())
        }
    }

    @Test
    fun `the space crawl takes any words`() {
        for (words in listOf("", " ", "A", "EXTRAORDINARILY LONG", "héllo wörld", "ok \uD83D\uDE80", "one\ntwo")) {
            val crawl = com.glyphiq.core.render.TextCrawl(words, com.glyphiq.core.render.TextFont.SANS, n, 0.5)
            assertTrue(words, crawl.length > 0)
            for (at in 0..60) crawl.draw(at.toDouble()) { _, _, b -> assertTrue(b in 0.0..1.0) }
        }
    }

    @Test
    fun `the painted smiley's ring misses its own start`() {
        val f = play("trend-blood-smile", 60, "repaint" to 0f, "runs" to 0f).last()
        // Down from the start of the sweep, left of the middle: stroke, a dark row, then the end of the sweep.
        val column = (0..mid / 2).map { f.at(if (small) 4 else 9, it) > LIT }
        assertEquals("$column", 2, column.indices.count { column[it] && !column.getOrElse(it - 1) { false } })
        // And at its left the way in stands open.
        assertTrue("closed at the top left", (if (small) listOf(3 to 1, 2 to 1) else listOf(7 to 1, 7 to 2, 6 to 2)).none { (x, y) -> f.at(x, y) > LIT })
    }

    @Test
    fun `an arrow leaves the bow, which stands still`() {
        val frames = play("dussehra-bow", 240, "sparks" to 0f)
        val top = mid - if (small) 5 else 10; val tip = if (small) 3 else 7
        val grip = if (small) 6 else 14
        for (f in frames) for (y in listOf(top, 2 * mid - top)) assertTrue("the bow moved", (tip..tip + 1).any { f.at(it, y) > LIT })
        // In the air: lit out at the edge of its row, nothing left between the string and the grip.
        fun gone(f: IntArray) = f.at(n - 1, mid) > LIT && (tip + 2 until grip).all { f.at(it, mid) <= LIT }
        val shots = frames.zipWithNext().count { (a, b) -> !gone(a) && gone(b) }
        assertTrue("$shots shots in eight beats", shots in 6..9)
    }

    @Test
    fun `no part of a car wheel goes missing on one side as it turns`() {
        for (e in RingtoneEffects.on(surface).filter { it.category == EffectCategory.WHEELS }) for (spin in listOf(-1f, 0f, 1f)) {
            val sum = DoubleArray(n * n)
            for (f in play(e.id, 600, "spin" to spin, "spokes" to 6f)) for (i in sum.indices) sum[i] += f[i].toDouble()
            // Six spokes: whatever stands on one side stands on the other too.
            fun side(on: (Int, Int) -> Boolean) = surface.leds.filter { hypot(it.x - mid, it.y - mid) < mid * 0.75 && on(it.x.toInt() - mid, it.y.toInt() - mid) }.sumOf { sum[it.channel] }
            val sides = listOf(side { x, y -> x > abs(y) }, side { x, y -> -x > abs(y) }, side { x, y -> y > abs(x) }, side { x, y -> -y > abs(x) })
            for (k in 0..2 step 2) assertTrue("${e.id} at spin $spin: $sides", sides[k] / sides[k + 1] in 0.95..1.05)
        }
    }

    @Test
    fun `the tomoe eye's dot has clear space round it, and on a small matrix no ring`() {
        if (!small) return
        for (f in play("tomoe", 180)) {
            assertTrue("the dot is lit", f.at(mid, mid) > 0)
            for (dy in -2..2) for (dx in -2..2) if ((dx != 0 || dy != 0) && hypot(dx.toDouble(), dy.toDouble()) <= 2) assertEquals("dark beside the dot", 0, f.at(mid + dx, mid + dy))
            assertTrue("no ring round it", surface.leds.count { hypot(it.x - mid, it.y - mid) > mid - 0.6 && f[it.channel] > 0 } < 20)
        }
        val e = RingtoneEffects.on(surface).first { it.id == "tomoe" }
        assertEquals("what it has no part for isn't offered", listOf("orbit", "rim", "iris"), e.params.filterNot { it.fits(surface) }.map { it.key })
    }

    @Test
    fun `the small tomoe eye's commas never touch each other`() {
        if (!small) return
        for (marks in 2..4) for (tail in listOf(0.3f, 0.9f, 1.5f)) for (f in play("tomoe", 120, "marks" to marks.toFloat(), "tail" to tail)) {
            val left = surface.leds.filter { f[it.channel] > 0 && hypot(it.x - mid, it.y - mid) > 1.5 }.map { it.x.toInt() to it.y.toInt() }.toMutableSet()
            var pieces = 0
            while (left.isNotEmpty()) {
                pieces++
                val next = ArrayDeque(listOf(left.first().also { left -= it }))
                while (next.isNotEmpty()) {
                    val (x, y) = next.removeFirst()
                    for (dy in -1..1) for (dx in -1..1) (x + dx to y + dy).let { if (left.remove(it)) next += it }
                }
            }
            assertEquals("$marks marks, tail $tail", marks, pieces)
        }
    }

    @Test
    fun `the small tomoe eye's bigger pupils are round, not square`() {
        if (!small) return
        for (set in listOf("pupilStyle" to 1f, "pupil" to 1f)) for (f in play("tomoe", 120, set)) for (dy in listOf(-1, 1)) for (dx in listOf(-1, 1))
            assertTrue("$set: a corner is clearly dimmer than a side", f.at(mid + dx, mid + dy) < f.at(mid + dx, mid) * 0.7)
    }

    @Test
    fun `every pose of the small spinner is the same drawing, turned`() {
        if (!small) return
        assertEquals(1, play("spinny", 180).map { f -> f.count { it > 0 } }.toSet().size)
    }

    @Test
    fun `a rangoli turns without blinking`() {
        for (petals in listOf(6f, 8f, 12f)) {
            val frames = play("diwali-rangoli", 300, "petals" to petals, "changes" to 0f, "react" to 0f)
            if (small) {
                val looks = frames.map { f -> surface.leds.filter { f[it.channel] > LIT }.map { it.x.toInt() - mid to it.y.toInt() - mid }.toSet() }.toSet()
                assertEquals("LEDs come and go", 1, looks.size)
                for ((x, y) in looks.first()) assertTrue("not the same on all sides", (-x to y) in looks.first() && (x to -y) in looks.first())
                continue
            }
            var worst = 0.0
            for ((a, b) in frames.zipWithNext()) {
                val before = a.sum().toDouble(); val after = b.sum().toDouble()
                if (after > before * 1.02) continue // a beat, on which it opens wide
                assertTrue("it dims by ${1 - after / before} in one frame", after > before * 0.85)
                for (led in surface.leds) worst = maxOf(worst, abs(a[led.channel] / before - b[led.channel] / after) * before / FULL)
            }
            assertTrue("an LED jumps by $worst in one frame with $petals petals", worst < 0.3)
        }
    }

    private companion object {
        const val FULL = 4095.0
        /** Above this an LED looks lit. */
        const val LIT = 300
    }
}
