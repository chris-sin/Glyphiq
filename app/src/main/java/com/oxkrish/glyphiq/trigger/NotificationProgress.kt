package com.oxkrish.glyphiq.trigger

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.RemoteViews
import androidx.core.view.descendants
import androidx.core.view.isVisible
import com.glyphiq.core.progress.Distance
import com.glyphiq.core.progress.ProgressText
import com.glyphiq.core.progress.Reading

/*
 * Reading how far along a notification is, from any app: Android's own progress fields (the classic
 * bar and Live Updates fill in the same three), a countdown, a bar or countdown in the app's own
 * layout, or a percentage or time left in the words. Read in memory only, like NotificationText.kt.
 */

/** Something is under way: it can't be swiped off, or Android shows it as a Live Update. */
internal val Notification.underWay: Boolean
    get() = flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_PROMOTED_ONGOING) != 0

internal fun Notification.progress(context: Context): Reading? {
    if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
    val e = extras ?: return null
    val bar = share(e.getInt(Notification.EXTRA_PROGRESS), e.getInt(Notification.EXTRA_PROGRESS_MAX), e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    if (bar != null) {
        if (!underWay && bar.share >= 1f) return null // a finished one left behind is over
        return if (category == Notification.CATEGORY_NAVIGATION) bar.copy(left = words() as? Reading.Left) else bar
    }
    if (!underWay) return null
    if (e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)) {
        return countdown(`when` - System.currentTimeMillis())
    }
    return metric(context) ?: ownLayout(context) ?: words()
}

private fun share(progress: Int, max: Int, indeterminate: Boolean) =
    if (max > 0 && !indeterminate) Reading.Done((progress.toFloat() / max).coerceIn(0f, 1f)) else null

private fun countdown(ms: Long) = Reading.Left(ms, ticking = true)

/** Android 17's metrics: a running timer among them. */
private fun Notification.metric(context: Context): Reading? {
    if (Build.VERSION.SDK_INT < 37 || extras.getString(Notification.EXTRA_TEMPLATE) != Notification.MetricStyle::class.java.name) return null
    val style = runCatching { Notification.Builder.recoverBuilder(context, this).style }.getOrNull() as? Notification.MetricStyle
    val timer = style?.metrics?.firstNotNullOfOrNull { m -> (m.value as? Notification.Metric.TimeDifference)?.takeIf { it.isTimer } } ?: return null
    timer.pausedDuration?.let { return Reading.Left(it.toMillis(), ticking = false, exact = true) }
    return timer.zeroTime?.let { countdown(it.toEpochMilli() - System.currentTimeMillis()) }
        ?: timer.zeroElapsedRealtime?.let { countdown(it - SystemClock.elapsedRealtime()) }
}

/** Clock apps often draw their own notification: build it unseen, as the shade does, and look for a countdown or a bar. */
@Suppress("DEPRECATION") // the only way to an app's own layout
private fun Notification.ownLayout(context: Context): Reading? = listOfNotNull(bigContentView, contentView).firstNotNullOfOrNull { read(it, context) }

private fun read(remote: RemoteViews, context: Context): Reading? {
    val layout = remote.`package` + remote.layoutId
    val now = SystemClock.elapsedRealtime()
    if (now < (gaugeless[layout] ?: 0L)) return null
    val views = runCatching { remote.apply(context, FrameLayout(context)) }.getOrNull() ?: return null
    val gauges = (sequenceOf(views) + ((views as? ViewGroup)?.descendants ?: emptySequence())).filter { it is Chronometer || it is ProgressBar }.toList()
    if (gauges.isEmpty()) {
        if (gaugeless.size > 50) gaugeless.clear()
        gaugeless[layout] = now + GAUGELESS_MS
        return null
    }
    val shown = gauges.filter(View::seen)
    return shown.firstNotNullOfOrNull { v -> (v as? Chronometer)?.takeIf { it.isCountDown }?.let { countdown(it.base - now) } }
        ?: shown.firstNotNullOfOrNull { v -> (v as? ProgressBar)?.let { share(it.progress, it.max, it.isIndeterminate) } }
}

/** Neither it nor what it is in is hidden. */
private val View.seen: Boolean get() = generateSequence(this) { it.parent as? View }.all { it.isVisible }

/**
 * Layouts without a bar or a countdown, and until when to believe it (elapsed ms): building one takes the
 * main thread's time, and a music app may post many a minute. Not for good: an app can add views to a layout. Main thread only.
 */
private val gaugeless = HashMap<String, Long>()
private const val GAUGELESS_MS = 60_000L

/** How far the next turn is: directions start their title with it. */
internal fun Notification.distance(): Distance? =
    if (category == Notification.CATEGORY_NAVIGATION) ProgressText.distance(listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT).mapNotNull { extras.getCharSequence(it)?.toString() }) else null

/** Only where a number in the words means progress: directions, deliveries, rides. */
private fun Notification.words(): Reading? {
    if (category !in IN_WORDS && flags and Notification.FLAG_PROMOTED_ONGOING == 0) return null
    return ProgressText.read(
        listOf(Notification.EXTRA_SUB_TEXT, Notification.EXTRA_TEXT, Notification.EXTRA_TITLE).mapNotNull { extras.getCharSequence(it)?.toString() },
    )
}

private val IN_WORDS = setOf(Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_PROGRESS)
