package com.oxkrish.glyphiq.toy

import com.glyphiq.core.device.DeviceProfile
import androidx.annotation.DrawableRes
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import com.oxkrish.glyphiq.R

/** How the Glyph Toys screen groups the toys. */
enum class ToySection(val title: String) {
    EVERYDAY("Battery and time"),
    CLOCK_FACES("Clock faces"),
    TIME_AND_DATE("Time and date"),
    MUSIC("Music"),
    GAMES("Games"),
    LUCK("Luck"),
}

/**
 * Glyphiq's Glyph Toys. Nothing's toy list shows every service with the toy action, so a toy is
 * shown or hidden there by turning its service on or off. The PackageManager keeps that state
 * itself (no prefs). A new toy also needs its [SceneToyService] subclass (see there).
 */
enum class GlyphiqToys(
    val sceneId: String,
    val service: Class<out SceneToyService>,
    @param:StringRes val title: Int,
    @param:StringRes val summary: Int,
    /** The toy's icon (exported by `exportToyIcons`): a round matrix showing the game. */
    @param:DrawableRes val icon: Int,
    /** How to play the on-screen preview. */
    val previewHint: String,
    val section: ToySection,
    /** The preview is steered by dragging sideways (tilt) rather than tapped (press). */
    val steer: Boolean = false,
    /** The drag steers up and down too (tilting the phone's top edge). */
    val steerBothWays: Boolean = false,
) {
    BATTERY(
        "battery", BatteryToyService::class.java, R.string.toy_battery_name, R.string.toy_battery_summary, R.drawable.toy_preview_battery,
        "Your battery now. Long press for the next look", ToySection.EVERYDAY, steer = true,
    ),
    CLOCK(
        "clock", ClockToyService::class.java, R.string.toy_clock_name, R.string.toy_clock_summary, R.drawable.toy_preview_clock,
        "The time now. Long press for the next look", ToySection.EVERYDAY,
    ),
    FACE_BOLD(
        "face-bold", BoldFaceToyService::class.java, R.string.toy_face_bold_name, R.string.toy_face_bold_summary,
        R.drawable.toy_preview_face_bold, "The time now", ToySection.CLOCK_FACES,
    ),
    FACE_SLIM(
        "face-slim", SlimFaceToyService::class.java, R.string.toy_face_slim_name, R.string.toy_face_slim_summary,
        R.drawable.toy_preview_face_slim, "The time now", ToySection.CLOCK_FACES,
    ),
    FACE_DIAL(
        "face-dial", DialFaceToyService::class.java, R.string.toy_face_dial_name, R.string.toy_face_dial_summary,
        R.drawable.toy_preview_face_dial, "The time now", ToySection.CLOCK_FACES,
    ),
    FACE_FLIP(
        "face-flip", FlipFaceToyService::class.java, R.string.toy_face_flip_name, R.string.toy_face_flip_summary,
        R.drawable.toy_preview_face_flip, "The time now", ToySection.CLOCK_FACES,
    ),
    FACE_SWEEP(
        "face-sweep", SweepFaceToyService::class.java, R.string.toy_face_sweep_name, R.string.toy_face_sweep_summary,
        R.drawable.toy_preview_face_sweep, "The time now", ToySection.CLOCK_FACES,
    ),
    FACE_DATE(
        "face-date", DateFaceToyService::class.java, R.string.toy_face_date_name, R.string.toy_face_date_summary,
        R.drawable.toy_preview_face_date, "The time and date now", ToySection.TIME_AND_DATE,
    ),
    FACE_BATTERY(
        "face-battery", BatteryFaceToyService::class.java, R.string.toy_face_battery_name, R.string.toy_face_battery_summary,
        R.drawable.toy_preview_face_battery, "The time and your battery now", ToySection.TIME_AND_DATE,
    ),
    FACE_CALENDAR(
        "face-calendar", CalendarFaceToyService::class.java, R.string.toy_face_calendar_name, R.string.toy_face_calendar_summary,
        R.drawable.toy_preview_face_calendar, "Today's date", ToySection.TIME_AND_DATE,
    ),
    FACE_ALARM(
        "face-alarm", AlarmFaceToyService::class.java, R.string.toy_face_alarm_name, R.string.toy_face_alarm_summary,
        R.drawable.toy_preview_face_alarm, "The time and your next alarm", ToySection.TIME_AND_DATE,
    ),
    FACE_GLANCE(
        "face-glance", GlanceFaceToyService::class.java, R.string.toy_face_glance_name, R.string.toy_face_glance_summary,
        R.drawable.toy_preview_face_glance, "The time, date and battery now", ToySection.TIME_AND_DATE,
    ),
    FOCUS(
        "focus", FocusToyService::class.java, R.string.toy_focus_name, R.string.toy_focus_summary, R.drawable.toy_preview_focus,
        "Tap to start or pause (on the phone: nod it), long press to reset", ToySection.EVERYDAY,
    ),
    NOW_PLAYING(
        "now-playing", NowPlayingToyService::class.java, R.string.toy_now_playing_name, R.string.toy_now_playing_summary,
        R.drawable.toy_preview_now_playing, "What's playing now. On the phone, long press plays or pauses", ToySection.MUSIC,
    ),
    DASH(
        "dash", DashToyService::class.java, R.string.toy_dash_name, R.string.toy_dash_summary, R.drawable.toy_preview_dash,
        "Tap to jump (on the phone: nod it), long press to restart", ToySection.GAMES,
    ),
    DODGE(
        "dodge", DodgeToyService::class.java, R.string.toy_dodge_name, R.string.toy_dodge_summary, R.drawable.toy_preview_dodge,
        "Drag left or right to steer, long press to restart", ToySection.GAMES, steer = true,
    ),
    SNAKE(
        "snake", SnakeToyService::class.java, R.string.toy_snake_name, R.string.toy_snake_summary, R.drawable.toy_preview_snake,
        "Drag to turn the snake, long press to restart", ToySection.GAMES, steer = true, steerBothWays = true,
    ),
    ZAP(
        "zap", ZapToyService::class.java, R.string.toy_zap_name, R.string.toy_zap_summary, R.drawable.toy_preview_zap,
        "Drag to aim at the bug, long press to restart", ToySection.GAMES, steer = true, steerBothWays = true,
    ),
    DICE(
        "dice", DiceToyService::class.java, R.string.toy_dice_name, R.string.toy_dice_summary, R.drawable.toy_preview_dice,
        "Tap to roll (on the phone: nod it), long press for one or two dice", ToySection.LUCK,
    ),
    COIN(
        "coin", CoinToyService::class.java, R.string.toy_coin_name, R.string.toy_coin_summary, R.drawable.toy_preview_coin,
        "Tap to flip (on the phone: nod it)", ToySection.LUCK,
    ),
    ;

    /** Shows on the always-on display (`aod_support` in the manifest): the battery, the clock and the faces. */
    val alwaysOn: Boolean get() = section == ToySection.CLOCK_FACES || section == ToySection.TIME_AND_DATE || this == BATTERY || this == CLOCK

    private fun component(context: Context) = ComponentName(context, service)

    fun isEnabled(context: Context): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context))) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> true // default = as in the manifest (enabled)
        }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            component(context),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    companion object {
        /**
         * The toys [profile] can show: all with a Glyph Button; without one (Phone (4a) Pro), toys
         * appear only on the always-on display, so only the always-on ones.
         */
        fun on(profile: DeviceProfile): List<GlyphiqToys> = entries.filter { profile.glyphButton || it.alwaysOn }
    }
}
