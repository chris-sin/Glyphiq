package com.oxkrish.glyphiq.ui.designs

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import kotlin.math.floor

/**
 * The editor's matrix: touch draws with the editor's tool (a stroke from finger down to up), or,
 * while playing, the design loops. Drawn from the same LED geometry as every preview, so a cell is
 * found by dividing by the LED pitch.
 */
@Composable
fun DesignCanvas(editor: DesignEditor, modifier: Modifier = Modifier) {
    if (editor.playing) return DesignMatrix(editor.design, modifier)
    val surface = editor.design.surface
    GlyphSurfacePreview(
        { GlyphFrame(surface, editor.current.leds) },
        surface,
        modifier.pointerInput(editor) {
            // The preview leaves one LED's pitch of border on each side.
            fun cell(o: Offset): Pair<Int, Int> {
                val pitch = size.width / (surface.size + 2f)
                return floor(o.x / pitch).toInt() - 1 to floor(o.y / pitch).toInt() - 1
            }
            awaitEachGesture {
                val down = awaitFirstDown().also { it.consume() }
                cell(down.position).let { (x, y) -> editor.strokeStart(x, y) }
                while (true) {
                    val event = awaitPointerEvent()
                    val touch = event.changes.firstOrNull { it.id == down.id } ?: break
                    touch.consume()
                    if (!touch.pressed) break
                    cell(touch.position).let { (x, y) -> editor.strokeTo(x, y) }
                }
                editor.strokeEnd()
            }
        },
    )
}
