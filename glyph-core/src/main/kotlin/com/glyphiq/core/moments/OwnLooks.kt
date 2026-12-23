package com.glyphiq.core.moments

import com.glyphiq.core.events.PhoneEvent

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
}
