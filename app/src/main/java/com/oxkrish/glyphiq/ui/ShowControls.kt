package com.oxkrish.glyphiq.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.show.ShowSettings
import com.oxkrish.glyphiq.ui.components.ServiceControls
import com.oxkrish.glyphiq.ui.components.rememberPrefsValue

/** What the shared player ([GlyphShow]) can have on the back. */
enum class ShowMode { ANIMATION, DESIGN }

/** What the player has on the back right now (null = nothing), kept up to date while shown. */
@Composable
fun rememberShowPlaying(): ShowMode? {
    val context = LocalContext.current
    val settings = remember { ShowSettings(context) }
    val running by GlyphShow.running.collectAsStateWithLifecycle()
    val design = rememberPrefsValue(settings.prefs, ShowSettings.KEY_PLAYS_DESIGN) { settings.playsDesign }
    return if (!running) null else if (design) ShowMode.DESIGN else ShowMode.ANIMATION
}

/**
 * Start/Stop and status for one [mode] of the shared player, as on the Live animation and Designs
 * pages. [ready] = there is something to play; [playingNote] adds to "Playing on the back";
 * [onStarted] runs after Start.
 */
@Composable
fun ShowControls(
    glyph: GlyphController,
    mode: ShowMode,
    title: String,
    ready: Boolean = true,
    playingNote: String? = null,
    onStarted: () -> Unit = {},
) {
    val context = LocalContext.current
    val problem by GlyphShow.problem.collectAsStateWithLifecycle()
    val playing = rememberShowPlaying() == mode
    ServiceControls(
        title = title,
        status = problem ?: when {
            !glyph.connected -> NEEDS_PHONE
            playing -> listOfNotNull("Playing on the back", playingNote).joinToString(" · ")
            else -> "Not playing"
        },
        live = playing,
        problem = problem != null,
        running = playing,
        supported = glyph.connected && ready,
        onStart = {
            glyph.setMirroring(false)
            GlyphShow.start(context, design = mode == ShowMode.DESIGN)
            onStarted()
        },
        onStop = { GlyphShow.stop(context) },
    )
}
