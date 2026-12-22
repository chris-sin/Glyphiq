package com.oxkrish.glyphiq.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.oxkrish.glyphiq.ui.components.Help
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oxkrish.glyphiq.live.LiveSettings
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.oxkrish.glyphiq.ui.components.EffectPickerCard
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import androidx.compose.foundation.layout.fillMaxSize
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.IconBadge
import com.oxkrish.glyphiq.ui.components.AllowRow
import com.oxkrish.glyphiq.ui.components.ServiceControls
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.glyphiq.core.ringtone.GlyphTrack

/**
 * The live music visualizer: preview, on/off, the three things Android must allow, and the effect.
 * The visualizer itself runs in LiveVisualizerService, so it keeps going after this screen closes.
 */
@Composable
fun LiveScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Music visualizer", onBack, LiveHelp) {
    val context = LocalContext.current
    val settings = remember { LiveSettings(context) }
    val status by LiveVisualizer.status.collectAsStateWithLifecycle()
    // Collected only while this screen is visible: the service skips preview work otherwise.
    // Read only while drawing the preview, so frames don't recompose the screen.
    val row = LiveVisualizer.preview.collectAsStateWithLifecycle()
    var effect by remember { mutableStateOf(settings.effect) }
    var values by remember { mutableStateOf(settings.values) }

    // Permissions and the battery exemption change in other screens (and Android's dialogs): re-read them on return.
    val audioOk = rememberOnResume { LiveVisualizer.hasAudioPermission(context) }
    val notifyOk = rememberOnResume { context.notificationsAllowed() }
    val batteryOk = rememberOnResume { LiveVisualizer.isUnrestricted(context) }
    var startAfterGrant by remember { mutableStateOf(false) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (startAfterGrant && result[Manifest.permission.RECORD_AUDIO] == true) LiveVisualizer.start(context)
        startAfterGrant = false
    }
    fun askPermissions(thenStart: Boolean) {
        val wanted = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        val activity = context as? Activity
        // Android stops showing its dialog after the user declined twice: send them to the app's settings.
        val blocked = wanted.any { p ->
            settings.prefs.getBoolean("asked_$p", false) && activity?.shouldShowRequestPermissionRationale(p) == false &&
                androidx.core.content.ContextCompat.checkSelfPermission(context, p) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (blocked) {
            context.openAppSettings()
            return
        }
        settings.prefs.edit { wanted.forEach { putBoolean("asked_$it", true) } }
        startAfterGrant = thenStart
        permissions.launch(wanted.toTypedArray())
    }

    val supported = glyph.connected
    val running = status.running

    // Preview and on/off stay pinned (shrinking to a mini player) while the settings scroll, as in the composer.
    val surface = glyph.matrix
    val pane = rememberPinnedPreviewState()
    PinnedPreviewPane(
        state = pane,
        jump = if (effect.defaultText != null) SettingsJump.EDIT_TEXT else SettingsJump.SETTINGS,
        preview = {
            GlyphSurfacePreview(
                { row.value?.let { GlyphTrack.preview(surface, it) } ?: GlyphFrame.blank(surface) },
                surface,
                Modifier.fillMaxSize(),
            )
        },
        controls = {
            ServiceControls(
                title = null,
                status = statusText(status, supported),
                live = status.state == LiveVisualizer.State.PLAYING,
                problem = status.state == LiveVisualizer.State.PROBLEM,
                running = running,
                supported = supported,
                onStart = {
                    glyph.setMirroring(false)
                    if (audioOk) LiveVisualizer.start(context) else askPermissions(thenStart = true)
                },
                onStop = { LiveVisualizer.stop(context) },
            )
        },
    ) {
        // What Android has to allow: only what's still missing. Once all is granted the section goes.
        val ask = { askPermissions(thenStart = false) }
        val missing = listOfNotNull(
            Missing(Icons.Filled.Info, "Audio access", "Lets Android hand Glyphiq a rough spectrum of what's playing. Nothing is recorded or stored.", ask)
                .takeIf { !audioOk },
            Missing(Icons.Filled.Notifications, "Notification", "A quiet notification with a Stop button while it runs. Android requires one for background work.", ask)
                .takeIf { !notifyOk },
            Missing(Icons.Filled.Settings, "Run unrestricted", "Stops battery optimisation from pausing the visualizer. It already sleeps when nothing is playing.") {
                context.requestUnrestricted()
            }.takeIf { !batteryOk },
        )
        if (missing.isNotEmpty()) {
            SectionLabel("Allow to get started")
            GroupPanel {
                missing.forEachIndexed { i, m ->
                    if (i > 0) TileDivider()
                    AllowRow(m.title, m.why, leading = { IconBadge(m.icon) }, onAllow = m.allow)
                }
            }
        }

        // The music the visualizer hears, for the effect browser (published only while collected).
        // Read only by the browser's own clock, so captures don't recompose this screen.
        val heard = LiveVisualizer.features.collectAsStateWithLifecycle()
        EffectPickerCard(effect, values, { heard.value }, surface) {
            val next = it.defaults(values) // a text effect keeps the text typed so far
            effect = it
            values = next
            settings.effect = it
            settings.values = next
        }
        // As on Live animation: the preview's corner button jumps here (the picker above is the first
        // thing under the preview, so with it as the target the button counted as "already there").
        SectionLabel("Customise", Modifier.settingsTarget(pane))
        EffectSettingsCard(
            effect, values,
            textFocus = pane.textFocus,
            onParam = { key, v ->
                values = values.with(key, v)
                settings.values = values
            },
            onReset = {
                values = values.cleared()
                settings.values = values
            },
            onText = {
                values = values.withText(it)
                settings.values = values
            },
        )
        InfoNote(
            "Press Start, then play music in any app. The lights follow the sound at any volume.",
        )
    }
}

