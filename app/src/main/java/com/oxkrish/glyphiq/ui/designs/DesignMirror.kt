package com.oxkrish.glyphiq.ui.designs

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.glyphiq.core.design.DesignFrame
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.glyph.MatrixOwners
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.components.ServiceControls
import com.oxkrish.glyphiq.ui.components.frameTicks

private const val RESEND_MS = 1000L

/**
 * While [DesignEditor.live], shows what the editor shows on the real matrix too: the frame being
 * drawn, or the design playing. Sends on each change, and once a second (the back may have been
 * released meanwhile); Stop clears the back.
 */
@Composable
fun MirrorToMatrix(editor: DesignEditor, glyph: GlyphController) {
    DisposableEffect(glyph) {
        glyph.handOver()
        // Live from the start when the back is free; another light keeps it until Start.
        editor.live = glyph.canMirror
        onDispose { glyph.takeBack() }
    }
    val on = editor.live && glyph.canMirror
    LaunchedEffect(editor, on) {
        if (!on) return@LaunchedEffect glyph.clearGlyphs()
        var sent: DesignFrame? = null
        var sentAt = 0L
        frameTicks { t ->
            val f = if (editor.playing) editor.design.frameAt(t) else editor.current
            if (f === sent && t - sentAt < RESEND_MS) return@frameTicks
            sent = f
            sentAt = t
            glyph.showRaw(GlyphFrame(editor.design.surface, f.leds).on(glyph.matrix).toHardware(GlyphBrightness.SDK_MAX))
        }
    }
}

/** Start/Stop for the drawing on the back, as on the other players; Start takes the back from another light. */
@Composable
fun MirrorControls(editor: DesignEditor, glyph: GlyphController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val on = editor.live && glyph.canMirror
    Box(modifier) {
        ServiceControls(
            title = null,
            status = when {
                glyph.offBack() != null -> glyph.offBack()!!
                on -> "Live on the back"
                !glyph.canMirror -> "Another light is on the back. Start replaces it."
                else -> "Not on the back"
            },
            live = on,
            problem = false,
            running = on,
            supported = glyph.offBack() == null,
            onStart = {
                if (!glyph.canMirror) MatrixOwners.stopBackground(context)
                editor.live = true
            },
            onStop = { editor.live = false },
        )
    }
}
