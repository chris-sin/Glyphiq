package com.oxkrish.glyphiq.trigger

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.util.Log
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.ringtone.EffectValues

/**
 * Notification access: lights the matrix for notifications from the apps the user picked, from
 * the people or group chats they named, or with a keyword they typed; shows who is calling (call
 * lights, from the ringing call's notification, any calling app); and lets Now playing read media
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

    override fun onListenerConnected() {
        connected = true
        TriggerMonitor.attach(this, HOST)
        Triggers.sync(this)
    }

    override fun onListenerDisconnected() {
        connected = false
        TriggerMonitor.detach(HOST)
        Triggers.sync(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap) {
        val s = TriggerSettings(this)
        if (sbn.packageName == packageName) return
        EventMonitor.onNotification(sbn, posted = true)
        val n = sbn.notification
        if (isCall(n)) {
            call(sbn, rankingMap, s)
            return
        }
        if (!sbn.isOngoing) {
            // For the settings page's suggestions, also while the lights are off (memory only, see Recent).
            Recent.noteApp(sbn.packageName)
            Recent.noteNames(namesIn(n), isMessaging(n))
        }
        if (!s.notify || TriggerPlayer.holding) return skip(if (s.notify) "a held light" else "lights off")
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return skip("ongoing or summary")

        // Updates of a notification already shown (progress, edits) don't light up again.
        val now = System.currentTimeMillis()
        val before = seen.put(sbn.key, now)
        if (seen.size > 200) seen.remove(seen.keys.first())
        if (before != null && (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 || now - before < 3000)) return skip("update")

        val pkg = sbn.packageName

        if (!passesDnd(sbn, rankingMap)) return skip("do not disturb")
        if (s.screenOffOnly && screenOn()) return skip("screen on")

        // Who it's from comes first: a person's look wins over the app's, and they may break through the schedule.
        val person = matchPerson(n, s.people)
        if (!s.appLights(pkg) && person == null && !matchesKeyword(n, s.keywords)) return skip("not picked")
        if (s.inQuietHours(now) && (person == null || !s.personAlways(person))) return skip("schedule")

        // A burst (a chat sending ten messages) lights once.
        val burst = pkg + "|" + person.orEmpty()
        val last = lastLit[burst]
        if (last != null && now - last < BURST_MS) return skip("burst")
        lastLit[burst] = now
        if (lastLit.size > 100) lastLit.remove(lastLit.keys.first())

        val look = s.lookFor(pkg, person)
        val values = s.momentValues(MomentKind.NOTIFICATION, look)
        // The text looks: as chosen in "What it shows"; who = the person as typed, else the chat or sender.
        val appName = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")
        val message = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val (first, second) = s.notifyLines(person ?: senderOf(n), appName, message)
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
        if (isCall(sbn.notification)) TriggerPlayer.release(sbn.key)
        EventMonitor.onNotification(sbn, posted = false)
        reminders.remove(sbn.key)
    }

    private val lastLit = LinkedHashMap<String, Long>()

    /** Why a notification didn't light (a reason only: never the app, sender or text). */
    private fun skip(reason: String) {
        Log.d(TAG, "No light: $reason")
    }

    /**
     * Lights that play again while their notification is still there and the phone lies unused:
     * every [TriggerSettings.remindEvery] minutes, for at most [TriggerSettings.REMIND_FOR_MS].
     * Several waiting take turns (up to three a round). Using the phone clears them: you've seen it.
     */
    private val reminders = Reminders()

    private inner class Reminders {
        private inner class Waiting(val since: Long, val always: Boolean, val make: LightMaker)

        private val handler = Handler(Looper.getMainLooper())
        private val waiting = LinkedHashMap<String, Waiting>()
        private val tick = Runnable { round() }

        fun add(key: String, always: Boolean, make: LightMaker) {
            val every = TriggerSettings(this@GlyphNotificationListener).remindEvery
            if (every <= 0) return
            waiting.remove(key)
            waiting[key] = Waiting(System.currentTimeMillis(), always, make)
            if (waiting.size > 10) waiting.remove(waiting.keys.first())
            schedule(every)
        }

        fun remove(key: String) {
            if (waiting.remove(key) != null && waiting.isEmpty()) handler.removeCallbacks(tick)
        }

        fun clear() {
            waiting.clear()
            handler.removeCallbacks(tick)
        }

        private fun schedule(everyMin: Int) {
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, everyMin * 60_000L)
        }

        private fun round() {
            val ctx = this@GlyphNotificationListener
            val s = TriggerSettings(ctx)
            val now = System.currentTimeMillis()
            if (!s.notify || s.remindEvery <= 0 || screenOn()) return clear()
            waiting.entries.removeAll { now - it.value.since > TriggerSettings.REMIND_FOR_MS }
            // Only what's still in the shade.
            val active = runCatching { activeNotifications.map { it.key }.toSet() }.getOrNull()
            if (active != null) waiting.keys.retainAll(active)
            if (waiting.isEmpty()) return
            if (!TriggerPlayer.holding) {
                val due = waiting.values.toList().takeLast(3).filter { !s.inQuietHours(now) || it.always }
                due.forEach { TriggerPlayer.play(ctx, it.make) }
                Log.d(TAG, "Reminder: ${due.size} of ${waiting.size} waiting")
            }
            schedule(s.remindEvery)
        }
    }

    private fun screenOn() = getSystemService(PowerManager::class.java)?.isInteractive == true

    /** Do Not Disturb: only what would break through it lights up. */
    private fun passesDnd(sbn: StatusBarNotification, rankingMap: RankingMap): Boolean {
        val ranking = Ranking()
        return !rankingMap.getRanking(sbn.key, ranking) || ranking.matchesInterruptionFilter()
    }

    /** A calling app's notification: the call category, or Android's call style (some apps set only that). */
    private fun isCall(n: Notification) = n.category == Notification.CATEGORY_CALL ||
        n.extras?.containsKey(Notification.EXTRA_CALL_TYPE) == true ||
        n.extras?.getString(Notification.EXTRA_TEMPLATE) == Notification.CallStyle::class.java.name

    private fun isMessaging(n: Notification) =
        n.category == Notification.CATEGORY_MESSAGE || n.extras?.containsKey(Notification.EXTRA_MESSAGES) == true

    /** A moment light for the matrix; the notification's icon is drawn at the matrix's size. */
    private fun momentLight(kind: MomentKind, look: MomentLook, values: EffectValues, first: String, second: String, icon: Icon?, rtl: Boolean): LightMaker {
        val app = applicationContext
        return { surface -> MomentScene(look, values, Moment(kind, first, second, Triggers.iconPixels(app, icon, surface), rtl)) }
    }

    /**
     * Who a message is from, for the text looks: the chat (a group's name) or the sender. Only for
     * messages: other apps' titles are headlines and subjects, not names.
     */
    private fun senderOf(n: Notification): String? {
        if (!isMessaging(n)) return null
        val e = n.extras ?: return null
        val name = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE)
        return name?.toString()?.let(::chatOf)?.trim()?.takeIf { it.length in 1..40 }
    }

    /** Who a notification is from or which chat it's in: title, conversation, and each message's sender. */
    private fun namesIn(n: Notification): List<String> {
        val e = n.extras ?: return emptyList()
        return buildList {
            e.getCharSequence(Notification.EXTRA_TITLE)?.let { add(it.toString()) }
            e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.let { add(it.toString()) }
            e.getCharSequence(Notification.EXTRA_TITLE_BIG)?.let { add(it.toString()) }
            val messages = e.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
            messages?.forEach { m ->
                val b = m as? Bundle ?: return@forEach
                b.getCharSequence("sender")?.let { add(it.toString()) }
                b.getParcelable("sender_person", Person::class.java)?.name?.let { add(it.toString()) }
            }
        }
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
        val insistent = n.flags and Notification.FLAG_INSISTENT != 0
        val ringing = if (type != 0) type == Notification.CallStyle.CALL_TYPE_INCOMING else n.fullScreenIntent != null || insistent
        // Its shape only (never who), so a calling app that doesn't light up can be told apart.
        Log.d(TAG, "Call notification: category ${n.category}, type $type, full screen ${n.fullScreenIntent != null}, " +
            "insistent $insistent, ongoing ${sbn.isOngoing} -> " + if (!ringing) "not ringing" else if (!s.calls) "call lights off" else "ringing")
        if (ringing) Recent.noteCallApp(this, sbn.packageName)
        if (!ringing || !s.calls) {
            TriggerPlayer.release(sbn.key)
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
        TriggerPlayer.hold(this, sbn.key, momentLight(MomentKind.CALL, look, s.momentValues(MomentKind.CALL, look), first, second, n.smallIcon, s.callRtl))
        Log.d(TAG, "Call light")
    }

    /**
     * The first of [people] this notification is from or in (sender, chat or group name), as the
     * user typed it; null if none. Messaging apps put the chat in the conversation title and each
     * message's sender in the messages; others put the sender in the title.
     */
    private fun matchPerson(n: Notification, people: List<String>): String? {
        if (people.isEmpty()) return null
        val names = namesIn(n)
        return people.firstOrNull { p -> names.any { it.contains(p, ignoreCase = true) } }
    }

    private fun matchesKeyword(n: Notification, keywords: List<String>): Boolean {
        if (keywords.isEmpty()) return false
        val e = n.extras ?: return false
        val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
            .joinToString(" ") { e.getCharSequence(it)?.toString().orEmpty() }
        return keywords.any { text.contains(it, ignoreCase = true) }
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
            callApps.remove(pkg)
            callApps.add(pkg)
            if (callApps.size > 5) callApps.remove(callApps.first())
        }

        /** Calling apps (not the phone app) that rang since Glyphiq started, most recent first; memory only. */
        @Synchronized
        fun callApps(): List<String> = callApps.toList().asReversed()

        private val SYSTEM_CALLERS = setOf("com.android.server.telecom", "com.android.phone", "android")

        @Synchronized
        fun noteApp(pkg: String) {
            apps.remove(pkg)
            apps.add(pkg)
            if (apps.size > 40) apps.remove(apps.first())
        }

        @Synchronized
        fun noteNames(found: List<String>, messaging: Boolean) {
            if (!messaging) return
            for (raw in found.flatMap { splitChat(it) }) {
                val n = raw.trim()
                // Skip summaries like "3 new messages" and very long titles.
                if (n.length !in 2..40 || n.any { it.isDigit() } && n.contains("message", ignoreCase = true)) continue
                names.remove(n)
                names.add(n)
                if (names.size > 40) names.remove(names.first())
            }
        }

        /** Most recent first. */
        @Synchronized
        fun apps(): List<String> = apps.toList().asReversed()

        @Synchronized
        fun names(): List<String> = names.toList().asReversed()
    }

    companion object {
        private const val HOST = "listener"
        private const val BURST_MS = 8_000L

        @Volatile
        var connected = false
            private set
    }
}

/** "Book club: Alex" (a group message's title on Android) -> "Book club"; other titles as they are. */
internal fun chatOf(title: String): String = title.substringBefore(": ").ifBlank { title }

/** A title as names: "Book club: Alex" gives both the chat and the sender. */
internal fun splitChat(title: String): List<String> = title.split(": ").filter { it.isNotBlank() }.take(2)
