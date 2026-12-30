package com.oxkrish.glyphiq.ui.designs

import android.content.Context
import android.util.Log
import com.glyphiq.core.design.DesignFormat
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.device.MatrixSurface
import com.oxkrish.glyphiq.design.Designs
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The drawing being made, kept until it is saved or discarded: whatever closes the editor meanwhile (Android
 * building the screen again, a notification opening another page, the app's process ending), Canvas and Designs go on
 * with it. In memory with its undo steps, and in a file (the design's id on the first line, then the design) for a
 * new process. Main thread; one at a time.
 */
internal object DesignDraft {
    private const val TAG = "Designs"
    private var editor: DesignEditor? = null

    /** One thing after another, so a late write never lands after [clear]. */
    private val files = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private fun file(context: Context) = File(context.applicationContext.filesDir, "design-draft")

    /** [e] is open now. */
    fun open(e: DesignEditor) {
        editor = e
    }

    /** Writes the open drawing down as it is, or drops the file when nothing is left to save. */
    fun write(context: Context, e: DesignEditor) {
        if (editor !== e) return
        val id = e.id.orEmpty()
        val design = e.design.takeIf { e.changed }
        files.launch {
            try {
                if (design == null) file(context).delete() else file(context).writeText(id + "\n" + DesignFormat.write(design))
            } catch (x: IOException) {
                Log.w(TAG, "Could not keep a draft: ${x.javaClass.simpleName}")
            }
        }
    }

    /** Saved or discarded. */
    fun clear(context: Context) {
        editor = null
        files.launch { file(context).delete() }
    }

    /** The drawing left unsaved, made for [surface]; null if there is none. */
    suspend fun resume(context: Context, surface: MatrixSurface): DesignEditor? {
        val e = editor?.takeIf { it.changed } ?: withContext(files.coroutineContext) { read(context) }
        return e?.takeIf { it.design.surface.size == surface.size }
    }

    private fun read(context: Context): DesignEditor? = runCatching {
        val f = file(context)
        if (!f.exists()) return null
        val (id, json) = f.readText().split("\n", limit = 2)
        val design = DesignFormat.read(json)
        val saved = id.ifEmpty { null }?.let { Designs.load(context, it) }
        // Its saved design is gone: a new one then.
        DesignEditor(if (saved != null) id else null, saved ?: GlyphDesign.blank(design.surface)).apply { edit { design } }
    }.onFailure { Log.w(TAG, "Could not read the draft: ${it.javaClass.simpleName}") }.getOrNull()
}
