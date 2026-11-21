package com.glyphiq.core

import com.glyphiq.core.input.NodDetector
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class NodDetectorTest {
    private val g = 9.81f

    /** Gravity samples every 20 ms for a pitch (degrees) over time; returns the times nods fired. */
    private fun run(ms: Long, pitchAt: (Long) -> Double): List<Long> {
        val d = NodDetector()
        val fired = ArrayList<Long>()
        for (t in 0..ms step 20) {
            val a = pitchAt(t) * PI / 180
            if (d.update(t, (g * sin(a)).toFloat(), (g * cos(a)).toFloat())) fired += t
        }
        return fired
    }

    /** A quick tip of [amount] degrees out and back over [length] ms, starting at [at]. */
    private fun nod(t: Long, at: Long, amount: Double, length: Long = 250): Double =
        if (t in at until at + length) amount * sin(PI * (t - at) / length) else 0.0

    @Test
    fun `holding still never nods`() {
        assertEquals(emptyList<Long>(), run(5000) { 70.0 })
    }

    @Test
    fun `slowly changing the hold never nods`() {
        // 40 degrees over 6 seconds, as when shifting your grip.
        assertEquals(emptyList<Long>(), run(8000) { 70.0 + 40.0 * (it.coerceAtMost(6000) / 6000.0) })
    }

    @Test
    fun `one quick tip is one nod, either way`() {
        assertEquals(1, run(3000) { 70.0 + nod(it, 1000, 20.0) }.size)
        assertEquals(1, run(3000) { 70.0 + nod(it, 1000, -20.0) }.size)
    }

    @Test
    fun `a small wobble is not a nod`() {
        assertEquals(emptyList<Long>(), run(3000) { 70.0 + nod(it, 1000, 7.0) })
    }

    @Test
    fun `nods in a row each count`() {
        val fired = run(4000) { 70.0 + nod(it, 500, 20.0) + nod(it, 1300, 20.0) + nod(it, 2100, -20.0) }
        assertEquals(3, fired.size)
    }
}
