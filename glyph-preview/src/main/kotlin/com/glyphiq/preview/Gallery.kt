package com.glyphiq.preview

import com.glyphiq.core.AwtTextRasterizer
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.render.LedLook
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.render.Transition
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.system.exitProcess

/*
 * The light gallery: one self-contained HTML page that plays every light the app has, side by side
 * on every phone in [DeviceProfiles], from the exact frames the phone gets. The lights come from
 * the app's own catalogues, so new effects, looks, toys and phones appear by themselves. The same
 * code always writes the same page.
 */

/** A light of the gallery: its frames every [STEP_MS] on a matrix, or null where it isn't offered. */
private class GalleryLight(val id: String, val title: String, val group: String, val frames: (MatrixSurface) -> List<GlyphFrame>?)

private const val STEP_MS = 50L

/** Dark frames kept after a light's end, so its loop has a pause. */
private const val TAIL_FRAMES = 6

private fun light(
    id: String, title: String, group: String, ms: Long = 4500, events: List<GlyphEvent> = emptyList(),
    offered: (MatrixSurface) -> Boolean = { true }, make: (MatrixSurface) -> GlyphScene,
) = GalleryLight(id, title, group) { s -> if (offered(s)) ScenePlayer.record(make(s), s, ms, STEP_MS, events) else null }

private fun galleryLights(): List<GalleryLight> = musicEffects() + moments() + events() + volume() + battery() + toys() + centrepieces() + transitions()

/** Five seconds on the demo beat, after a second to warm up. */
private fun musicEffects() = RingtoneEffects.all.map { e ->
    GalleryLight("fx-${e.id}", e.title, "Music effects: ${e.section}") { s ->
        if (!e.fits(s)) return@GalleryLight null
        val player = ShowPlayer(s, ShowSpec.Effect(e, e.defaults()))
        repeat(60) { player.next() }
        // The player makes 60 rows a second: every third is one each STEP_MS.
        List(300) { player.next() }.filterIndexed { i, _ -> i % 3 == 0 }.map { GlyphTrack.preview(s, it) }
    }
}

private fun moment(id: String, look: MomentLook, group: String, moment: Moment) =
    light(id, look.title, group, offered = look::fits) { MomentScene(look, look.defaults(), moment, it) }

private fun moments(): List<GalleryLight> {
    val call = Moment(MomentKind.CALL, "John", "Doe")
    val note = Moment(MomentKind.NOTIFICATION, "Alex", "Messages")
    return MomentLooks.all.map { moment("call-${it.id}", it, "Call lights", call) } +
        MomentLooks.all.map { moment("notify-${it.id}", it, "Notification lights", note) }
}

private fun events() = PhoneEvent.entries.flatMap { e ->
    e.own.map { moment("${e.id}-${it.id}", it, "Event lights: ${e.title}", Moment(MomentKind.NOTIFICATION, e.title, emblem = e.emblem)) }
}

/** The volume turned up from 20 % to full in a few presses. */
private fun volume(): List<GalleryLight> {
    val presses = listOf(700L to 0.35f, 1000L to 0.5f, 1300L to 0.65f, 1900L to 0.8f, 2200L to 1f).map { (t, level) -> GlyphEvent.Level(t, level) }
    return VolumeLooks.all.map { l -> light("volume-${l.id}", l.title, "Volume", events = presses, offered = l::fits) { VolumeScene(0.2f, l) } }
}

private fun battery() = BatteryLight.entries.flatMap { b ->
    val level = when (b) {
        BatteryLight.CHARGING -> 64
        BatteryLight.LOW -> 15
        else -> 100
    }
    b.own.map { l -> light("${b.id}-${l.id}", l.title, "Battery: ${b.title}", offered = l::fits) { BatteryLooks.scene(l, l.defaults(), level, it) } }
}

/** Every toy as it comes, then once per other value of each of its choices (looks, faces, targets...). */
private fun toys(): List<GalleryLight> {
    val day = 20_810 * 86_400_000L // a fixed day, so the page never depends on when it's made
    val hour = 3_600_000L
    val data = listOf(
        GlyphEvent.Clock(0, day + 10 * hour + 7 * 60_000 + 57_000), // 10:07:57: the minute turns while it plays
        GlyphEvent.Battery(0, 72, false),
        GlyphEvent.NextAlarm(0, day + 31 * hour + 30 * 60_000),
        GlyphEvent.Media(0, 60_000, 180_000, true, "Night drive"),
    )
    // Someone playing: a nod now and then, and the phone tilted round in circles.
    val play = listOf(300L, 1500L, 2900L, 4300L).flatMap { listOf(GlyphEvent.Press(it), GlyphEvent.Release(it + 80)) } +
        (0..60).map { GlyphEvent.Tilt(it * 100L + 10, (0.5 * sin(it / 6.0)).toFloat(), (0.5 * cos(it / 6.0)).toFloat()) }
    val untouched = Scenes.faceIds + listOf("battery", "clock", "now-playing")

    return Scenes.toyIds.flatMap { id ->
        val toy = Scenes.create(id) as ToyScene
        val group = if (id in Scenes.faceIds) "Clock faces" else "Glyph Toys"
        val events = if (id in untouched) data else data + play
        val choices = toy.options.filter { !it.isToggle && !it.isSlider && it.key != "format" }
        listOf(light("toy-$id", toy.title, group, 6000, events) { Scenes.create(id) }) + choices.flatMap { o ->
            o.valid.filter { it != o.default }.map { value ->
                light("toy-$id-${o.key}$value", "${toy.title} (${o.label}: ${o.format(value)})", group, 6000, events,
                    offered = { s -> toy.optionsOn(s).any { it.key == o.key } }) {
                    (Scenes.create(id) as ToyScene).apply {
                        o.needs?.let { (key, needed) -> setOption(key, needed) }
                        setOption(o.key, value)
                    }
                }
            }
        }
    }
}

