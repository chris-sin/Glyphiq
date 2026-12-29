package com.oxkrish.glyphiq.glyph

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import com.oxkrish.glyphiq.trigger.listenFor

/**
 * The phone's own lights that can't show while our app matrix is open. Our lasting lights (the
 * visualizer, animations, progress) let the matrix go while one is [showing]; short ones don't.
 */
object PhoneLights {
    /** Nothing's Glyph Timer runs. Known only with notification access. */
    @Volatile
    var timer = false
        set(on) {
            if (field != on) Log.i(GLYPH_TAG, "Nothing's timer " + if (on) "runs: lasting lights wait" else "is over")
            field = on
        }

    @Volatile
    private var flipUntil = 0L

    val showing: Boolean get() = timer || SystemClock.uptimeMillis() < flipUntil

    /** Flip to Glyph silences the ringer about 50 ms after the phone lies face down (Phone (3), 2026-12-29), then shows its symbol. */
    private val ringer = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (isInitialStickyBroadcast) return // how it already was
            if (intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL) == AudioManager.RINGER_MODE_NORMAL) return
            Log.i(GLYPH_TAG, "Ringer silenced: lasting lights wait for Flip to Glyph")
            flipUntil = SystemClock.uptimeMillis() + FLIP_MS
        }
    }

    /** Once per process. */
    fun watch(app: Context) = app.listenFor(ringer, AudioManager.RINGER_MODE_CHANGED_ACTION)

    /** Its symbol starts 20 ms after we let go and plays for 1.5 s (light 108 in the log, Phone (3), 2026-12-30). */
    private const val FLIP_MS = 2_000L
}
