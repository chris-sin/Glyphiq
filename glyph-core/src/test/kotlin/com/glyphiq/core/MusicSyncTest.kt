package com.glyphiq.core

import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Follow
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.MusicSync
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Checks that every effect is really synced to music, on [TestSong] (known drum times), both as a
 * ringtone (whole-clip analysis) and live (simulated Visualizer captures):
 * - the beat detector finds the kicks (and the treble one the hats), and nothing in silence;
 * - every effect, at its default settings, changes more right at a hit than between hits, is
 *   neither dark nor blown out, and never flashes large areas more than 3 times a second;
 * - with "React to music" off, the music makes no difference.
 *
 * Prints a table per effect (GLYPH_PRINT_SYNC=1 for the live one too). Also writes the song to
 * build/test-song.wav.
 */
class MusicSyncTest(phone: String) : OnEveryPhone(phone) {
    private val leds = surface.leds.map { it.channel }.toIntArray()

    private fun pulses(effect: RingtoneEffect, values: EffectValues, features: List<AudioFeatures>): List<Pair<Boolean, Float>> {
        val sync = MusicSync(values)
        return features.mapIndexed { f, a -> sync.update(f, a).let { it.hit to it.drive } }
    }

    private fun hitFrames(follow: Follow, features: List<AudioFeatures>): List<Int> {
        val e = RingtoneEffects.pulse
        val v = e.defaults().with(MusicSync.FOLLOW.key, follow.ordinal.toFloat())
        return pulses(e, v, features).withIndex().filter { it.value.first }.map { it.index }
    }

    /** Recall of [truth] and precision against [allowed], within [tol] frames, in the [from]..[to] s window. */
    private fun score(hits: List<Int>, truth: List<Double>, allowed: List<Double>, tol: Int, from: Double, to: Double): Pair<Double, Double> {
        val window = hits.filter { it / 60.0 in from..to }
        val truthFrames = truth.filter { it in from..to }.map { (it * 60).roundToInt() }
        val allowedFrames = allowed.map { (it * 60).roundToInt() }
        val found = truthFrames.count { t -> window.any { it - t in -1..tol } }
        val right = window.count { h -> allowedFrames.any { h - it in -1..tol } }
        return found / truthFrames.size.toDouble() to (if (window.isEmpty()) 0.0 else right / window.size.toDouble())
    }

    @Test
    fun `the beat detector finds the kicks, as a ringtone and live`() {
        val drums = song.kicks + song.snares
        for ((name, features, tol) in listOf(Triple("ringtone", ringtone, 3), Triple("live", liveFeatures, 6))) {
            val hits = hitFrames(Follow.BEAT, features)
            // Where there are drums (after a beat to settle in): every kick found, nothing else.
            val (r1, p1) = score(hits, song.kicks, drums, tol, 5.0, 16.0)
            val (r2, p2) = score(hits, song.kicks, drums, tol, 20.5, 24.0)
            // In the drumless break, onsets of the arpeggio may still count, but sparsely.
            val breakHits = hits.count { it / 60.0 in 16.3..20.0 }
            println("Beat %-8s groove: recall %.2f precision %.2f | drop: recall %.2f precision %.2f | break hits %d".format(name, r1, p1, r2, p2, breakHits))
            assertTrue("$name recall $r1 / $r2", r1 >= 0.95 && r2 >= 0.9)
            assertTrue("$name precision $p1 / $p2", p1 >= 0.9 && p2 >= 0.85)
            assertTrue("$name break hits $breakHits", breakHits <= 8)
        }
    }

    @Test
    fun `following the treble finds the hats`() {
        val hats = song.hats.filter { song.section(it) != "break" }
        val (r, p) = score(hitFrames(Follow.TREBLE, ringtone), hats, song.hats + song.snares, 3, 4.0, 16.0)
        println("Treble ringtone: recall %.2f precision %.2f".format(r, p))
        assertTrue("recall $r", r >= 0.8)
        assertTrue("precision $p", p >= 0.85)
    }

    @Test
    fun `silence gives no hits and no drive`() {
        val quiet = AudioAnalysis.of(AudioClip(48_000, FloatArray(48_000 * 3))).frames.toList()
        for (follow in Follow.entries) {
            val e = RingtoneEffects.pulse
            val p = pulses(e, e.defaults().with(MusicSync.FOLLOW.key, follow.ordinal.toFloat()), quiet)
            assertTrue("$follow hits in silence", p.none { it.first })
            assertTrue("$follow drives in silence", p.all { it.second == 0f })
        }
    }

    @Test
    fun `with React to music off the music makes no difference`() {
        val quiet = AudioAnalysis.of(AudioClip(48_000, FloatArray(48_000 * 2))).frames.toList()
        for (effect in RingtoneEffects.all) {
            val v = effect.defaults().with(MusicSync.REACT.key, 0f)
            val a = render(effect, v, ringtone.take(quiet.size))
            val b = render(effect, v, quiet)
            for (f in a.indices) assertArrayEquals("${effect.id} frame $f", a[f], b[f])
            if (effect.defaultText == null) assertTrue("${effect.id} is dark with React off", a.any { r -> r.any { it > 0 } })
        }
    }

