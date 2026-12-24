package com.oxkrish.glyphiq.ui

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.OneShotScene
import com.oxkrish.glyphiq.R
import com.oxkrish.glyphiq.trigger.TriggerPlayer
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.AllowRow
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.NothingModal
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.PinnedPreviewState
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.openNotificationAccess
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.renderTicks
import com.oxkrish.glyphiq.ui.components.startSafely

/** A trigger light looping on screen, with a short dark pause between plays. */
@Composable
private fun TriggerPreview(surface: MatrixSurface, key: Any, make: () -> OneShotScene) {
    var frame by remember { mutableStateOf(GlyphFrame.blank(surface)) }
    LaunchedEffect(key) {
        val scene = make()
        renderTicks({ t -> scene.render(surface, t % (scene.durationMs + 700)) }) { frame = it }
    }
    GlyphSurfacePreview({ frame }, surface, Modifier.fillMaxSize())
}

/**
 * The frame of a trigger screen: the light looping in a pinned preview, with [title], its
 * [status] and Try it (plays [make] on the phone) beside it; [content] scrolls below.
 */
@Composable
internal fun TriggerPage(
    glyph: GlyphController,
    title: String,
    status: String,
    previewKey: Any,
    make: () -> OneShotScene,
    content: @Composable ColumnScope.(PinnedPreviewState) -> Unit,
) {
    val context = LocalContext.current
    val pane = rememberPinnedPreviewState()
    PinnedPreviewPane(
        state = pane,
        jump = SettingsJump.SETTINGS,
        preview = { TriggerPreview(glyph.matrix, previewKey, make) },
        controls = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(glyph.offBack()?.takeIf { glyph.connected } ?: status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(onClick = { TriggerPlayer.play(context) { make() } }, enabled = glyph.offBack() == null) { Text("Try it") }
            }
        },
    ) { content(pane) }
}

/** Glyphiq's own icon as a sample notification's app icon, for the moment previews. */
@Composable
internal fun rememberSampleIcon(surface: MatrixSurface): IntArray? {
    val context = LocalContext.current
    return remember(surface) { Triggers.iconPixels(context, Icon.createWithResource(context, R.drawable.ic_stat_live), surface) }
}

/**
 * A step in Nothing's own settings that a light needs, kept on its page: Nothing's lights are
 * system lights and cover ours, and no readable setting says whether the step is done, so it
 * can't hide itself. The button opens [open]'s intent.
 */
@Composable
internal fun NothingFirstPanel(title: String, text: String, button: String, open: (Context) -> Intent?) {
    val context = LocalContext.current
    GroupPanel { StepRow(title, text, button) { context.startSafely(open(context)) } }
}

/** A step to take outside Glyphiq: what and why in [text], and a [button] (if any) that goes there. */
@Composable
internal fun StepRow(title: String, text: String, button: String?, onClick: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        NoteText(text)
        if (button != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onClick) { Text(button) }
            }
        }
    }
}

/** A one-time explanation (until [seen]) of how a light sits with Nothing's own; [onSeen] records it. */
@Composable
internal fun NothingOnceNote(title: String, text: String, seen: Boolean, onSeen: () -> Unit) {
    var open by remember { mutableStateOf(!seen) }
    if (!open) return
    val done = {
        onSeen()
        open = false
    }
    NothingModal(title, text, onBack = done) {
        Button(onClick = done, modifier = Modifier.fillMaxWidth()) { Text("Got it") }
    }
}

/** A list of words or names the user types: a field with Add, then each as a chip to remove. */
@Composable
internal fun WordList(description: String, placeholder: String, items: List<String>, onChange: (List<String>) -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NoteText(description)
        var word by remember { mutableStateOf("") }
        fun add() {
            val w = word.trim()
            if (w.isNotEmpty() && items.none { it.equals(w, ignoreCase = true) }) onChange(items + w)
            word = ""
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = word,
                onValueChange = { word = it.take(40) },
                placeholder = { Text(placeholder) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = ::add, enabled = word.isNotBlank()) { Text("Add") }
        }
        if (items.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in items) {
                    InputChip(
                        selected = false,
                        onClick = { onChange(items - k) },
                        label = { Text(k) },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remove", Modifier.size(16.dp)) },
                    )
                }
            }
        }
    }
}

/** Asks for notification access (shown while it's missing): what it's for in [why], and Allow. */
@Composable
internal fun NotificationAccessPanel(why: String) {
    val context = LocalContext.current
    GroupPanel { AllowRow("Notification access", why) { context.openNotificationAccess() } }
}
