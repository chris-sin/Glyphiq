package com.oxkrish.glyphiq.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.oxkrish.glyphiq.trigger.GlyphNotificationListener
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.ChipRow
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
import com.oxkrish.glyphiq.ui.components.rememberSetting
import com.oxkrish.glyphiq.ui.components.settingsTarget

/**
 * Notification lights: a light on the back when a notification comes from an app, person or
 * group you picked, or has one of your words. Who it's from wins over which app (a person's own
 * look, and they may break through the schedule). Needs notification access.
 */
@Composable
fun NotificationLightsScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Notification lights", onBack, NotificationLightsHelp) {
    val context = LocalContext.current
    val s = remember { TriggerSettings(context) }
    val access = rememberOnResume { Triggers.hasNotificationAccess(context) }
    var on by rememberSetting(s::notify)
    val looks = remember { MomentLookState(s, MomentKind.NOTIFICATION, s.notifyLook) }
    var screenOff by rememberSetting(s::screenOffOnly)
    var shows by rememberSetting(s::notifyShows)
    var words by rememberSetting(s::notifyWords)
    var rtl by rememberSetting(s::notifyRtl)
    var apps by rememberSetting(s::apps)
    var allApps by rememberSetting(s::allApps)
    var except by rememberSetting(s::exceptApps)
    var keywords by rememberSetting(s::keywords)
    var people by rememberSetting(s::people)
    val installed = rememberInstalledApps()
    val appLooks = remember { mutableStateMapOf<String, MomentLook?>() } // those changed here
    val surface = glyph.matrix
    // The preview's sample: a message from Alex in Glyphiq (its icon as the app's), shown as "What it shows" says.
    val icon = rememberSampleIcon(surface)
    val moment = remember(shows, words, rtl, icon) {
        val (first, second) = s.notifyLines("Alex", "Glyphiq", "See you at 7")
        Moment(MomentKind.NOTIFICATION, first, second, icon, rtl)
    }
    val make = { momentPreview(looks.look, looks.values, moment) }
    val picks = notifyPicks(allApps, apps.size, except.size, people.size, keywords.size)
    val nothingPicked = picks == null

    TriggerPage(
        glyph, "Notification lights",
        when {
            !access -> "Needs notification access"
            on -> "On · ${picks ?: "nothing picked yet"}"
            else -> "Off"
        },
        listOf(looks.look, looks.values, moment), make,
    ) { pane ->
        if (!access) {
            NotificationAccessPanel(
                "Android asks once. Glyphiq only checks which app a notification is from, who it's " +
                    "from, and looks for your words; nothing is stored or sent anywhere.",
            )
        }
        GroupPanel {
            SwitchRow(
                title = "Notification lights",
                summary = if (nothingPicked) "Pick apps, people or words below first" else "A light for the apps, people and words you pick",
                checked = on && access,
                enabled = access,
            ) {
                on = it
            }
        }
        // Always shown: Nothing's own notification lights cover ours, and no setting says whether any are on.
        NothingFirstPanel(
            "Turn off Nothing's notification lights",
            "Nothing's Essential Notifications light the back for their own rules, and those lights cover " +
                "Glyphiq's. In Nothing's Glyph app, open Essential Notifications and delete the rules Glyphiq " +
                "should take over: open a rule, then ⋮ → Delete rule.",
            "Open Glyph app",
        ) { it.packageManager.getLaunchIntentForPackage(NOTHING_GLYPH_APP) }

        MomentLookSettings(looks, moment, surface, Modifier.settingsTarget(pane)) { looks.pick(it) { l -> s.notifyLook = l } }

        SectionLabel("What it shows")
        ShowsPanel(
            shows, words, rtl,
            onShows = { shows = it },
            onWords = { words = it },
            onRtl = { rtl = it },
        )

        SectionLabel("Apps")
        AppsPanel(
            installed, allApps, apps, except,
            onAll = { allApps = it },
            onApps = { apps = it },
            onExcept = { except = it },
            allNote = "Silent and ongoing notifications never light up.",
            recentTitle = "Recently notified",
            recent = GlyphNotificationListener.Recent::apps,
        ) { pkg ->
            NotificationLookMenu(if (pkg in appLooks) appLooks[pkg] else s.appLook(pkg)) {
                s.setAppLook(pkg, it)
                appLooks[pkg] = it
            }
        }

        SectionLabel("People and groups")
        PeoplePanel(people, s) { people = it }

        SectionLabel("Keywords")
        GroupPanel {
            WordList(
                "Any notification whose title or text contains one of these words. Capitals don't matter.",
                "A word, like urgent",
                keywords,
            ) { keywords = it }
        }

        SectionLabel("When")
        GroupPanel {
            SwitchRow(
                title = "Only with the screen off",
                summary = "While you're using the phone you see the notification anyway",
                checked = screenOff,
            ) {
                screenOff = it
            }
            TileDivider()
            SchedulePanel(s)
            TileDivider()
            RemindPanel(s)
        }
        InfoNote(
            listOf(
                "Who it's from comes first: a person's own effect wins over the app's, and people you let " +
                    "through light up in quiet hours too. Do Not Disturb is always respected.",
                "A burst of messages from one chat lights once. Lights play for a few seconds; a Glyph Toy " +
                    "you have open, and Nothing's own lights, go first.",
            ),
        )
    }

    // Once: how this sits with Nothing's own notification lights.
    NothingOnceNote(
        "Notification lights",
        "Glyphiq lights the back for the apps, people and words you pick, with who it's from if you like.\n\n" +
            "Nothing's own Essential Notifications light it too, and theirs cover Glyphiq's. Delete the rules " +
            "Glyphiq should take over in Nothing's Glyph app, under Essential Notifications. The page keeps " +
            "this step near the top.",
        seen = s.notifyNoteSeen,
    ) { s.notifyNoteSeen = true }
}

