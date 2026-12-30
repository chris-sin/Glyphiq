package com.oxkrish.glyphiq.ui.designs

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.glyphiq.core.design.DesignFormat
import com.glyphiq.core.design.DesignMeta
import com.oxkrish.glyphiq.design.Designs
import com.oxkrish.glyphiq.design.SavedDesign
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.startSafely
import kotlinx.coroutines.launch
import java.io.IOException

/** The picked design: who made it, how long it runs, and edit, share, rename, delete. [onDeleted] runs after a delete. */
@Composable
fun DesignActions(saved: SavedDesign, onEdit: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val meta = saved.design.meta

    GroupPanel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(saved.title, style = MaterialTheme.typography.titleMedium)
            NoteText(listOf(meta.credit, summary(saved), meta.description).filter { it.isNotEmpty() }.joinToString(" · "))
            if (meta.url.isNotEmpty()) TextButton(onClick = { context.startSafely(Intent(Intent.ACTION_VIEW, meta.url.toUri())) }) { Text("See the original") }
            Button(onClick = onEdit, Modifier.fillMaxWidth()) { Text("Edit") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { scope.launch { share(context, saved) } }, Modifier.weight(1f)) { Text("Share") }
                OutlinedButton(onClick = { renaming = true }, Modifier.weight(1f)) { Text("Rename") }
                OutlinedButton(onClick = { deleting = true }, Modifier.weight(1f)) { Text("Delete") }
            }
        }
    }

    if (renaming) RenameModal(meta.title, onDismiss = { renaming = false }) { title ->
        renaming = false
        scope.launch { context.orSay("Couldn't save the design. Is the storage full?") { Designs.save(context, saved.design.copy(meta = meta.copy(title = title)), saved.id) } }
    }
    if (deleting) ChoiceModal(
        "Delete “${saved.title}”?", "It's removed from this phone. Files you shared stay where you sent them.",
        primary = ModalAction("Delete") {
            deleting = false
            scope.launch {
                Designs.delete(context, saved.id)
                onDeleted()
            }
        },
        onDismiss = { deleting = false },
    )
}

/** Runs [block]; when a file can't be written, shows [problem] and gives null. */
internal suspend fun <T : Any> Context.orSay(problem: String, block: suspend () -> T): T? = try {
    block()
} catch (e: IOException) {
    Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
    null
}

/** "12 frames · 1.2 s", or "Still". */
private fun summary(saved: SavedDesign): String = with(saved.design) {
    if (!animated) "Still" else "${frames.size} frames · ${"%.1f".format(durationMs / 1000.0)} s"
}

@Composable
private fun RenameModal(current: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var title by remember { mutableStateOf(current) }
    ChoiceModal("Rename", null, primary = ModalAction("Save") { onDone(title.trim()) }, onDismiss = onDismiss) {
        DesignNameField(title, { title = it }, Modifier.padding(bottom = 16.dp))
    }
}

/** A design's name, at most [DesignMeta.TITLE_MAX] characters. */
@Composable
internal fun DesignNameField(title: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = OutlinedTextField(
    value = title,
    onValueChange = { onChange(it.take(DesignMeta.TITLE_MAX)) },
    label = { Text("Name") },
    singleLine = true,
    modifier = modifier.fillMaxWidth(),
)

/** Sends the design's file (the open format, so other Glyph apps can open it) to an app the user picks. */
private suspend fun share(context: Context, saved: SavedDesign) {
    val file = context.orSay("Couldn't share the design.") { Designs.shareable(context, saved) } ?: return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(DesignFormat.MIME)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TITLE, saved.title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startSafely(Intent.createChooser(send, saved.title))
}
