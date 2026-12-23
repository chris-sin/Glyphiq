package com.oxkrish.glyphiq.trigger

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.oxkrish.glyphiq.prefs.boolean
import com.oxkrish.glyphiq.prefs.int
import com.oxkrish.glyphiq.prefs.pref
import com.oxkrish.glyphiq.prefs.stringSet
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.events.VolumeLook
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.input.ShakeDetector
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scenes.ChargingScene
import java.util.Calendar

/** What the triggers do. Prefs `triggers`; never holds notification content, only package names, and keywords and names the user typed. */
class TriggerSettings(context: Context) {
    val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("triggers", Context.MODE_PRIVATE)

    init {
        if (!migrated) {
            migrate()
            migrated = true
        }
    }

    var charging by prefs.boolean("charging")
    /** Index into [ChargingScene.styles] (Continue by default): the charging look before looks had ids. */
    private val chargingStyle by prefs.int("charging_look", 0)

    /** A battery light's look (key `<light>_look_id`): its own or a library effect. */
    fun batteryLook(light: BatteryLight): Tunable = prefs.getString("${light.id}_look_id", null)?.let { BatteryLooks.byId(light, it) }
        ?: if (light == BatteryLight.CHARGING) BatteryLooks.charging.getOrElse(chargingStyle) { BatteryLooks.charging[0] } else light.own[0]
    fun setBatteryLook(light: BatteryLight, look: Tunable) = prefs.edit { putString("${light.id}_look_id", look.id) }

    /** A battery light's settings for [look] (`<light>_fx_<look>`). */
    fun batteryValues(light: BatteryLight, look: Tunable): EffectValues = read(look, prefs.getString(batteryFx(light, look), null), "${light.id}_base")
    fun setBatteryValues(light: BatteryLight, look: Tunable, values: EffectValues) = write(look, values, batteryFx(light, look), "${light.id}_base")
    private fun batteryFx(light: BatteryLight, look: Tunable) = "${light.id}_fx_${look.id}"

    /** [light] as set, at [level] %. */
    fun batteryScene(light: BatteryLight, level: Int): OneShotScene =
        batteryLook(light).let { BatteryLooks.scene(it, batteryValues(light, it), level) }

    /** Whether the note about Nothing's own charging light has been shown (once, on the Battery lights page). */
    var chargingNoteSeen by prefs.boolean("charging_note_seen")

    var low by prefs.boolean("low")
    var lowLevel by prefs.int("low_level", 15)

    var charged by prefs.boolean("charged")
    var chargedLevel by prefs.int("charged_level", 100)

    var notify by prefs.boolean("notify")
    /**
     * The look notifications use unless an app or person has their own (key `notify_look`, an id;
     * the older `look` index is read when there's no id yet).
     */
    var notifyLook: MomentLook
        get() = byId(prefs.getString("notify_look", null))
            ?: MomentLooks.legacyNotify.getOrNull(prefs.getInt("look", -1)) ?: MomentLooks.default(MomentKind.NOTIFICATION)
        set(v) = prefs.edit { putString("notify_look", v.id) }

    /** What the text looks show: one of [SHOWS] (Who + app by default). */
    var notifyShows by prefs.int("notify_shows", SHOW_WHO_APP)

    /** The user's own words, for [SHOW_WORDS]. */
    var notifyWords by prefs.pref({ getString("notify_words", null) ?: "New" }, { putString("notify_words", it.take(30)) })

    /** Names read right to left (for right-to-left languages). */
    var notifyRtl by prefs.boolean("notify_rtl")

    /** The two lines a notification's text looks show, from [who] (person or sender, may be null), the [app], and the [message]. */
    fun notifyLines(who: String?, app: String, message: String): Pair<String, String> = when (notifyShows) {
        SHOW_WHO -> (who ?: app) to ""
        SHOW_APP -> app to ""
        SHOW_WORDS -> notifyWords.ifBlank { app } to ""
        SHOW_MESSAGE -> (who ?: app) to message.take(60)
        else -> (who ?: app) to (if (who != null) app else "")
    }

    /** Whether the Notification lights page has explained Nothing's own notification lights (once). */
    var notifyNoteSeen by prefs.boolean("notify_note_seen")