    @Test
    fun `every effect follows the music at its defaults`() {
        val failures = ArrayList<String>()
        println("effect                 mean  lit%  hitMove  hitLift  loud/quiet  flash/s | live hitMove hitLift")
        val only = System.getenv("SYNC_ONLY")?.split(',')
        val effects = RingtoneEffects.on(surface).filter { e -> only == null || only.any { e.id.startsWith(it) } }
        val measured = effects.parallelStream().map { e ->
            Triple(e, stats(e, render(e, e.defaults(), ringtone)), stats(e, render(e, e.defaults(), liveFeatures), lag = LIVE_LAG))
        }.toList()
        for ((effect, s, l) in measured) {
            println(
                "%-20s %6.2f %5.1f %8.2f %8.2f %10.2f %8d | %11.2f %7.2f".format(
                    effect.id, s.mean, s.lit, s.move, s.lift, s.sections, s.flashes, l.move, l.lift,
                ),
            )
            val text = effect.defaultText != null
            if (!text && s.mean !in 0.02..0.75) failures += "${effect.id}: mean brightness ${s.mean}"
            if (!(s.move >= 1.25 || s.lift >= 1.12)) failures += "${effect.id}: not synced (move ${s.move}, lift ${s.lift})"
            if (!(l.move >= 1.12 || l.lift >= 1.06)) failures += "${effect.id}: not synced live (move ${l.move}, lift ${l.lift})"
            // Together the two say how plainly the beat shows: below 1 it moves as much between beats as on them.
            if (!text && s.move * s.lift < 1.05) failures += "${effect.id}: the beat hardly shows (move ${s.move}, lift ${s.lift})"
            if (s.flashes > 3) failures += "${effect.id}: ${s.flashes} large flashes in a second"
            if (s.sections < 1.0) failures += "${effect.id}: brighter in the break than with drums (${s.sections})"
        }
        assertEquals(failures.joinToString("\n"), 0, failures.size)
    }

    private fun render(effect: RingtoneEffect, v: EffectValues, features: List<AudioFeatures>): List<IntArray> {
        val lights = LiveLights(surface, effect, v)
        return features.map { lights.next(it) }
    }

    private class Stats(val mean: Double, val lit: Double, val move: Double, val lift: Double, val sections: Double, val flashes: Int)

    private fun stats(effect: RingtoneEffect, rows: List<IntArray>, lag: Int = 0): Stats {
        val follow = Follow.entries[effect.defaults()[MusicSync.FOLLOW.key].toInt()]
        // The hits this effect should show: hats for the treble, kicks otherwise; P = frames between them.
        val events = (if (follow == Follow.TREBLE) song.hats else song.kicks).filter { it in 4.5..15.5 || it in 20.5..23.0 }
        val period = 60 * 60.0 / song.bpm / (if (follow == Follow.TREBLE) 2 else 1)
        val half = (period / 2).roundToInt()
        fun diff(a: Int, b: Int): Double = leds.sumOf { abs(rows[a][it] - rows[b][it]) } / (4095.0 * leds.size)
        fun mean(f: Int): Double = leds.sumOf { rows[f][it] } / (4095.0 * leds.size)
        var at = 0.0; var mid = 0.0; var liftAt = 0.0; var liftMid = 0.0
        for (t in events) {
            val k = (t * 60).roundToInt() + lag
            at += diff(k + 3, k - 1)
            mid += diff(k + half + 3, k + half - 1)
            liftAt += (1..4).sumOf { mean(k + it) }
            liftMid += (-1..2).sumOf { mean(k + half + it) }
        }
        fun section(name: String) = song.sections.getValue(name).let { r -> (((r.start + 0.3) * 60).toInt() until (r.endInclusive * 60).toInt().coerceAtMost(rows.size)) }
        val drums = (section("groove") + section("drop"))
        val quiet = section("break").toList()
        val drumMean = drums.sumOf { mean(it) } / drums.size
        val quietMean = quiet.sumOf { mean(it) } / quiet.size
        val drumMove = drums.drop(1).sumOf { diff(it, it - 1) } / drums.size
        val quietMove = quiet.drop(1).sumOf { diff(it, it - 1) } / quiet.size
        // Large brightening of the whole field = a flash; count them per second.
        val flashFrames = (3 until rows.size).filter { f -> mean(f) - minOf(mean(f - 1), mean(f - 2), mean(f - 3)) > 0.2 }
        val events1 = flashFrames.filterIndexed { i, f -> i == 0 || f - flashFrames[i - 1] > 3 }
        val worst = events1.maxOfOrNull { f -> events1.count { it in f until f + 60 } } ?: 0
        val lit = drums.sumOf { f -> leds.count { rows[f][it] > 200 } } * 100.0 / (drums.size * leds.size)
        return Stats(
            mean = drumMean,
            lit = lit,
            move = at / mid.coerceAtLeast(1e-9),
            lift = liftAt / liftMid.coerceAtLeast(1e-9),
            sections = (drumMean + drumMove * 4) / (quietMean + quietMove * 4).coerceAtLeast(1e-9),
            flashes = worst,
        )
    }

    companion object {
        /** Live captures come every 3rd frame and cover the 21 ms before: a hit shows up to 3 frames later. */
        const val LIVE_LAG = 2
        val song = TestSong.make().also { it.writeWav(File("build/test-song.wav")) }
        val ringtone: List<AudioFeatures> = AudioAnalysis.of(song.clip).frames.toList()
        val liveFeatures: List<AudioFeatures> = LiveSim.features(song.clip, ringtone.size)
    }
}
