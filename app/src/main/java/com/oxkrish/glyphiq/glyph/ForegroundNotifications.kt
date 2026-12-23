package com.oxkrish.glyphiq.glyph

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.MainActivity
import com.oxkrish.glyphiq.R

/** A notification channel for one of the app's foreground services, created on first use. */
class ForegroundChannel(val id: String, val name: String, val description: String, val importance: Int = NotificationManager.IMPORTANCE_LOW)

/**
 * The shared base of every foreground notification: the channel, a tap that opens [destination]
 * (a `MainActivity.DESTINATION_*`), and a Stop action when [stop] is given.
 */
fun Service.foregroundNotification(channel: ForegroundChannel, destination: String, stop: Intent? = null): Notification.Builder {
    val nm = getSystemService(NotificationManager::class.java)
    if (nm.getNotificationChannel(channel.id) == null) {
        nm.createNotificationChannel(
            NotificationChannel(channel.id, channel.name, channel.importance).apply {
                description = channel.description
                setShowBadge(false)
            },
        )
    }
    // Request codes per destination: two services sharing one would overwrite each other's intent.
    val open = PendingIntent.getActivity(
        this, destination.hashCode(),
        Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_DESTINATION, destination)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return Notification.Builder(this, channel.id)
        .setSmallIcon(R.drawable.ic_stat_live)
        .setContentIntent(open)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .apply {
            if (stop != null) {
                val pending = PendingIntent.getService(this@foregroundNotification, destination.hashCode() + 1, stop, PendingIntent.FLAG_IMMUTABLE)
                addAction(Notification.Action.Builder(null, "Stop", pending).build())
            }
        }
}

/**
 * Enters the foreground (special use). Call it first in every `onStartCommand`, even when the
 * service is about to stop: after `startForegroundService` Android kills the app if the service
 * stops without having called `startForeground`. False when Android refused.
 */
fun Service.enterForeground(id: Int, notification: Notification, tag: String): Boolean = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
        startForeground(id, notification)
    }
    true
} catch (e: Exception) {
    Log.w(tag, "startForeground refused", e)
    false
}

/**
 * Starts [service] in the foreground; false (logged as "Could not start [what]") when Android
 * refuses, e.g. ForegroundServiceStartNotAllowedException from the background.
 */
fun Context.startForegroundMode(service: Class<out Service>, tag: String, what: String): Boolean = try {
    ContextCompat.startForegroundService(this, Intent(this, service))
    true
} catch (e: Exception) {
    Log.w(tag, "Could not start $what", e)
    false
}

/** Shown when Android refuses to start a background mode. */
const val BACKGROUND_START_REFUSED = "Android didn't allow starting in the background. Open Glyphiq to resume."
