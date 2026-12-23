package com.oxkrish.glyphiq.toy

import androidx.annotation.DrawableRes
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.StringRes
import com.oxkrish.glyphiq.R

/** How the Glyph Toys screen groups the toys. */
enum class ToySection(val title: String) {
    EVERYDAY("Battery and time"),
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
}
