package com.glyphiq.preview

import com.glyphiq.core.AwtTextRasterizer
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.Ending
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.ProgressDemo
import com.glyphiq.core.events.ProgressLooks
import com.glyphiq.core.events.VolumeLook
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
import com.glyphiq.core.render.During
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.render.LedLook
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.render.Transition
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.FocusTimerScene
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

/**
 * A light of the gallery: its frames every [STEP_MS] on a matrix, or null where it isn't offered. A light with one setting
 * changed says which in [setting] and what it is without it in [plain]: where that changes nothing on any phone, it is left out.
 */
private class GalleryLight(
    val id: String, val title: String, val group: String, val setting: String = "", val plain: GalleryLight? = null,
    private val make: (MatrixSurface) -> List<GlyphFrame>?,
) {
    private val made = HashMap<MatrixSurface, List<GlyphFrame>?>()
    fun frames(s: MatrixSurface): List<GlyphFrame>? = made.getOrPut(s) { make(s) }
}

/** The page's chapters, each with its lights in sections ([GalleryLight.group]). */
private fun chapters(): List<Pair<String, List<GalleryLight>>> = listOf(
    "Notifications and calls" to moments(),
    "Phone events" to events(),
    "Progress and timers" to progress() + digital() + endings() + focusEndings(),
    "In, during and out" to comingAndGoing() + centrepieces(),
    "Volume and battery" to volume() + battery(),
    "Glyph Toys" to toys(),
    "Music effects" to musicEffects(),
)

private const val STEP_MS = 50L

/** Dark frames kept after a light's end, so its loop has a pause. */
private const val TAIL_FRAMES = 6

private fun light(
    id: String, title: String, group: String, ms: Long = 4500, events: List<GlyphEvent> = emptyList(), setting: String = "", plain: GalleryLight? = null,
    offered: (MatrixSurface) -> Boolean = { true }, make: (MatrixSurface) -> GlyphScene,
) = GalleryLight(id, title, group, setting, plain) { s -> if (offered(s)) ScenePlayer.record(Named(id, title, s, make), s, ms, STEP_MS, events) else null }

/** One setting of [look] changed: what it is called, a piece of an id for it, and all the settings. */
private class Variant(val label: String, val key: String, val values: EffectValues)

/** [look] once per other value of each of its switches and choices, but for those in [elsewhere], which have a section of their own. */
private fun variants(look: Tunable, elsewhere: Set<String> = emptySet()): List<Variant> {
    val plain = look.defaults()
    return look.params.filter { p ->
        (p.toggle || p.options != null) && p.key !in elsewhere && BaseSettings.cardOf(p).let { it != BaseSettings.Card.IN_OUT && it != BaseSettings.Card.END }
    }.flatMap { p ->
        // What it needs is switched on with it, or it would do nothing.
        val need = look.params.firstOrNull { it.key == p.needs }
        val base = if (need == null || p.actsWith(plain[need.key])) plain else plain.with(need.key, if (p.needsNot != null) need.max else p.needsOver + 1)
        (p.min.toInt()..p.max.toInt()).filter { it != p.default.toInt() }.map { Variant("${p.label}: ${p.format(it.toFloat())}", "${p.key}$it", base.with(p.key, it.toFloat())) }
    }
}

/** [look]'s light as it comes, then its [variants]. */
private fun withVariants(look: Tunable, elsewhere: Set<String> = emptySet(), light: (Variant?, plain: GalleryLight?) -> GalleryLight): List<GalleryLight> {
    val plain = light(null, null)
    return listOf(plain) + variants(look, elsewhere).map { light(it, plain) }
}

private fun String.with(v: Variant?) = if (v == null) this else "$this-${v.key}"

/** Five seconds on the demo beat, after a second to warm up. */
private fun musicEffect(e: RingtoneEffect, group: String, v: Variant?, plain: GalleryLight?) = GalleryLight("fx-${e.id}".with(v), e.title, group, v?.label.orEmpty(), plain) { s ->
    if (!e.fits(s)) return@GalleryLight null
    val player = ShowPlayer(s, ShowSpec.Effect(e, v?.values ?: e.defaults()))
    repeat(60) { player.next() }
    // The player makes 60 rows a second: every third is one each STEP_MS.
    List(300) { player.next() }.filterIndexed { i, _ -> i % 3 == 0 }.map { GlyphTrack.preview(s, it) }
}

