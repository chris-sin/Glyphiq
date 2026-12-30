package com.oxkrish.glyphiq.ui.components

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.reflect.KMutableProperty0
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

/**
 * A saved setting ([setting], e.g. `s::calls`) as screen state: read once, then every change is
 * shown and saved at once. Read again when [key] changes (a page that stays composed while others change it).
 */
@Composable
fun <T> rememberSetting(setting: KMutableProperty0<T>, key: Any? = null): MutableState<T> = remember(key) { SettingState(setting) }

private class SettingState<T>(private val setting: KMutableProperty0<T>) : MutableState<T> {
    private val state = mutableStateOf(setting.get())
    override var value: T
        get() = state.value
        set(value) {
            state.value = value
            setting.set(value)
        }

    override fun component1(): T = value
    override fun component2(): (T) -> Unit = { value = it }
}

/** [read] now and again whenever [key] changes in [prefs] (e.g. from a service), while shown. */
@Composable
fun <T> rememberPrefsValue(prefs: SharedPreferences, key: String, read: () -> T): T {
    var value by remember(key) { mutableStateOf(read()) }
    DisposableEffect(key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == key) value = read() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

/** The frame clock at 30 fps: [onTick] gets the milliseconds since the start. Runs until cancelled. */
private suspend inline fun everyTick(onTick: (elapsedMs: Long) -> Unit) {
    val start = withFrameNanos { it }
    var last = -1L
    while (true) {
        val t = (withFrameNanos { it } - start) / 1_000_000
        if (t - last < 33) continue
        last = t
        onTick(t)
    }
}

/** A 60 Hz step clock on the frame clock, at 30 fps: the steps due since the last tick (at most 4: a stall doesn't race to catch up) and in all. */
private suspend inline fun everyStep(onTick: (steps: Int, due: Long) -> Unit) {
    val start = withFrameNanos { it }
    var done = 0L
    while (true) {
        val due = (withFrameNanos { it } - start) * 60 / 1_000_000_000L
        if (due - done < 2) continue
        val steps = minOf(due - done, 4L).toInt()
        done = due
        onTick(steps, due)
    }
}

/** Calls [onTick] with the milliseconds since the start, at most 30 times a second, on the frame clock. Runs until cancelled. */
suspend fun frameTicks(onTick: (elapsedMs: Long) -> Unit) = everyTick(onTick)

/**
 * As [frameTicks], but [render] runs on a background thread and [publish] gets its result on the
 * main thread. The clock stays the frame clock (it pauses with the screen); the work doesn't take
 * frame time, so a preview never makes a screen's opening or scrolling stutter. [render] must only
 * touch what it owns (the scene it renders), never UI state.
 */
suspend fun <T> renderTicks(render: (elapsedMs: Long) -> T, publish: (T) -> Unit) =
    everyTick { t -> publish(withContext(Dispatchers.Default) { render(t) }) }

/** As [stepTicks], with [render] on a background thread and [publish] on the main thread (see [renderTicks]). */
suspend fun <T> renderSteps(render: (steps: Int, due: Long) -> T, publish: (T) -> Unit) =
    everyStep { steps, due -> publish(withContext(Dispatchers.Default) { render(steps, due) }) }

/**
 * A 60 Hz step clock drawn at 30 fps, on the frame clock: [onTick] gets the steps due since the
 * last tick (at most 4) and the steps due in all. Runs until cancelled.
 */
suspend fun stepTicks(onTick: (steps: Int, due: Long) -> Unit) = everyStep(onTick)

/** Opens [intent] (null = nothing to open) from any context; an activity that's missing is ignored. */
fun Context.startSafely(intent: Intent?) {
    if (intent != null) runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
