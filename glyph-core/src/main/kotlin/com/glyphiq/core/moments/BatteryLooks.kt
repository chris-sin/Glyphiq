package com.glyphiq.core.moments

import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scenes.BatteryAlertScene
import com.glyphiq.core.scenes.ChargingScene

/** The battery lights, each with its own looks on top of the light effects library. Ids are saved: never rename. */
enum class BatteryLight(val id: String, val title: String) {
    CHARGING("charging", "Plugging in"),
    LOW("low", "Low battery"),
    CHARGED("charged", "Charged");

    /** Its own looks, the first being the default. */
    val own: List<BatteryLook> get() = when (this) {
        CHARGING -> BatteryLooks.charging
        LOW -> listOf(BatteryLooks.low)
        CHARGED -> listOf(BatteryLooks.charged)
    }
}

/** One of a battery light's own looks: draws the battery level it's given. */
class BatteryLook(
    override val id: String,
    override val title: String,
    override val description: String,
    private val make: (Int) -> OneShotScene,
) : Tunable {
    override val params: List<EffectParam> = emptyList()
    override val defaultText: String? = null
    override val section = "Battery"

    fun scene(level: Int): OneShotScene = make(level)
}

object BatteryLooks {
    private val chargingNotes = listOf(
        "Picks up where Nothing's charging light ends: its liquid comes alive, bubbles rise, then it drains away",
        "Picks up where Nothing's charging light ends: the liquid gathers into a ring lit to your level",
        "Liquid fills to your level as the number counts up",
        "A lightning bolt draws itself, then a ring sweeps to your level",
        "Sparks spiral into the middle and burst into a ring at your level",
        "A comet laps the edge, then runs on to your level",
    )

    /** The charging looks, in [ChargingScene.styles] order (the hand-off ones first). */
    val charging: List<BatteryLook> = ChargingScene.styles.mapIndexed { i, name ->
        BatteryLook(name.lowercase(), name, chargingNotes[i]) { level -> ChargingScene(level, i) }
    }
    val low = BatteryLook("low-cell", "Draining cell", "The cell draws itself, drains to your level, then beats like a heart") {
        BatteryAlertScene(it, low = true)
    }
    val charged = BatteryLook("charged-cell", "Full cell", "The cell fills, a shine runs along it and sparks twinkle round it") {
        BatteryAlertScene(it, low = false)
    }

    /** [light]'s own look or a library effect, by its saved id. */
    fun byId(light: BatteryLight, id: String): Tunable? = light.own.firstOrNull { it.id == id } ?: EffectLooks.byId(id)

    /** The light for [look] at [level] %: a library effect plays as a short light, text effects showing the level. */
    fun scene(look: Tunable, values: EffectValues, level: Int): OneShotScene = when (look) {
        is BatteryLook -> look.scene(level)
        is MomentLook -> MomentScene(look, values, Moment(MomentKind.NOTIFICATION, "$level%"))
        else -> error("${look.id} is not a battery look")
    }
}