/** What every music effect has: shown on one of them. */
private val SYNC_KEYS = setOf("react", "follow")

private fun musicEffects(): List<GalleryLight> {
    val one = RingtoneEffects.byId("pulse")!!
    return RingtoneEffects.all.flatMap { e -> withVariants(e, SYNC_KEYS) { v, plain -> musicEffect(e, e.section, v, plain) } } +
        variants(one).filter { v -> SYNC_KEYS.any(v.key::startsWith) }.map { musicEffect(one, "Following the music (every effect)", it, null) }
}

private fun moment(id: String, look: MomentLook, group: String, moment: Moment) = withVariants(look, CENTRE_KEYS) { v, plain ->
    light(id.with(v), look.title, group, setting = v?.label.orEmpty(), plain = plain, offered = look::fits) { MomentScene(look, v?.values ?: look.defaults(), moment, it) }
}

private val CENTRE_KEYS = setOf("centre", "motion")

private fun moments(): List<GalleryLight> {
    val note = Moment(MomentKind.NOTIFICATION, "Alex", "Messages")
    return MomentLooks.all.flatMap { moment("notify-${it.id}", it, "Notification lights", note) } +
        MomentLooks.all.flatMap { moment("call-${it.id}", it, "Call lights", Catalogue.CALL) }
}

private fun events() = PhoneEvent.entries.flatMap { e ->
    e.own.flatMap { moment("${e.id}-${it.id}", it, e.title, Moment(MomentKind.NOTIFICATION, e.title, emblem = e.emblem)) }
}

/** The volume turned up from 20 % to full in a few presses. */
private fun volume(): List<GalleryLight> {
    val presses = listOf(700L to 0.35f, 1000L to 0.5f, 1300L to 0.65f, 1900L to 0.8f, 2200L to 1f).map { (t, level) -> GlyphEvent.Level(t, level) }
    return VolumeLooks.all.flatMap { l ->
        withVariants(l) { v, plain ->
            light("volume-${l.id}".with(v), l.title, "Volume", events = presses, setting = v?.label.orEmpty(), plain = plain, offered = l::fits) { VolumeScene(0.2f, l, v?.values ?: l.defaults()) }
        }
    }
}

/** [look] under way on a [sample], or its last second and its end. */
private fun sample(sample: ProgressDemo.Sample, look: VolumeLook, values: EffectValues, atEnd: Boolean) =
    ProgressDemo.sample(sample, look, values, Catalogue.icon(), atEnd)

/** Each look on a download, and each of its settings on what it is about: a timer, a download or a turn. */
private fun progress() = ProgressLooks.all.flatMap { l ->
    val plain = ProgressDemo.Sample.entries.associateWith { s ->
        light("progress-${l.id}" + if (s == ProgressDemo.Sample.DOWNLOAD) "" else "-${s.name.lowercase()}", l.title, "Looks while it runs", 3200, offered = l::fits) { sample(s, l, l.defaults(), atEnd = false) }
    }
    listOf(plain.getValue(ProgressDemo.Sample.DOWNLOAD)) + variants(l).map { v ->
        val about = ProgressDemo.showing(l.defaults(), v.values)?.first ?: ProgressDemo.Sample.DOWNLOAD
        light("progress-${l.id}".with(v), l.title, "Looks while it runs", 3200, setting = v.label, plain = plain[about], offered = l::fits) { sample(about, l, v.values, atEnd = false) }
    }
}

private val SAYS = mapOf(
    "minutes" to "A timer: minutes and seconds", "hours" to "A timer: hours", "estimate" to "Time left, about", "turn" to "The next turn", "far" to "A turn far away", "start" to "Just started",
)

private fun digital() = Catalogue.DIGITS.map { (name, now) ->
    light("progress-digital-$name", SAYS[name] ?: name, "What Digital can say", 1500) { Catalogue.progressScene(ProgressLooks.digital, 0.6f, now) }
} + light("progress-digital-percent", "A percentage", "What Digital can say", 1500) { Catalogue.progressScene(ProgressLooks.digital, 0.6f) }