    var screenOffOnly by prefs.boolean("screen_off_only", true)

    /**
     * When lights may play: [SCHEDULE_ALWAYS], [SCHEDULE_QUIET] (not from [quietFrom] to [quietTo]
     * on [scheduleDays]) or [SCHEDULE_ONLY] (only then). The old on/off `quiet` maps to QUIET.
     */
    var scheduleMode by prefs.pref(
        { getInt("schedule_mode", if (getBoolean("quiet", false)) SCHEDULE_QUIET else SCHEDULE_ALWAYS) },
        { putInt("schedule_mode", it) },
    )

    /** The days the schedule applies, Monday = bit 0 ... Sunday = bit 6 (a night counts from the day it starts). */
    var scheduleDays by prefs.pref({ getInt("schedule_days", ALL_DAYS) }, { putInt("schedule_days", it and ALL_DAYS) })

    /** The schedule's window, minutes of the day (overnight when [quietFrom] > [quietTo]). */
    var quietFrom by prefs.int("quiet_from", 22 * 60)
    var quietTo by prefs.int("quiet_to", 7 * 60)

    /** Apps whose notifications light up (with [allApps] off). */
    var apps by prefs.stringSet("apps")

    /** Every app lights up, except [exceptApps]. */
    var allApps by prefs.boolean("all_apps")

    /** With [allApps]: the apps left out. */
    var exceptApps by prefs.stringSet("apps_except")

    fun appLights(pkg: String): Boolean = if (allApps) pkg !in exceptApps else pkg in apps

    /**
     * Reminders: while a notification that lit up is still there and the phone is unused, its
     * light plays again every [remindEvery] minutes (0 = never), for up to [REMIND_FOR_MS].
     */
    var remindEvery by prefs.int("remind_every", 0)

    /** Words that light up a notification from any app. */
    var keywords by lines("keywords")

    /**
     * People and group chats (as the user typed them): their messages light up from any app,
     * matched against who a notification is from or which chat it's in.
     */
    var people by lines("people")

    /** A person's own look (null = as the app or the default). Keyed by the name in lower case. */
    fun personLook(name: String): MomentLook? = byId(prefs.getString(personKey(LOOK_ID, name), null))
        ?: MomentLooks.legacyNotify.getOrNull(prefs.getInt(personKey(LOOK_INDEX, name), -1))
    fun setPersonLook(name: String, look: MomentLook?) = prefs.edit {
        remove(personKey(LOOK_INDEX, name))
        if (look == null) remove(personKey(LOOK_ID, name)) else putString(personKey(LOOK_ID, name), look.id)
    }

    /** The person's messages light up even in quiet hours (or outside "only during"). */
    fun personAlways(name: String): Boolean = prefs.getBoolean(personKey(ALWAYS, name), false)
    fun setPersonAlways(name: String, on: Boolean) =
        prefs.edit { if (on) putBoolean(personKey(ALWAYS, name), true) else remove(personKey(ALWAYS, name)) }

    /** Forgets a removed person's look and exception. */
    fun forgetPerson(name: String) = prefs.edit { for (p in listOf(LOOK_INDEX, LOOK_ID, ALWAYS)) remove(personKey(p, name)) }

    /** Call lights: who is calling, while the phone (or a calling app) rings. */
    var calls by prefs.boolean("calls")

    /** The call light's look (key `call_look_id`; the older `call_look` index is read when there's no id yet). */
    var callLook: MomentLook
        get() = byId(prefs.getString("call_look_id", null))
            ?: MomentLooks.legacyCall.getOrNull(prefs.getInt("call_look", -1)) ?: MomentLooks.default(MomentKind.CALL)
        set(v) = prefs.edit { putString("call_look_id", v.id) }

    /**
     * Whether the Call lights page has explained Nothing's own call lights (once): the ringtone's
     * lights, and other calling apps' ringtones. A new key, so users who saw the first note (the
     * ringtone only, `call_note_seen`) see it once more.
     */
    var callNoteSeen by prefs.boolean("call_apps_note_seen")

    /** Names read right to left (for right-to-left languages); left to right by default. */
    var callRtl by prefs.boolean("call_rtl")

