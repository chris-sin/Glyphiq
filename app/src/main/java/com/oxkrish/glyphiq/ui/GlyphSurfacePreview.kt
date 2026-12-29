package com.oxkrish.glyphiq.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.LedShape
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.render.LedLook
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.show.ShowPlayer
import com.oxkrish.glyphiq.ui.components.MatrixDots
import com.oxkrish.glyphiq.ui.components.renderSteps

/**
 * Draws any Glyph surface from its LED geometry, with the same LED look as the desktop previewer.
 * Works for matrix phones now and strip phones later, as long as their surface lists its LEDs.
 */
@Composable
fun GlyphSurfacePreview(frame: GlyphFrame, modifier: Modifier = Modifier) = GlyphSurfacePreview({ frame }, frame.surface, modifier)

/**
 * As above, for a preview that keeps changing: [frame] is read only while drawing, so a new frame
 * redraws the matrix without recomposing anything (pass `{ state }`, not the state's value). The
 * LEDs' places and the 256 grey levels are worked out once per size, not per frame.
 */
@Composable
fun GlyphSurfacePreview(frame: () -> GlyphFrame, surface: GlyphSurface, modifier: Modifier = Modifier) {
    val s = surface
    Spacer(
        modifier
            .aspectRatio((s.width + 2f) / (s.height + 2f))
            // Its own layer: a new frame re-records only this preview's LEDs, not the whole page around it
            // (in a scrolling page, every preview and row), and scrolling just moves the layer.
            .graphicsLayer()
            .drawWithCache {
                val cell = size.width / (s.width + 2)
                val gap = cell * 0.18f
                val leds = s.leds
                val x = FloatArray(leds.size) { (leds[it].x + 1) * cell + gap / 2 }
                val y = FloatArray(leds.size) { (leds[it].y + 1) * cell + gap / 2 }
                val w = FloatArray(leds.size) { leds[it].w * cell - gap }
                val h = FloatArray(leds.size) { leds[it].h * cell - gap }
                val square = s.width == s.height
                // Matrix surfaces: every LED in one GPU draw (as the effect picker's tiles). 489 circles a
                // frame were 40 % of the main thread's drawing on screens with a preview.
                val shape = s.leds.firstOrNull()?.shape
                val dots = (s as? MatrixSurface)
                    ?.takeIf { m -> shape != LedShape.BAR && m.leds.all { it.shape == shape && it.w == 1f && it.h == 1f } }
                    ?.let { m ->
                        val half = (cell - gap) / 2
                        runCatching { MatrixDots(m, cell, half, if (shape == LedShape.ROUND) half else cell * 0.2f) }.getOrNull()
                    }
                onDrawBehind {
                    // The matrix's black face: a disc for square (matrix) surfaces, so it sits well on light themes too.
                    if (square) drawOval(Color.Black) else drawRect(Color.Black)
                    // A frame drawn just before another phone was simulated may still be of the old size.
                    val f = frame().let { if (s is MatrixSurface && it.surface is MatrixSurface) it.on(s) else it }
                    if (dots != null) {
                        dots.draw(drawContext.canvas.nativeCanvas, size.width) { MatrixDots.CORE_TEXELS[f[it].coerceIn(0, 255)] }
                        return@onDrawBehind
                    }
                    for (i in leds.indices) {
                        val led = leds[i]
                        val color = GREYS[f[led.channel].coerceIn(0, 255)]
                        val topLeft = Offset(x[i], y[i])
                        val ledSize = Size(w[i], h[i])
                        when (led.shape) {
                            LedShape.ROUND -> drawOval(color, topLeft, ledSize)
                            LedShape.BAR -> drawRoundRect(color, topLeft, ledSize, CornerRadius(h[i] / 2))
                            LedShape.SQUARE -> drawRoundRect(color, topLeft, ledSize, CornerRadius(cell * 0.2f))
                        }
                    }
                }
            },
    )
}

/**
 * A [ShowPlayer] drawn at 30 fps (two 60 Hz steps a tick, as the Animations service runs it) while
 * [playing]; each new raw row also goes to [onRow]. A new [onRow] gets the last row at once.
 */
@Composable
fun ShowMatrix(player: ShowPlayer, surface: GlyphSurface, modifier: Modifier = Modifier, playing: Boolean = true, onRow: ((IntArray) -> Unit)? = null) {
    var frame by remember { mutableStateOf(GlyphFrame.blank(surface)) }
    PlayShow(player, surface, playing, onRow) { frame = it }
    GlyphSurfacePreview({ frame }, surface, modifier)
}

/** Runs [player] as [ShowMatrix] does, without drawing it: each frame goes to [onFrame]. */
@Composable
fun PlayShow(player: ShowPlayer, surface: GlyphSurface, playing: Boolean, onRow: ((IntArray) -> Unit)?, onFrame: (GlyphFrame) -> Unit = {}) {
    val show by rememberUpdatedState(onFrame)
    val lastRow = remember { arrayOfNulls<IntArray>(1) } // not state: only the effects read it
    LaunchedEffect(onRow) { lastRow[0]?.let { onRow?.invoke(it) } }
    LaunchedEffect(player, playing, onRow) {
        if (!playing) return@LaunchedEffect
        // The player runs on a background thread; the frame and the row are handed over on the main thread.
        renderSteps({ steps, _ ->
            var row = player.next()
            repeat(steps - 1) { row = player.next() }
            row to GlyphTrack.preview(surface, row)
        }) { (row, f) ->
            lastRow[0] = row
            show(f)
            onRow?.invoke(row)
        }
    }
}

/** The screen colour of each LED level (0..255), through the shared [LedLook] curve. */
private val GREYS = Array(256) { v -> LedLook.grey(v).let { g -> Color(g, g, g) } }

// Android Studio previews: one per scene, at a fixed time, with a press already sent.
private fun sampleFrame(sceneId: String, atMs: Long): GlyphFrame =
    ScenePlayer.record(
        Scenes.create(sceneId), DeviceProfiles.PHONE_3.surface, atMs, stepMs = 10,
        events = listOf(GlyphEvent.Press(atMs - 300)),
    ).last()

@Preview(name = "Pulse · Phone (3)")
@Composable
private fun PulsePreview() = GlyphSurfacePreview(sampleFrame("pulse", 1200), Modifier.size(260.dp))

@Preview(name = "Counter · Phone (3)")
@Composable
private fun CounterPreview() = GlyphSurfacePreview(sampleFrame("counter", 400), Modifier.size(260.dp))

@Preview(name = "Marquee · Phone (3)")
@Composable
private fun MarqueePreview() = GlyphSurfacePreview(sampleFrame("marquee", 1000), Modifier.size(260.dp))
