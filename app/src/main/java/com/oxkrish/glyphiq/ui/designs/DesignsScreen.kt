package com.oxkrish.glyphiq.ui.designs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.design.DesignImport
import com.oxkrish.glyphiq.design.Designs
import com.oxkrish.glyphiq.design.Imported
import com.oxkrish.glyphiq.design.SavedDesign
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.show.ShowSettings
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.ShowControls
import com.oxkrish.glyphiq.ui.ShowMode
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NavTile
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.TileDivider
import kotlinx.coroutines.launch
import java.io.IOException

private const val COLUMNS = 3

/**
 * Designs (Home → Tools): the user's own pictures and animations for the matrix. As on the Live
 * animation page (the same player), the picked design is pinned on top with Start/Stop; below,
 * Draw and Import (a design file, a picture or a GIF), the library (tap to pick: a playing design
 * switches at once) and the picked one's edit, share, rename and delete. Drawing is an inner step.
 */
@Composable
fun DesignsScreen(glyph: GlyphController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ShowSettings(context) }
    var pickedId by remember { mutableStateOf(settings.design) }
    var editing by remember { mutableStateOf<DesignEditor?>(null) }
    // Goes on with a drawing that was left unsaved.
    LaunchedEffect(Unit) { editing = DesignDraft.resume(context, glyph.matrix) }

    editing?.let { editor ->
        DesignEditorScreen(editor, glyph, step = true, onClose = { editing = null }, onSave = {
            scope.launch {
                pickedId = editor.save(context) ?: return@launch
                editing = null
            }
        })
        return
    }
    DesignLibrary(glyph, settings, pickedId, onPick = { pickedId = it }, onEdit = { editing = it }, onBack)
}

@Composable
private fun DesignLibrary(
    glyph: GlyphController,
    settings: ShowSettings,
    pickedId: String?,
    onPick: (String?) -> Unit,
    onEdit: (DesignEditor) -> Unit,
    onBack: () -> Unit,
) = SubScreenFrame("Designs", onBack, DesignsHelp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val designs by Designs.all.collectAsStateWithLifecycle()
    var picture by remember { mutableStateOf<Imported.Picture?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val surface = glyph.matrix
    LaunchedEffect(Unit) { Designs.refresh(context) }
    val picked = designs.firstOrNull { it.id == pickedId } ?: designs.firstOrNull()
    // The player (and Home's switch) plays the shown pick; a playing design switches at once.
    LaunchedEffect(picked?.id) { if (picked != null) settings.design = picked.id }

    fun keep(design: GlyphDesign) = scope.launch { context.orSay("Couldn't save the design. Is the storage full?") { Designs.save(context, design) }?.let(onPick) }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                when (val got = DesignImport.read(context, uri, surface.size)) {
                    is Imported.Design ->
                        if (got.design.surface.size == surface.size) keep(got.design)
                        else problem = "This design was made for a different Nothing phone."
                    is Imported.Picture -> picture = got
                }
            } catch (e: IOException) {
                problem = e.message
            } finally {
                busy = false
            }
        }
    }

    PinnedPreviewPane(
        preview = {
            if (picked != null) DesignMatrix(picked.design, Modifier.fillMaxSize())
            else GlyphSurfacePreview(GlyphFrame.blank(surface), Modifier.fillMaxSize())
        },
        controls = {
            ShowControls(glyph, ShowMode.DESIGN, picked?.title ?: "No designs yet", ready = picked != null)
        },
    ) {
        GroupPanel {
            NavTile(
                title = "Draw",
                summary = "Dot by dot, one frame or an animation",
                onClick = { onEdit(DesignEditor(null, GlyphDesign.blank(surface))) },
                leading = { Icon(Icons.Filled.Edit, null) },
            )
            TileDivider()
            NavTile(
                title = "Import",
                summary = "A Glyph design file, a picture or a GIF",
                onClick = { open.launch(DesignImport.MIME_TYPES) },
                enabled = !busy,
                leading = { Icon(Icons.Filled.Add, null) },
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (designs.isNotEmpty()) {
            SectionLabel("Yours")
            DesignGrid(designs, picked?.id) { onPick(it.id) }
        }
        if (picked != null) DesignActions(picked, onEdit = { onEdit(DesignEditor(picked.id, picked.design)) }) {
            val next = designs.firstOrNull { it.id != picked.id }
            if (next == null && settings.playsDesign) GlyphShow.stop(context)
            settings.design = next?.id
            onPick(next?.id)
        }
        InfoNote(
            if (designs.isEmpty()) "Draw your own, or import a picture, a GIF or a design file someone shared, then press Start to show it on the back."
            else "Start shows the picked design on the back until you stop it, also with Glyphiq closed.",
        )
    }

    picture?.let { p ->
        PictureSheet(p, surface, onClose = { picture = null }) {
            picture = null
            keep(it)
        }
    }
    problem?.let { ChoiceModal("Can't import this file", it, primary = ModalAction("OK") { problem = null }, onDismiss = { problem = null }) }
}

/** The library in rows of [COLUMNS]; the picked one is outlined. */
@Composable
private fun DesignGrid(designs: List<SavedDesign>, picked: String?, onPick: (SavedDesign) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        designs.chunked(COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { DesignTile(it, it.id == picked, Modifier.weight(1f)) { onPick(it) } }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DesignTile(saved: SavedDesign, picked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape)
            .pickedBorder(picked, shape)
            .selectable(picked, role = Role.RadioButton, onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DesignMatrix(saved.design, Modifier.fillMaxWidth())
        Text(saved.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

private val DesignsHelp = Help(
    "Designs",
    "What they are" to "Your own pictures and animations for the Glyph Matrix. Draw one dot by dot, import a " +
        "picture or a GIF and tune how it looks on the dots, or open a design file someone shared.",
    "Drawing" to "Touch the circle to draw; the back of the phone shows it as you go. Add frames for an " +
        "animation and set how long each one shows. Undo and Redo are at the top; Edit opens a saved design.",
    "Start and Stop" to "Pick a design, then press Start. It stays on until you stop it, also with Glyphiq " +
        "closed. Picking another while it plays switches the back at once. It shares the back with the " +
        "Live animation: starting one stops the other.",
    "Sharing" to "Share sends the design as a small file in the open Glyph design format, so other Glyph apps " +
        "can open it too. Designs made by others keep their author's credit.",
)
