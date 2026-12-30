package com.oxkrish.glyphiq

import android.app.Application
import com.oxkrish.glyphiq.design.MyPicture
import com.oxkrish.glyphiq.glyph.PhoneLights
import com.oxkrish.glyphiq.ui.theme.AndroidTextRasterizer
import com.glyphiq.core.render.TextRasterizers

/** Process-wide setup that every entry point (app, services, toys) needs before drawing. */
class GlyphiqApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Text effects draw their letters in Android's fonts.
        TextRasterizers.platform = AndroidTextRasterizer
        MyPicture.load(this)
        PhoneLights.watch(this)
    }
}
