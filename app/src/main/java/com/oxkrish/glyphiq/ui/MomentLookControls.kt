package com.oxkrish.glyphiq.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.TilePreviews
import com.oxkrish.glyphiq.ui.components.TunablePickerCard
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.GlyphEvent

// The look picker and settings of the moment lights, shared by Call lights and Notification lights.

/** How long a call rings in previews and Try it. */
internal const val CALL_TRY_MS = 6_000L

/** A dark pause between plays of a looping preview. */
private const val PAUSE_MS = 700L

/** The scene a page previews and tries: a call rings for [CALL_TRY_MS], a notification plays as set. */
internal fun momentPreview(look: MomentLook, values: EffectValues, moment: Moment): MomentScene =
    MomentScene(look, values, moment).apply { if (moment.kind == MomentKind.CALL) onEvent(GlyphEvent.End(CALL_TRY_MS)) }

/** The looks' previews in the picker: each plays once for [sample], then a short pause, recorded as a loop. */
internal class MomentTiles(private val kind: MomentKind, private val sample: Moment) : TilePreviews<MomentLook> {
    override val music = false
    override val warmUp = 0

    /** One play only: a tile shouldn't run five times as long because "Plays" is 5. */
    private fun once(values: EffectValues) = if (kind == MomentKind.NOTIFICATION) values.with(MomentLook.PLAYS.key, 1f) else values

    override fun key(item: MomentLook, values: EffectValues) =
        "moment|$kind|${item.id}|${once(values).encoded()}|${sample.first}|${sample.second}|${sample.rtl}|${sample.icon?.contentHashCode()}"

    override fun seconds(item: MomentLook, values: EffectValues) =
        (momentPreview(item, once(values), sample).durationMs + PAUSE_MS) / 1000.0

    override fun player(item: MomentLook, values: EffectValues, surface: MatrixSurface): (AudioFeatures) -> IntArray {
        val scene = momentPreview(item, once(values), sample)
        val loop = scene.durationMs + PAUSE_MS
        var step = 0L
        return {
            val t = (step++ * 1000 / 60) % loop
            scene.render(surface, t).toHardware(GlyphBrightness.SDK_MAX)
        }
    }
}

/** A page's chosen look and its settings, saved as they change (each look keeps its own settings, per kind). */
@Stable
internal class MomentLookState(private val s: TriggerSettings, val kind: MomentKind, initial: MomentLook) {
    var look by mutableStateOf(initial)
        private set
    var values by mutableStateOf(s.momentValues(kind, initial))
        private set

    /** Switches to [look] with its saved settings; [save] = make it the page's look (else only shown, e.g. for an app's own look). */
    fun pick(look: MomentLook, save: (MomentLook) -> Unit) {
        this.look = look
        values = s.momentValues(kind, look)
        save(look)
    }

    /** Any look's saved settings for this kind (the picker's tiles show each as set). */
    fun saved(look: MomentLook): EffectValues = s.momentValues(kind, look)

    fun update(values: EffectValues) {
        this.values = values
        s.setMomentValues(kind, look, values)
    }
}

/**
 * The look picker (‹ › and a sheet of every look, previewed on [sample]) and the look's settings,
 * as on the Live visualizer and Animations. Calls leave out the notification-only settings.
 */
@Composable
internal fun MomentLookSettings(state: MomentLookState, sample: Moment, surface: MatrixSurface, modifier: Modifier = Modifier, onPick: (MomentLook) -> Unit) {
    val tiles = androidx.compose.runtime.remember(state.kind, sample) { MomentTiles(state.kind, sample) }
    TunablePickerCard(
        state.look, state.values, null, MomentLooks.all, tiles, surface, modifier,
        title = "Look",
        sheetTitle = if (state.kind == MomentKind.CALL) "Call looks" else "Notification looks",
        noun = "looks",
        saved = state::saved,
        onSelect = onPick,
    )
    EffectSettingsCard(
        state.look,
        state.values,
        onParam = { key, v -> state.update(state.values.with(key, v)) },
        onReset = { state.update(state.values.cleared()) },
        hideKeys = if (state.kind == MomentKind.CALL) MomentLook.NOTIFICATION_ONLY else emptySet(),
    )
}
