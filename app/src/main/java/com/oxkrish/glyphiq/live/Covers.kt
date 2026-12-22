package com.oxkrish.glyphiq.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.glyphiq.core.ringtone.Cover
import com.oxkrish.glyphiq.design.cells

/**
 * Album art for the album-art effects: the playing song's cover (from its media session) or a
 * file's embedded cover. Kept in memory only; never saved or logged.
 */
object Covers {
    fun of(bitmap: Bitmap): Cover = Cover.of(bitmap.cells(Cover.SIZE))

    /** The cover embedded in a song or video file, or null. */
    fun embedded(context: Context, uri: Uri): Cover? = runCatching {
        MediaMetadataRetriever().use { r ->
            r.setDataSource(context, uri)
            r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let(::of)
        }
    }.getOrNull()
}
