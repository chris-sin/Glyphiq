package com.oxkrish.glyphiq.ui.designs

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glyphiq.core.design.DesignEdits.fill
import com.glyphiq.core.design.DesignEdits.line
import com.glyphiq.core.design.DesignEdits.withFrame
import com.glyphiq.core.design.DesignFrame
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.design.History
import com.glyphiq.core.device.MatrixSurface
import com.oxkrish.glyphiq.design.Designs

/** What a touch on the canvas does. */
enum class DrawTool(val label: String) { PEN("Pen"), ERASER("Eraser"), FILL("Fill") }

/**
 * The editor's state: the design being drawn ([original] is what's saved, null for a new one), the
 * frame shown, the tool, and undo. A stroke ([strokeStart] → [strokeTo] → [strokeEnd]) is one undo
 * step; other edits ([edit], [editFrame]) are one step each.
 */
@Stable
class DesignEditor(val id: String?, private val original: GlyphDesign) {
    private val surface: MatrixSurface = original.surface
    private val history = History(original)

    var design by mutableStateOf(original)
        private set
    var frame by mutableIntStateOf(0)
    var tool by mutableStateOf(DrawTool.PEN)
    var level by mutableIntStateOf(255)
    var brush by mutableIntStateOf(1)
    var playing by mutableStateOf(false)

    /** Whether the drawing shows on the back (Start/Stop). */
    var live by mutableStateOf(false)
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    val changed: Boolean get() = design != original

    /** Keeps the design in the library (as a new one when [id] is null) and returns its id; null (and a message) if it couldn't. */
    suspend fun save(context: Context): String? =
        context.orSay("Couldn't save the design. Is the storage full?") { Designs.save(context, design, id) }?.also { DesignDraft.clear(context) }

    val current: DesignFrame get() = design.frames[frame]

    private var last: Pair<Int, Int>? = null

    fun strokeStart(x: Int, y: Int) {
        last = x to y
        if (tool == DrawTool.FILL) editFrame { fill(surface, x, y, level) } else strokeTo(x, y)
    }

    fun strokeTo(x: Int, y: Int) {
        val (x0, y0) = last ?: return
        if (tool == DrawTool.FILL) return
        design = design.withFrame(frame, current.line(surface, x0, y0, x, y, if (tool == DrawTool.ERASER) 0 else level, brush))
        last = x to y
    }

    fun strokeEnd() {
        last = null
        commit()
    }

    fun editFrame(change: DesignFrame.() -> DesignFrame) = edit { it.withFrame(frame, it.frames[frame].change()) }

    fun edit(change: (GlyphDesign) -> GlyphDesign) {
        design = change(design)
        commit()
    }

    fun undo() = history.undo()?.let(::show)
    fun redo() = history.redo()?.let(::show)

    private fun show(value: GlyphDesign) {
        design = value
        frame = frame.coerceAtMost(value.frames.lastIndex)
        sync()
    }

    private fun commit() {
        history.commit(design)
        frame = frame.coerceAtMost(design.frames.lastIndex)
        sync()
    }

    private fun sync() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }
}
