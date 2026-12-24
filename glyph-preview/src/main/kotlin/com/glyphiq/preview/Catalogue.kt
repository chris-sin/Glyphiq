package com.glyphiq.preview

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec

/**
 * Everything the app lights, as previewer scenes: light effects on the demo beat (as Live
 * animation plays them), moment looks as a call, the phone events' own looks and the volume
 * looks. So the previewer and the exports can show the whole catalogue on any matrix.
 */
object Catalogue {
    fun scenes(): List<GlyphScene> =
        RingtoneEffects.all.map(::EffectScene) +
            MomentLooks.all.map { look -> Named("call-${look.id}", "${look.title} (call)") { MomentScene(look, look.defaults(), CALL, it) } } +
            PhoneEvent.entries.flatMap { e -> e.own.map { look -> own(e, look) } } +
            VolumeLooks.all.map { look -> Named("volume-${look.id}", "${look.title} (volume)") { VolumeScene(0.6f, look) } }

    private val CALL = Moment(MomentKind.CALL, "John", "Doe")

    private fun own(e: PhoneEvent, look: MomentLook) =
        Named("${e.id}-${look.id}", "${look.title} (${e.title})") { MomentScene(look, look.defaults(), Moment(MomentKind.NOTIFICATION, e.title, emblem = e.emblem), it) }
}

/**
 * A scene made by [make] for the matrix it plays on, fresh on each reset and when the matrix
 * changes, under its own [id] (scenes of one class share theirs).
 */
private class Named(override val id: String, override val title: String, private val make: (MatrixSurface) -> GlyphScene) : GlyphScene {
    private var surface = DeviceProfiles.PHONE_3.surface as MatrixSurface
    private var scene = make(surface)
    override val frameIntervalMs: Long get() = scene.frameIntervalMs
    override fun supports(surface: GlyphSurface) = surface is MatrixSurface
    override fun onEvent(event: GlyphEvent) = scene.onEvent(event)
    override fun render(surface: GlyphSurface, timeMs: Long): GlyphFrame {
        if (surface !== this.surface) {
            this.surface = surface as MatrixSurface
            scene = make(surface)
        }
        return scene.render(surface, timeMs)
    }
    override fun reset() { scene = make(surface) }
}

/**
 * A light effect played as a scene on the demo beat, rows at 60 a second: [render] steps the
 * player up to the asked time, and starts over when time goes back or the surface changes.
 */
class EffectScene(private val effect: RingtoneEffect) : GlyphScene {
    override val id: String = "fx-${effect.id}"
    override val title: String = "${effect.title} (${effect.section})"
    override val frameIntervalMs: Long = 1000L / 60

    private var player: ShowPlayer? = null
    private var playerSurface: GlyphSurface? = null
    private var played = 0L
    private var row = IntArray(0)

    /** Only where the pickers offer it (`fits`): left-out effects aren't reviewed on a small matrix. */
    override fun supports(surface: GlyphSurface) = surface is MatrixSurface && effect.fits(surface)

    override fun render(surface: GlyphSurface, timeMs: Long): GlyphFrame {
        val target = timeMs * 60 / 1000
        if (player == null || playerSurface !== surface || target < played) {
            player = ShowPlayer(surface as MatrixSurface, ShowSpec.Effect(effect, effect.defaults()))
            playerSurface = surface
            played = 0
            row = IntArray(surface.channelCount)
        }
        while (played <= target) { row = player!!.next(); played++ }
        return GlyphTrack.preview(surface, row)
    }

    override fun reset() { player = null }
}
