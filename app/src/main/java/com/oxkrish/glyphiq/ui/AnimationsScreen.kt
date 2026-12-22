@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.oxkrish.glyphiq.ui

import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.Icons
import com.oxkrish.glyphiq.ui.components.IconBadge
import com.oxkrish.glyphiq.ui.components.AllowRow
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.notificationsAllowed
import com.oxkrish.glyphiq.ui.components.rememberNotificationsRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.glyphiq.core.ringtone.ParamGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.show.ShowSettings
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.DefaultSlider
import com.oxkrish.glyphiq.ui.components.EffectPickerCard
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.ServiceControls
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.show.ShowPlayer
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val ROTATE_CHOICES = listOf(30 to "30 s", 60 to "1 min", 300 to "5 min")
private val SLEEP_CHOICES = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 h", 120 to "2 h")

/**
 * Animations: looping light shows on a built-in beat (no music: that's the Live visualizer, so
 * there are no Music sync settings here). A pinned preview with Start/Stop and a settings
 * button that jumps to Customise; then, as on every lights screen, the effect picker first,
 * playback (tempo of the built-in beat, shuffle through ready-made animations, sleep timer) and
 * the effect's settings. Whatever is picked stays on the Glyph Matrix until Stop, also
 * with the app closed ([com.oxkrish.glyphiq.show.GlyphShowService]); changes apply live.
 */
@Composable
fun AnimationsScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Live animation", onBack, AnimationsHelp) {
    val context = LocalContext.current
    val settings = remember { ShowSettings(context) }
    val running by GlyphShow.running.collectAsStateWithLifecycle()
    val problem by GlyphShow.problem.collectAsStateWithLifecycle()
    var effect by remember { mutableStateOf(settings.effect) }
    var values by remember { mutableStateOf(settings.values) }
    var tempo by remember { mutableFloatStateOf(settings.tempo) }
    var rotate by remember { mutableStateOf(settings.rotate) }
    var rotateSeconds by remember { mutableIntStateOf(settings.rotateSeconds) }
    var sleepMinutes by remember { mutableIntStateOf(settings.sleepMinutes) }
    var stopAt by remember { mutableLongStateOf(settings.stopAt) }
    val supported = glyph.connected
    val surface = glyph.matrix
    val pane = rememberPinnedPreviewState()
    val editsText = !rotate && effect.defaultText != null
    val notifyOk = rememberOnResume { context.notificationsAllowed() }
    val askNotifications = rememberNotificationsRequest()

    val spec = remember(effect, values, rotate, rotateSeconds) { ShowSettings.spec(effect, values, rotate, rotateSeconds) }
    val title = if (rotate) "Shuffle" else effect.title

    fun customised(next: EffectValues) {
        values = next
        settings.values = next
    }

    PinnedPreviewPane(
        state = pane,
        jump = if (editsText) SettingsJump.EDIT_TEXT else SettingsJump.SETTINGS,
        preview = { ShowMatrix(remember(spec, tempo) { ShowPlayer(surface, spec, tempo.toDouble()) }, surface, Modifier.fillMaxSize()) },
        controls = {
            ServiceControls(
                title = title,
                status = problem ?: when {
                    !supported -> NEEDS_PHONE
                    running && stopAt > 0 -> "Playing on the back · stops in ${remaining(stopAt)}"
                    running -> "Playing on the back"
                    else -> "Not playing"
                },
                live = running,
                problem = problem != null,
                running = running,
                supported = supported,
                onStart = {
                    glyph.setMirroring(false)
                    GlyphShow.start(context)
                    stopAt = settings.stopAt
                },
                onStop = { GlyphShow.stop(context) },
            )
        },
    ) {
        // As on the Music visualizer: say what Android still has to allow (it plays without, but then
        // there's no notification to stop it from, which the notes below promise).
        if (!notifyOk) {
            SectionLabel("Allow")
            GroupPanel {
                AllowRow(
                    "Notifications",
                    "A quiet notification with a Stop button while it plays, so you can stop it from anywhere.",
                    leading = { IconBadge(Icons.Filled.Notifications) },
                    onAllow = askNotifications,
                )
            }
        }

        // The light effect comes first, as on every other lights screen (the card has its own title).
        EffectPickerCard(effect, values, heard = null, surface = surface) {
            if (rotate) {
                rotate = false
                settings.rotate = false
            }
            effect = it
            settings.effect = it
            customised(it.defaults(values))
        }

        SectionLabel("Playback")
        GroupPanel {
            Column(Modifier.padding(16.dp)) {
                DefaultSlider(
                    label = "Tempo",
                    value = tempo,
                    default = DemoGroove.BPM.toFloat(),
                    range = 60f..180f,
                    valueText = "${tempo.roundToInt()} BPM",
                    onChange = {
                        tempo = it.roundToInt().toFloat()
                        settings.tempo = tempo
                    },
                    step = 1f,
                )
            }
            TileDivider()
            SwitchRow(
                title = "Shuffle",
                summary = "Play a mix of ready-made animations in turn, fading from one to the next",
                checked = rotate,
            ) {
                rotate = it
                settings.rotate = it
            }
            if (rotate) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    ChipRow(ROTATE_CHOICES, rotateSeconds) {
                        rotateSeconds = it
                        settings.rotateSeconds = it
                    }
                }
            }
            TileDivider()
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sleep timer", style = MaterialTheme.typography.titleMedium)
                NoteText(
                    when {
                        running && stopAt > 0 -> "Stops in ${remaining(stopAt)}"
                        sleepMinutes > 0 -> "Stops by itself, counted from Start"
                        else -> "Plays until you stop it"
                    },
                )
                ChipRow(SLEEP_CHOICES, sleepMinutes) {
                    sleepMinutes = it
                    settings.sleepMinutes = it
                    // Already playing: count from now.
                    if (running) {
                        settings.armSleepTimer()
                        stopAt = settings.stopAt
                    }
                }
            }
        }

        SectionLabel("Customise", Modifier.settingsTarget(pane))
        if (rotate) {
            InfoNote("Shuffle is on. Turn it off, or pick a light effect above, to customise one.")
        } else {
            EffectSettingsCard(
                effect, values,
                onParam = { key, v -> customised(values.with(key, v)) },
                onReset = { customised(values.cleared()) },
                onText = { customised(values.withText(it)) },
                hide = setOf(ParamGroup.MUSIC), // a built-in beat: nothing to sync to
                textFocus = pane.textFocus,
            )
        }
        InfoNote(
            "Start puts the animation on the back of your phone. It keeps looping with Glyphiq closed until " +
                "you press Stop, here or in the notification.",
        )
    }
}

private val AnimationsHelp = Help(
    "Live animation",
    "What they are" to "Light shows for the Glyph Matrix that play on a built-in beat, so no music is " +
        "needed. For lights that follow real music, use the Music visualizer instead.",
    "Start and Stop" to "Pick a light effect, then press Start. It stays on with Glyphiq " +
        "closed until you press Stop, here or in the notification.",
    "Playback" to "Tempo sets the speed of the built-in beat. Shuffle plays a mix of ready-made animations in turn. " +
        "The sleep timer stops it by itself.",
    "Customise" to "The sliders button on the preview jumps here (on text, the pencil goes straight to the " +
        "words). Change how the picked effect looks.",
    "Glyph Toys" to "A Glyph Toy you open with the Glyph Button covers the animation until you leave the toy.",
)

/** Time left until [stopAt], refreshed every second while shown. */
@Composable
private fun remaining(stopAt: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stopAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val s = ((stopAt - now) / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
