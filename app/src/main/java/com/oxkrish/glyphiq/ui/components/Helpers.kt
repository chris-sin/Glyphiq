package com.oxkrish.glyphiq.ui.components

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.LifecycleResumeEffect

/** [read] now and again each time the screen resumes: for access and permissions granted in other screens. */
@Composable
fun <T> rememberOnResume(read: () -> T): T {
    var value by remember { mutableStateOf(read()) }
    LifecycleResumeEffect(Unit) {
        value = read()
        onPauseOrDispose { }
    }
    return value
}

/** Calls [onTick] with the milliseconds since the start, at most 30 times a second, on the frame clock. Runs until cancelled. */
suspend fun frameTicks(onTick: (elapsedMs: Long) -> Unit) {
    val start = withFrameNanos { it }
    var last = -1L
    while (true) {
        val t = (withFrameNanos { it } - start) / 1_000_000
        if (t - last < 33) continue
        last = t
        onTick(t)
    }
}

/**
 * As [frameTicks], but [render] runs on a background thread and [publish] gets its result on the
 * main thread. The clock stays the frame clock (it pauses with the screen); the work doesn't take
 * frame time, so a preview never makes a screen's opening or scrolling stutter. [render] must only
 * touch what it owns (the scene it renders), never UI state.
 */
suspend fun <T> renderTicks(render: (elapsedMs: Long) -> T, publish: (T) -> Unit) {
    val start = withFrameNanos { it }
    var last = -1L
    while (true) {
        val t = (withFrameNanos { it } - start) / 1_000_000
        if (t - last < 33) continue
        last = t
        publish(withContext(Dispatchers.Default) { render(t) })
    }
}

/** As [stepTicks], with [render] on a background thread and [publish] on the main thread (see [renderTicks]). */
suspend fun <T> renderSteps(render: (steps: Int, due: Long) -> T, publish: (T) -> Unit) {
    val start = withFrameNanos { it }
    var done = 0L
    while (true) {
        val due = (withFrameNanos { it } - start) * 60 / 1_000_000_000L
        if (due - done < 2) continue
        val steps = minOf(due - done, 4L).toInt()
        done = due
        publish(withContext(Dispatchers.Default) { render(steps, due) })
    }
}

/**
 * A 60 Hz step clock drawn at 30 fps, on the frame clock: [onTick] gets the steps due since the
 * last tick (at most 4: a stall doesn't race to catch up) and the steps due in all. Runs until cancelled.
 */
suspend fun stepTicks(onTick: (steps: Int, due: Long) -> Unit) {
    val start = withFrameNanos { it }
    var done = 0L
    while (true) {
        val due = (withFrameNanos { it } - start) * 60 / 1_000_000_000L
        if (due - done < 2) continue
        onTick(minOf(due - done, 4L).toInt(), due)
        done = due
    }
}

/** Opens [intent] (null = nothing to open) from any context; an activity that's missing is ignored. */
fun Context.startSafely(intent: Intent?) {
    if (intent != null) runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
