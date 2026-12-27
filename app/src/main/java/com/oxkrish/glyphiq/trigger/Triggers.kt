package com.oxkrish.glyphiq.trigger

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.glyph.MatrixOverlay
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scene.OneShotScene

/*
 * Triggers: short lights on the Glyph Matrix when something happens (plugged in, battery low or
 * charged, a notification). They play on the app matrix on top of the live visualizer or an
 * animation ([MatrixOverlay]). Glyph Toys, ringtones and Nothing's own notification lights
 * outrank app content, so a trigger can't show over those.
 *
 * Something has to be running to notice events: the notification listener when the user granted
 * notification access (Android keeps it bound), otherwise [TriggerService], a small foreground
 * service, only while a battery or event light is on. [Triggers.sync] picks. [TriggerMonitor]
 * watches the battery and phone events there, and [TriggerPlayer] plays the lights.
 */

internal const val TAG = "Triggers"

/** Builds a light for the phone's matrix. */
typealias LightMaker = (MatrixSurface) -> OneShotScene

object Triggers {
    /** Whether the user gave Glyphiq notification access (needed for notification lights and Now playing). */
    fun hasNotificationAccess(context: Context): Boolean = context.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(context, GlyphNotificationListener::class.java))

    /**
     * Keeps exactly one host for the battery and event lights: none when they're all off, the
     * listener when it's connected, else [TriggerService].
     */
    fun sync(context: Context) {
        val s = TriggerSettings(context)
        val needService = s.needsHost && !GlyphNotificationListener.connected
        if (needService) TriggerService.start(context) else TriggerService.stop(context)
    }

    /** Icons are read at this size on every phone where their shape matters. */
    val FULL_SIZE = MatrixSurface(MatrixCanvas.DESIGN_SIZE)

    /** Whether two small icons look the same (apps make a new one for every update). */
    fun sameIcon(context: Context, a: Icon?, b: Icon?): Boolean = when {
        a == null || b == null -> a == b
        a.type == Icon.TYPE_RESOURCE && b.type == Icon.TYPE_RESOURCE -> a.resId == b.resId && a.resPackage == b.resPackage
        else -> iconPixels(context, a, FULL_SIZE).contentEquals(iconPixels(context, b, FULL_SIZE))
    }

    /** The notification's small icon as brightness 0..255 on the matrix (its shape, from the alpha). */
    fun iconPixels(context: Context, icon: Icon?, surface: MatrixSurface): IntArray? {
        val loaded = runCatching { icon?.loadDrawable(context) }.getOrNull() ?: return null
        // A moving icon (a download's arrow sliding in) may start with only a piece: take its fullest picture.
        if (loaded is AnimationDrawable && loaded.numberOfFrames > 1) {
            return (0 until loaded.numberOfFrames).mapNotNull { pixels(loaded.getFrame(it), surface) }.maxByOrNull { it.sum() }
        }
        return pixels(loaded, surface)
    }

    private fun pixels(drawable: Drawable, surface: MatrixSurface): IntArray? {
        val n = surface.size
        // Drawn 8 times as big and halved three times, so every LED gets its true share (drawn small, a round icon comes out lopsided).
        val inset = (n * 0.16).toInt() * 8
        var bmp = Bitmap.createBitmap(n * 8, n * 8, Bitmap.Config.ARGB_8888)
        drawable.setBounds(inset, inset, n * 8 - inset, n * 8 - inset)
        drawable.draw(Canvas(bmp))
        repeat(3) { bmp = Bitmap.createScaledBitmap(bmp, bmp.width / 2, bmp.height / 2, true).also { bmp.recycle() } }
        val out = IntArray(n * n)
        bmp.getPixels(out, 0, n, 0, 0, n, n)
        bmp.recycle()
        for (i in out.indices) out[i] = (out[i] ushr 24).takeIf { it >= 48 } ?: 0
        return out.takeIf { o -> o.count { it > 0 } >= 4 }
    }
}

/** Registers [receiver] for [actions], from the system only (not exported). */
internal fun Context.listenFor(receiver: BroadcastReceiver, vararg actions: String) {
    val filter = IntentFilter().apply { actions.forEach(::addAction) }
    ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
}

/** The screen is on (the phone is in use). */
internal fun Context.screenOn(): Boolean = getSystemService(PowerManager::class.java)?.isInteractive == true
