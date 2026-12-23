package com.oxkrish.glyphiq.prefs

import android.content.SharedPreferences
import androidx.core.content.edit
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable

/*
 * A light's settings as stored: the look's own part under one key, and the light's Brightness,
 * Speed and In and out under a base key, kept whichever look is picked ([BaseSettings]).
 */

/** [look]'s settings decoded from [stored] (and a text effect's [text]), with the light's kept values from [baseKey] put in. */
fun SharedPreferences.lightValues(look: Tunable, stored: String?, baseKey: String, text: String? = null): EffectValues =
    BaseSettings.withPerLight(look, EffectValues.decoded(look, stored, text), kept(baseKey))

/** Saves [values] for [look]: its own part under [ownKey], what the light keeps under [baseKey]; [also] adds more edits. */
fun SharedPreferences.saveLightValues(
    look: Tunable,
    values: EffectValues,
    ownKey: String,
    baseKey: String,
    also: SharedPreferences.Editor.() -> Unit = {},
) = edit {
    val nowKept = BaseSettings.kept(look, values, kept(baseKey))
    putString(ownKey, BaseSettings.ownPart(look, values).encoded())
    if (nowKept.isEmpty()) remove(baseKey) else putString(baseKey, BaseSettings.encodeKept(nowKept))
    also()
}

private fun SharedPreferences.kept(baseKey: String): Map<String, Float> = BaseSettings.decodeKept(getString(baseKey, null))
