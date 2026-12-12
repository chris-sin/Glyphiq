package com.oxkrish.glyphiq.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/*
 * Help, in the style of Nothing's Glyph app: a quiet note (outlined ⓘ above grey text) where it's
 * needed, and an ⓘ that opens more for those who want it. Keep the note to a sentence or two;
 * put the rest in a [Help].
 */

/** The longer explanation behind an ⓘ: short [points], each a heading and a few sentences. */
class Help(val title: String, vararg val points: Pair<String, String>)

/**
 * A note as at the bottom of Nothing's Glyph app: outlined ⓘ, then grey text. With [more], the
 * note can be tapped ("Learn more") to open the [Help].
 */
@Composable
fun InfoNote(text: String, more: Help? = null, modifier: Modifier = Modifier) = InfoNote(listOf(text), more, modifier)

/** One ⓘ over several short paragraphs: a screen's notes together at its foot, not an icon each. */
@Composable
fun InfoNote(paragraphs: List<String>, more: Help? = null, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val tappable = if (more != null) {
        Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClickLabel = "Learn more") { open = true }
    } else {
        Modifier
    }
    Column(
        modifier.fillMaxWidth().then(tappable).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.Info, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        for (text in paragraphs) {
            NoteText(text)
        }
        if (more != null) {
            Text("Learn more", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
    if (open && more != null) HelpModal(more) { open = false }
}

/** An ⓘ button (top bars, rows) that opens [help]. */
@Composable
fun HelpButton(help: Help) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Outlined.Info, "About ${help.title}") }
    if (open) HelpModal(help) { open = false }
}

@Composable
private fun HelpModal(help: Help, onClose: () -> Unit) {
    NothingModal(help.title, message = null, onBack = onClose) {
        Column(
            Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            for ((heading, body) in help.points) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(heading, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Got it") }
    }
}
