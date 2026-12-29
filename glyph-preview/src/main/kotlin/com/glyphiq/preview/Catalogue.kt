package com.glyphiq.preview

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.Ending
import com.glyphiq.core.events.ProgressDemo
import com.glyphiq.core.events.ProgressLooks
import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.Reading
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.events.VolumeLook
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
import kotlin.math.abs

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
            VolumeLooks.all.map { look -> Named("volume-${look.id}", "${look.title} (volume)") { VolumeScene(0.6f, look) } } +
            ProgressLooks.all.map { look -> Named("progress-${look.id}", "${look.title} (progress)") { progressScene(look, 0.6f) } } +
            DIGITS.map { (name, now) -> Named("progress-digital-$name", "Digital, $name") { progressScene(ProgressLooks.digital, 0.6f, now) } } +
            Ending.entries.map { e -> Named("progress-end-${e.name.lowercase()}", "${e.label} (end of a timer)") { progressEnd(ProgressDemo.Sample.TIMER, e) } } +
            ProgressDemo.Sample.entries.drop(1).map { Named("progress-end-words-${it.name.lowercase()}", "Words (end of a ${it.name.lowercase()})") { _ -> progressEnd(it, Ending.WORDS) } }

    private fun progressEnd(sample: ProgressDemo.Sample, ending: Ending) = ProgressDemo.sample(
        sample, ProgressLooks.digital, ProgressLooks.digital.defaults().with("end_time", ending.ordinal.toFloat()).with("end_done", ending.ordinal.toFloat()), null, atEnd = true,
    )

    /** Digital, as each thing it can say is drawn. */
    internal val DIGITS = mapOf(
        "minutes" to GlyphEvent.Level(0, 0.6f, Reading.Left(754_000, ticking = true)), "hours" to GlyphEvent.Level(0, 0.6f, Reading.Left(3_930_000, ticking = true)),
        "estimate" to GlyphEvent.Level(0, 0.6f, Reading.Left(12 * 60_000, ticking = false)), "turn" to GlyphEvent.Level(0, 0.3f, distance = Distance("170", "M")),
        "far" to GlyphEvent.Level(0, 0.02f, distance = Distance("1.2", "KM")), "start" to GlyphEvent.Level(0, 0.001f),
    )

    /** A download, as [look] shows it, for three seconds. */
    fun progressScene(look: VolumeLook, level: Float, now: GlyphEvent.Level = GlyphEvent.Level(0, level)): VolumeScene {
        return VolumeScene(level, look, lasting = true, icon = icon(turn = now.distance != null)).apply {
            onEvent(now)
            onEvent(GlyphEvent.End(1500, done = true))
        }
    }

    /** An arrow onto a tray, as an app's icon comes, or a [turn]: drawn in the middle of the matrix. */
    internal fun icon(turn: Boolean = false): IntArray {
        val n = MatrixCanvas.DESIGN_SIZE
        return IntArray(n * n) { i ->
            val u = (i % n - n / 2) * 25.0 / n
            val v = (i / n - n / 2) * 25.0 / n
            val arrow = v in -7.0..0.0 && abs(u) <= 1.6 || v in 0.0..4.5 && abs(u) <= 4.5 - v
            val bend = v in -4.0..-2.0 && u in -7.0..6.0 || u in 5.0..6.0 && v in -4.0..7.0 || u <= -2 && abs(abs(v + 3) - (u + 7)) <= 1
            if (if (turn) bend else arrow || v in 6.0..8.0 && abs(u) <= 7) 255 else 0
        }
    }

    internal val CALL = Moment(MomentKind.CALL, "John", "Doe")

    private fun own(e: PhoneEvent, look: MomentLook) =
        Named("${e.id}-${look.id}", "${look.title} (${e.title})") { MomentScene(look, look.defaults(), Moment(MomentKind.NOTIFICATION, e.title, emblem = e.emblem), it) }
}

/**
 * A scene made by [make] for the matrix it plays on, fresh on each reset and when the matrix
 * changes, under its own [id] (scenes of one class share theirs).
 */
internal class Named(
    override val id: String, override val title: String, private var surface: MatrixSurface = DeviceProfiles.PHONE_3.surface as MatrixSurface,
    private val make: (MatrixSurface) -> GlyphScene,
) : GlyphScene {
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
