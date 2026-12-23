package com.glyphiq.core.scenes

import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.scene.GlyphScene

/** All scenes, created fresh because scenes hold state. Register new scenes here. */
object Scenes {
    private val factories: Map<String, () -> GlyphScene> = linkedMapOf(
        "pulse" to ::PulseScene,
        "counter" to ::CounterScene,
        "marquee" to { MarqueeScene() },
        "levels" to ::LevelsScene,
        "dash" to { DashScene() },
        "dash-demo" to { DashScene(autoplay = true) },
        "dodge" to ::DodgeScene,
        "snake" to ::SnakeScene,
        "zap" to ::ZapScene,
        "battery" to ::BatteryScene,
        "clock" to ::ClockScene,
        "focus" to ::FocusTimerScene,
        "now-playing" to ::NowPlayingScene,
        "dice" to ::DiceScene,
        "coin" to ::CoinScene,
        "charging" to { ChargingScene() },
        "battery-alert" to { BatteryAlertScene() },
        "notify" to { MomentLooks.default(MomentKind.NOTIFICATION).let { MomentScene(it, it.defaults(), Moment(MomentKind.NOTIFICATION, "Alex", "Messages")) } },
        "call" to { MomentLooks.default(MomentKind.CALL).let { MomentScene(it, it.defaults(), Moment(MomentKind.CALL, "John", "Doe")) } },
    )

    /** Scenes that are also Glyph Toys (each has a toy service in the app and an exported icon). */
    val toyIds: List<String> = listOf("dash", "dodge", "snake", "zap", "battery", "clock", "focus", "now-playing", "dice", "coin")

    val ids: List<String> get() = factories.keys.toList()

    fun create(id: String): GlyphScene = factories[id]?.invoke() ?: error("Unknown scene '$id'")

    fun createAll(): List<GlyphScene> = factories.values.map { it() }
}
