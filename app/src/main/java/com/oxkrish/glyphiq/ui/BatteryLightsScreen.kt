package com.oxkrish.glyphiq.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.OneShotScene
import com.oxkrish.glyphiq.glyph.ThisPhone
import com.oxkrish.glyphiq.toy.BatteryInfo
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.DefaultSlider
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchDetail
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.rememberSetting
import com.oxkrish.glyphiq.ui.components.settingsTarget

/**
 * Battery lights: a light when the phone is plugged in, and once when the battery runs low or is
 * charged. The preview shows the light last touched; Try it plays it on the back.
 */
@Composable
fun BatteryLightsScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Battery lights", onBack, BatteryLightsHelp) {
    val context = LocalContext.current
    val s = remember { TriggerSettings(context) }
    var charging by rememberSetting(s::charging)
    var low by rememberSetting(s::low)
    var lowLevel by rememberSetting(s::lowLevel)
    var charged by rememberSetting(s::charged)
    var chargedLevel by rememberSetting(s::chargedLevel)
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
    val make: () -> OneShotScene = { BatteryLooks.scene(shown.look, shown.values, levelOf(showing), ThisPhone.matrix) }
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
                showing = BatteryLight.LOW
                changed()
            }
            if (low) {
                SwitchDetail {
                    DefaultSlider(
                        label = "Level",
                        value = lowLevel.toFloat(),
                        default = 15f,
                        range = 5f..30f,
                        valueText = "$lowLevel %",
                        onChange = {
                            lowLevel = it.toInt()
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
                showing = BatteryLight.CHARGED
                changed()
            }
            if (charged) {
                SwitchDetail {
                    ChipRow(listOf(80 to "80 %", 90 to "90 %", 100 to "100 %"), chargedLevel) {
                        chargedLevel = it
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
    override fun scene(item: Tunable, values: EffectValues) = BatteryLooks.scene(item, values, level, ThisPhone.matrix)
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
