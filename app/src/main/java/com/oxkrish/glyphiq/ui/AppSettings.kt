package com.oxkrish.glyphiq.ui

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.edit
import com.oxkrish.glyphiq.prefs.boolean
import com.oxkrish.glyphiq.prefs.pref
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** Typeface for screen titles and display text. All are Nothing's own, read from the phone. */
enum class TitleFont(val label: String, val summary: String) {
    HEADLINE("Classic", "As in Nothing's own apps"),
    DOT("Dot matrix", "Bold dots"),
    DOT_LIGHT("Dot matrix, light", "Finer dots"),
}

enum class PickerView(val label: String) { GRID("Grid"), LIST("List") }

/**
 * The app's own preferences, shown in Settings. Each is Compose state backed by
 * SharedPreferences, so a change restyles the app at once and survives restarts.
 */
class AppSettings(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    private var themeChoice by state(prefs.enum("theme", ThemeMode.SYSTEM))

    var theme: ThemeMode
        get() = themeChoice
        set(value) {
            themeChoice = value
            applyNightMode()
        }
    var pureBlack by state(prefs.boolean("pure_black"))
    var titleFont by state(prefs.enum("title_font", TitleFont.HEADLINE))
    var uppercaseTitles by state(prefs.boolean("uppercase_titles"))
    var pickerView by state(prefs.enum("picker_view", PickerView.GRID))

    /** The introduction has been seen (or skipped); Settings can show it again. */
    var introSeen by state(prefs.boolean("intro_seen"))

    /** "Don't remind me again" on the note shown on phones without a supported Glyph Matrix. */
    var phoneNoteOff by state(prefs.boolean("phone_note_off"))

    /** Effect browser tiles computed live (on the music) instead of recorded loops. */
    var livePreviews by state(prefs.boolean("live_previews"))

    /**
     * Tells Android the app's own Light/Dark choice, so the window and splash screen (drawn before
     * any app code runs) follow it too, not only the system setting. Android keeps it across launches.
     */
    fun applyNightMode() {
        val mode = when (theme) {
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
        }
        if (prefs.getInt("applied_night_mode", -1) == mode) return
        app.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
        prefs.edit { putInt("applied_night_mode", mode) }
    }

    /** A screen title as the user wants it shown (sentence case by default, as in Nothing's Glyph app). */
    fun title(text: String): String = if (uppercaseTitles) text.uppercase() else text
}

private inline fun <reified E : Enum<E>> SharedPreferences.enum(key: String, default: E) =
    pref({ getString(key, null)?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default }, { putString(key, it.name) })

/** [pref] as Compose state: read once, then every change recomposes its readers and is saved. */
private fun <T> state(pref: ReadWriteProperty<Any?, T>) = PropertyDelegateProvider<Any?, ReadWriteProperty<Any?, T>> { owner, property ->
    val state = mutableStateOf(pref.getValue(owner, property))
    object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            pref.setValue(thisRef, property, value)
        }
    }
}

val LocalAppSettings = staticCompositionLocalOf<AppSettings> { error("AppSettings not provided") }
