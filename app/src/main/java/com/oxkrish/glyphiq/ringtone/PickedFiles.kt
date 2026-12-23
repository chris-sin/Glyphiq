package com.oxkrish.glyphiq.ringtone

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log

/** mp3, ogg (some file managers label it application/ogg), m4a, wav, flac, and video soundtracks. */
internal val INPUT_TYPES = arrayOf("audio/*", "video/*", "application/ogg", "application/x-ogg")
internal val VIDEO_TYPES = arrayOf("video/*")
internal val RINGTONE_TYPES = arrayOf("audio/ogg", "application/ogg", "audio/*")

/** A picked file's name as its provider shows it, or null. Personal: show it, never log it. */
fun Context.displayName(uri: Uri): String? = try {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
} catch (e: Exception) {
    Log.w("PickedFiles", "Could not read the display name", e)
    null
}
