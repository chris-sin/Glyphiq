package com.oxkrish.glyphiq.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.ReadingDirectionRow
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind

/**
 * Call lights (Home → System): who is calling, on the back of the phone while it rings. The name
 * comes from the ringing call's notification (any calling app), so it needs notification access.
 * The ringtone's own Glyph lights are system lights and cover ours; the page keeps the step that
 * turns them off (the ringtone picker's "Keep Glyph lights off") at the top.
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
    val make = { momentPreview(looks.look, looks.values, moment) }

    TriggerPage(
        glyph, "Call lights",
        when {
            !access -> "Needs notification access"
            on -> "On · plays while a call rings"
            else -> "Off"
        },
        listOf(looks.look, looks.values, moment), make,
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
            }
        }
        // Always shown: without this step Nothing's ringtone lights cover the caller's name.
        NothingFirstPanel(
            "Turn off your ringtone's Glyph lights",
            "Nothing plays your ringtone's own lights when a call comes in, and they cover Glyphiq's. In " +
                "Settings, open Sound, choose your ringtone, and turn on Keep Glyph lights off.",
            "Open sound settings",
        ) { android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS) }

        MomentLookSettings(looks, moment, surface, Modifier.settingsTarget(pane)) { looks.pick(it) { l -> s.callLook = l } }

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
                    supportingText = { Text("Only for trying looks; calls show the caller's name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
            "apps like WhatsApp. It reads the name from the call's notification, so it needs notification " +
            "access.\n\nOne step is needed: your ringtone plays its own Glyph lights, and they cover " +
            "Glyphiq's. In Settings, open Sound, choose your ringtone and turn on Keep Glyph lights off. " +
            "The page keeps this step at the top.",
        seen = s.callNoteSeen,
    ) { s.callNoteSeen = true }
}

private val CallLightsHelp = Help(
    "Call lights",
    "What it is" to "While your phone rings, the back shows who's calling, with a centrepiece like a rocking " +
        "receiver. It works for the phone app and calling apps like WhatsApp, Telegram or Signal, with Glyphiq closed.",
    "Getting started" to "Allow notification access, switch Call lights on and pick a look: ‹ › flips through " +
        "them, See all shows every one moving. Try it plays a short call on the back with the name in the preview.",
    "Make it yours" to "Each look has its own settings, kept per look: its shape, the text, brightness, the " +
        "centrepiece (receiver, the calling app's icon, a heart...) and how it moves, and the speed. The Name " +
        "group sets what the name shows and which way it reads.",
    "Your ringtone's lights" to "Nothing plays the ringtone's own Glyph lights on a call, and they're system " +
        "lights, so they cover Glyphiq's. In Settings → Sound, choose your ringtone and turn on Keep Glyph " +
        "lights off; then Glyphiq's call light shows. Glyph Toys you have open cover it too.",
    "Privacy" to "The name only goes to the matrix: it isn't stored, logged or sent anywhere. Looks under " +
        "Centrepiece and Rings and edges show no name at all, and First name only keeps surnames off the back.",
)
