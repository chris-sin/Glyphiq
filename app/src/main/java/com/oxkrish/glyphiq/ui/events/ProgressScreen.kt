package com.oxkrish.glyphiq.ui.events

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.glyphiq.core.events.PhoneEvent.PROGRESS
import com.glyphiq.core.events.VolumeLook
import com.oxkrish.glyphiq.trigger.ProgressMonitor
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.AppsPanel
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.NotificationAccessPanel
import com.oxkrish.glyphiq.ui.TriggerPage
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.DefaultSlider
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.rememberSetting
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.oxkrish.glyphiq.ui.rememberInstalledApps
import com.oxkrish.glyphiq.ui.rememberSampleIcon
import kotlin.math.roundToInt

internal const val PROGRESS_SUMMARY = "Timers, directions and downloads"

/** Progress indicators: an ongoing notification's progress as a gauge on the back, from every app or the chosen ones. */
@Composable
fun ProgressScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame(PROGRESS.title, onBack, ProgressHelp) {
    val context = LocalContext.current
    val s = remember { TriggerSettings(context) }
    val access = rememberOnResume { Triggers.hasNotificationAccess(context) }
    var on by remember { mutableStateOf(s.lights(PROGRESS)) }
    var screenOff by rememberSetting(s::progressScreenOff)
    var stillFor by rememberSetting(s::progressStillFor)
    var allApps by rememberSetting(s::progressAllApps)
    var apps by rememberSetting(s::progressApps)
    var except by rememberSetting(s::progressExcept)
    val appLooks = remember { mutableStateMapOf<String, VolumeLook?>() } // those changed here
    val icon = rememberSampleIcon(glyph.matrix)
    val looks = remember(icon) { progressLooks(s, icon) }

    TriggerPage(
        glyph, PROGRESS.title,
        when {
            !access -> "Needs notification access"
            on -> onLine(PROGRESS.summary)
            else -> "Off · Try it plays it once"
        },
        listOf(looks.look, looks.values, icon), looks::preview,
    ) { pane ->
        if (!access) {
            NotificationAccessPanel(
                "Android asks once. Glyphiq reads how far along a notification is, on the phone only; nothing is stored or sent anywhere.",
            )
        }
        GroupPanel {
            SwitchRow(PROGRESS.title, "A gauge on the back while a timer, directions or a download is under way", on && access, enabled = access) {
                on = it
                s.setLights(PROGRESS, it)
            }
            TileDivider()
            SwitchRow("Only with the screen off", "Dark while you're using the phone", screenOff) { screenOff = it }
            TileDivider()
            StillSlider(stillFor) { stillFor = it }
        }

        SectionLabel("Light effect", Modifier.settingsTarget(pane))
        looks.Settings(glyph.matrix, "Progress")

        SectionLabel("Apps")
        AppsPanel(
            rememberInstalledApps(), allApps, apps, except,
            onAll = { allApps = it },
            onApps = { apps = it },
            onExcept = { except = it },
            allNote = "Only notifications that show progress count.",
            recentTitle = "Recently showed progress",
            recent = ProgressMonitor::recentApps,
        ) { pkg ->
            ProgressLookMenu(s, if (pkg in appLooks) appLooks[pkg] else s.progressAppLook(pkg), icon) {
                s.setProgressAppLook(pkg, it)
                appLooks[pkg] = it
            }
        }
        InfoNote(
            "It stays until the app is done, or stands still for ${minutesText(stillFor)}. Your other lights play over it, then it comes back; a Glyph Toy you have " +
                "open and Nothing's own lights go first.",
        )
    }
}

/** How long a light may stand still, in Android's screen timeout steps. */
@Composable
private fun StillSlider(minutes: Int, onChange: (Int) -> Unit) {
    val steps = TriggerSettings.PROGRESS_STILL
    fun at(m: Int) = steps.indexOf(m).coerceAtLeast(0).toFloat()
    ChoiceRow(
        "Stuck progress",
        "After ${minutesText(minutes)} without a change, the light goes off to save battery. It comes back as soon as something moves. A running timer always counts as moving.",
    ) {
        DefaultSlider(
            "Turn off after", at(minutes), at(TriggerSettings.PROGRESS_STILL_DEFAULT), 0f..steps.lastIndex.toFloat(), minutesText(minutes),
            { onChange(steps[it.roundToInt()]) }, step = 1f,
        )
    }
}

private fun minutesText(m: Int) = if (m < 60) "$m minutes" else if (m == 60) "1 hour" else "${m / 60} hours"

private val ProgressHelp = Help(
    PROGRESS.title,
    "What it is" to "A light on the back that fills as something gets done: a timer, directions, a download, a " +
        "delivery or a ride.",
    "Getting started" to "Allow notification access and switch it on. Start a timer or a download in any app, then " +
        "turn the phone over.",
    "What it shows" to "Digital shows a timer's time, your next turn and how far it is, or a percentage, in a halo that " +
        "fills; its settings leave out any of them. Prefer a gauge without digits? Choose another light effect, or one for a " +
        "single app under Apps.",
    "At the end" to "A timer says TIME'S UP!, anything else shows a tick. Pick another ending for each, words, a bell, " +
        "fireworks, rings or nothing, and how long it stays. It is the same for every light effect. A Focus timer toy has its own.",
    "Which apps" to "Any app whose notification shows a progress bar, a countdown, a percentage or the time left. Some " +
        "apps show none of these, and then there is nothing to read.",
    "When it stands still" to "A paused timer or a stuck download would keep the back lit for nothing. Stuck progress sets how " +
        "long that may last, from 2 minutes to 2 hours. The light comes back when it moves again.",
    "Several at once" to "Directions come first, then whatever started last.",
    "Time left" to "Apps say how long is left, not how long it was, so a gauge starts empty when Glyphiq first sees it.",
    "Music and animations" to "While something is under way it covers the Music visualizer and Live animation. Leave out " +
        "an app, or switch this off, to keep those on the back.",
    "Nothing's own" to "Nothing shows progress for a few apps itself, and its lights cover Glyphiq's.",
)
