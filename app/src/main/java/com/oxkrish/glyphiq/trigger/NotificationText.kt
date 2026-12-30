package com.oxkrish.glyphiq.trigger

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.os.Parcelable
import com.glyphiq.core.input.hasWords

/*
 * Reading a notification for the lights: what kind it is and who it's from. Everything here is
 * matched in memory only; nothing is stored or logged.
 */

/** A calling app's notification: the call category, or Android's call style (some apps set only that). */
internal fun Notification.isCall() = category == Notification.CATEGORY_CALL ||
    extras?.containsKey(Notification.EXTRA_CALL_TYPE) == true ||
    extras?.getString(Notification.EXTRA_TEMPLATE) == Notification.CallStyle::class.java.name

internal fun Notification.isMessaging() =
    category == Notification.CATEGORY_MESSAGE || extras?.containsKey(Notification.EXTRA_MESSAGES) == true

/** Its sound repeats until answered (how older calls and alarms ring). */
internal val Notification.insistent: Boolean get() = flags and Notification.FLAG_INSISTENT != 0

/**
 * Who a message is from, for the text looks: the chat (a group's name) or the sender. Only for
 * messages: other apps' titles are headlines and subjects, not names.
 */
internal fun Notification.sender(): String? {
    if (!isMessaging()) return null
    val e = extras ?: return null
    val name = e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE)
    return name?.toString()?.let(::chatOf)?.trim()?.takeIf { it.length in 1..40 }
}

/** Who a notification is from or which chat it's in: title, conversation, and each message's sender. */
internal fun Notification.names(): List<String> {
    val e = extras ?: return emptyList()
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
 * The first of [people] this notification is from or in (sender, chat or group name), as the
 * user typed it, as whole words; null if none. Messaging apps put the chat in the conversation title and each
 * message's sender in the messages; others put the sender in the title.
 */
internal fun Notification.matchPerson(people: List<String>): String? {
    if (people.isEmpty()) return null
    val names = names()
    return people.firstOrNull { p -> names.any { it.hasWords(p) } }
}

internal fun Notification.matchesKeyword(keywords: List<String>): Boolean {
    if (keywords.isEmpty()) return false
    val e = extras ?: return false
    val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
        .joinToString(" ") { e.getCharSequence(it)?.toString().orEmpty() }
    return keywords.any { text.contains(it, ignoreCase = true) }
}

/** "Book club: Alex" (a group message's title on Android) -> "Book club"; other titles as they are. */
internal fun chatOf(title: String): String = title.substringBefore(": ").ifBlank { title }

/** A title as names: "Book club: Alex" gives both the chat and the sender. */
internal fun splitChat(title: String): List<String> = title.split(": ").filter { it.isNotBlank() }.take(2)
