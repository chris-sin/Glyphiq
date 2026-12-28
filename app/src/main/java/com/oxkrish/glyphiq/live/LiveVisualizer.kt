package com.oxkrish.glyphiq.live

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.oxkrish.glyphiq.glyph.BACKGROUND_START_REFUSED
import com.oxkrish.glyphiq.glyph.startForegroundMode
import com.oxkrish.glyphiq.prefs.boolean
import com.oxkrish.glyphiq.show.GlyphShow
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.AudioFeatures
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The live music visualizer: lights the Glyph Matrix from whatever the phone is playing (any app).
 * The work happens in [LiveVisualizerService]; this is its process-wide face for the UI.
 */
object LiveVisualizer {

    enum class State { OFF, WAITING, PLAYING, PROBLEM }

    data class Status(val state: State, val detail: String = "") {
        val running: Boolean get() = state != State.OFF
    }

    private val _status = MutableStateFlow(Status(State.OFF))
    val status: StateFlow<Status> = _status.asStateFlow()

    /** The service is in the foreground and owns the matrix (a [State.PROBLEM] from a refused start doesn't count). */
    internal val alive = MutableStateFlow(false)
    val owning: StateFlow<Boolean> = alive.asStateFlow()

    /** True while the service owns the matrix: app screens then neither draw on it nor close it. */
    val ownsMatrix: Boolean get() = alive.value

    /**
     * The latest frame in raw units (0..4095) for the on-screen preview. The service only fills it
     * while someone collects it, so an unwatched visualizer does no preview work.
     */
    internal val frames = MutableStateFlow<IntArray?>(null)
    val preview: StateFlow<IntArray?> = frames.asStateFlow()

    /** The latest audio features while music plays, for the effect browser's previews (filled only while collected). */
    internal val heard = MutableStateFlow<AudioFeatures?>(null)
    val features: StateFlow<AudioFeatures?> = heard.asStateFlow()

    internal fun update(status: Status) {
        if (_status.value != status) _status.value = status
    }

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun isUnrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Turns the visualizer on and remembers it, so it comes back after a restart or an update. */
    fun start(context: Context) {
        GlyphShow.stop(context) // one mode on the matrix at a time
        LiveSettings(context).enabled = true
        launch(context)
    }

    fun stop(context: Context) {
        LiveSettings(context).enabled = false
        // stopService works from the background too and does nothing when it isn't running.
        context.stopService(Intent(context, LiveVisualizerService::class.java))
        if (!alive.value) update(Status(State.OFF)) // clears a refused start's PROBLEM
    }

    /** Starts the service if the user left the visualizer on. Safe to call any time. */
    fun resumeIfEnabled(context: Context) {
        if (LiveSettings(context).enabled && !ownsMatrix) launch(context)
    }

    /** When Android refuses (from the background), the next app start resumes it. */
    private fun launch(context: Context) {
        if (!context.startForegroundMode(LiveVisualizerService::class.java, TAG, "the live visualizer")) {
            update(Status(State.PROBLEM, BACKGROUND_START_REFUSED))
        }
    }

    internal const val TAG = "LiveVisualizer"
}

/** The visualizer's saved choices. Shared by the screen (writes) and the service (reads and listens). */
class LiveSettings(context: Context) {
    val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("live_visualizer", Context.MODE_PRIVATE)

    /** The user wants it on: restarts after reboot, app update or process death resume it. */
    var enabled by prefs.boolean("enabled")

    private val choice = EffectPrefs(prefs, "effect", "values", "sound-circle")

    /** Keys whose change means a different effect or settings. */
    val effectKeys: Set<String> get() = choice.keys

    var effect: RingtoneEffect by choice::effect
    var values: EffectValues by choice::values
}
