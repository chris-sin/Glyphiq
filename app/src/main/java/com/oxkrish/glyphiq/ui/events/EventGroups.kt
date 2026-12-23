package com.oxkrish.glyphiq.ui.events

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.PhoneEvent.ALARM
import com.glyphiq.core.events.PhoneEvent.LOCK
import com.glyphiq.core.events.PhoneEvent.SHAKE
import com.glyphiq.core.events.PhoneEvent.TORCH
import com.glyphiq.core.events.PhoneEvent.UNLOCK
import com.glyphiq.core.events.PhoneEvent.VOLUME
import com.glyphiq.core.input.ShakeDetector
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.LightTabs
import com.oxkrish.glyphiq.ui.NOTHING_GLYPH_APP
import com.oxkrish.glyphiq.ui.NothingFirstPanel
import com.oxkrish.glyphiq.ui.NothingOnceNote
import com.oxkrish.glyphiq.ui.TriggerPage
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.rememberSetting
import com.oxkrish.glyphiq.ui.components.settingsTarget

/** Event lights as Home shows them: one tile and one page ([EventGroupScreen]) per group, like Battery lights. */
enum class EventGroup(val title: String, val summary: String, val events: List<PhoneEvent>, val help: Help) {
    SCREEN(
        "Screen lights", "Unlock, lock, alarm and timer", listOf(UNLOCK, LOCK, ALARM),
        Help(
            "Screen lights",
            "What it is" to "A light on the back when you unlock the phone or the screen goes off, and for as long " +
                "as an alarm or timer rings.",
            "Getting started" to "Switch on the ones you want; tap one to pick its light effect below. Try it " +
                "plays it on the back.",
            "Good to know" to "Alarms need notification access, which Notification lights asks for. Unlock and lock " +
                "lights start about half a second late: Android hands the event on with a short delay.",
        ),
    ),
    HANDS(
        "Volume and torch", "Volume, torch and shake", listOf(VOLUME, TORCH, SHAKE),
        Help(
            "Volume and torch",
            "What it is" to "A light on the back while you change the media volume, for as long as the torch is " +
                "on, and when you shake the phone.",
            "Getting started" to "Switch on the ones you want; tap one to pick its light effect below. Try it " +
                "plays it on the back.",
            "Good to know" to "Shake works while the screen is on. Nothing's own volume indicator covers the volume " +
                "light: switch it off in Nothing's Glyph app.",
        ),
    );

    /** Whether any of its events lights up (the Home tile's switch). */
    fun on(s: TriggerSettings) = events.any(s::lights)
}

/** A status line for a light that is on: "On · " and its [summary]. */
internal fun onLine(summary: String) = "On · " + summary.replaceFirstChar { it.lowercase() }

/** Switches [e] on or off and lets the listener follow. */
internal fun setLights(context: android.content.Context, s: TriggerSettings, e: PhoneEvent, on: Boolean) {
    s.setLights(e, on)
    Triggers.sync(context)
}

/**
 * A group's page: a switch per event (as Battery lights' alerts), then the light effect of the one
 * last touched, picked in [LightTabs]; the pinned preview and Try it play that one.
 */
@Composable
fun EventGroupScreen(glyph: GlyphController, group: EventGroup, onBack: () -> Unit) =
    SubScreenFrame(group.title, onBack, group.help) {
        val context = LocalContext.current
        val s = remember { TriggerSettings(context) }
        val looks = remember { group.events.associateWith { eventLooks(s, it) } }
        var on by remember { mutableStateOf(group.events.associateWith(s::lights)) }
        var shownId by rememberSaveable { mutableStateOf(group.events.first().id) }
        val shown = PhoneEvent.byId(shownId) ?: group.events.first()
        val look = looks.getValue(shown)
        val access = rememberOnResume { Triggers.hasNotificationAccess(context) }
        fun blocked(e: PhoneEvent) = e == ALARM && !access
        var shake by rememberSetting(s::shakeLevel)

        TriggerPage(
            glyph, shown.title,
            if (on[shown] == true && !blocked(shown)) onLine(shown.summary) else "Off · Try it plays it once",
            listOf(look.look, look.values), look::preview,
        ) { pane ->
            GroupPanel {
                group.events.forEachIndexed { i, e ->
                    if (i > 0) TileDivider()
                    SwitchRow(e.title, if (blocked(e)) NEEDS_ACCESS else e.summary, on[e] == true && !blocked(e), enabled = !blocked(e)) {
                        on = on + (e to it)
                        shownId = e.id
                        setLights(context, s, e, it)
                    }
                    if (e == SHAKE && on[e] == true) {
                        ChoiceRow("How firm a shake") {
                            ChipRow(ShakeDetector.LEVELS.mapIndexed { j, (name, _) -> j to name }, shake) { shake = it }
                        }
                    }
                }
            }
            if (VOLUME in group.events) NothingVolumePanel(on[VOLUME] == true)
            val label = { e: PhoneEvent -> e.title.substringBefore(" and ") }
            LightTabs(group.events, shown, label, Modifier.settingsTarget(pane)) { shownId = it.id }
            look.Settings(glyph.matrix, label(shown))
            InfoNote(
                "Glyph Toys you have open, ringtones and Nothing's own lights cover these, as they cover every app's " +
                    "lights. Without notification access, a silent notification keeps them listening.",
            )
        }
        if (shown == VOLUME) NothingOnceNote(VOLUME_NOTE_TITLE, VOLUME_NOTE, seen = s.volumeNoteSeen) { s.volumeNoteSeen = true }
    }

internal const val NEEDS_ACCESS = "Needs notification access (Notification lights)"

/** Nothing's own volume light, a system light, covers ours: shown while it and the volume light ([on]) are both on. */
@Composable
private fun NothingVolumePanel(on: Boolean) {
    val context = LocalContext.current
    val nothing = rememberOnResume { Settings.Global.getInt(context.contentResolver, NOTHING_VOLUME, 0) == 1 }
    if (!on || !nothing) return
    NothingFirstPanel(
        "Turn off Nothing's volume indicator",
        "Nothing shows the volume on the back too, and its light covers Glyphiq's. In Nothing's Glyph " +
            "app, under Triggers, switch off Volume indicator.",
        "Open Glyph app",
    ) { it.packageManager.getLaunchIntentForPackage(NOTHING_GLYPH_APP) }
}

/** Nothing's volume indicator switch (Glyph app › Triggers › Volume indicator), 1 = on. */
private const val NOTHING_VOLUME = "led_effect_volume_indicator_enable"

private const val VOLUME_NOTE_TITLE = "When the volume light starts"

/** Once, when the volume is first shown: why the first press or two don't light it, in a user's words. */
private const val VOLUME_NOTE =
    "Your first press only opens the volume slider, and Android passes the first change on about half a second " +
        "late, so the light starts from the second press. After that it follows every press live.\n\nThis " +
        "applies to all apps; only Nothing's built-in indicator reacts instantly."
