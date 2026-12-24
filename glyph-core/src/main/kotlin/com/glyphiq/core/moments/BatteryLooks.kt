package com.glyphiq.core.moments

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.Transition
import com.glyphiq.core.render.Transitions
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.ParamGroup
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scenes.BatteryAlertScene
import com.glyphiq.core.scenes.ChargingScene

/** The battery lights, each with its own looks on top of the light effects library. Ids are saved: never rename. */
enum class BatteryLight(val id: String, val title: String, val section: MomentSection) {
    CHARGING("charging", "Plugging in", MomentSection.CHARGING),
    LOW("low", "Low battery", MomentSection.LOW),
    CHARGED("charged", "Charged", MomentSection.CHARGED);

    /** Its own looks, the first being the default. */
    val own: List<Tunable> get() = when (this) {
        CHARGING -> BatteryLooks.charging + BatteryMoments.charging
        LOW -> listOf(BatteryLooks.low) + BatteryMoments.low
        CHARGED -> listOf(BatteryLooks.charged) + BatteryMoments.charged
    }
}

/**
 * One of a battery light's own looks drawn by a scene of its own (the charging looks and the
 * cells): draws the battery level it's given, with its [own] settings and the shared ones
 * ([BatteryLooks.SHARED]: Show the level, Brightness, Contrast, Speed).
 */
class BatteryLook(
    override val id: String,
    override val title: String,
    override val description: String,
    light: BatteryLight,
    own: List<EffectParam> = emptyList(),
    /** Its In and out (a fade by default, timed as the look always faded). */
    ends: List<EffectParam> = BatteryLooks.ENDS,
    private val make: (Int, EffectValues) -> OneShotScene,
) : Tunable {
    override val params: List<EffectParam> = own + BatteryLooks.SHARED + ends
    override val defaultText: String? = null
    override val section = light.section.label

    fun scene(level: Int, values: EffectValues): OneShotScene = make(level, values)
}

object BatteryLooks {
    /** Shown on every battery look: the number, then Brightness and Speed as on the moment looks. */
    val NUMBER = EffectParam.toggle("number", "Show the level", true, ParamGroup.LOOK)
    internal val SHARED = listOf(NUMBER, MomentLook.BRIGHTNESS, BaseSettings.contrast(BaseSettings.AS_DRAWN), MomentLook.SPEED)

    /** In and out of the full animations, and of the looks that pick up from Nothing's light (quicker). */
    internal val ENDS = Transitions.params(Transition.FADE, 0.2f, Transition.FADE, 0.6f)
    internal val HANDOFF_ENDS = Transitions.params(Transition.FADE, 0.15f, Transition.FADE, 0.5f)

    private val BUBBLES = EffectParam.toggle("bubbles", "Bubbles", true, ParamGroup.LOOK)

    private val chargingNotes = listOf(
        "Picks up where Nothing's charging light ends: its liquid comes alive, bubbles rise, then it drains away",
        "Picks up where Nothing's charging light ends: the liquid gathers into a ring lit to your level",
        "Liquid fills to your level as the number counts up",
        "A lightning bolt draws itself, then a ring sweeps to your level",
        "Sparks spiral into the middle and burst into a ring at your level",
        "A comet laps the edge, then runs on to your level",
    )

    private val chargingSettings = listOf(
        listOf(BUBBLES, EffectParam.toggle("drain", "Drain away at the end", true, ParamGroup.LOOK)),
        listOf(EffectParam.toggle("lap", "Light runs round the ring", true, ParamGroup.LOOK)),
        listOf(BUBBLES, EffectParam.toggle("edge", "Edge ring", true, ParamGroup.LOOK)),
        listOf(EffectParam.choice("size", "Bolt", listOf("Small", "Large"), 1)),
        listOf(EffectParam("sparks", "Sparks", 6f, 24f, 14f, 1f)),
        listOf(EffectParam("laps", "Laps", 1f, 3f, 1f, 1f)),
    )

    /** The charging looks, in [ChargingScene.styles] order (the hand-off ones first). */
    val charging: List<BatteryLook> = ChargingScene.styles.mapIndexed { i, name ->
        val ends = if (i < ChargingScene.HANDOFF) HANDOFF_ENDS else ENDS
        BatteryLook(name.lowercase(), name, chargingNotes[i], BatteryLight.CHARGING, chargingSettings[i], ends) { level, v -> ChargingScene(level, i, v) }
    }
    val low = BatteryLook(
        "low-cell", "Draining cell", "The cell draws itself, drains to your level, then beats like a heart", BatteryLight.LOW,
        listOf(EffectParam.toggle("beat", "Heartbeat", true, ParamGroup.LOOK), EffectParam.toggle("word", "Say LOW (not the level)", true, ParamGroup.LOOK)),
    ) { level, v -> BatteryAlertScene(level, low = true, v) }
    val charged = BatteryLook(
        "charged-cell", "Full cell", "The cell fills, a shine runs along it and sparks twinkle round it", BatteryLight.CHARGED,
        listOf(EffectParam.toggle("shine", "Shine", true, ParamGroup.LOOK), EffectParam.toggle("sparks", "Sparks", true, ParamGroup.LOOK)),
    ) { level, v -> BatteryAlertScene(level, low = false, v) }

    /** [light]'s own look or a library effect, by its saved id. */
    fun byId(light: BatteryLight, id: String): Tunable? = light.own.firstOrNull { it.id == id } ?: EffectLooks.byId(id)

    /** The light for [look] at [level] %: a moment look (own or library) plays as a short light, text effects showing the level. Laid out for [surface]. */
    fun scene(look: Tunable, values: EffectValues, level: Int, surface: MatrixSurface = MatrixSurface(MatrixCanvas.DESIGN_SIZE)): OneShotScene = when (look) {
        is BatteryLook -> look.scene(level, values)
        is MomentLook -> MomentScene(look, values, Moment(MomentKind.NOTIFICATION, "$level%", level = level), surface)
        else -> error("${look.id} is not a battery look")
    }
}
