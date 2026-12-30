package com.oxkrish.glyphiq.trigger

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.progress.ProgressBoard
import com.glyphiq.core.ringtone.EffectValues
import com.oxkrish.glyphiq.glyph.PhoneLights

/**
 * Notification access: lights the matrix for notifications from the apps the user picked, from
 * the people or group chats they named, or with a keyword they typed; shows who is calling (call
 * lights, from the ringing call's notification, any calling app); keeps an ongoing one's progress on
 * the matrix ([ProgressMonitor]); and lets Now playing read media
 * sessions. While connected it also hosts the battery triggers ([TriggerMonitor]), so no
 * foreground service is needed.
 *
 * Privacy: notification text and names are only matched against what the user typed, in memory,
 * and a caller's name only goes to the matrix. Nothing from a notification is stored or logged,
 * not even the app's name.
 */
class GlyphNotificationListener : NotificationListenerService() {

    /** Recently seen notification keys, to skip silent updates of the same notification. */
    private val seen = LinkedHashMap<String, Long>()

    /** When each app (and person) last lit, so a burst lights once. */
    private val lastLit = LinkedHashMap<String, Long>()

    /** The ringing call's notification, while its light is held. */
    private var ringing: String? = null

    /** Nothing's running Glyph Timers, by notification. */
    private val phoneTimers = HashSet<String>()

    private val reminders = NotificationReminders(this)

    override fun onListenerConnected() {
        connected = true
        TriggerMonitor.attach(this, HOST)
        ProgressMonitor.attach(this)
        runCatching { activeNotifications }.getOrNull()?.forEach { phoneTimer(it, posted = true) }
        Triggers.sync(this)
    }

    override fun onListenerDisconnected() {
        connected = false
        endCall()
        phoneTimers.clear()
        PhoneLights.timer = false
        EventMonitor.alarmsUnknown()
        TriggerMonitor.detach(HOST)
        ProgressMonitor.detach()
        Triggers.sync(this)
    }

