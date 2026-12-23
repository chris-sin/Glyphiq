package com.oxkrish.glyphiq.live

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.oxkrish.glyphiq.glyph.BACKGROUND_START_REFUSED
import com.oxkrish.glyphiq.prefs.boolean
import com.oxkrish.glyphiq.show.GlyphShow
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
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

    private fun launch(context: Context) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, LiveVisualizerService::class.java))
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException and similar: the next app start resumes it.
            Log.w(TAG, "Could not start the live visualizer", e)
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

    private val choice = EffectPrefs(prefs, "effect", "values", "spiral")

    /** Keys whose change means a different effect or settings. */
    val effectKeys: Set<String> get() = choice.keys

    var effect: RingtoneEffect by choice::effect
    var values: EffectValues by choice::values
}

/**
 * An effect and its settings kept in [prefs]: the effect id under [effectKey], its values under
 * [valuesKey] as `key=value;...` (bad or outdated entries are skipped), a text effect's text under
 * `<valuesKey>_text`, and the mode's Brightness, Speed and In and out under `<valuesKey>_base`
 * (kept when the effect changes: [BaseSettings]). Shared by every mode that remembers an effect.
 */
class EffectPrefs(private val prefs: SharedPreferences, private val effectKey: String, private val valuesKey: String, private val defaultId: String) {
    private val textKey = "${valuesKey}_text"
    private val baseKey = "${valuesKey}_base"

    /** Every key this writes: a change to any of them means a different effect or settings. */
    val keys: Set<String> = setOf(effectKey, valuesKey, textKey, baseKey)

    /** Setting a new effect drops the old one's settings; the text stays for the next text effect. */
    var effect: RingtoneEffect
        get() = prefs.getString(effectKey, null)?.let(RingtoneEffects::byId) ?: RingtoneEffects.byId(defaultId) ?: RingtoneEffects.all.first()
        set(value) = prefs.edit {
            putString(effectKey, value.id)
            remove(valuesKey)
        }

    var values: EffectValues
        get() = effect.let { e ->
            BaseSettings.withPerLight(e, EffectValues.decoded(e, prefs.getString(valuesKey, null), prefs.getString(textKey, null)), kept)
        }
        set(value) = prefs.edit {
            val e = effect
            val nowKept = BaseSettings.kept(e, value, kept)
            putString(valuesKey, BaseSettings.ownPart(e, value).encoded())
            if (nowKept.isEmpty()) remove(baseKey) else putString(baseKey, BaseSettings.encodeKept(nowKept))
            if (value.text.isNotEmpty()) putString(textKey, value.text)
        }

    private val kept: Map<String, Float> get() = BaseSettings.decodeKept(prefs.getString(baseKey, null))
}
