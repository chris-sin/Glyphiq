package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.LiveAudioAnalyzer
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.TrackGenerator
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Tuning aid, not a regression test. With GLYPH_AUDIO_WAV=<16-bit PCM wav> (or "test" for the
 * synthesized [TestSong]) it renders every
 * effect on that music twice:
 * - as a ringtone: [AudioAnalysis] + [TrackGenerator];
 * - live: simulated 8-bit Visualizer captures at 20 Hz, then [LiveAudioAnalyzer] + [LiveLights].
 *
 * It writes contact sheets to build/effect-sheets/ (top row ringtone, bottom row live) and prints
 * how bright and how lively each effect is. Run with --rerun after changing the variable.
 */
class EffectSheetTest {

    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    @Test
    fun `render effect sheets`() {
        val path = System.getenv("GLYPH_AUDIO_WAV")
        assumeTrue("GLYPH_AUDIO_WAV not set", !path.isNullOrBlank())
        val clip = if (path == "test") TestSong.make().clip else readWav(File(path!!))
        val analysis = AudioAnalysis.of(clip)
        val out = File("build/effect-sheets").apply { mkdirs() }
        val picks = (0 until TILES).map { analysis.frameCount * (it + 1) / (TILES + 1) }
        println("effect            ringtone: mean  lit%  motion | live: mean  lit%  motion")
        for (effect in RingtoneEffects.all) {
            val track = TrackGenerator.generate(analysis, surface, effect)
            val live = liveRows(clip, effect, analysis.frameCount)
            val sheet = BufferedImage(TILES * TILE, 2 * TILE, BufferedImage.TYPE_INT_RGB)
            picks.forEachIndexed { i, f ->
                draw(sheet, track.frames[f], i * TILE, 0)
                draw(sheet, live[f], i * TILE, TILE)
            }
            ImageIO.write(sheet, "png", File(out, "${effect.id}.png"))
            println("%-17s %s | %s".format(effect.id, stats(track.frames), stats(live)))
        }
    }

    private fun liveRows(clip: AudioClip, effect: RingtoneEffect, frames: Int): List<IntArray> {
        val lights = LiveLights(surface, effect)
        return LiveSim.features(clip, frames).map { lights.next(it) }
    }

    /** Mean brightness (0..1 of LEDs), % of LEDs lit, mean frame-to-frame change. */
    private fun stats(rows: List<IntArray>): String {
        val leds = surface.leds.map { it.channel }
        var sum = 0.0; var lit = 0.0; var motion = 0.0
        rows.forEachIndexed { f, row ->
            for (c in leds) {
                sum += row[c] / 4095.0
                if (row[c] > 200) lit++
                if (f > 0) motion += abs(row[c] - rows[f - 1][c]) / 4095.0
            }
        }
        val n = rows.size * leds.size.toDouble()
        return "%5.2f %5.1f %6.3f".format(sum / n, lit / n * 100, motion / n)
    }

    private fun draw(img: BufferedImage, row: IntArray, ox: Int, oy: Int) {
        val g = img.createGraphics()
        val cell = TILE / surface.size
        for (led in surface.leds) {
            val v = row[led.channel] / 4095f
            val grey = (28 + v * 227).roundToInt()
            g.color = Color(grey, grey, grey)
            g.fillOval(ox + led.x.toInt() * cell + 1, oy + led.y.toInt() * cell + 1, cell - 2, cell - 2)
        }
        g.dispose()
    }

    private fun readWav(file: File): AudioClip {
        val bytes = file.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var channels = 2; var rate = 48_000
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val len = buf.getInt(pos + 4)
            if (id == "fmt ") {
                channels = buf.getShort(pos + 10).toInt()
                rate = buf.getInt(pos + 12)
            }
            if (id == "data") {
                val pcm = ShortArray(len / 2) { buf.getShort(pos + 8 + it * 2) }
                return AudioClip.fromInterleavedPcm16(pcm, channels, rate)
            }
            pos += 8 + len
        }
        error("No data chunk")
    }

    private companion object {
        const val TILES = 10
        const val TILE = 125
    }
}
