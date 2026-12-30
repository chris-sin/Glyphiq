package com.oxkrish.glyphiq.ui.designs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.GlyphiqIcons
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NothingTopBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** A drawing that rests this long is written down ([DesignDraft]). */
private const val DRAFT_MS = 500L

/**
 * Draws a design: the matrix on top (touch to draw; the real matrix shows it live), the frames and
 * tools scrolling below. Back asks before dropping changes; [onSave] keeps them. As an inner [step]
 * of a page, Back always closes it; as a screen of its own (Canvas), Back is the app's until there
 * is something to lose.
 */
@Composable
fun DesignEditorScreen(editor: DesignEditor, glyph: GlyphController, step: Boolean, onSave: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val close = {
        DesignDraft.clear(context)
        onClose()
    }
    val leave = { if (editor.changed) asking = true else close() }
    LaunchedEffect(editor) {
        DesignDraft.open(editor)
        snapshotFlow { editor.design }.collectLatest {
            delay(DRAFT_MS)
            DesignDraft.write(context, editor)
        }
    }
    BackHandler(enabled = step || editor.changed, onBack = leave)
    MirrorToMatrix(editor, glyph)

    Column(Modifier.fillMaxSize()) {
        NothingTopBar(
            title = editor.design.meta.title.ifEmpty { if (editor.id == null) "New design" else "Untitled" },
            onBack = leave,
            actions = {
                IconButton(onClick = editor::undo, enabled = editor.canUndo) { Icon(GlyphiqIcons.Undo, "Undo") }
                IconButton(onClick = editor::redo, enabled = editor.canRedo) { Icon(GlyphiqIcons.Redo, "Redo") }
                TextButton(onClick = onSave, enabled = editor.changed || editor.id == null) { Text("Save") }
            },
        )
        DesignCanvas(editor, Modifier.padding(horizontal = 24.dp).widthIn(max = 420.dp).fillMaxWidth().align(Alignment.CenterHorizontally))
        MirrorControls(editor, glyph, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FrameStrip(editor)
            FrameControls(editor)
            DesignTools(editor)
        }
    }

    if (asking) ChoiceModal(
        "Save your changes?", null,
        primary = ModalAction("Save") { asking = false; onSave() },
        secondary = ModalAction("Discard") { asking = false; close() },
        onDismiss = { asking = false },
    )
}