internal fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** What notification lights are set to light for ("3 apps, 1 person"), or null when nothing is picked. */
internal fun notifyPicks(all: Boolean, apps: Int, except: Int, people: Int, words: Int): String? = listOfNotNull(
    when {
        all && except == 0 -> "all apps"
        all -> "all apps but $except"
        apps > 0 -> plural(apps, "app", "apps")
        else -> null
    },
    if (people > 0) plural(people, "person", "people") else null,
    if (words > 0) plural(words, "word", "words") else null,
).joinToString(", ").ifEmpty { null }

internal fun notifyPicks(s: TriggerSettings): String? =
    notifyPicks(s.allApps, s.apps.size, s.exceptApps.size, s.people.size, s.keywords.size)

/** What the looks with text show, which way it reads, and the user's own words. */
@Composable
private fun ShowsPanel(
    shows: Int,
    words: String,
    rtl: Boolean,
    onShows: (Int) -> Unit,
    onWords: (String) -> Unit,
    onRtl: (Boolean) -> Unit,
) {
    GroupPanel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipRow(TriggerSettings.SHOWS.mapIndexed { i, n -> i to n }, shows, onShows)
            NoteText(
                when (shows) {
                    TriggerSettings.SHOW_WHO -> "Only who it's from: the person you added, or the chat or sender of a message (else the app)."
                    TriggerSettings.SHOW_APP -> "Only the app's name: nothing about who wrote."
                    TriggerSettings.SHOW_WORDS -> "Your own words, the same for every notification."
                    TriggerSettings.SHOW_MESSAGE -> "Who it's from, then the start of the message itself. Anyone near the back can read it."
                    else -> "Who it's from (the person you added, or the chat or sender of a message), with the app below."
                },
            )
            if (shows == TriggerSettings.SHOW_WORDS) {
                OutlinedTextField(
                    value = words,
                    onValueChange = { onWords(it.take(30)) },
                    label = { Text("Your words") },
                    supportingText = { Text("${words.length} / 30") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            NoteText("Only the effects under Names show text; other apps' titles (headlines, subjects) are never shown as who.")
        }
        TileDivider()
        ReadingDirectionRow(rtl, onRtl)
    }
}

/** Nothing's Glyph app, which holds its Essential Notifications rules. */
internal const val NOTHING_GLYPH_APP = "com.nothing.glyph"

private val NotificationLightsHelp = Help(
    "Notification lights",
    "What it is" to "A short light on the back when a notification comes from an app, person or chat you " +
        "picked, so you can tell what's waiting with the phone face down.",
    "Getting started" to "Allow notification access, pick apps (or All apps) and people, and turn it on. Try it " +
        "plays the light on the back.",
    "People and groups" to "Add someone once and their messages light up in every app. From contacts uses " +
        "Android's contact picker: Glyphiq gets only that name. Chats that recently notified are suggested as you type. " +
        "Group chats: type the chat's name, or pick it under Recent chats.",
    "Who wins" to "A person's own light wins over the app's, and the app's over the default. People you let " +
        "through light up in quiet hours too.",
    "Light effects" to "The same effects as Call lights: Names (who it's from, typed, orbiting, in a marquee...), " +
        "Centrepiece (the app's icon or a heart, bell, bubble... breathing, beating or circled by moons) and Rings " +
        "and edges. ‹ › flips through them; See all shows every one moving.",
    "Make it yours" to "Each effect keeps its own settings: shape, text, brightness, the centrepiece and how it " +
        "moves, speed and how many times it plays. An app's or person's own effect uses that effect's settings. What " +
        "it shows picks the text: who it's from, the app, your own words, or the start of the message.",
    "Schedule" to "Quiet hours keep it dark at set times; Only during lights up only then. Pick the days; a " +
        "night belongs to the day it starts. Do Not Disturb is always respected.",
    "Remind me" to "Plays a waiting notification's light again every few minutes until you use the phone or " +
        "the notification goes, for up to half an hour.",
    "Privacy" to "Glyphiq reads a notification only to check its app, sender and your words, at the moment it " +
        "arrives, and to show what you chose under What it shows (the message itself only if you pick it). Recent chats are kept in memory to suggest them, never saved. Nothing is logged or sent.",
    "Now playing" to "The same access lets the Now playing Glyph Toy show the song that's playing.",
)