/** Every ending of everything that ends; the same on every look. */
private fun endings() = ProgressDemo.Sample.entries.flatMap { s ->
    val (group, key) = when (s) {
        ProgressDemo.Sample.TIMER -> "Endings: a timer" to "end_time"
        ProgressDemo.Sample.DOWNLOAD -> "Endings: a download or delivery" to "end_done"
        ProgressDemo.Sample.TURN -> "Endings: directions" to "end_done"
    }
    val look = ProgressLooks.digital
    Ending.entries.map { e ->
        val usual = look.defaults().int(key) == e.ordinal
        light("end-${s.name.lowercase()}-${e.name.lowercase()}", e.label, group, 7000, setting = if (usual) "Default" else "") {
            sample(s, look, look.defaults().with(key, e.ordinal.toFloat()), atEnd = true)
        }
    }
}

/** The Focus timer's last second and what follows it, for each of its endings; its own one after a break as well. */
private fun focusEndings(): List<GalleryLight> {
    val end = FocusTimerScene().options.first { it.key == "end" }
    fun ending(value: Int, onBreak: Boolean) = light(
        "end-focus-$value" + if (onBreak) "-break" else "", end.format(value), "Endings: the Focus timer", 5600,
        listOf(GlyphEvent.Clock(0, DAY)), setting = if (onBreak) "After a break" else if (value == end.default) "Default" else "",
    ) { FocusTimerScene().apply { setOption(end.key, value); restore("${if (onBreak) 1 else 0},1,${DAY + 1000}") } }
    return listOf(ending(end.default, false), ending(end.default, true)) + end.valid.filter { it != end.default }.map { ending(it, false) }
}

private fun battery() = BatteryLight.entries.flatMap { b ->
    val level = when (b) {
        BatteryLight.CHARGING -> 64
        BatteryLight.LOW -> 15
        else -> 100
    }
    b.own.flatMap { l ->
        withVariants(l, CENTRE_KEYS) { v, plain ->
            light("${b.id}-${l.id}".with(v), l.title, "Battery: ${b.title}", setting = v?.label.orEmpty(), plain = plain, offered = l::fits) { BatteryLooks.scene(l, v?.values ?: l.defaults(), level, it) }
        }
    }
}

/** A fixed day, so the page never depends on when it's made. */
private const val DAY = 20_810 * 86_400_000L

