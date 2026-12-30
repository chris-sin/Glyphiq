package com.oxkrish.glyphiq.design

import android.content.Context
import android.net.Uri
import com.glyphiq.core.ringtone.Cover
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.Tunable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.concurrent.thread

/**
 * The picture the user picked for the My picture effect, the same one everywhere it is used. Only its
 * [Cover.SIZE] × [Cover.SIZE] brightness cells are kept, on this phone (left out of backups): the file
 * itself is read once and not stored, and nothing about it is logged.
 */
object MyPicture {
    private val _cover = MutableStateFlow<Cover?>(null)
    /** Null until one is picked: the effect then shows its own sample. */
    val cover: StateFlow<Cover?> = _cover

    /** Called after every change, on whichever thread made it: players rebuild their lights. */
    val listeners = CopyOnWriteArraySet<() -> Unit>()

    private const val CELLS = Cover.SIZE * Cover.SIZE

    private fun file(context: Context) = File(context.noBackupFilesDir, "my-picture.bin")

    /** Reads the saved picture; called once as the process starts. */
    fun load(context: Context) {
        thread(name = "my-picture") {
            val bytes = runCatching { file(context).takeIf { it.length() == CELLS.toLong() }?.readBytes() }.getOrNull() ?: return@thread
            // One picked meanwhile is newer.
            if (_cover.compareAndSet(null, coverOf(bytes))) listeners.forEach { it() }
        }
    }

    /** Takes the picture at [uri]. Throws [com.glyphiq.core.design.DesignFormatException] with a message to show if it can't be read. */
    suspend fun pick(context: Context, uri: Uri) {
        val cells = DesignImport.picture(context, uri, Cover.SIZE)
        val bytes = ByteArray(CELLS) { (cells[it] * 255).toInt().coerceIn(0, 255).toByte() }
        withContext(Dispatchers.IO) { runCatching { file(context).writeBytes(bytes) } }
        show(coverOf(bytes))
    }

    /** Forgets the picture, here and on disk; the sample is back. */
    suspend fun clear(context: Context) {
        withContext(Dispatchers.IO) { file(context).delete() }
        show(null)
    }

    /** [values] with the picture in them, for an effect that shows it. */
    fun on(effect: Tunable, values: EffectValues): EffectValues =
        if (effect is RingtoneEffect && effect.ownPicture) values.withCover(_cover.value) else values

    private fun show(cover: Cover?) {
        _cover.value = cover
        listeners.forEach { it() }
    }

    private fun coverOf(bytes: ByteArray) = Cover.of(FloatArray(CELLS) { (bytes[it].toInt() and 255) / 255f })
}
