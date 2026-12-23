package com.oxkrish.glyphiq.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.oxkrish.glyphiq.trigger.GlyphNotificationListener

// Every permission and special access goes through here, so each is asked for, explained and
// recovered from the same way (see "Permissions" in the project notes):
// 1. Always ask Android first. Whether its dialog will show can't be known before asking: the
//    "rationale" answer is false both when Android has stopped asking and for a never-asked or a
//    lapsed one-time grant, so guessing from it sends users to settings for nothing.
// 2. Only when Android answers at once without a dialog (it has stopped asking) open the settings
//    page that holds the switch, with a toast in Android's own words saying what to turn on.
// 3. Screens re-read the state on resume and say plainly what is still missing.

/** Android's own dialog takes longer than this to answer; a refusal sooner means none was shown. */
private const val NO_DIALOG_MS = 600L

fun Context.hasPermission(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Notifications can show: the permission is granted and the app's notifications aren't turned off. */
fun Context.notificationsAllowed() = NotificationManagerCompat.from(this).areNotificationsEnabled()

/**
 * A hint shown over a settings page we opened. Android shows a toast in at most two lines and cuts
 * the rest to "…", so keep [text] under about 70 characters, in the page's own words.
 */
fun Context.settingsHint(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

private fun Context.open(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

/** App info, where Permissions › <group> holds a runtime permission's switch. */
fun Context.openAppDetails(hint: String) {
    if (open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))) settingsHint(hint)
}

/** The app's notification settings (the switch for all its notifications). */
fun Context.openNotificationSettings() {
    val direct = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    if (open(direct)) settingsHint(NOTIFICATIONS_HINT) else openAppDetails("Tap Notifications › turn on All Glyphiq notifications")
}

/**
 * Notification access (a special access, not a permission: no dialog exists). Opens Glyphiq's own
 * switch where the phone supports it, else the list of apps.
 */
fun Context.openNotificationAccess() {
    val ours = ComponentName(this, GlyphNotificationListener::class.java).flattenToString()
    val direct = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ours)
    when {
        open(direct) -> settingsHint("Turn on Allow notification access")
        open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) -> settingsHint("Tap Glyphiq, then turn on Allow notification access")
        else -> settingsHint("Open Settings › Notifications › Device & app notifications › Glyphiq")
    }
}

private const val NOTIFICATIONS_HINT = "Turn on All Glyphiq notifications"

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * Asks for [permission] (and the [also] permissions in the same dialog, which don't decide the
 * outcome) and returns the function that asks. [onGranted] runs once [permission] is granted, at
 * once if it already is. When Android has stopped asking, [onBlocked] opens the page with the
 * switch (app info with [hint] by default).
 */
@Composable
fun rememberPermissionRequest(
    permission: String,
    hint: String,
    also: List<String> = emptyList(),
    onBlocked: (Context.() -> Unit)? = null,
    onGranted: () -> Unit = {},
): () -> Unit {
    val context = LocalContext.current
    val granted by rememberUpdatedState(onGranted)
    val blocked by rememberUpdatedState(onBlocked)
    var askedAt by remember { mutableLongStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.hasPermission(permission)) {
            granted()
            return@rememberLauncherForActivityResult
        }
        val noDialog = SystemClock.elapsedRealtime() - askedAt < NO_DIALOG_MS
        if (noDialog && context.activity()?.shouldShowRequestPermissionRationale(permission) == false) {
            blocked?.invoke(context) ?: context.openAppDetails(hint)
        }
    }
    return remember(permission, also) {
        {
            val missing = (listOf(permission) + also).filterNot(context::hasPermission)
            if (missing.isEmpty()) {
                granted()
            } else {
                askedAt = SystemClock.elapsedRealtime()
                launcher.launch(missing.toTypedArray())
            }
        }
    }
}

/**
 * Asks for notifications: the runtime permission, and when that's granted but the app's
 * notifications are turned off in Android's settings, that settings page (no dialog can turn them on).
 */
@Composable
fun rememberNotificationsRequest(onAllowed: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val ask = rememberPermissionRequest(
        Manifest.permission.POST_NOTIFICATIONS,
        hint = NOTIFICATIONS_HINT,
        onBlocked = { openNotificationSettings() },
        onGranted = { if (context.notificationsAllowed()) onAllowed() else context.openNotificationSettings() },
    )
    return ask
}

/**
 * Android's one-tap "Allow / Deny" dialog for running unrestricted (battery optimisation off);
 * falls back to the settings list.
 */
@SuppressLint("BatteryLife") // the user taps "Run unrestricted"; Google Play restricts this dialog to apps that need it
fun Context.requestUnrestricted() {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
    try {
        startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}