/** Every toy as it comes, then once per other value of each of its choices and switches (looks, faces, targets...). */
private fun toys(): List<GalleryLight> {
    val hour = 3_600_000L
    val data = listOf(
        GlyphEvent.Clock(0, DAY + 10 * hour + 7 * 60_000 + 57_000), // 10:07:57: the minute turns while it plays
        GlyphEvent.Battery(0, 72, false),
        GlyphEvent.NextAlarm(0, DAY + 31 * hour + 30 * 60_000),
        GlyphEvent.Media(0, 60_000, 180_000, true, "Night drive"),
    )
    // Someone playing: a nod now and then, and the phone tilted round in circles.
    val play = listOf(300L, 1500L, 2900L, 4300L).flatMap { listOf(GlyphEvent.Press(it), GlyphEvent.Release(it + 80)) } +
        (0..60).map { GlyphEvent.Tilt(it * 100L + 10, (0.5 * sin(it / 6.0)).toFloat(), (0.5 * cos(it / 6.0)).toFloat()) }
    val untouched = Scenes.faceIds + listOf("battery", "clock", "now-playing")

    return Scenes.toyIds.flatMap { id ->
        val toy = Scenes.create(id) as ToyScene
        val group = if (id in Scenes.faceIds) "Clock faces" else "Toys and games"
        val events = if (id in untouched) data else data + play
        val plain = light("toy-$id", toy.title, group, 6000, events) { Scenes.create(id) }
        // The Focus timer's endings have a section of their own.
        listOf(plain) + toy.options.filter { !it.isSlider && it.key != "format" && !(id == "focus" && it.key == "end") }.flatMap { o ->
            o.valid.filter { it != o.default }.map { value ->
                light("toy-$id-${o.key}$value", toy.title, group, 6000, events, "${o.label}: ${o.format(value)}", plain,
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

/** The heart standing still, with [settings]: what comes, stays and goes is only what they add. */
private fun heart(vararg settings: Pair<String, Int>, times: Map<String, Float> = emptyMap()): (MatrixSurface) -> GlyphScene {
    val all = mapOf("motion" to 1, "intro" to 0, "outro" to 0) + settings
    val values = (all.mapValues { it.value.toFloat() } + times).entries.fold(still.defaults()) { v, (key, value) -> v.with(key, value) }
    return { MomentScene(still, values, Moment(MomentKind.NOTIFICATION, "", emblem = Centre.HEART), it) }
}

private fun comingAndGoing() =
    Transition.entries.map { t -> light("in-${t.name.lowercase()}", t.label, "In: how a light comes", 2600, make = heart("intro" to t.ordinal, times = mapOf("intro_s" to 0.8f))) } +
        During.entries.map { d -> light("during-${d.name.lowercase()}", d.label, "During: what it keeps doing", 2600, make = heart("during" to d.ordinal, times = mapOf("during_s" to 1.2f))) } +
        Transition.entries.map { t ->
            // Its last second, the way out, then the dark.
            GalleryLight("out-${t.name.lowercase()}", t.label, "Out: how a light ends") { s ->
                val scene = heart("outro" to t.ordinal, times = mapOf("outro_s" to 0.8f))(s)
                ScenePlayer.record(scene, s, (scene as OneShotScene).durationMs + 300, STEP_MS).takeLast(42)
            }
        }

private fun centrepieces() = Centre.entries.filter { it != Centre.AUTO && it != Centre.ICON && it != Centre.NONE }.map { c ->
    light("centre-${c.name.lowercase()}", c.label, "Centrepieces", 2600) { MomentScene(still, still.defaults(), Moment(MomentKind.NOTIFICATION, "", emblem = c), it) }
} + MomentLook.MOTION.options.orEmpty().mapIndexed { i, name -> light("motion-${name.lowercase()}", name, "How a centrepiece moves", 2600, make = heart("motion" to i)) }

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

private fun same(a: List<GlyphFrame>?, b: List<GlyphFrame>?) =
    a == null && b == null || a != null && b != null && a.size == b.size && a.indices.all { i -> a[i].surface.leds.all { a[i][it.channel] == b[i][it.channel] } }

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
    var section = 0
    var count = 0
    for ((chapter, lights) in chapters()) {
        nav.append("<b>${chapter.html()}</b>")
        body.append("""<section class="chapter"><h2>${chapter.html()}</h2>""").append('\n')
        for ((group, inGroup) in lights.groupBy { it.group }) {
            val figures = inGroup.mapNotNull { l ->
                val clips = phones.map { p ->
                    runCatching { l.frames(p.surface as MatrixSurface) }.onFailure {
                        failed += "${l.id} on ${p.displayName}: $it at ${it.stackTrace.firstOrNull { f -> "glyphiq" in f.className }}"
                    }
                }
                val plain = l.plain
                if (plain != null && phones.indices.all { i -> clips[i].isSuccess && same(clips[i].getOrNull(), plain.frames(phones[i].surface as MatrixSurface)) }) return@mapNotNull null
                // All phones loop together: cut where the last of them goes dark.
                val end = clips.maxOf { c -> (c.getOrNull()?.indexOfLast { it.litCount > 0 } ?: 0) + 1 + TAIL_FRAMES }
                data.append(if (data.isEmpty()) "" else ",\n").append("\"${l.id}\":")
                    .append(clips.joinToString(",", "[", "]") { c -> c.getOrNull()?.take(end)?.let { """[${it.size},"${pack(it)}"]""" } ?: "null" })
                buildString {
                    append("""<figure data-id="${l.id}"${if (plain != null) " data-variant" else ""} data-t="${"$chapter $group ${l.title} ${l.setting} ${l.id}".lowercase().html()}">""")
                    append("""<figcaption><button title="${l.id}">${l.title.html()}</button><i>${l.setting.html()}</i></figcaption>""")
                    phones.forEachIndexed { i, p ->
                        val note = when {
                            clips[i].isFailure -> "failed"
                            clips[i].getOrNull() == null -> "not offered"
                            else -> ""
                        }
                        append("""<div data-p="$i" title="${p.displayName.html()}"><canvas></canvas>$note</div>""")
                    }
                    append("</figure>\n")
                }
            }
            nav.append("""<a href="#s$section">${group.html()} <i>${figures.size}</i></a>""")
            body.append("""<section id="s$section"><h3>${group.html()} <i>${figures.size}</i></h3><div class="grid">""").append('\n')
            figures.forEach(body::append)
            body.append("</div></section>\n")
            section++
            count += figures.size
        }
        body.append("</section>\n")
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
    println("$count lights on ${phones.joinToString { it.displayName }} -> $file (${file.length() / 1024} KB)")
    if (failed.isNotEmpty()) {
        failed.forEach { System.err.println("FAILED $it") }
        exitProcess(1)
    }
}
