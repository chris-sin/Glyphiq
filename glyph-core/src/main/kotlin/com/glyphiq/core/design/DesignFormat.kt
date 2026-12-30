package com.glyphiq.core.design

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The open Glyph art format (glyphmuseum.com/developers), which Glyphiq also saves its own designs in:
 * `{"v": 1, "frames": [{"p": [...], "d": 100}], "meta": {...}}`. `p` lists only the LEDs that exist,
 * in reading order, 0..255; `d` is the frame's ms. `v` (or the length of `p`) names the matrix.
 *
 * Files are untrusted: [read] checks sizes and values and throws [DesignFormatException] (its
 * message is safe to show). Malformed `meta` fields are dropped one by one, unknown keys ignored.
 */
object DesignFormat {
    /** Format versions by matrix: Phone (3) = 1, Phone (4a) Pro = 4. */
    private val versions: Map<Int, MatrixSurface> = mapOf(
        1 to DeviceProfiles.PHONE_3.surface as MatrixSurface,
        4 to DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface,
    )

    const val MAX_CHARS = 8 shl 20
    const val MAX_FRAMES = 1000
    const val MIME = "application/json"
    const val EXTENSION = "json"

    fun versionOf(surface: MatrixSurface): Int =
        versions.entries.firstOrNull { it.value.size == surface.size }?.key ?: throw DesignFormatException("This matrix has no file format")

    fun read(text: String): GlyphDesign {
        if (text.length > MAX_CHARS) throw DesignFormatException("The file is too large")
        val root = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrElse { throw DesignFormatException("Not a Glyph design") }
        val frames = root["frames"] as? JsonArray ?: throw DesignFormatException("Not a Glyph design")
        if (frames.isEmpty()) throw DesignFormatException("The design has no frames")
        if (frames.size > MAX_FRAMES) throw DesignFormatException("Too many frames (most $MAX_FRAMES)")
        val firstCount = ((frames[0] as? JsonObject)?.get("p") as? JsonArray)?.size
        val version = (root["v"] as? JsonPrimitive)?.intOrNull
        val surface = versions[version] ?: versions.values.firstOrNull { it.leds.size == firstCount }
            ?: throw DesignFormatException("Made for a matrix this phone doesn't have")
        return GlyphDesign(surface, frames.map { frame(it, surface) }, meta(root["meta"] as? JsonObject))
    }

    /** Throws [DesignFormatException] for a design [read] would refuse, so a good file is never replaced by one that can't be opened. */
    fun write(design: GlyphDesign): String {
        if (design.frames.size > MAX_FRAMES) throw DesignFormatException("Too many frames (most $MAX_FRAMES)")
        return json(design)
    }

    private fun json(design: GlyphDesign): String = buildJsonObject {
        put("v", versionOf(design.surface))
        putJsonArray("frames") {
            for (f in design.frames) add(buildJsonObject {
                putJsonArray("p") { for (led in design.surface.leds) add(JsonPrimitive(f.leds[led.channel])) }
                if (design.animated) put("d", f.ms)
            })
        }
        val m = design.meta
        if (m != DesignMeta()) putJsonObject("meta") {
            listOf("title" to m.title, "description" to m.description, "author" to m.author, "postId" to m.postId, "url" to m.url, "remixOf" to m.remixOf)
                .filter { it.second.isNotEmpty() }.forEach { (k, v) -> put(k, v) }
        }
    }.toString()

    private fun frame(element: Any?, surface: MatrixSurface): DesignFrame {
        val o = element as? JsonObject ?: throw DesignFormatException("A frame is damaged")
        val p = o["p"] as? JsonArray ?: throw DesignFormatException("A frame is damaged")
        if (p.size != surface.leds.size) throw DesignFormatException("A frame has the wrong number of lights")
        val leds = IntArray(surface.channelCount)
        p.forEachIndexed { i, v ->
            leds[surface.leds[i].channel] = (v as? JsonPrimitive)?.intOrNull?.takeIf { it in 0..255 }
                ?: throw DesignFormatException("A light's brightness is out of range")
        }
        return DesignFrame(leds, (o["d"] as? JsonPrimitive)?.intOrNull ?: DesignFrame.DEFAULT_MS)
    }

    private fun meta(o: JsonObject?): DesignMeta {
        fun text(key: String, max: Int = 255) =
            ((o?.get(key) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()).take(max)
        return DesignMeta(
            title = text("title", DesignMeta.TITLE_MAX),
            description = text("description", DesignMeta.DESCRIPTION_MAX),
            author = text("author", 40).removePrefix("@"),
            postId = text("postId", 40),
            url = text("url").takeIf { it.startsWith("https://") }.orEmpty(),
            remixOf = text("remixOf", 40),
        )
    }
}

class DesignFormatException(message: String) : IOException(message)
