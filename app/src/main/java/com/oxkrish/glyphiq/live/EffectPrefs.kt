package com.oxkrish.glyphiq.live

import android.content.SharedPreferences
import androidx.core.content.edit
import com.oxkrish.glyphiq.prefs.lightValues
import com.oxkrish.glyphiq.prefs.saveLightValues
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects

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
        get() = prefs.lightValues(effect, prefs.getString(valuesKey, null), baseKey, prefs.getString(textKey, null))
        set(value) = prefs.saveLightValues(effect, value, valuesKey, baseKey) {
            if (value.text.isNotEmpty()) putString(textKey, value.text)
        }
}
