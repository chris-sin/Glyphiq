package com.oxkrish.glyphiq

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.trigger.Triggers

/** The modes that run with the app closed: the live visualizer, an animation and the trigger lights' host. */
object BackgroundModes {
    /** Brings back whatever the user left on. Safe to call any time. */
    fun resumeAll(context: Context) {
        LiveVisualizer.resumeIfEnabled(context)
        GlyphShow.resumeIfEnabled(context)
        Triggers.sync(context)
    }
}

/**
 * Resumes the [BackgroundModes] after a reboot or an app update. (A special-use foreground
 * service may start from BOOT_COMPLETED; Android 15 only blocks microphone, camera, media and
 * data-sync types there.)
 */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> BackgroundModes.resumeAll(context)
        }
    }
}
