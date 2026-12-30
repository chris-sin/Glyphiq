package com.oxkrish.glyphiq.ui.designs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.glyphiq.core.design.GlyphDesign
import com.oxkrish.glyphiq.show.ShowSettings
import com.oxkrish.glyphiq.ui.GlyphController
import kotlinx.coroutines.launch

/**
 * Canvas (Home → Tools): the Designs editor on a blank design, straight from Home. Drawing shows on
 * the back live; Save keeps it in Designs, picked, and [onSaved] opens that page.
 */
@Composable
fun CanvasScreen(glyph: GlyphController, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // What was left unsaved, else a blank one.
    val editor by produceState<DesignEditor?>(null) { value = DesignDraft.resume(context, glyph.matrix) ?: DesignEditor(null, GlyphDesign.blank(glyph.matrix)) }
    val open = editor ?: return
    DesignEditorScreen(open, glyph, step = false, onClose = onBack, onSave = {
        scope.launch {
            ShowSettings(context).design = open.save(context) ?: return@launch
            onSaved()
        }
    })
}
