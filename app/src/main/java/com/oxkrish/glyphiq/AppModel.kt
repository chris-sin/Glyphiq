package com.oxkrish.glyphiq

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.oxkrish.glyphiq.ringtone.RingtoneComposer
import com.oxkrish.glyphiq.ui.GlyphController

/** What must live on when Android builds the screen again (a new language, font size or display): the matrix and a ringtone being made. */
class AppModel(app: Application) : AndroidViewModel(app) {
    val glyph = GlyphController(app)

    private val composerLazy = lazy { RingtoneComposer(app, glyph) }

    /** The ringtone editor's state (Sounds tab + editor); shares [glyph]'s connection to the matrix. */
    val composer: RingtoneComposer by composerLazy
    val composerIfMade: RingtoneComposer? get() = if (composerLazy.isInitialized()) composer else null

    override fun onCleared() {
        composerIfMade?.close()
        glyph.release()
    }
}
