package com.glyphiq.core.scenes

import com.glyphiq.core.events.ProgressDemo
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scenes.faces.AlarmFace
import com.glyphiq.core.scenes.faces.BatteryFace
import com.glyphiq.core.scenes.faces.BoldFace
import com.glyphiq.core.scenes.faces.CalendarFace
import com.glyphiq.core.scenes.faces.DateFace
import com.glyphiq.core.scenes.faces.DialFace
import com.glyphiq.core.scenes.faces.FlipFace
import com.glyphiq.core.scenes.faces.GlanceFace
import com.glyphiq.core.scenes.faces.SlimFace
import com.glyphiq.core.scenes.faces.SweepFace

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
        "face-bold" to ::BoldFace,
        "face-slim" to ::SlimFace,
        "face-dial" to ::DialFace,
        "face-flip" to ::FlipFace,
        "face-sweep" to ::SweepFace,
        "face-date" to ::DateFace,
        "face-battery" to ::BatteryFace,
        "face-calendar" to ::CalendarFace,
        "face-alarm" to ::AlarmFace,
        "face-glance" to ::GlanceFace,
        "focus" to ::FocusTimerScene,
        "now-playing" to ::NowPlayingScene,
        "dice" to ::DiceScene,
        "coin" to ::CoinScene,
        "charging" to { ChargingScene() },
        "battery-alert" to { BatteryAlertScene() },
        "notify" to { MomentLooks.default(MomentKind.NOTIFICATION).let { MomentScene(it, it.defaults(), Moment(MomentKind.NOTIFICATION, "Alex", "Messages")) } },
        "call" to { MomentLooks.default(MomentKind.CALL).let { MomentScene(it, it.defaults(), Moment(MomentKind.CALL, "John", "Doe")) } },
        "progress-timer" to ProgressDemo::timer,
        "progress-download" to ProgressDemo::download,
        "progress-turn" to ProgressDemo::turn,
    )

    /** Scenes that are also Glyph Toys (each has a toy service in the app and an exported icon). */
    val toyIds: List<String> = listOf("dash", "dodge", "snake", "zap", "battery", "clock", "focus", "now-playing", "dice", "coin") +
        faceIds

    /** The always-on clock faces: clocks alone, then time and date with more. */
    val faceIds: List<String>
        get() = listOf(
            "face-bold", "face-slim", "face-dial", "face-flip", "face-sweep",
            "face-date", "face-battery", "face-calendar", "face-alarm", "face-glance",
        )

    val ids: List<String> get() = factories.keys.toList()

    fun create(id: String): GlyphScene = factories[id]?.invoke() ?: error("Unknown scene '$id'")

    fun createAll(): List<GlyphScene> = factories.values.map { it() }
}
