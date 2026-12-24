package com.glyphiq.core.moments

import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup.LOOK

/**
 * Each phone event's own looks: moment looks made for that one light, listed first on its page,
 * above the looks every light shares and the library. Ids are saved and unique across all looks:
 * never rename one.
 */
object OwnLooks {
    fun of(e: PhoneEvent): List<MomentLook> = when (e) {
        PhoneEvent.UNLOCK -> ScreenLooks.unlock
        PhoneEvent.LOCK -> ScreenLooks.lock
        PhoneEvent.ALARM -> ScreenLooks.alarm
        PhoneEvent.TORCH -> DeviceLooks.torch
        PhoneEvent.SHAKE -> DeviceLooks.shake
        PhoneEvent.IN_CALL -> CallLooks.all
        else -> emptyList()
    }

    private val all: List<MomentLook> by lazy { PhoneEvent.entries.flatMap(::of) }

    fun byId(id: String): MomentLook? = all.firstOrNull { it.id == id }

    /** A light's own look: the drawing is the whole light (no centrepiece), one pass [passMs] long. */
    internal fun own(
        id: String, title: String, description: String, section: MomentSection, passMs: Long,
        vararg params: EffectParam,
        small: SmallDraw? = null,
        draw: (MatrixCanvas, Long, MomentFrame) -> Unit,
    ): MomentLook = MomentLooks.look(id, title, description, section, *params, centre = false, small = small, pass = { passMs }, draw = draw)
}

/** Settings several drawn looks have, defined once so each means the same everywhere. */
internal object LookParams {
    val RAYS = EffectParam("rays", "Rays", 6f, 12f, 8f, 1f)
    val BLADES = EffectParam("blades", "Blades", 5f, 8f, 6f, 1f)
    val RING = EffectParam.toggle("ring", "Ring", true, LOOK)
    val STARS = EffectParam.toggle("stars", "Stars", true, LOOK)
    val ZZZ = EffectParam.toggle("zzz", "Z's", true, LOOK)
    val SOUND_WAVES = EffectParam.toggle("waves", "Sound waves", true, LOOK)
    val KEYHOLE = EffectParam.toggle("keyhole", "Keyhole", true, LOOK)
    val GLASS = EffectParam.toggle("glass", "Glass outline", true, LOOK)
}
