package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.ringtone.RingtoneUse
import com.oxkrish.glyphiq.ui.components.PillTabs
import androidx.compose.material.icons.outlined.Call
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ringtone.composerHelp
import com.oxkrish.glyphiq.ringtone.RINGTONE_TYPES
import com.oxkrish.glyphiq.ringtone.INPUT_TYPES
import com.oxkrish.glyphiq.ringtone.VIDEO_TYPES
import com.oxkrish.glyphiq.ringtone.RingtoneComposer
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.NavTile
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.FloatingTabsClearance
import android.provider.Settings
import android.content.Intent
import android.content.Context
import android.content.ActivityNotFoundException
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.runtime.remember
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayArrow
import com.oxkrish.glyphiq.ui.components.GlyphiqIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.SectionLabel

/**
 * The Sounds tab, like the Sounds tab of Nothing's Glyph app: the title, a Notifications |
 * Ringtones switch ([PillTabs]), then plain rows. The half picked is [RingtoneComposer.use]: it
 * sets how much of a song the trim takes at first and which "Set as" the editor offers first. It
 * is the only front page for the editor: it picks the file, starts the load and opens the editor
 * ([Destination.COMPOSER]), which closes itself back to here when there's nothing left to edit.
 */
@Composable
fun SoundsTab(composer: RingtoneComposer, onEdit: () -> Unit) {
    val context = LocalContext.current
    val pickSong = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            composer.loadAudio(uri)
            onEdit()
        }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            composer.loadVideo(uri)
            onEdit()
        }
    }
    val pickRingtone = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            composer.importRingtone(uri)
            onEdit()
        }
    }
    // Starting another while one with unsaved lights is in progress asks first.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun guarded(action: () -> Unit) {
        if (composer.hasUnsavedLights) pending = action else action()
    }
    pending?.let { go ->
        ChoiceModal(
            title = "Start another?",
            message = "The sound in progress has lights that aren't saved. Starting another drops them.",
            primary = ModalAction("Start another") {
                pending = null
                go()
            },
            secondary = ModalAction("Continue the current one") {
                pending = null
                onEdit()
            },
            onDismiss = { pending = null },
        )
    }
    val ringtone = composer.use == RingtoneUse.RINGTONE

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 56.dp, bottom = FloatingTabsClearance),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            LocalAppSettings.current.title("Sounds"),
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.padding(start = 8.dp, bottom = 16.dp),
        )
        PillTabs(
            RingtoneUse.entries, composer.use,
            { if (it == RingtoneUse.RINGTONE) "Ringtones" else "Notifications" },
            Modifier.padding(bottom = 12.dp),
            enabled = !composer.busy,
        ) { composer.use = it }
        if (composer.hasContent) {
            SectionLabel("In progress")
            GroupPanel {
                NavTile(
                    title = "Continue",
                    summary = composer.sourceName ?: "Your sound",
                    onClick = onEdit,
                    leading = { Icon(Icons.Outlined.PlayArrow, null, Modifier.size(24.dp)) },
                )
            }
            Spacer(Modifier.size(12.dp))
        }
        SectionLabel("Make")
        GroupPanel {
            NavTile(
                title = "Create from a song",
                summary = if (ringtone) "Any song or sound: trim it, pick its light effect, save" else "A few seconds of a song, with its own lights",
                onClick = { guarded { pickSong.launch(INPUT_TYPES) } },
                leading = { Icon(GlyphiqIcons.Ringtone, null, Modifier.size(24.dp)) },
                enabled = !composer.busy,
            )
            TileDivider()
            NavTile(
                title = "Create from a video",
                summary = if (ringtone) "Its picture lights the matrix: trim, frame, save" else "A short clip: its picture lights the matrix",
                onClick = { guarded { pickVideo.launch(VIDEO_TYPES) } },
                leading = { Icon(GlyphiqIcons.Video, null, Modifier.size(24.dp)) },
                enabled = !composer.busy,
            )
            TileDivider()
            NavTile(
                title = if (ringtone) "Open a Glyph ringtone" else "Open a Glyph sound",
                summary = "Preview one on the matrix, rename it or save a copy",
                onClick = { guarded { pickRingtone.launch(RINGTONE_TYPES) } },
                leading = { Icon(Icons.Outlined.Edit, null, Modifier.size(24.dp)) },
                enabled = !composer.busy,
            )
        }
        Spacer(Modifier.size(12.dp))
        SectionLabel(if (ringtone) "For all contacts" else "For all apps")
        GroupPanel {
            NavTile(
                title = if (ringtone) "Phone ringtone" else "Default notification sound",
                summary = "Choose it in Android's sound settings",
                onClick = { context.openSoundSettings() },
                leading = { Icon(if (ringtone) Icons.Outlined.Call else Icons.Outlined.Notifications, null, Modifier.size(24.dp)) },
            )
        }
        Spacer(Modifier.size(8.dp))
        InfoNote(
            if (ringtone) {
                "A Glyph ringtone carries its own lights: when someone calls, the matrix plays them with the sound. " +
                    "Give a contact their own to know who's calling, even on silent."
            } else {
                "A Glyph notification sound carries its own lights: they play with each notification while the screen " +
                    "is off. Short sounds suit notifications best."
            },
            more = composerHelp(composer.use),
        )
    }
}

/** Android's sound settings, where the ringtone and the notification sound are chosen. */
private fun Context.openSoundSettings() {
    try {
        startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
