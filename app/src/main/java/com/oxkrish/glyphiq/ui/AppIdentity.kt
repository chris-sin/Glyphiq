package com.oxkrish.glyphiq.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.core.content.edit
import com.oxkrish.glyphiq.R

/**
 * The app's icon on the home screen, chosen in Settings (the name is always Glyphiq). Each is an `<activity-alias>`
 * in AndroidManifest.xml (exactly one enabled) pointing at MainActivity; icons come from
 * scripts/make-launcher-icon.py.
 *
 * Switching works by enabling one alias and disabling the others. This is the common approach
 * (there is no official icon API), with known quirks that the UI explains to the user:
 * - Disabling the alias that launched the app can make Android stop the app, even with
 *   DONT_KILL_APP. So the switch runs either on "Restart now" (we relaunch through the new alias)
 *   or when the user leaves the app ("Later"), never silently mid-use.
 * - Launchers can take a few seconds to show the new icon; home-screen shortcuts to the old one
 *   may be removed.
 * MainActivity itself is never toggled, so notifications and in-app intents keep working.
 */
enum class AppIdentity(
    val alias: String,
    /** The icon's name in Settings. */
    val title: String,
    @DrawableRes val foreground: Int,
    @DrawableRes val background: Int,
    val summary: String,
) {
    GLYPHIQ(".LauncherGlyphiq", "Equaliser", R.drawable.ic_launcher_foreground, R.drawable.ic_launcher_background, "Sound bars, the default"),
    PULSE(".LauncherPulse", "Rings", R.drawable.ic_launcher_pulse_foreground, R.drawable.ic_launcher_pulse_background, "A ripple of rings"),
    GALAXY(".LauncherGalaxy", "Galaxy", R.drawable.ic_launcher_galaxy_foreground, R.drawable.ic_launcher_galaxy_background, "Three spiral arms"),
    LIGHT(".LauncherLight", "Light", R.drawable.ic_launcher_light_foreground, R.drawable.ic_launcher_light_background, "Sound bars on white"),
    ;

    fun component(context: Context) = ComponentName(context.packageName, context.packageName + alias)

    companion object {
        private const val TAG = "AppIdentity"
        private const val PREFS = "app_identity"
        private const val PENDING = "pending"

        /** The identity the launcher shows now (read from the package manager: it is the truth). */
        fun current(context: Context): AppIdentity {
            val pm = context.packageManager
            return entries.firstOrNull { id ->
                when (pm.getComponentEnabledSetting(id.component(context))) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> id == GLYPHIQ // enabled in the manifest
                    else -> false
                }
            } ?: GLYPHIQ
        }

        /** Chosen but not applied yet ("Later"); applied when the user leaves the app. */
        fun pending(context: Context): AppIdentity? =
            prefs(context).getString(PENDING, null)?.let { name -> entries.firstOrNull { it.name == name } }
                ?.takeIf { it != current(context) }

        fun setPending(context: Context, identity: AppIdentity?) =
            prefs(context).edit { if (identity == null) remove(PENDING) else putString(PENDING, identity.name) }

        /** Switches the launcher entry. May stop the app's process (see the class comment). */
        fun apply(context: Context, identity: AppIdentity) {
            setPending(context, null)
            val pm = context.packageManager
            // Enable the new entry first, so there is never a moment without a launcher entry.
            pm.setComponentEnabledSetting(
                identity.component(context), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
            )
            for (other in entries) {
                if (other == identity) continue
                pm.setComponentEnabledSetting(
                    other.component(context), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
                )
            }
            Log.i(TAG, "Launcher identity is now ${identity.name}")
        }

        /** Applies a "Later" choice. Called when the app goes to the background. */
        fun applyPending(context: Context) {
            pending(context)?.let { apply(context, it) }
        }

        /** "Restart now": switch, then reopen the app through the new entry. */
        fun applyAndRestart(activity: Activity, identity: AppIdentity) {
            val relaunch = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(identity.component(activity))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            apply(activity, identity)
            activity.startActivity(relaunch)
            activity.finish()
        }

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}
