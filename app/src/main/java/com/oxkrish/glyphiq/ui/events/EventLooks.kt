package com.oxkrish.glyphiq.ui.events

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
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
import com.oxkrish.glyphiq.ui.LookSettings
import com.oxkrish.glyphiq.ui.LookState
import com.oxkrish.glyphiq.ui.MomentTiles
import com.oxkrish.glyphiq.ui.OneShotTiles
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
    private val scene: (T, EffectValues) -> OneShotScene,
) {
    private val state = LookState(initial, { s.eventValues(event, it) }, { look, values -> s.setEventValues(event, look, values) })
    val look: Tunable get() = state.look
    val values: EffectValues get() = state.values

    /** The light as set, for the preview and Try it. */
    fun preview(): OneShotScene = scene(state.look, state.values)

    /** The effect picker and the chosen effect's settings. */
    @Composable
    fun Settings(surface: MatrixSurface, title: String) = LookSettings(
        state, all, tiles, surface,
        hideKeys = if (event.held) MomentLook.NOTIFICATION_ONLY else emptySet(), title = title, more = more,
    ) { state.pick(it) { look -> s.setEventLook(event, look) } }
}

internal fun eventLooks(s: TriggerSettings, e: PhoneEvent): EventLooks<*> = if (e == PhoneEvent.VOLUME) {
    EventLooks(s, e, VolumeLooks.all, VolumeTiles, s.volumeLook(), scene = ::volumePreview)
} else {
    val moment = e.moment()
    EventLooks(s, e, e.own + MomentLooks.all, MomentTiles(moment.kind, moment), s.eventLook(e), EffectLooks.all) { look, values ->
        momentPreview(look, values, moment)
    }
}

private object VolumeTiles : OneShotTiles<VolumeLook>() {
    override fun key(item: VolumeLook, values: EffectValues) = "volume|${item.id}|${values.encoded()}"
    override fun scene(item: VolumeLook, values: EffectValues) = volumePreview(item, values)
}

/** The volume going up and down, for previews and Try it. */
private fun volumePreview(look: VolumeLook, values: EffectValues): OneShotScene = VolumeScene(0.3f, look, values).apply {
    listOf(500L to 0.45f, 900L to 0.6f, 1300L to 0.75f, 2400L to 0.6f).forEach { (t, l) -> onEvent(GlyphEvent.Level(t, l)) }
}