private val LiveHelp = Help(
    "Music visualizer",
    "How it works" to "Glyphiq listens to what your phone plays (YouTube, Spotify, Instagram, browsers…) " +
        "and lights the matrix to it. It follows the sound itself, so it works at any volume but stays dark " +
        "when muted.",
    "Your privacy" to "Android gives Glyphiq a rough spectrum of the sound, not a recording. Nothing is " +
        "saved or sent anywhere.",
    "In the background" to "It keeps running with Glyphiq closed and sleeps while nothing plays. Stop it " +
        "here or from its notification.",
    "Picking a look" to "Flip through effects with ‹ ›, or open the list to see them all moving at once. " +
        "Each has its own settings; Music sync sets what it follows (beat, bass...).",
    "What it can't hear" to "Phone calls and some games' low-latency sound. A Glyph Toy you open with the " +
        "Glyph Button covers the visualizer until you leave it.",
)

private fun statusText(status: LiveVisualizer.Status, supported: Boolean): String = when (status.state) {
    LiveVisualizer.State.OFF -> if (supported) "Off" else NEEDS_PHONE
    LiveVisualizer.State.WAITING -> "On · waiting for music"
    LiveVisualizer.State.PLAYING -> "On · following the music"
    LiveVisualizer.State.PROBLEM -> status.detail
}

/** Something Android still has to allow: what it is for, and how to ask. */
private class Missing(val icon: ImageVector, val title: String, val why: String, val allow: () -> Unit)

private fun Context.notificationsAllowed(): Boolean =
    getSystemService(android.app.NotificationManager::class.java)?.areNotificationsEnabled() == true

/** Android's one-tap "Allow / Deny" dialog for running unrestricted; falls back to the settings list. */
@SuppressLint("BatteryLife") // sideloaded app; the user asks for this explicitly
private fun Context.requestUnrestricted() {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
    try {
        startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}

private fun Context.openAppSettings() {
    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())) }
}
