package com.oxkrish.glyphiq.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Movie
import androidx.core.graphics.createBitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.glyphiq.core.design.DesignFormat
import com.glyphiq.core.design.DesignFormatException
import com.glyphiq.core.design.DesignMeta
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.ringtone.VideoCrop
import com.glyphiq.core.ringtone.VideoSampler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** What a picked file turned out to be. */
sealed interface Imported {
    /** A design file: ready to save. */
    data class Design(val design: GlyphDesign) : Imported

    /** A picture or GIF, sampled for the matrix ([cells] per frame, n × n, 0..1): tuned, then saved. */
    class Picture(val title: String, val cells: List<FloatArray>, val ms: List<Int>) : Imported
}

/**
 * Reads a file the user picked: a design (JSON), a picture (PNG, JPEG, WebP...) or a GIF. Files are
 * untrusted: sizes are capped and failures throw [DesignFormatException] with a message safe to show.
 * Never logs names or URIs.
 */
object DesignImport {
    /** Picture and design types the picker offers. */
    val MIME_TYPES = arrayOf(DesignFormat.MIME, "image/*", "text/plain", "application/octet-stream")

    private const val MAX_BYTES = 16L shl 20
    private const val GIF_STEP_MS = 20
    private const val GIF_MAX_MS = 20_000
    /** Pictures are scaled to about this many pixels on their shorter side before sampling. */
    private const val SAMPLE_SIDE = 200

    suspend fun read(context: Context, uri: Uri, n: Int): Imported = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1
        if (size > MAX_BYTES) throw DesignFormatException("The file is too large")
        val type = resolver.getType(uri).orEmpty()
        val title = nameOf(context, uri)
        try {
            when {
                type == "image/gif" -> gif(context, uri, n, title)
                type.startsWith("image/") -> Imported.Picture(title, listOf(still(context, uri, n)), listOf(100))
                else -> design(context, uri, title)
            }
        } catch (e: DesignFormatException) {
            throw e
        } catch (e: Exception) {
            throw DesignFormatException("This file can't be opened")
        }
    }

    private fun design(context: Context, uri: Uri, title: String): Imported.Design {
        val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        val d = DesignFormat.read(text)
        return Imported.Design(if (d.meta.title.isEmpty()) d.copy(meta = d.meta.copy(title = title)) else d)
    }

    private fun still(context: Context, uri: Uri, n: Int): FloatArray {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val scale = SAMPLE_SIDE.toFloat() / minOf(info.size.width, info.size.height)
            if (scale < 1f) decoder.setTargetSize(max(1, (info.size.width * scale).toInt()), max(1, (info.size.height * scale).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return sample(bitmap, n)
    }

    /** A GIF stepped through at [GIF_STEP_MS] (core merges the repeats), up to [GIF_MAX_MS]. */
    @Suppress("DEPRECATION") // Movie is still the platform's only GIF decoder that can seek to a time.
    private fun gif(context: Context, uri: Uri, n: Int, title: String): Imported.Picture {
        val movie = context.contentResolver.openInputStream(uri)!!.use { Movie.decodeStream(it) }
            ?: throw DesignFormatException("This GIF can't be opened")
        val w = movie.width()
        val h = movie.height()
        if (w <= 0 || h <= 0) throw DesignFormatException("This GIF can't be opened")
        val scale = minOf(1f, SAMPLE_SIDE.toFloat() / minOf(w, h))
        val bitmap = createBitmap(max(1, (w * scale).toInt()), max(1, (h * scale).toInt()))
        val canvas = Canvas(bitmap).apply { scale(scale, scale) }
        val length = movie.duration().coerceIn(0, GIF_MAX_MS)
        val times = if (length == 0) listOf(0) else (0 until length step GIF_STEP_MS).toList()
        val cells = times.map { t ->
            bitmap.eraseColor(0)
            movie.setTime(t)
            movie.draw(canvas, 0f, 0f)
            sample(bitmap, n)
        }
        return Imported.Picture(title, cells, times.map { if (length == 0) 100 else GIF_STEP_MS })
    }

    /** The picture's centre circle as n × n cells; see-through parts are dark. */
    private fun sample(bitmap: Bitmap, n: Int): FloatArray {
        val w = bitmap.width
        val px = IntArray(w * bitmap.height).also { bitmap.getPixels(it, 0, w, 0, 0, w, bitmap.height) }
        return VideoSampler(w, bitmap.height, 0, VideoCrop(), n).sample { x, y ->
            val c = px[y * w + x]
            val a = c ushr 24
            val luma = (299 * (c shr 16 and 255) + 587 * (c shr 8 and 255) + 114 * (c and 255)) / 1000
            luma * a / 255
        }
    }

    private fun nameOf(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }?.substringBeforeLast('.')?.take(DesignMeta.TITLE_MAX)?.trim().orEmpty()
}
