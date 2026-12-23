package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.ui.components.openNotificationAccess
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.R
import com.oxkrish.glyphiq.toy.BatteryInfo
import com.oxkrish.glyphiq.trigger.TriggerPlayer
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.AllowRow
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.DefaultSlider
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.NothingModal
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.PinnedPreviewState
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.renderTicks
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.oxkrish.glyphiq.ui.components.startSafely
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable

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
                    Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(onClick = { TriggerPlayer.play(context) { make() } }, enabled = glyph.connected) { Text("Try it") }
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
 * Battery lights: a light when the phone is plugged in, and once when the battery runs low or is
 * charged. The preview shows the light last touched; Try it plays it on the back.
 */
@Composable
fun BatteryLightsScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Battery lights", onBack, BatteryLightsHelp) {
    val context = LocalContext.current
    val s = remember { TriggerSettings(context) }
    var charging by remember { mutableStateOf(s.charging) }
    var low by remember { mutableStateOf(s.low) }
    var lowLevel by remember { mutableIntStateOf(s.lowLevel) }
    var charged by remember { mutableStateOf(s.charged) }
    var chargedLevel by remember { mutableIntStateOf(s.chargedLevel) }
    var showing by remember { mutableStateOf(BatteryLight.CHARGING) }
    val access = rememberOnResume { Triggers.hasNotificationAccess(context) }
    val level = remember { BatteryInfo.now(context)?.first ?: 64 }
    fun changed() = Triggers.sync(context)

    // Each light's look and settings; the preview plays the one last touched at its level.
    val looks = remember {
        BatteryLight.entries.associateWith { light ->
            LookState(s.batteryLook(light), { s.batteryValues(light, it) }, { look, v -> s.setBatteryValues(light, look, v) })
        }
    }
    val levelOf = { light: BatteryLight -> if (light == BatteryLight.LOW) lowLevel else if (light == BatteryLight.CHARGED) chargedLevel else level }
    val shown = looks.getValue(showing)
    val make: () -> OneShotScene = { BatteryLooks.scene(shown.look, shown.values, levelOf(showing)) }
    val on = when (showing) {
        BatteryLight.CHARGING -> charging
        BatteryLight.LOW -> low
        BatteryLight.CHARGED -> charged
    }
    TriggerPage(
        glyph, showing.title,
        if (on) "On · plays by itself, also with Glyphiq closed" else "Off · Try it plays it once",
        listOf(showing, shown.look, shown.values, lowLevel, chargedLevel), make,
    ) { pane ->
        SectionLabel("Plugging in", Modifier.settingsTarget(pane))
        GroupPanel {
            SwitchRow(
                title = "Charging light",
                summary = "Shows your battery level when you plug in, right after Nothing's own charging light",
                checked = charging,
            ) {
                charging = it
                s.charging = it
                showing = BatteryLight.CHARGING
                changed()
            }
        }

        SectionLabel("Alerts")
        GroupPanel {
            SwitchRow(
                title = "Low battery",
                summary = "Once, when it drops to $lowLevel % and isn't charging",
                checked = low,
            ) {
                low = it
                s.low = it
                showing = BatteryLight.LOW
                changed()
            }
            if (low) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    DefaultSlider(
                        label = "Level",
                        value = lowLevel.toFloat(),
                        default = 15f,
                        range = 5f..30f,
                        valueText = "$lowLevel %",
                        onChange = {
                            lowLevel = it.toInt()
                            s.lowLevel = lowLevel
                            showing = BatteryLight.LOW
                        },
                        step = 5f,
                    )
                }
            }
            TileDivider()
            SwitchRow(
                title = "Charged",
                summary = "Once, when it reaches $chargedLevel % while plugged in",
                checked = charged,
            ) {
                charged = it
                s.charged = it
                showing = BatteryLight.CHARGED
                changed()
            }
            if (charged) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    ChipRow(listOf(80 to "80 %", 90 to "90 %", 100 to "100 %"), chargedLevel) {
                        chargedLevel = it
                        s.chargedLevel = it
                        showing = BatteryLight.CHARGED
                    }
                }
            }
        }

        LightTabs(BatteryLight.entries, showing, { it.title }, Modifier) { showing = it }
        val tiles = remember(showing, lowLevel, chargedLevel) { BatteryTiles(levelOf(showing)) }
        LookSettings(shown, showing.own, tiles, glyph.matrix, title = showing.title, more = EffectLooks.all) {
            shown.pick(it) { look -> s.setBatteryLook(showing, look) }
        }

        InfoNote(
            listOfNotNull(
                NOTHING_FIRST,
                "The lights play on the back for a few seconds, over an animation or the music visualizer. A Glyph " +
                    "Toy you have open covers them.",
                when {
                    !(charging || low || charged) -> null
                    access -> "Runs through notification access, so there's no extra notification."
                    else -> "While battery lights are on, a silent notification keeps them listening. Turning on " +
                        "Notification lights (notification access) removes it."
                },
            ),
        )
    }

    // Once: Nothing's own charging light always plays first, and ours follows it.
    NothingOnceNote(
        "Two charging lights",
        "When you plug in, Nothing OS first shows its own charging light: the battery filling up to your " +
            "level, for about 3 seconds. It's part of the system and can't be turned off. Glyphiq's light " +
            "plays straight after it.\n\nThe Continue and Gather looks pick up where Nothing's ends, so the " +
            "two play as one animation.",
        seen = s.chargingNoteSeen,
    ) { s.chargingNoteSeen = true }
}

/** The battery looks' previews at [level] %. */
private class BatteryTiles(private val level: Int) : OneShotTiles<Tunable>() {
    override fun key(item: Tunable, values: EffectValues) = "battery|${item.id}|$level|${values.encoded()}"
    override fun scene(item: Tunable, values: EffectValues) = BatteryLooks.scene(item, values, level)
}

private const val NOTHING_FIRST = "Nothing OS always shows its own charging light first, for about 3 seconds; it " +
    "can't be turned off. Glyphiq's plays right after it."

private val BatteryLightsHelp = Help(
    "Battery lights",
    "What they are" to "Short lights on the back when you plug in, when the battery runs low and when it's " +
        "charged. They work with Glyphiq closed.",
    "Plugging in" to "Shows your battery level for a few seconds, in the look you pick.",
    "Light effects" to "Each light has its own looks that show your level. Below them, More light effects opens every " +
        "effect from the Music visualizer, played for a few seconds to a built-in beat; text effects show the level.",
    "Nothing's light first" to "Nothing OS always plays its own charging light when you plug in (the battery " +
        "filling to your level, about 3 seconds). It can't be turned off, and Glyph lights from apps wait " +
        "until it's done, so Glyphiq's starts right after. Continue and Gather pick up from its last frame, " +
        "so the two look like one animation; the other looks are complete animations of their own.",
    "Alerts" to "Each alert plays once: low battery again only after charging, charged again only after unplugging.",
    "Try it" to "Plays the light shown in the preview on the back of your phone.",
    "What covers them" to "A Glyph Toy you have open, a ringtone's lights and Nothing's own lights go first.",
)

/**
 * A step in Nothing's own settings that a light needs, kept on its page: Nothing's lights are
 * system lights and cover ours, and no readable setting says whether the step is done, so it
 * can't hide itself. The button opens [open]'s intent.
 */
@Composable
internal fun NothingFirstPanel(title: String, text: String, button: String, open: (Context) -> Intent?) {
    val context = LocalContext.current
    GroupPanel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            NoteText(text)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = { context.startSafely(open(context)) }) { Text(button) }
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
