package com.oxkrish.glyphiq.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StyleRes
import androidx.core.content.edit
import com.oxkrish.glyphiq.MainActivity
import com.oxkrish.glyphiq.R

/**
 * The app's icon on the home screen, chosen in Settings (the name is always Glyphiq). Each is an `<activity-alias>`
 * in AndroidManifest.xml (exactly one enabled) pointing at MainActivity; icons come from
 * scripts/make-launcher-icon.py.
 *
 * Switching works by enabling one alias and disabling the others. This is the common approach
 * (there is no official icon API), with known quirks that the UI explains to the user:
 * - Disabling the alias that launched the app can make Android stop the app, even with
 *   DONT_KILL_APP. So the switch runs either on "Restart now" (we relaunch MainActivity)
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
    /** The splash screen, and the one with "Pure black" on. */
    @StyleRes val splash: Int,
    @StyleRes val splashBlack: Int,
    val summary: String,
) {
    // The designs in dark, then the same in light (Settings shows them as two rows). Names and aliases never change: they
    // are saved, and removing the alias someone uses would take the app off their home screen. Hence GALAXY, PULSE
    // and LIGHT, which were other icons in 1.0.
    GLYPHIQ(".LauncherGlyphiq", "Cube", R.drawable.ic_launcher_foreground, R.drawable.ic_launcher_background, R.style.Splash_Glyphiq, R.style.Splash_Glyphiq_Black, "A cube's face, the default"),
    GALAXY(".LauncherGalaxy", "Flare", R.drawable.ic_launcher_flare_foreground, R.drawable.ic_launcher_flare_background, R.style.Splash_Galaxy, R.style.Splash_Galaxy_Black, "Light shooting out of the red"),
    PULSE(".LauncherPulse", "Quad", R.drawable.ic_launcher_quad_foreground, R.drawable.ic_launcher_quad_background, R.style.Splash_Pulse, R.style.Splash_Pulse_Black, "Four big blocks around red"),
    SOUNDWAVE(".LauncherSoundwave", "Soundwave", R.drawable.ic_launcher_soundwave_foreground, R.drawable.ic_launcher_soundwave_background, R.style.Splash_Soundwave, R.style.Splash_Soundwave_Black, "Sound bars"),
    BEAT(".LauncherBeat", "Beat", R.drawable.ic_launcher_beat_foreground, R.drawable.ic_launcher_beat_background, R.style.Splash_Beat, R.style.Splash_Beat_Black, "One heartbeat"),
    LIGHT(".LauncherLight", "Cube", R.drawable.ic_launcher_light_foreground, R.drawable.ic_launcher_light_background, R.style.Splash_Light, R.style.Splash_Light_Black, "A cube's face, on white"),
    FLARE_LIGHT(".LauncherFlareLight", "Flare", R.drawable.ic_launcher_flare_light_foreground, R.drawable.ic_launcher_flare_light_background, R.style.Splash_FlareLight, R.style.Splash_FlareLight_Black, "Light shooting out of the red, on white"),
    QUAD_LIGHT(".LauncherQuadLight", "Quad", R.drawable.ic_launcher_quad_light_foreground, R.drawable.ic_launcher_quad_light_background, R.style.Splash_QuadLight, R.style.Splash_QuadLight_Black, "Four big blocks around red, on white"),
    SOUNDWAVE_LIGHT(".LauncherSoundwaveLight", "Soundwave", R.drawable.ic_launcher_soundwave_light_foreground, R.drawable.ic_launcher_soundwave_light_background, R.style.Splash_SoundwaveLight, R.style.Splash_SoundwaveLight_Black, "Sound bars, on white"),
    BEAT_LIGHT(".LauncherBeatLight", "Beat", R.drawable.ic_launcher_beat_light_foreground, R.drawable.ic_launcher_beat_light_background, R.style.Splash_BeatLight, R.style.Splash_BeatLight_Black, "One heartbeat, on white"),
    ;

    fun component(context: Context) = ComponentName(context.packageName, context.packageName + alias)

    companion object {
        private const val TAG = "AppIdentity"
        private const val PREFS = "app_identity"
        private const val PENDING = "pending"

        /** Designs per row in Settings: dark above, light below. */
        const val DESIGNS = 5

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

        /**
         * "Restart now": switch, then reopen the app in a task of its own. About a second after a switch Android
         * closes the task that was opened through the old icon, and from the background the app can't reopen itself.
         */
        fun applyAndRestart(activity: Activity, identity: AppIdentity) {
            apply(activity, identity)
            // Closed first: otherwise Android hands the new start to this screen instead of opening one.
            activity.finishAndRemoveTask()
            activity.startActivity(
                Intent(activity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
            )
        }

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}