    /**
     * Notifications come from any app: one that can't be read (a class we don't have in its extras, a
     * number out of range) must not take the app down, with the visualizer and animations.
     */
    private inline fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unreadable notification: ${e.javaClass.simpleName}") // its message may hold the notification's text
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) = safely { posted(sbn, rankingMap) }

    private fun posted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val s = TriggerSettings(this)
        if (sbn.packageName == packageName) return
        EventMonitor.onNotification(sbn, posted = true)
        phoneTimer(sbn, posted = true)
        val n = sbn.notification
        if (!n.isCall()) ProgressMonitor.onPosted(sbn)
        if (n.isCall()) {
            call(sbn, rankingMap, s)
            return
        }
        if (sbn.key == ringing) endCall() // the same notification, no longer a call
        if (!sbn.isOngoing) {
            // For the settings page's suggestions, also while the lights are off (memory only, see Recent).
            Recent.noteApp(sbn.packageName)
            Recent.noteNames(n.names(), n.isMessaging())
        }
        whyNotNow(sbn, rankingMap, s)?.let { return skip(it) }
        // Who it's from comes first: a person's look wins over the app's, and they may break through the schedule.
        val person = n.matchPerson(s.people)
        whyNotFrom(sbn.packageName, person, n, s)?.let { return skip(it) }
        light(sbn, person, s)
    }

    /** Why no light plays for [sbn], whoever it is from; null if one may. */
    private fun whyNotNow(sbn: StatusBarNotification, rankingMap: RankingMap, s: TriggerSettings): String? {
        val n = sbn.notification
        if (!s.notify) return "lights off"
        if (TriggerPlayer.holding) return "a held light"
        if (sbn.isOngoing || n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE) != 0) return "ongoing or summary"

        // Updates of a notification already shown (progress, edits) don't light up again.
        val now = System.currentTimeMillis()
        val before = seen.put(sbn.key, now)
        if (seen.size > 200) seen.remove(seen.keys.first())
        if (before != null && (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 || now - before < 3000)) return "update"

        if (!passesDnd(sbn, rankingMap)) return "do not disturb"
        if (s.screenOffOnly && screenOn()) return "screen on"
        return null
    }

    /** Why no light plays for [n], from [pkg] and maybe a [person] the user named; null if one does. */
    private fun whyNotFrom(pkg: String, person: String?, n: Notification, s: TriggerSettings): String? {
        val now = System.currentTimeMillis()
        if (!s.appLights(pkg) && person == null && !n.matchesKeyword(s.keywords)) return "not picked"
        if (s.inQuietHours(now) && (person == null || !s.personAlways(person))) return "schedule"

        // A burst (a chat sending ten messages) lights once.
        val burst = pkg + "|" + person.orEmpty()
        val last = lastLit[burst]
        if (last != null && now - last < BURST_MS) return "burst"
        lastLit[burst] = now
        if (lastLit.size > 100) lastLit.remove(lastLit.keys.first())
        return null
    }

    /** Plays the light of [sbn], from [person] or its app, and arms its reminder. */
    private fun light(sbn: StatusBarNotification, person: String?, s: TriggerSettings) {
        val n = sbn.notification
        val pkg = sbn.packageName
        val look = s.lookFor(pkg, person)
        val values = s.momentValues(MomentKind.NOTIFICATION, look)
        // The text looks: as chosen in "What it shows"; who = the person as typed, else the chat or sender.
        val appName = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")
        val message = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val (first, second) = s.notifyLines(person ?: n.sender(), appName, message)
        val make = momentLight(MomentKind.NOTIFICATION, look, values, first, second, n.smallIcon, s.notifyRtl)
        TriggerPlayer.play(this, make)
        reminders.add(sbn.key, person?.let { s.personAlways(it) } == true, make)
        // Why and how, never who or what (no names, apps or text).
        val why = when {
            person != null -> "person"
            s.appLights(pkg) -> "app"
            else -> "keyword"
        }
        Log.d(TAG, "Notification light: $why, look ${look.id}" + if (s.remindEvery > 0) ", reminder armed" else "")
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == ringing) endCall()
        seen.remove(sbn.key) // posted again it is a new one, and alerts again
        EventMonitor.onNotification(sbn, posted = false)
        phoneTimer(sbn, posted = false)
        safely { ProgressMonitor.onRemoved(sbn.key) }
        reminders.remove(sbn.key)
    }

    /** Why a notification didn't light (a reason only: never the app, sender or text). */
    private fun skip(reason: String) {
        Log.d(TAG, "No light: $reason")
    }

    /** Do Not Disturb: only what would break through it lights up. */
    private fun passesDnd(sbn: StatusBarNotification, rankingMap: RankingMap): Boolean {
        val ranking = Ranking()
        return !rankingMap.getRanking(sbn.key, ranking) || ranking.matchesInterruptionFilter()
    }

    /** A moment light for the matrix; the notification's icon is drawn at the matrix's size. */
    private fun momentLight(kind: MomentKind, look: MomentLook, values: EffectValues, first: String, second: String, icon: Icon?, rtl: Boolean): LightMaker {
        val app = applicationContext
        return { surface -> MomentScene(look, values, Moment(kind, first, second, Triggers.iconPixels(app, icon, surface), rtl), surface) }
    }

    /**
     * A call's notification: while it is an incoming (ringing) one, show who is calling; once it
     * turns into an ongoing call, or goes away, the light ends. Works for the phone app and calling
     * apps alike (they post the same kind of notification).
     */
    private fun call(sbn: StatusBarNotification, rankingMap: RankingMap, s: TriggerSettings) {
        val n = sbn.notification
        val e = n.extras
        val type = e?.getInt(Notification.EXTRA_CALL_TYPE, 0) ?: 0
        // Call style says it outright; older ones ring with a full-screen intent, or a sound that repeats.
        val insistent = n.insistent
        val incoming = if (type != 0) type == Notification.CallStyle.CALL_TYPE_INCOMING else n.fullScreenIntent != null || insistent
        // Its shape only (never who), so a calling app that doesn't light up can be told apart.
        Log.d(TAG, "Call notification: category ${n.category}, type $type, full screen ${n.fullScreenIntent != null}, " +
            "insistent $insistent, ongoing ${sbn.isOngoing} -> " + if (!incoming) "not ringing" else if (!s.calls) "call lights off" else "ringing")
        if (incoming) Recent.noteCallApp(this, sbn.packageName)
        if (!incoming || !s.calls) {
            if (sbn.key == ringing) endCall()
            return
        }
        if (!passesDnd(sbn, rankingMap)) {
            Log.d(TAG, "Call light skipped: do not disturb")
            return
        }
        val person = e?.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)?.name
        val full = (person ?: e?.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim().orEmpty()
        val (first, second) = s.callLines(full)
        val look = s.callLook
        ringing = sbn.key
        TriggerPlayer.hold(this, sbn.key, make = momentLight(MomentKind.CALL, look, s.momentValues(MomentKind.CALL, look), first, second, n.smallIcon, s.callRtl))
        Log.d(TAG, "Call light")
    }

    /** Nothing's Glyph Timer started or is over, by its ongoing notification. */
    private fun phoneTimer(sbn: StatusBarNotification, posted: Boolean) {
        val runs = posted && ProgressBoard.hasOwnLight(sbn.packageName) && sbn.isOngoing && sbn.notification.category == Notification.CATEGORY_ALARM
        if (if (runs) phoneTimers.add(sbn.key) else phoneTimers.remove(sbn.key)) PhoneLights.timer = phoneTimers.isNotEmpty()
    }

    private fun endCall() {
        ringing?.let(TriggerPlayer::release)
        ringing = null
    }

    override fun onDestroy() {
        reminders.clear()
        super.onDestroy()
    }

    /**
     * What recently notified, for the settings page: apps (to list them first) and, from messaging
     * notifications, the names of chats and senders (to suggest as people, e.g. a group chat that's in
     * no contact list). Memory only, never saved or logged; gone when the app's process ends.
     */
    object Recent {
        private val apps = LinkedHashSet<String>()
        private val names = LinkedHashSet<String>()
        private val callApps = LinkedHashSet<String>()

        /**
         * A calling app other than the phone's own rang: it plays its own ringtone, which Nothing
         * covers with its default light unless it is one of Nothing's (see Call lights).
         */
        @Synchronized
        fun noteCallApp(context: Context, pkg: String) {
            val phone = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
            if (pkg == phone || pkg in SYSTEM_CALLERS) return
            callApps.touch(pkg, 5)
        }

        /** Calling apps (not the phone app) that rang since Glyphiq started, most recent first; memory only. */
        @Synchronized
        fun callApps(): List<String> = callApps.toList().asReversed()

        private val SYSTEM_CALLERS = setOf("com.android.server.telecom", "com.android.phone", "android")

        @Synchronized
        fun noteApp(pkg: String) = apps.touch(pkg, 40)

        @Synchronized
        fun noteNames(found: List<String>, messaging: Boolean) {
            if (!messaging) return
            for (raw in found.flatMap { splitChat(it) }) {
                val n = raw.trim()
                // Skip summaries like "3 new messages" and very long titles.
                if (n.length !in 2..40 || n.any { it.isDigit() } && n.contains("message", ignoreCase = true)) continue
                names.touch(n, 40)
            }
        }

        /** Most recent first. */
        @Synchronized
        fun apps(): List<String> = apps.toList().asReversed()

        @Synchronized
        fun names(): List<String> = names.toList().asReversed()

        /** Moves [item] to the most recent end, dropping the oldest beyond [cap]. */
        private fun <T> LinkedHashSet<T>.touch(item: T, cap: Int) {
            remove(item)
            add(item)
            if (size > cap) remove(first())
        }
    }

    companion object {
        private const val HOST = "listener"
        private const val BURST_MS = 8_000L

        @Volatile
        var connected = false
            private set
    }
}
