package com.oxkrish.glyphiq.design

import android.content.Context
import android.util.Log
import com.glyphiq.core.design.DesignFormat
import com.glyphiq.core.design.GlyphDesign
import com.oxkrish.glyphiq.show.ShowSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** A design in the library: [id] names its file. */
data class SavedDesign(val id: String, val design: GlyphDesign) {
    val title: String get() = design.meta.title.ifEmpty { "Untitled" }
}

/**
 * The user's designs, one file each in the open format ([DesignFormat]) under `files/designs/`,
 * newest first. One format for storing, importing and sharing, so nothing converts between them.
 */
object Designs {
    private const val TAG = "Designs"
    private val _all = MutableStateFlow<List<SavedDesign>>(emptyList())
    val all: StateFlow<List<SavedDesign>> = _all.asStateFlow()

    private fun dir(context: Context) = File(context.applicationContext.filesDir, "designs").apply { mkdirs() }
    private fun file(context: Context, id: String) = File(dir(context), "$id.${DesignFormat.EXTENSION}")

    /** Reads one design; null if it's gone or damaged. Safe on any thread. */
    fun load(context: Context, id: String): GlyphDesign? = runCatching { DesignFormat.read(file(context, id).readText()) }
        .onFailure { Log.w(TAG, "Could not read a design: ${it.javaClass.simpleName}") }.getOrNull()

    fun exists(context: Context, id: String): Boolean = file(context, id).isFile

    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        _all.value = dir(context).listFiles { f -> f.extension == DesignFormat.EXTENSION }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { f -> load(context, f.nameWithoutExtension)?.let { SavedDesign(f.nameWithoutExtension, it) } }
    }

    /** Saves [design] as [id] (a new one when null) and returns the id; a playing one updates on the back. */
    suspend fun save(context: Context, design: GlyphDesign, id: String? = null): String = withContext(Dispatchers.IO) {
        val name = id ?: UUID.randomUUID().toString()
        val target = file(context, name)
        val tmp = File(target.path + ".tmp").apply { writeText(DesignFormat.write(design)) }
        check(tmp.renameTo(target)) { "Could not save the design" }
        refresh(context)
        ShowSettings(context).designSaved(name)
        name
    }

    suspend fun delete(context: Context, id: String) = withContext(Dispatchers.IO) {
        file(context, id).delete()
        refresh(context)
    }

    /** A copy named after its title, to share (through the app's FileProvider): `designs/shared/<title>.json`. */
    fun shareable(context: Context, saved: SavedDesign): File {
        val name = saved.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "Design" }
        val out = File(File(dir(context), "shared").apply { deleteRecursively(); mkdirs() }, "$name.${DesignFormat.EXTENSION}")
        file(context, saved.id).copyTo(out, overwrite = true)
        return out
    }
}
