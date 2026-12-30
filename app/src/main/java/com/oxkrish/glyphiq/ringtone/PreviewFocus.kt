package com.oxkrish.glyphiq.ringtone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat

/** For the user, when [PreviewFocus.take] is refused. */
internal const val BUSY_AUDIO = "Another app needs the sound right now, a call for example. Try again later."

/**
 * The phone's sound while a preview plays: other apps pause and go on after it, and the preview stops
 * when another app starts to play or the headphones are pulled out. Main thread only.
 */
internal class PreviewFocus(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private var onLost: () -> Unit = {}
    private var held = false

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        // A short sound over it (a notification) only makes it quieter, which Android does itself.
        .setOnAudioFocusChangeListener { change -> if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLost() }
        .build()

    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onLost()
    }

    /** Takes the sound; false if Android refuses it (during a call). [onLost] must stop the preview. */
    fun take(onLost: () -> Unit): Boolean {
        this.onLost = onLost
        if (held) return true
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        held = true
        ContextCompat.registerReceiver(app, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        return true
    }

    fun letGo() {
        if (!held) return
        held = false
        app.unregisterReceiver(unplugged)
        audio.abandonAudioFocusRequest(request)
    }
}