private val still = MomentLooks.byId("breathe")!!

private fun centrepieces() = Centre.entries.filter { it != Centre.AUTO && it != Centre.ICON && it != Centre.NONE }.map { c ->
    light("centre-${c.name.lowercase()}", c.label, "Centrepieces", 2600) { MomentScene(still, still.defaults(), Moment(MomentKind.NOTIFICATION, "", emblem = c), it) }
}

private fun transitions() = Transition.entries.filter { it != Transition.NONE }.map { t ->
    val values = still.defaults().with("intro", t.ordinal.toFloat()).with("intro_s", 0.8f).with("outro", t.ordinal.toFloat()).with("outro_s", 0.8f)
    light("inout-${t.name.lowercase()}", t.label, "In and out", 2600) { MomentScene(still, values, Moment(MomentKind.NOTIFICATION, "", emblem = Centre.HEART), it) }
}

/** Frames as Base64 of zlib: each LED's course through time as byte steps, which packs well. */
private fun pack(frames: List<GlyphFrame>): String {
    val out = ByteArrayOutputStream()
    DeflaterOutputStream(out, Deflater(Deflater.BEST_COMPRESSION)).use { z ->
        for (led in frames[0].surface.leds) {
            var last = 0
            for (f in frames) { val v = f[led.channel]; z.write(v - last); last = v }
        }
    }
    return Base64.getEncoder().encodeToString(out.toByteArray())
}

private fun String.html() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** `[width, height, [[x, y, w, h], ...]]` of a phone's LEDs, for the page to draw. */
private fun geometry(s: GlyphSurface) = s.leds.joinToString(",", "[${s.width},${s.height},[", "]]") { "[${it.x},${it.y},${it.w},${it.h}]" }

/** Writes the gallery to [file]. A light that fails is named, left blank on the page, and makes the export fail. */
fun exportGallery(file: File) {
    TextRasterizers.platform = AwtTextRasterizer
    val (phones, others) = DeviceProfiles.all.partition { it.surface is MatrixSurface }
    others.forEach { println("skipped ${it.displayName}: its lights aren't a matrix") }

    val failed = ArrayList<String>()
    val data = StringBuilder()
    val body = StringBuilder()
    val nav = StringBuilder()
    val lights = galleryLights()
    lights.groupBy { it.group }.entries.forEachIndexed { g, (group, inGroup) ->
        nav.append("""<a href="#g$g">${group.html()} <i>${inGroup.size}</i></a>""")
        body.append("""<section><h2 id="g$g">${group.html()}</h2><div class="grid">""").append('\n')
        for (l in inGroup) {
            val clips = phones.map { p ->
                runCatching { l.frames(p.surface as MatrixSurface) }.onFailure {
                    failed += "${l.id} on ${p.displayName}: $it at ${it.stackTrace.firstOrNull { f -> "glyphiq" in f.className }}"
                }
            }
            // All phones loop together: cut where the last of them goes dark.
            val end = clips.maxOf { c -> (c.getOrNull()?.indexOfLast { it.litCount > 0 } ?: 0) + 1 + TAIL_FRAMES }
            data.append(if (data.isEmpty()) "" else ",\n").append("\"${l.id}\":")
                .append(clips.joinToString(",", "[", "]") { c -> c.getOrNull()?.take(end)?.let { """[${it.size},"${pack(it)}"]""" } ?: "null" })
            body.append("""<figure data-id="${l.id}" data-t="${"${l.title} ${l.id} $group".lowercase().html()}"><figcaption>${l.title.html()} <i>${l.id}</i></figcaption>""")
            phones.forEachIndexed { i, p ->
                val note = when {
                    clips[i].isFailure -> " · failed"
                    clips[i].getOrNull() == null -> " · not offered"
                    else -> ""
                }
                body.append("""<div data-p="$i"><canvas></canvas>${p.displayName.html()}$note</div>""")
            }
            body.append("</figure>\n")
        }
        body.append("</div></section>\n")
    }

    val parts = mapOf(
        "PHONES" to phones.withIndex().joinToString("") { (i, p) -> """<option value="$i">${p.displayName.html()}</option>""" },
        "NAV" to nav.toString(),
        "BODY" to body.toString(),
        "STEP" to "$STEP_MS",
        "GREY" to (0..255).joinToString(",", "[", "]") { "${LedLook.grey(it)}" },
        "LEDS" to phones.joinToString(",", "[", "]") { geometry(it.surface) },
        "DATA" to "{$data}",
    )
    val template = checkNotNull(object {}.javaClass.getResource("/gallery.html")) { "gallery.html is missing" }.readText()
    file.absoluteFile.parentFile.mkdirs()
    file.writeText(Regex("""\{\{(\w+)}}""").replace(template) { parts.getValue(it.groupValues[1]) })
    println("${lights.size} lights on ${phones.joinToString { it.displayName }} -> $file (${file.length() / 1024} KB)")
    if (failed.isNotEmpty()) {
        failed.forEach { System.err.println("FAILED $it") }
        exitProcess(1)
    }
}
