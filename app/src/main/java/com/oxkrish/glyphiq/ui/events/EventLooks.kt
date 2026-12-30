package com.oxkrish.glyphiq.ui.events

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.ProgressDemo
import com.glyphiq.core.events.ProgressLooks
import com.glyphiq.core.events.VolumeLook
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.OneShotScene
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.ui.LocalMatrix
import com.oxkrish.glyphiq.ui.LookMenu
import com.oxkrish.glyphiq.ui.LookSettings
import com.oxkrish.glyphiq.ui.LookState
import com.oxkrish.glyphiq.ui.MomentTiles
import com.oxkrish.glyphiq.ui.OneShotTiles
import com.oxkrish.glyphiq.ui.components.EffectBrowserSheet
import com.oxkrish.glyphiq.ui.components.TilePreviews
import com.oxkrish.glyphiq.ui.momentPreview

/**
 * One event's light effects: every one it can use ([all]), their previews, the saved pick with its settings, and the light it plays ([scene]).
 * Moment looks for most events, [VolumeLooks] for the volume.
 */
@Stable
internal class EventLooks<T : Tunable>(
    private val s: TriggerSettings,
    val event: PhoneEvent,
    private val all: List<T>,
    private val tiles: TilePreviews<T>,
    initial: T,
    /** The light effects library below [all]. */
    private val more: List<T> = emptyList(),
    /** The light as set, if not just [scene]. */
    private val sample: ((T, EffectValues) -> OneShotScene)? = null,
    private val scene: (T, EffectValues) -> OneShotScene,
) {
    private val state = LookState(initial, { s.eventValues(event, it) }, { look, values -> s.setEventValues(event, look, values) })
    val look: Tunable get() = state.look
    val values: EffectValues get() = state.values

    /** The light as set, for the preview and Try it. */
    fun preview(): OneShotScene = (sample ?: scene)(state.look, state.values)

    /** The effect picker and the chosen effect's settings. */
    @Composable
    fun Settings(surface: MatrixSurface, title: String) = LookSettings(
        state, all, tiles, surface,
        hideKeys = if (event.held) MomentLook.NOTIFICATION_ONLY else emptySet(), title = title, more = more,
    ) { state.pick(it) { look -> s.setEventLook(event, look) } }
}

internal fun eventLooks(s: TriggerSettings, e: PhoneEvent): EventLooks<*> = when (e) {
    PhoneEvent.VOLUME -> EventLooks(s, e, VolumeLooks.all, VolumeTiles, s.volumeLook(), scene = ::volumePreview)
    else -> {
        val moment = e.moment()
        EventLooks(s, e, e.own + MomentLooks.all, MomentTiles(moment.kind, moment), s.eventLook(e), EffectLooks.all) { look, values ->
            momentPreview(look, values, moment)
        }
    }
}

/** Progress indicators' looks, previewed with a sample app's [icon]. */
internal fun progressLooks(s: TriggerSettings, icon: IntArray?): EventLooks<*> {
    val tiles = progressTiles(icon)
    val sample = LastChanged(icon)
    return EventLooks(s, PhoneEvent.PROGRESS, ProgressLooks.all, tiles, s.progressLook(), scene = tiles.make, sample = sample::scene)
}

/** The page's preview plays what the setting changed last is about (a timer, directions...), and shows it soon. It remembers what it played before. */
private class LastChanged(private val icon: IntArray?) {
    private var look: VolumeLook? = null
    private var values: EffectValues? = null
    private var shown = ProgressDemo.Sample.TIMER to false

    fun scene(look: VolumeLook, values: EffectValues): OneShotScene {
        val before = this.values
        if (this.look === look && before != null) ProgressDemo.showing(before, values)?.let { shown = it }
        this.look = look
        this.values = values
        return ProgressDemo.sample(shown.first, look, values, icon, shown.second)
    }
}

private fun progressTiles(icon: IntArray?) = GaugeTiles("progress") { look, values -> ProgressDemo.sample(ProgressDemo.Sample.TIMER, look, values, icon) }

/** An app's own progress look, or the page's (null). */
@Composable
internal fun ProgressLookMenu(s: TriggerSettings, look: VolumeLook?, icon: IntArray?, onLook: (VolumeLook?) -> Unit) = LookMenu(look, onLook) { onDismiss ->
    val shown = look ?: s.progressLook()
    EffectBrowserSheet(
        shown, s.eventValues(PhoneEvent.PROGRESS, shown), LocalMatrix.current, null, ProgressLooks.all,
        remember(icon) { progressTiles(icon) }, "Progress", onSelect = onLook, onDismiss = onDismiss,
        saved = { s.eventValues(PhoneEvent.PROGRESS, it) },
    )
}

private class GaugeTiles(private val kind: String, val make: (VolumeLook, EffectValues) -> OneShotScene) : OneShotTiles<VolumeLook>() {
    override fun key(item: VolumeLook, values: EffectValues) = "$kind|${item.id}|${values.encoded()}"
    override fun scene(item: VolumeLook, values: EffectValues) = make(item, values)
}

private val VolumeTiles = GaugeTiles("volume", ::volumePreview)

/** The volume going up and down, for previews and Try it. */
private fun volumePreview(look: VolumeLook, values: EffectValues): OneShotScene = VolumeScene(0.3f, look, values).apply {
    listOf(500L to 0.45f, 900L to 0.6f, 1300L to 0.75f, 2400L to 0.6f).forEach { (t, l) -> onEvent(GlyphEvent.Level(t, l)) }
}
