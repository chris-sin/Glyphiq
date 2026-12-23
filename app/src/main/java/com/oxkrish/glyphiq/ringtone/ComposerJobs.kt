package com.oxkrish.glyphiq.ringtone

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glyphiq.core.ringtone.LightsTooLargeException
import com.glyphiq.core.ringtone.RingtoneFormatException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * The composer's long jobs (reading, decoding, saving), one at a time, shown by the busy modal.
 * A job's result and every failure reach the user through [notify]; failures also go to the log,
 * by operation name and exception class only (never file names or URIs). Main thread only.
 */
class ComposerJobs internal constructor(
    private val scope: CoroutineScope,
    private val notify: (Notice) -> Unit,
    /** The advice when the lights can't fit what the phone reads ([LightsTooLargeException]). */
    private val tooDetailed: () -> String,
) {
    /** The running job's name ("Loading song"); meaningful while [busy]. */
    var title by mutableStateOf("")
        private set
    /** What the running job is doing ("Decoding…"); meaningful while [busy]. Outcomes go to the notices. */
    var status by mutableStateOf("")
    /** Non-null while working: 0..1. */
    var progress by mutableStateOf<Float?>(null)
        private set
    /** The running job is a load that [cancel] can stop. */
    var canCancel by mutableStateOf(false)
        private set
    val busy: Boolean get() = progress != null

    private var job: Job? = null
    private var cancelRequested = false

    /**
     * Runs [block] with a progress indicator; its result is shown as a notice. Ignored while another
     * job runs. Failures become an error notice and a log entry; cancellation is passed on.
     */
    internal fun run(operation: String, title: String, start: String, cancellable: Boolean = false, block: suspend () -> Notice) {
        if (busy) return
        this.title = title
        status = start
        progress = 0f
        canCancel = cancellable
        job = scope.launch {
            val began = System.currentTimeMillis()
            try {
                notify(block())
                Log.i(TAG, "$operation done in ${System.currentTimeMillis() - began} ms")
            } catch (c: CancellationException) {
                if (cancelRequested) {
                    Log.i(TAG, "$operation cancelled")
                    notify(Notice("Cancelled."))
                }
                throw c
            } catch (e: AudioDecoder.TooLong) {
                Log.w(TAG, "$operation: input longer than ${e.seconds} s")
                fail("That file is longer than ${e.seconds / 60} minutes. Shorten it first.")
            } catch (e: LightsTooLargeException) {
                Log.w(TAG, "$operation: lights over the phone's limit (${e.authorChars} of ${e.budget})")
                fail(tooDetailed())
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "$operation ran out of memory", e)
                fail("Could not $operation: not enough memory. Try a shorter part.")
            } catch (e: Exception) {
                Log.e(TAG, "$operation failed", e)
                fail("Could not $operation: ${userMessage(e)}")
            } finally {
                progress = null
                canCancel = false
                cancelRequested = false
                job = null
            }
        }
    }

    /** Stops the running load (reading, decoding, opening). Nothing changes: the previous state stays. */
    fun cancel() {
        if (!canCancel) return
        cancelRequested = true
        job?.cancel()
    }

    /**
     * Progress callback for the blocking codec loops (on a background thread): shows [scale] ×
     * progress, posted to the main thread in whole percent, and throws when the job is cancelled,
     * which stops the loop (the codec and extractor are released on the way out).
     */
    internal suspend fun progressTo(scale: Float = 1f): (Float) -> Unit {
        val job = currentCoroutineContext()
        var shown = -1
        return { p ->
            job.ensureActive()
            val percent = (p * scale * 100).toInt()
            if (percent != shown) {
                shown = percent
                // Queued before the job's end on the main thread, and ignored once it's over.
                scope.launch { if (progress != null) progress = percent / 100f }
            }
        }
    }

    private fun fail(text: String) = notify(Notice(text, Notice.Kind.ERROR))

    /** Messages we wrote ourselves are safe to show; others (may contain paths) get a generic text. */
    private fun userMessage(e: Exception): String = when (e) {
        is RingtoneFormatException, is CodecException -> e.message ?: "invalid file"
        is SecurityException -> "permission to read the file was denied"
        is java.io.IOException -> "the file could not be read or written"
        else -> "unexpected error (${e.javaClass.simpleName})"
    }

    private companion object {
        const val TAG = "RingtoneComposer"
    }
}
