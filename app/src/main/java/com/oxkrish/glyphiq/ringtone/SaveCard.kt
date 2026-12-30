package com.oxkrish.glyphiq.ringtone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.glyph.ThisPhone
import com.oxkrish.glyphiq.glyph.isSupportedPhone
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.PillTabs
import com.oxkrish.glyphiq.ui.components.SectionCard
import com.oxkrish.glyphiq.ui.components.TitleBlock

/** Step 3: the name and folder, Save, then "Set as" once saved. */
@Composable
internal fun SaveCard(composer: RingtoneComposer) {
    val focus = LocalFocusManager.current
    SectionCard("Save") {
        OutlinedTextField(
            value = composer.title,
            onValueChange = { composer.title = it },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }), // ✓ closes the keyboard
            supportingText = { Text("${composer.saveFolder.label}/${RingtoneStore.oggName(composer.title.ifBlank { composer.defaultTitle })}") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (composer.use == RingtoneUse.NOTIFICATION) {
            NoteText("Saved in Notifications, so it's listed with your notification sounds.")
        } else {
            FolderChoice(composer)
        }

        if (composer.saveIsCurrent) {
            SavedPanel(composer)
        } else {
            if (composer.savedUri != null) {
                Text(
                    "Changed since the last save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Button(
                onClick = composer::save,
                enabled = !composer.busy && composer.track != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (composer.savedUri != null) "Save again" else "Save ${composer.use.noun}") }
        }
    }
}

@Composable
private fun FolderChoice(composer: RingtoneComposer) {
    Text("Folder", style = MaterialTheme.typography.labelLarge)
    PillTabs(listOf(RingtoneFolder.RINGTONES, RingtoneFolder.COMPOSITIONS), composer.folder, { if (it == RingtoneFolder.RINGTONES) "Ringtones" else "Glyph Composer" }) {
        composer.folder = it
    }
    NoteText(
        if (composer.folder == RingtoneFolder.RINGTONES) {
            "Shows up in Settings › Sound with your ringtones."
        } else {
            "Ringtones/Compositions: also appears in Nothing's Glyph Composer library."
        },
    )
}

/** Where it was saved and the "Set as" buttons, what the user set out to make first. */
@Composable
private fun SavedPanel(composer: RingtoneComposer) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null)
                Spacer(Modifier.width(8.dp))
                TitleBlock("Saved", composer.savedLabel, MaterialTheme.typography.titleSmall, subtitleColor = LocalContentColor.current)
            }
            if (composer.madeFor.id != ThisPhone.real.id && isSupportedPhone()) {
                Text("Made for the ${composer.madeFor.displayName}: on this phone it plays without its lights.", style = MaterialTheme.typography.bodySmall)
            }
            // What the user set out to make comes first; the other use stays one tap away.
            RingtoneUse.entries.sortedBy { it != composer.use }.forEachIndexed { i, use ->
                val content: @Composable RowScope.() -> Unit = {
                    Icon(if (use == RingtoneUse.RINGTONE) Icons.Filled.Call else Icons.Filled.Notifications, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(use.action)
                }
                if (i == 0) {
                    Button({ composer.setAs(context, use) }, Modifier.fillMaxWidth(), enabled = !composer.busy, content = content)
                } else {
                    FilledTonalButton({ composer.setAs(context, use) }, Modifier.fillMaxWidth(), enabled = !composer.busy, content = content)
                }
            }
            Text(
                "Call your phone to see a ringtone's Glyphs. A notification sound's lights play while the screen is off.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
