package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.LiveAudioAnalyzer
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class LiveAudioTest {

    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    /** A Visualizer-style capture (8-bit waveform + packed 8-bit FFT) of a sine. */
    private fun capture(hz: Double, amplitude: Double, size: Int = 1024, rate: Int = 48_000, hiss: Double = 0.0): Pair<ByteArray, ByteArray> {
        // [hiss]: a high 9 kHz partial, so treble effects hear something.
        val samples = DoubleArray(size) { amplitude * sin(2 * PI * hz * it / rate) + hiss * sin(2 * PI * 9000 * it / rate) }
        val wave = ByteArray(size) { (128 + samples[it] * 127).roundToInt().coerceIn(0, 255).toByte() }
        return packFft(samples) to wave
    }

    private fun LiveAudioAnalyzer.feed(hz: Double, amplitude: Double, captures: Int, startMs: Long = 0): AudioFeatures {
        val (fft, wave) = capture(hz, amplitude)
        var last: AudioFeatures? = null
        for (c in 0 until captures) {
            push(fft, wave, 48_000, startMs + c * 50L)
            repeat(3) { last = next() } // 20 captures/s, 60 frames/s
        }
        return last!!
    }

    @Test
    fun `a tone lights the band it falls in`() {
        val a = LiveAudioAnalyzer().feed(1000.0, 0.8, captures = 20)
        val loudest = a.bands.indices.maxBy { a.bands[it] }
        // 16 log bands from 40 Hz to 16 kHz: 1 kHz is in band 8.
        assertEquals(8, loudest)
        assertTrue("band ${a.bands[loudest]}", a.bands[loudest] > 0.8f)
        assertTrue("lowest band ${a.bands[0]}", a.bands[0] < 0.4f)
    }

    @Test
    fun `silence is dark and does not count as sound`() {
        val analyzer = LiveAudioAnalyzer()
        val a = analyzer.feed(1000.0, 0.0, captures = 10)
        assertEquals(0f, a.level, 0f)
        assertTrue(a.bands.all { it == 0f })
        assertEquals(Long.MIN_VALUE, analyzer.lastSoundMs)
    }

    @Test
    fun `brightness does not depend on the volume`() {
        val loud = LiveAudioAnalyzer().feed(440.0, 0.8, captures = 40)
        val quiet = LiveAudioAnalyzer().feed(440.0, 0.1, captures = 40)
        assertEquals(loud.normLevel, quiet.normLevel, 0.1f)
        assertTrue(quiet.normLevel > 0.8f)
    }

    @Test
    fun `a sudden jump in level is an onset, reported once`() {
        val analyzer = LiveAudioAnalyzer()
        analyzer.feed(440.0, 0.05, captures = 40)
        analyzer.feed(440.0, 0.0, captures = 1, startMs = 2000) // a gap, then a hit
        val (fft, wave) = capture(440.0, 0.05)
        analyzer.push(fft, wave, 48_000, 2050)
        assertTrue(analyzer.next().onset)
        assertFalse(analyzer.next().onset)
    }

    @Test
    fun `every effect runs live and stays inside the circle`() {
        for (effect in RingtoneEffects.all) {
            val analyzer = LiveAudioAnalyzer()
            val lights = LiveLights(surface, effect)
            val (fft, wave) = capture(220.0, 0.6)
            repeat(60) { f ->
                if (f % 3 == 0) analyzer.push(fft, wave, 48_000, f * 50L / 3)
                val row = lights.next(analyzer.next())
                assertEquals(surface.channelCount, row.size)
                for (i in row.indices) {
                    assertTrue(effect.id, row[i] in 0..4095)
                    if (!surface.isLed(i % surface.size, i / surface.size)) assertEquals(effect.id, 0, row[i])
                }
            }
        }
    }

    @Test
    fun `every effect draws at the ends of every setting`() {
        // A tone pulsing at 120 BPM (loud for a capture, quiet for nine): beats for beat effects.
        val loud = capture(220.0, 0.6, hiss = 0.3)
        val soft = capture(220.0, 0.08, hiss = 0.02)
        for (effect in RingtoneEffects.all) for (p in effect.params) for (value in listOf(p.min, p.max)) {
            val analyzer = LiveAudioAnalyzer()
            val lights = LiveLights(surface, effect, effect.defaults().with(p.key, value))
            var lit = 0
            repeat(120) { f ->
                if (f % 3 == 0) {
                    val (fft, wave) = if ((f / 3) % 10 == 0) loud else soft
                    analyzer.push(fft, wave, 48_000, f * 50L / 3)
                }
                lit = maxOf(lit, lights.next(analyzer.next()).count { it > 0 })
            }
            // Brightness 0 may be dark; any other setting must show something.
            if (p.key != "intensity" || value > 0f) assertTrue("${effect.id} ${p.key}=$value is dark", lit > 0)
        }
    }

    @Test
    fun `dot galaxy has three arms by default, two to five allowed`() {
        val galaxy = RingtoneEffects.byId("spiral")!!
        val arms = galaxy.params.first { it.key == "arms" }
        assertEquals(3f, arms.default)
        assertEquals(2f, arms.min)
        assertEquals(5f, arms.max)
        assertEquals(5f, galaxy.defaults().with("arms", 9f)["arms"])
    }

    @Test
    fun `live frames are deterministic`() {
        fun run(): List<IntArray> {
            val analyzer = LiveAudioAnalyzer()
            val lights = LiveLights(surface, RingtoneEffects.byId("spiral")!!)
            return List(90) { f ->
                val (fft, wave) = capture(100.0 + f * 40, 0.3 + (f % 7) * 0.05)
                if (f % 3 == 0) analyzer.push(fft, wave, 48_000, f * 50L / 3)
                lights.next(analyzer.next())
            }
        }
        val a = run()
        val b = run()
        a.indices.forEach { assertArrayEquals(a[it], b[it]) }
        assertTrue(a.any { row -> row.any { it > 0 } })
    }

    @Test
    fun `the demo beat is deterministic and every effect shows it`() {
        assertArrayEquals(DemoGroove.at(123).spectrum, DemoGroove.at(123).spectrum, 0f)
        for (effect in RingtoneEffects.all) {
            val lights = LiveLights(surface, effect)
            var lit = 0
            for (f in 0L until 240) lit = maxOf(lit, lights.next(DemoGroove.at(f)).count { it > 0 })
            assertTrue("${effect.id} stays dark on the demo beat", lit > 0)
        }
    }
}
