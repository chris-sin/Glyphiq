package com.oxkrish.glyphiq.ringtone

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oxkrish.glyphiq.design.MyPicture
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.components.EffectPickerCard
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.MediaTransport
import com.oxkrish.glyphiq.ui.components.NavTile
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.SectionCard
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.settingsTarget

/**
 * Steps 2 and 3: the pinned preview and transport (a mini player once scrolled) over the lights'
 * settings (an effect, a video's look, or nothing for an opened ringtone) and the save card.
 */
@Composable
internal fun LightsPane(composer: RingtoneComposer) {
    val pane = rememberPinnedPreviewState()
    PinnedPreviewPane(
        state = pane,
        // An opened ringtone has no effect to change: nothing to jump to.
        jump = when {
            composer.imported -> null
            composer.video == null && composer.effect.defaultText != null -> SettingsJump.EDIT_TEXT
            else -> SettingsJump.SETTINGS
        },
        preview = { GlyphSurfacePreview({ composer.frame }, composer.frame.surface, Modifier.fillMaxSize()) },
        controls = { Transport(composer.playback, enabled = composer.track != null) },
        caption = {
            Text(
                "${composer.frame.litCount} LEDs lit · 60 fps",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        GroupPanel { MirrorRow(composer) }
        when {
            composer.imported -> ImportedCard()
            composer.video != null -> {
                GroupPanel(Modifier.settingsTarget(pane)) {
                    NavTile(
                        title = "Framing",
                        summary = "Move or zoom the circle on the video",
                        onClick = composer::editFrame,
                        leading = { Icon(Icons.Filled.Edit, null) },
                        enabled = !composer.busy,
                    )
                }
                VideoLookCard(composer.frameStep)
            }
            else -> {
                val picture by MyPicture.cover.collectAsStateWithLifecycle()
                var made by remember { mutableStateOf(picture) } // the one the lights were made with
                LaunchedEffect(picture) {
                    if (picture !== made) composer.pictureChanged()
                    made = picture
                }
                EffectPickerCard(
                    composer.effect, composer.values, composer::heardNow, composer.surface,
                    Modifier.settingsTarget(pane), composer::selectEffect,
                )
                EffectSettingsCard(
                    composer.effect, composer.values, composer::setParam, composer::resetParams, composer::setText,
                    textFocus = pane.textFocus,
                    perLight = true,
                )
            }
        }
        SaveCard(composer)
    }
}

/** Its own composable, so the moving playhead recomposes only the transport. */
@Composable
private fun Transport(playback: LightsPlayback, enabled: Boolean) = MediaTransport(
    playing = playback.playing,
    positionMs = playback.positionMs,
    endMs = playback.durationMs,
    loop = playback.loop,
    onPlayPause = playback::toggle,
    onStop = playback::stop,
    onSeek = playback::seek,
    onLoop = { playback.loop = it },
    enabled = enabled,
)

@Composable
private fun ImportedCard() {
    SectionCard("Opened Glyph sound") {
        InfoNote(
            "These are the file's own lights. Saving keeps its audio exactly and only rewrites the name and tags. " +
                "To make new lights, go back and create a new one from its audio.",
        )
    }
}
