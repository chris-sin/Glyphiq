package com.glyphiq.core.events

import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.OwnLooks

/**
 * Something the phone does that can light the matrix. A [held] event's light lasts while the event
 * does (the torch is on, a call is under way) and plays like a ringing call; the others play once,
 * like a notification. Each shows a moment look with its own [emblem] as the Auto centrepiece,
 * except [VOLUME] and [PROGRESS], level gauges ([VolumeScene], in one of the [VolumeLooks] or [ProgressLooks]). [id]s are saved keys: never rename them.
 */
enum class PhoneEvent(
    val id: String,
    val title: String,
    val summary: String,
    val word: String,
    val emblem: Centre,
    val held: Boolean,
    /** Its moment look before the user picks one (null for a gauge). */
    val defaultLook: MomentLook?,
) {
    UNLOCK("unlock", "Unlock", "Once, when you unlock the phone", "Hello", Centre.UNLOCK, held = false, MomentLooks.iris),
    LOCK("lock", "Lock", "Once, when the screen goes off", "Bye", Centre.LOCK, held = false, MomentLooks.iris),
    SHAKE("shake", "Shake", "Once, when you shake the phone (screen on)", "Shake", Centre.SHAKE, held = false, MomentLooks.ripple),
    VOLUME("volume", "Volume", "The media volume while you press its buttons", "Volume", Centre.SPEAKER, held = true, null),
    TORCH("torch", "Torch", "While the torch is on", "Torch", Centre.TORCH, held = true, MomentLooks.glow),
    ALARM("alarm", "Alarm and timer", "While an alarm or a timer rings", "Wake", Centre.ALARM, held = true, MomentLooks.breathe),
    IN_CALL("in_call", "In a call", "While you're on a call", "Call", Centre.RECEIVER, held = true, MomentLooks.breathe),
    PROGRESS("progress", "Progress indicators", "While something counts down or fills up", "Progress", Centre.ICON, held = true, null);

    /** Its own looks, listed first on its page ([OwnLooks]); empty for the gauges, which have [VolumeLooks] and [ProgressLooks]. */
    val own: List<MomentLook> get() = OwnLooks.of(this)

    /** What its moment look shows: the event's word and symbol. */
    fun moment(): Moment = Moment(if (held) MomentKind.CALL else MomentKind.NOTIFICATION, word, emblem = emblem, secondIsName = false)

    companion object {
        fun byId(id: String): PhoneEvent? = entries.firstOrNull { it.id == id }
    }
}
