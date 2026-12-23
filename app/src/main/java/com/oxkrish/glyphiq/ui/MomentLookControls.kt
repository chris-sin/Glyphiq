package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.glyph.ThisPhone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.OneShotScene
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SegmentedChoice
import com.oxkrish.glyphiq.ui.components.TilePreviews
import com.oxkrish.glyphiq.ui.components.TunablePickerCard

// The look picker and settings of the moment lights, shared by Call and Notification lights and the event lights.

/** How long a call rings in previews and Try it. */
internal const val CALL_TRY_MS = 6_000L

/** A dark pause between plays of a looping preview. */
private const val PAUSE_MS = 700L

/** The scene a page previews and tries: a call rings for [CALL_TRY_MS], a notification plays as set. */
internal fun momentPreview(look: MomentLook, values: EffectValues, moment: Moment): MomentScene =
    MomentScene(look, values, moment, ThisPhone.matrix).apply { if (moment.kind == MomentKind.CALL) onEvent(GlyphEvent.End(CALL_TRY_MS)) }

/** Previews of looks that play a one-shot [scene]: each plays once, then a short pause, recorded as a loop. */
internal abstract class OneShotTiles<T : Tunable> : TilePreviews<T> {
    override val music = false
    override val warmUp = 0

    abstract fun scene(item: T, values: EffectValues): OneShotScene

    override fun seconds(item: T, values: EffectValues) = (scene(item, values).durationMs + PAUSE_MS) / 1000.0

    override fun player(item: T, values: EffectValues, surface: MatrixSurface): (AudioFeatures) -> IntArray {
        val scene = scene(item, values)
        val loop = scene.durationMs + PAUSE_MS
        var step = 0L
        return { scene.render(surface, (step++ * 1000 / 60) % loop).toHardware(GlyphBrightness.SDK_MAX) }
    }
}

/** The moment looks' previews, each played for [sample]. */
internal class MomentTiles(private val kind: MomentKind, private val sample: Moment) : OneShotTiles<MomentLook>() {
    /** One play only: a tile shouldn't run five times as long because "Plays" is 5. */
    private fun once(values: EffectValues) = if (kind == MomentKind.NOTIFICATION) values.with(MomentLook.PLAYS.key, 1f) else values

    override fun key(item: MomentLook, values: EffectValues) =
        "moment|$kind|${item.id}|${once(values).encoded()}|${sample.first}|${sample.second}|${sample.rtl}|${sample.icon?.contentHashCode()}|${sample.emblem}"

    override fun scene(item: MomentLook, values: EffectValues) = momentPreview(item, once(values), sample)
}

/**
 * A page's chosen look and its settings, saved as they change: [load] and [store] keep each
 * look's own settings (per kind, or per event).
 */
@Stable
internal class LookState<T : Tunable>(initial: T, private val load: (T) -> EffectValues, private val store: (T, EffectValues) -> Unit) {
    var look by mutableStateOf(initial)
        private set
    var values by mutableStateOf(load(initial))
        private set

    /** Switches to [look] with its saved settings; [save] = make it the page's look (else only shown, e.g. for an app's own look). */
    fun pick(look: T, save: (T) -> Unit) {
        this.look = look
        values = load(look)
        save(look)
    }

    /** Any look's saved settings (the picker's tiles show each as set). */
    fun saved(look: T): EffectValues = load(look)

    fun update(values: EffectValues) {
        this.values = values
        store(look, values)
    }
}

/** The look of Call or Notification lights ([kind]), its settings kept per look. */
internal fun MomentLookState(s: TriggerSettings, kind: MomentKind, initial: MomentLook) =
    LookState(initial, { s.momentValues(kind, it) }, { look, values -> s.setMomentValues(kind, look, values) })

/** The effect picker (‹ › and a sheet of every effect) and the effect's settings, as on the Music visualizer. */
@Composable
internal fun <T : Tunable> LookSettings(
    state: LookState<T>,
    all: List<T>,
    tiles: TilePreviews<T>,
    surface: MatrixSurface,
    modifier: Modifier = Modifier,
    hideKeys: Set<String> = emptySet(),
    title: String = "Light effect",
    /** The light effects library below [all] ([EffectLooks] for moment lights). */
    more: List<T> = emptyList(),
    onPick: (T) -> Unit,
) {
    TunablePickerCard(state.look, state.values, null, all, tiles, surface, modifier, title, saved = state::saved, more = more, onSelect = onPick)
    EffectSettingsCard(
        state.look,
        state.values,
        onParam = { key, v -> state.update(state.values.with(key, v)) },
        onReset = { state.update(state.values.cleared()) },
        hideKeys = hideKeys,
        perLight = true,
    )
}

/**
 * Which light a page's effect is for, when it has several (Call lights, the event groups): segments
 * under the "Light effect" label; the picker below takes the chosen one's name as its title.
 */
@Composable
internal fun <T> LightTabs(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier, onSelect: (T) -> Unit) {
    SectionLabel("Light effect", modifier)
    SegmentedChoice(options, selected, label, check = false, onSelect = onSelect)
}

/** [LookSettings] for Call and Notification lights, previewed on [sample]. Calls leave out the notification-only settings. */
@Composable
internal fun MomentLookSettings(
    state: LookState<MomentLook>,
    sample: Moment,
    surface: MatrixSurface,
    modifier: Modifier = Modifier,
    title: String = "Light effect",
    onPick: (MomentLook) -> Unit,
) {
    val call = sample.kind == MomentKind.CALL
    val tiles = remember(sample) { MomentTiles(sample.kind, sample) }
    LookSettings(
        state, MomentLooks.all, tiles, surface, modifier,
        hideKeys = if (call) MomentLook.NOTIFICATION_ONLY else emptySet(), title = title, more = EffectLooks.all, onPick = onPick,
    )
}
