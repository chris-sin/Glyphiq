package com.oxkrish.glyphiq.trigger

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.oxkrish.glyphiq.MainActivity
import com.oxkrish.glyphiq.glyph.ForegroundChannel
import com.oxkrish.glyphiq.glyph.enterForeground
import com.oxkrish.glyphiq.glyph.foregroundNotification

/**
 * Keeps the battery and event lights listening when there's no notification access to do it (Android
 * keeps a notification listener running by itself; anything else needs a foreground service).
 * It only registers broadcasts: no polling, no wake lock.
 */
class TriggerService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = foregroundNotification(CHANNEL, MainActivity.DESTINATION_BATTERY_LIGHTS)
            .setContentTitle("Glyph lights listening")
            .setContentText("Giving notification access to Glyphiq removes this notification")
            .build()
        // Foreground first, even when stopping: see enterForeground.
        if (!enterForeground(NOTIFICATION_ID, notification, TAG) || !TriggerSettings(this).needsHost || GlyphNotificationListener.connected) {
            stopSelf()
            return START_NOT_STICKY
        }
        TriggerMonitor.attach(this, HOST)
        return START_STICKY
    }

    override fun onDestroy() {
        TriggerMonitor.detach(HOST)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val HOST = "service"
        private val CHANNEL = ForegroundChannel(
            "battery_lights", "Battery lights", "Shown while Glyphiq watches the battery for its charging and battery lights",
            NotificationManager.IMPORTANCE_MIN,
        )
        private const val NOTIFICATION_ID = 9

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, TriggerService::class.java)) }
                .onFailure { Log.w(TAG, "Could not start the battery lights", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TriggerService::class.java))
        }
    }
}
