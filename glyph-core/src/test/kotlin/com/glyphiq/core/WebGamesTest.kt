package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scenes.DodgeScene
import com.glyphiq.core.scenes.SnakeScene
import com.glyphiq.core.scenes.ZapScene
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Plays the tilt games and writes their loops for the website and store art, in the format of
 * scripts/make-web-lights.py: `GLYPH_WEB_LIGHTS=<folder> ./gradlew :glyph-core:test --tests '*WebGamesTest' --rerun`.
 */
class WebGamesTest {
    private val surface = DeviceProfiles.PHONE_3.surface as MatrixSurface

    @Test
    fun `games being played`() {
        val dir = System.getenv("GLYPH_WEB_LIGHTS")
        assumeTrue(dir != null)
        SnakeScene().let { s -> record(File(dir, "snake.bin"), s, 48) { snake(s) }; check(s.playing) { "the snake crashed" } }
        DodgeScene().let { s -> record(File(dir, "dodge.bin"), s, 26) { dodge(s) } }
        ZapScene().let { s -> record(File(dir, "zap.bin"), s, 6) { s.bugAt.let { b -> if (b == null) 0.0 to 0.0 else b.first / 34 to b.second / 34 } } }
    }

    /** Free cells around ([x], [y]), counted up to 80: a dead end has few. */
    private fun room(s: SnakeScene, x: Int, y: Int): Int {
        val seen = hashSetOf(x to y)
        val queue = ArrayDeque(seen)
        while (queue.isNotEmpty() && seen.size < 80) {
            val (a, b) = queue.removeFirst()
            for (n in listOf(a + 1 to b, a - 1 to b, a to b + 1, a to b - 1)) if (s.free(n.first, n.second) && seen.add(n)) queue.add(n)
        }
        return seen.size
    }

    /** Towards the fruit by a free cell that isn't a dead end. */
    private fun snake(s: SnakeScene): Pair<Double, Double> {
        val (fx, fy) = s.fruitAt ?: return 0.0 to 0.0
        val (x, y) = s.head
        if (!s.playing) return 0.0 to 0.0
        val (hx, hy) = s.heading
        val (dx, dy) = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
            .filter { (a, b) -> (a != -hx || b != -hy) && s.free(x + a, y + b) }
            .minByOrNull { (a, b) -> abs(fx - x - a) + abs(fy - y - b) - 10 * room(s, x + a, y + b) } ?: return 0.0 to 0.0
        return dx * 0.6 to dy * 0.6
    }

    private var lane = 0.0

    /** Stays put until a block comes down on the paddle, then steps aside. */
    private fun dodge(s: DodgeScene): Pair<Double, Double> {
        s.threat?.let { t ->
            fun hit(at: Double) = 12 + at * 8 in t.first - 2.6..t.last + 2.6
            if (hit(lane)) lane = (-10..10).map { it / 10.0 }.filterNot(::hit).minBy { abs(it - lane) }
        }
        return lane / 3 to 0.0
    }

    private fun record(file: File, scene: GlyphScene, fromS: Int, steer: () -> Pair<Double, Double>) {
        val leds = surface.leds.map { it.channel }
        val out = ArrayList<Byte>()
        for (tick in 0 until (fromS + 6) * 60) {
            val t = tick * 1000L / 60
            val (x, y) = if (tick in 60..75) 0.6 to 0.0 else steer() // the first tilt sets off
            scene.onEvent(GlyphEvent.Tilt(t, x.toFloat(), y.toFloat()))
            val frame = scene.render(surface, t).toIntArray()
            if (tick < fromS * 60 || tick % 4 != 0) continue
            val v = leds.map { if (frame[it] == 0) 0 else ((12 + 215 * (frame[it] / 255.0).pow(0.6)) / 227 * 15).roundToInt() } + 0
            for (i in 0 until 490 step 2) out += (v[i] shl 4 or v[i + 1]).toByte()
        }
        file.writeBytes(out.toByteArray())
        println("${file.name} ${out.size / 245} frames")
    }
}
