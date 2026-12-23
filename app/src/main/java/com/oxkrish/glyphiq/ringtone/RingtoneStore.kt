package com.oxkrish.glyphiq.ringtone

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import androidx.core.net.toUri
import com.glyphiq.core.ringtone.RingtoneLength
import java.io.IOException

private const val TAG = "RingtoneStore"

/** Where Nothing OS can find a Glyph ringtone. Which one the Phone (3) needs is still being verified. */
enum class RingtoneFolder(val relativePath: String, val label: String) {
    /** Android's ringtone folder. */
    RINGTONES("Ringtones/", "Ringtones"),

    /** Nothing Glyph Composer's library (copying a file here imports it). */
    COMPOSITIONS("Ringtones/Compositions/", "Ringtones/Compositions"),

    /**
     * Android's notification folder. MediaStore sets a file's ringtone/notification flags from its
     * folder (a `Ringtones/` file is a ringtone only, whatever we insert), so notification sounds
     * must live here to be listed as such without Android's picker copying them.
     */
    NOTIFICATIONS("Notifications/", "Notifications"),
}

/**
 * What a saved Glyph ringtone can be set as (the Sounds tab's two halves). Nothing OS plays the
 * lights for both. [startMs] is how much of a new song the trim selects at first.
 */
enum class RingtoneUse(
    val noun: String,
    val type: Int,
    val action: String,
    val done: String,
    val startMs: Double,
    val maxMs: Double,
) {
    /** At most [RingtoneLength.NOTIFICATION_MAX_MS] (see there). */
    NOTIFICATION(
        "notification sound", RingtoneManager.TYPE_NOTIFICATION, "Set as notification sound",
        "Set as your notification sound. Its lights play with it while the screen is off.", 5_000.0,
        RingtoneLength.NOTIFICATION_MAX_MS,
    ),
    RINGTONE(
        "ringtone", RingtoneManager.TYPE_RINGTONE, "Set as ringtone", "Set as your ringtone. Call the phone to see the Glyphs.",
        30_000.0, RingtoneLength.MAX_MS,
    ),
}

object RingtoneStore {

    /** Saves an `.ogg` through MediaStore (no storage permission needed for our own files). */
    fun save(context: Context, bytes: ByteArray, title: String, folder: RingtoneFolder): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, oggName(title))
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/ogg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder.relativePath)
            // MediaStore derives these from the folder on its next scan anyway; set them to match.
            put(MediaStore.Audio.Media.IS_RINGTONE, folder != RingtoneFolder.NOTIFICATIONS)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, folder == RingtoneFolder.NOTIFICATIONS)
            put(MediaStore.Audio.Media.IS_MUSIC, false)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("MediaStore refused to create the file")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("MediaStore gave no output stream")
            out.use { it.write(bytes) }
            val published = resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            if (published != 1) throw IOException("MediaStore did not publish the file")
        } catch (e: Exception) {
            // Remove the half-written entry; a failure here must not hide the original error.
            try {
                resolver.delete(uri, null, null)
            } catch (cleanup: Exception) {
                Log.w(TAG, "Could not remove unfinished ringtone entry", cleanup)
            }
            throw e
        }
        Log.i(TAG, "Saved to ${folder.relativePath} (${bytes.size} bytes)")
        return uri
    }

    /** A safe file name: letters, digits and a few separators only, so a title can't escape the folder. */
    private fun fileName(title: String): String =
        title.trim().replace(Regex("[^A-Za-z0-9 _().-]"), "_").trim('.', ' ').take(60).ifBlank { "glyph_ringtone" }

    /** The file a save of [title] asks MediaStore for. */
    fun oggName(title: String): String = "${fileName(title)}.ogg"

    /** True when we may change the system ringtone; otherwise call [requestWriteSettings]. */
    fun canSetRingtone(context: Context) = Settings.System.canWrite(context)

    /** Opens the system "Modify system settings" page. False if no such screen exists. */
    fun requestWriteSettings(context: Context): Boolean = try {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (e: ActivityNotFoundException) {
        Log.e(TAG, "No screen for ACTION_MANAGE_WRITE_SETTINGS", e)
        false
    }

    fun setAs(context: Context, uri: Uri, use: RingtoneUse) {
        RingtoneManager.setActualDefaultRingtoneUri(context, use.type, uri)
        Log.i(TAG, "Default ${use.name.lowercase()} sound changed")
    }
}
