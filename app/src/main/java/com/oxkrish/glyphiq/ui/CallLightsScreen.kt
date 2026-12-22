package com.oxkrish.glyphiq.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.trigger.GlyphNotificationListener
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.ReadingDirectionRow
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.oxkrish.glyphiq.ui.components.startSafely
import androidx.compose.runtime.saveable.rememberSaveable
import com.glyphiq.core.events.PhoneEvent
import com.oxkrish.glyphiq.ui.events.eventLooks
import com.oxkrish.glyphiq.ui.events.setLights
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind

/**
 * Call lights (Home → System): who is calling, on the back of the phone while it rings. The name
 * comes from the ringing call's notification (any calling app), so it needs notification access.
 * Nothing's lights are system lights and cover ours, so the page keeps two steps at the top: the
 * phone's ringtone ("Keep Glyph lights off"), and other calling apps' own ringtones, which Nothing
 * covers with its default light unless they are Nothing ringtones (checked with WhatsApp on the
 * Phone (3), 2026-12-22).
 */
@Composable
fun CallLightsScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Call lights", onBack, CallLightsHelp) {
    val context = LocalContext.current
    val s = remember { TriggerSettings(context) }
    val access = rememberOnResume { Triggers.hasNotificationAccess(context) }
    var on by remember { mutableStateOf(s.calls) }
    val looks = remember { MomentLookState(s, MomentKind.CALL, s.callLook) }
    var firstName by remember { mutableStateOf(s.callFirstName) }
    var rtl by remember { mutableStateOf(s.callRtl) }
    var sample by remember { mutableStateOf("John Doe") }
    val surface = glyph.matrix
    // The preview's call: the sample name, split as a real caller's would be, and Glyphiq's icon as the app's.
    val icon = rememberSampleIcon(surface)
    val moment = remember(sample, firstName, rtl, icon) {
        val (first, second) = s.callLines(sample)
        Moment(MomentKind.CALL, first, second, icon, rtl)
    }
    // "In a call" (an event light) shares the page: the segments pick which one the preview and picker show.
    val during = remember { eventLooks(s, PhoneEvent.IN_CALL) }
    var duringOn by remember { mutableStateOf(s.lights(PhoneEvent.IN_CALL)) }
    var showDuring by rememberSaveable { mutableStateOf(false) }
    val make = if (showDuring) during::preview else ({ momentPreview(looks.look, looks.values, moment) })

    TriggerPage(
        glyph, if (showDuring) PhoneEvent.IN_CALL.title else "Call lights",
        when {
            showDuring -> if (duringOn) "On · while you're on a call" else "Off · Try it plays it once"
            !access -> "Needs notification access"
            on -> "On · plays while a call rings"
            else -> "Off"
        },
        listOf(showDuring, looks.look, looks.values, moment, during.look, during.values), make,
    ) { pane ->
        if (!access) {
            NotificationAccessPanel(
                "Android asks once. Glyphiq reads the caller's name from the ringing call's notification and " +
                    "shows it on the back; it's never stored or sent anywhere.",
            )
        }
        GroupPanel {
            SwitchRow(
                title = "Call lights",
                summary = "Who's calling, from the phone app or apps like WhatsApp",
                checked = on && access,
                enabled = access,
            ) {
                on = it
                s.calls = it
                showDuring = false
            }
            TileDivider()
            SwitchRow(PhoneEvent.IN_CALL.title, "While you're on a call, also with apps like WhatsApp", duringOn) {
                duringOn = it
                showDuring = true
                setLights(context, s, PhoneEvent.IN_CALL, it)
            }
        }
        // Always shown: no readable setting says whether either step is done.
        RingtoneStepsPanel()

        LightTabs(listOf(false, true), showDuring, { if (it) PhoneEvent.IN_CALL.title else RINGING }, Modifier.settingsTarget(pane)) {
            showDuring = it
        }
        if (showDuring) {
            during.Settings(surface, PhoneEvent.IN_CALL.title)
        } else {
            MomentLookSettings(looks, moment, surface, title = RINGING) { looks.pick(it) { l -> s.callLook = l } }
            SectionLabel("Name")
            GroupPanel {
                SwitchRow(
                    title = "First name only",
                    summary = "Keep surnames off the back of your phone",
                    checked = firstName,
                ) {
                    firstName = it
                    s.callFirstName = it
                }
                TileDivider()
                ReadingDirectionRow(rtl) {
                    rtl = it
                    s.callRtl = it
                }
                TileDivider()
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = sample,
                        onValueChange = { sample = it.take(40) },
                        label = { Text("Name in the preview") },
                        supportingText = { Text("Only for trying effects; calls show the caller's name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        InfoNote(
            listOf(
                "The light plays while the call rings and fades out when you answer, decline or miss it.",
                "The name is the one your phone or calling app shows: a contact's name, or the number for " +
                    "unknown callers. Do Not Disturb is respected.",
                "Glyph Toys you have open on the back cover it, as they cover every app's lights.",
            ),
        )
    }

    // Once: how this sits with Nothing's own call lights.
    NothingOnceNote(
        "Call lights",
        "Glyphiq shows who's calling on the back while the phone rings, from the phone app and calling " +
            "apps like WhatsApp.\n\nNothing's own lights come first, so two settings decide whether you " +
            "see it:\n\n• Phone calls: turn on Keep Glyph lights off for your ringtone.\n• WhatsApp and " +
            "other calling apps: in the app, pick one of Nothing's ringtones for calls. With any other " +
            "sound, Nothing plays its own default light over Glyphiq's.\n\nBoth steps stay at the top of " +
            "this page.",
        seen = s.callNoteSeen,
    ) { s.callNoteSeen = true }
}

/**
 * The two settings outside Glyphiq that decide whether a call light shows. Calling apps that rang
 * since Glyphiq started (`Recent.callApps`, memory only) are named, with a button to open the
 * first; otherwise WhatsApp's, when it's installed.
 */
@Composable
private fun RingtoneStepsPanel() {
    val context = LocalContext.current
    val apps = rememberOnResume {
        val pm = context.packageManager
        (GlyphNotificationListener.Recent.callApps().ifEmpty { listOf(WHATSAPP) })
            .mapNotNull { pkg ->
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
                val launch = pm.getLaunchIntentForPackage(pkg)
                if (label == null || launch == null) null else Triple(pkg, label, launch)
            }
    }
    val rang = GlyphNotificationListener.Recent.callApps().isNotEmpty() && apps.isNotEmpty()
    GroupPanel {
        RingtoneStep(
            "Phone calls",
            "Nothing plays your ringtone's own Glyph lights, and they cover Glyphiq's. In Settings › Sound, " +
                "choose your ringtone and turn on Keep Glyph lights off.",
            "Open sound settings",
        ) { context.startSafely(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        TileDivider()
        val names = apps.joinToString(", ") { it.second }
        RingtoneStep(
            "WhatsApp and other calling apps",
            (if (rang) "$names rang recently. " else "") +
                "These apps play their own ringtone. Unless it's one of Nothing's, Nothing lights its default " +
                "Glyph light over Glyphiq's. In the app, choose a Nothing ringtone for calls (WhatsApp: " +
                "Settings › Notifications › Calls › Ringtone).",
            apps.firstOrNull()?.let { "Open ${it.second}" },
        ) { apps.firstOrNull()?.let { context.startSafely(it.third) } }
    }
}

@Composable
private fun RingtoneStep(title: String, text: String, button: String?, onClick: () -> Unit) {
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

private const val WHATSAPP = "com.whatsapp"

private val CallLightsHelp = Help(
    "Call lights",
    "What it is" to "While your phone rings, the back shows who's calling, with a centrepiece like a rocking " +
        "receiver. It works for the phone app and calling apps like WhatsApp, Telegram or Signal, with Glyphiq closed.",
    "Getting started" to "Allow notification access, switch Call lights on and pick a light effect: ‹ › flips through " +
        "them, See all shows every one moving. Try it plays a short call on the back with the name in the preview.",
    "Make it yours" to "Each effect keeps its own settings: its shape, the text, brightness, the " +
        "centrepiece (receiver, the calling app's icon, a heart...) and how it moves, and the speed. The Name " +
        "group sets what the name shows and which way it reads.",
    "Your ringtone's lights" to "Nothing plays the ringtone's own Glyph lights on a call, and they're system " +
        "lights, so they cover Glyphiq's. In Settings › Sound, choose your ringtone and turn on Keep Glyph " +
        "lights off; then Glyphiq's call light shows. Glyph Toys you have open cover it too.",
    "WhatsApp and other apps" to "Calling apps play their own ringtone. If it isn't one of Nothing's, Nothing " +
        "lights its default Glyph light for as long as it rings, over Glyphiq's. In the app's settings, pick a " +
        "Nothing ringtone for calls (WhatsApp: Settings › Notifications › Calls › Ringtone). Nothing doesn't " +
        "play a ringtone's own pattern for other apps' calls, so with Call lights off the back stays dark.",
    "Privacy" to "The name only goes to the matrix: it isn't stored, logged or sent anywhere. Effects under " +
        "Centrepiece and Rings and edges show no name at all, and First name only keeps surnames off the back.",
)

private const val RINGING = "Ringing"
