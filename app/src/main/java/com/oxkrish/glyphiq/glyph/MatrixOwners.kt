package com.oxkrish.glyphiq.glyph

import android.content.Context
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.trigger.ProgressMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Who has the app matrix besides the app's own screens. */
object MatrixOwners {
    /** A background mode (live visualizer, animation) owns it: app screens neither draw on it nor close it. */
    val background: Boolean get() = LiveVisualizer.ownsMatrix || GlyphShow.ownsMatrix

    /** [background] as it changes. */
    val backgroundFlow: Flow<Boolean> = combine(LiveVisualizer.owning, GlyphShow.running) { live, show -> live || show }.distinctUntilChanged()

    /** One of the app's own screens draws on the matrix: a progress indicator makes room. */
    var screen = false
        set(on) {
            if (field == on) return
            field = on
            ProgressMonitor.refresh()
        }

    /** Stops the background modes, so an app screen can draw on the matrix. */
    fun stopBackground(context: Context) {
        if (LiveVisualizer.ownsMatrix) LiveVisualizer.stop(context)
        if (GlyphShow.ownsMatrix) GlyphShow.stop(context)
    }

    /** App frames must wait: a background mode owns the matrix or a trigger light plays on top ([MatrixOverlay]). */
    val appBlocked: Boolean get() = background || MatrixOverlay.active
}