    /** A caller's name as the light's two lines: first name, then the rest (unless [callFirstName]); numbers stay whole. */
    fun callLines(full: String): Pair<String, String> {
        val words = full.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return "Call" to ""
        if (full.none { it.isLetter() }) return full.trim() to ""
        return words.first() to if (callFirstName) "" else words.drop(1).joinToString(" ")
    }

    /** Show only the caller's first name. */
    var callFirstName by prefs.boolean("call_first_name")

    /** An app's own look (null = the default). */
    fun appLook(pkg: String): MomentLook? = byId(prefs.getString("notify_look_$pkg", null))
        ?: MomentLooks.legacyNotify.getOrNull(prefs.getInt("look_$pkg", -1))
    fun setAppLook(pkg: String, look: MomentLook?) = prefs.edit {
        remove("look_$pkg")
        if (look == null) remove("notify_look_$pkg") else putString("notify_look_$pkg", look.id)
    }

    /** The look for a notification: the person's own, else the app's, else the default. */
    fun lookFor(pkg: String, person: String?): MomentLook = person?.let(::personLook) ?: appLook(pkg) ?: notifyLook

    /** Event lights: each event's switch (keys `event_<id>`, off until switched on), look and settings. */
    fun lights(e: PhoneEvent): Boolean = prefs.getBoolean(eventKey(e), false)
    fun setLights(e: PhoneEvent, on: Boolean) = prefs.edit { putBoolean(eventKey(e), on) }
    fun eventLook(e: PhoneEvent): MomentLook = byId(eventLookId(e)) ?: e.defaultLook ?: MomentLooks.iris
    fun volumeLook(): VolumeLook = VolumeLooks.byId(eventLookId(PhoneEvent.VOLUME)) ?: VolumeLooks.ring
    fun setEventLook(e: PhoneEvent, look: Tunable) = prefs.edit { putString(eventKey(e) + "_look", look.id) }
    private fun eventLookId(e: PhoneEvent) = prefs.getString(eventKey(e) + "_look", null)
    /** An event's settings for [look], kept per event and look (`event_<event>_fx_<look>`). */
    fun eventValues(e: PhoneEvent, look: Tunable): EffectValues = read(look, prefs.getString(eventFx(e, look), null), eventKey(e) + "_base")
    fun setEventValues(e: PhoneEvent, look: Tunable, values: EffectValues) = write(look, values, eventFx(e, look), eventKey(e) + "_base")
    private fun eventFx(e: PhoneEvent, look: Tunable) = eventKey(e) + "_fx_" + look.id
    private fun eventKey(e: PhoneEvent) = "event_${e.id}"

    /** The Volume page's one-time note on when its light starts has been read. */
    var volumeNoteSeen by prefs.boolean("volume_note_seen")

    /** How firm a shake must be: index into [ShakeDetector.LEVELS]. */
    var shakeLevel by prefs.int("shake_level", 1)

    /**
     * A look's settings, kept per look and kind: calls (`call_fx_<id>`), notifications
     * (`notify_fx_<id>`). Orbit on calls picks up the old page-wide gliding switch.
     */
    fun momentValues(kind: MomentKind, look: MomentLook): EffectValues {
        val stored = prefs.getString(fxKey(kind, look), null)
        val v = read(look, stored, baseKey(kind))
        val oldGlide = kind == MomentKind.CALL && look == MomentLooks.orbit && prefs.getBoolean("call_glide", false)
        return if (stored == null && oldGlide) v.with("glide", 1f) else v
    }

    fun setMomentValues(kind: MomentKind, look: MomentLook, values: EffectValues) = write(look, values, fxKey(kind, look), baseKey(kind))

    private fun fxKey(kind: MomentKind, look: MomentLook) = (if (kind == MomentKind.CALL) "call_fx_" else "notify_fx_") + look.id
    private fun baseKey(kind: MomentKind) = if (kind == MomentKind.CALL) "call_base" else "notify_base"

    /**
     * A look's settings: its own saved under [ownKey], with the light's Brightness, Speed and In and
     * out (kept under [baseKey], the same whichever look is picked: [BaseSettings]) put in.
     */
    private fun read(look: Tunable, stored: String?, baseKey: String): EffectValues =
        BaseSettings.withPerLight(look, EffectValues.decoded(look, stored), BaseSettings.decodeKept(prefs.getString(baseKey, null)))

