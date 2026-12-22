package com.oxkrish.glyphiq.show

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.oxkrish.glyphiq.glyph.BACKGROUND_START_REFUSED
import com.oxkrish.glyphiq.live.EffectPrefs
import com.oxkrish.glyphiq.prefs.boolean
import com.oxkrish.glyphiq.prefs.float
import com.oxkrish.glyphiq.prefs.int
import com.oxkrish.glyphiq.prefs.long
import com.oxkrish.glyphiq.prefs.string
import com.oxkrish.glyphiq.design.Designs
import com.oxkrish.glyphiq.live.LiveSettings
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.show.ShowPresets
import com.glyphiq.core.show.ShowSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Animations mode: an animation (any effect on a demo beat, text included, or the pulse)
 * stays on the Glyph Matrix until the user stops it, also with the app closed. Runs in
 * [GlyphShowService]. Only one mode drives the matrix at a time: starting this stops the live
 * visualizer and the other way round.
 */
object GlyphShow {
    internal const val TAG = "GlyphShow"

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    /** The service failed to start or lost the Glyph service; null when fine. */
    internal val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()

    /**
     * The frame on the matrix in raw units (0..4095), for on-screen mirrors such as the home hero.
     * The service fills it only while someone collects it.
     */
    internal val frames = MutableStateFlow<IntArray?>(null)
    val preview: StateFlow<IntArray?> = frames.asStateFlow()

    /** True while it owns the matrix: app screens then neither draw on it nor close it. */
    val ownsMatrix: Boolean get() = _running.value

    internal fun setRunning(value: Boolean) {
        _running.value = value
    }

    /**
     * Starts the player with the Live animation, or with the picked [design] (Designs). The sleep
     * timer belongs to the Live animation.
     */
    fun start(context: Context, design: Boolean = false) {
        // One mode on the matrix at a time.
        if (LiveSettings(context).enabled || LiveVisualizer.ownsMatrix) LiveVisualizer.stop(context)
        ShowSettings(context).apply {
            playsDesign = design
            if (design) stopAt = 0L else armSleepTimer()
            enabled = true
        }
        launch(context)
    }

    fun stop(context: Context) {
        val settings = ShowSettings(context)
        if (!settings.enabled && !_running.value) return
        settings.enabled = false
        context.stopService(Intent(context, GlyphShowService::class.java)) // works from the background too
    }

    /** Starts the service if the user left an animation on. Safe to call any time. */
    fun resumeIfEnabled(context: Context) {
        if (ShowSettings(context).enabled && !_running.value) launch(context)
    }

    private fun launch(context: Context) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, GlyphShowService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Could not start the animation", e)
            _problem.value = BACKGROUND_START_REFUSED
        }
    }
}

/** What the animations mode shows. Written by the screen; the service listens for changes. */
class ShowSettings(context: Context) {
    private val app = context.applicationContext
    val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("glyph_show", Context.MODE_PRIVATE)
    private val choice = EffectPrefs(prefs, "effect", "values", "tomoe")

    init {
        // Pulse and the Nod Dash show were picks of the old Featured gallery (`kind`, `preset`): only effects are offered now.
        if (prefs.contains(OLD_KIND) || prefs.contains(OLD_PRESET)) prefs.edit { remove(OLD_KIND); remove(OLD_PRESET) }
    }

    var enabled by prefs.boolean("enabled")

    /** The design picked on the Designs page (its id), and whether the player shows it instead of the animation. */
    var design: String? by prefs.string(KEY_DESIGN)
    var playsDesign by prefs.boolean(KEY_PLAYS_DESIGN)
    private var designSavedAt by prefs.long(KEY_DESIGN_SAVED, 0L)

    /** Tells the player that design [id] was saved, so it reloads it if it is the one on the back. */
    fun designSaved(id: String) {
        if (id == design) designSavedAt = System.currentTimeMillis()
    }

    var effect: RingtoneEffect by choice::effect
    var values: EffectValues by choice::values

    /** The built-in beat's BPM. */
    var tempo by prefs.float(KEY_TEMPO, DemoGroove.BPM.toFloat())

    /** Shuffle: rotate through the featured animations instead of showing one. */
    var rotate by prefs.boolean(KEY_ROTATE)
    var rotateSeconds by prefs.int(KEY_ROTATE_SECONDS, 60)

    /** Sleep timer: minutes chosen (0 = off) and the wall-clock time the animation stops (0 = never). */
    var sleepMinutes by prefs.int("sleep_minutes", 0)
    var stopAt by prefs.long(KEY_STOP_AT, 0L)

    /** Sets [stopAt] from [sleepMinutes], counting from now. */
    fun armSleepTimer() {
        stopAt = if (sleepMinutes > 0) System.currentTimeMillis() + sleepMinutes * 60_000L else 0L
    }

    /** The animation as core describes it. */
    val spec: ShowSpec get() = playingDesign?.let(ShowSpec::Design) ?: spec(effect, values, rotate, rotateSeconds)

    private val playingDesign get() = design?.takeIf { playsDesign }?.let { Designs.load(app, it) }

    /** The notification's title: which page's player it is, and what plays. */
    val heading: String get() = (if (playsDesign && design != null) "Designs" else "Live animation") + " · " + summary

    /** One line for the notification and the home tile. */
    val summary: String
        get() = playingDesign?.meta?.title?.ifEmpty { "Untitled" } ?: if (rotate) "Shuffle"
        else values.text.takeIf { effect.defaultText != null && it.isNotBlank() }?.let { "“${it.trim()}”" } ?: effect.title

    /** Keys whose change means a different animation. */
    val specKeys: Set<String> get() = choice.keys + KEY_DESIGN + KEY_DESIGN_SAVED + KEY_PLAYS_DESIGN + KEY_TEMPO + KEY_ROTATE + KEY_ROTATE_SECONDS

    companion object {
        internal const val KEY_STOP_AT = "stop_at"
        private const val KEY_DESIGN = "design"
        private const val KEY_DESIGN_SAVED = "design_saved_at"
        const val KEY_PLAYS_DESIGN = "plays_design"
        private const val KEY_TEMPO = "tempo"
        private const val KEY_ROTATE = "rotate"
        private const val KEY_ROTATE_SECONDS = "rotate_seconds"
        private const val OLD_KIND = "kind"
        private const val OLD_PRESET = "preset"

        /** The animation for these choices (the screen previews unsaved ones): [effect] on the demo beat, or Shuffle. */
        fun spec(effect: RingtoneEffect, values: EffectValues, rotate: Boolean, rotateSeconds: Int): ShowSpec =
            if (rotate) ShowSpec.Cycle(ShowPresets.rotation.map { it.spec() }, rotateSeconds.coerceAtLeast(2))
            else ShowSpec.Effect(effect, values)
    }
}