    private fun write(look: Tunable, values: EffectValues, ownKey: String, baseKey: String) = prefs.edit {
        val kept = BaseSettings.kept(look, values, BaseSettings.decodeKept(prefs.getString(baseKey, null)))
        putString(ownKey, BaseSettings.ownPart(look, values).encoded())
        if (kept.isEmpty()) remove(baseKey) else putString(baseKey, BaseSettings.encodeKept(kept))
    }

    private fun byId(id: String?): MomentLook? = id?.let(MomentLooks::byId)

    private fun personKey(prefix: String, name: String) = prefix + name.lowercase()

    /** A list of non-blank lines under [key]. */
    private fun lines(key: String) = prefs.pref(
        { getString(key, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty() },
        { putString(key, it.joinToString("\n")) },
    )

    /**
     * Old keys, moved once per process:
     * - `charging_style` was an index from before the two hand-off looks were put first: same look, new index.
     * - Looks were saved as indices into Ripple, Glow, Icon, Name (`notify_style`, `style_<pkg>`);
     *   Comet now sits at 2, so those move to `look`/`look_<pkg>` with the new indices.
     */
    private fun migrate() {
        val old = prefs.all.filterKeys { it == "charging_style" || it == "notify_style" || it.startsWith("style_") }
        if (old.isEmpty()) return
        val map = intArrayOf(0, 1, 3, 4) // Ripple, Glow, Icon (now Iris), Name (now Scroll)
        prefs.edit {
            for ((k, v) in old) {
                remove(k)
                val i = v as? Int ?: continue
                when {
                    k == "charging_style" -> putInt("charging_look", i + ChargingScene.HANDOFF)
                    i in map.indices -> putInt(if (k == "notify_style") "look" else "look_" + k.removePrefix("style_"), map[i])
                }
            }
        }
    }

    val anyBattery: Boolean get() = charging || low || charged
    val anyEvent: Boolean get() = PhoneEvent.entries.any(::lights)

    /** Whether something must listen for broadcasts (see [Triggers.sync]). */
    val needsHost: Boolean get() = anyBattery || anyEvent

    /** True when the schedule keeps lights dark now (people marked "always" aside). */
    fun inQuietHours(nowMs: Long = System.currentTimeMillis()): Boolean = when (scheduleMode) {
        SCHEDULE_QUIET -> inWindow(nowMs)
        SCHEDULE_ONLY -> !inWindow(nowMs)
        else -> false
    }

    /** Inside the schedule's window on one of its days. An overnight window belongs to the day it starts. */
    private fun inWindow(nowMs: Long): Boolean {
        val c = Calendar.getInstance().apply { timeInMillis = nowMs }
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val today = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
        val yesterday = (today + 6) % 7
        fun on(day: Int) = scheduleDays and (1 shl day) != 0
        return when {
            quietFrom == quietTo -> on(today) // all day
            quietFrom < quietTo -> on(today) && m in quietFrom until quietTo
            m >= quietFrom -> on(today)
            m < quietTo -> on(yesterday)
            else -> false
        }
    }

    // Each alert fires once until it re-arms (low: charging or 3 % above; charged: unplugged).
    internal var lowFired by prefs.boolean("low_fired")
    internal var chargedFired by prefs.boolean("charged_fired")

    companion object {
        const val SHOW_WHO_APP = 0
        const val SHOW_WHO = 1
        const val SHOW_APP = 2
        const val SHOW_WORDS = 3
        const val SHOW_MESSAGE = 4

        /** What the text looks can show, by [notifyShows] value. */
        val SHOWS = listOf("Who + app", "Who it's from", "App name", "Your words", "Who + message")

        const val SCHEDULE_ALWAYS = 0
        const val SCHEDULE_QUIET = 1
        const val SCHEDULE_ONLY = 2
        const val ALL_DAYS = 0x7F
        const val REMIND_FOR_MS = 30 * 60_000L


        private const val LOOK_INDEX = "person_look_"
        private const val LOOK_ID = "person_look_id_"
        private const val ALWAYS = "person_always_"

        @Volatile
        private var migrated = false
    }
}
