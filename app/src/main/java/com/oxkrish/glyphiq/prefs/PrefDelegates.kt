package com.oxkrish.glyphiq.prefs

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/*
 * SharedPreferences values as properties: `var enabled by prefs.boolean("enabled")`. Every read
 * and write goes straight to the prefs (no caching), so a value changed elsewhere is seen at once.
 */

/** A value read with [read] and written with [write]: for defaults or clean-ups the typed ones below don't cover. */
fun <T> SharedPreferences.pref(read: SharedPreferences.() -> T, write: SharedPreferences.Editor.(T) -> Unit): ReadWriteProperty<Any?, T> =
    object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = read()
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = edit { write(value) }
    }

fun SharedPreferences.boolean(key: String, default: Boolean = false) = pref({ getBoolean(key, default) }, { putBoolean(key, it) })

fun SharedPreferences.int(key: String, default: Int) = pref({ getInt(key, default) }, { putInt(key, it) })

fun SharedPreferences.long(key: String, default: Long) = pref({ getLong(key, default) }, { putLong(key, it) })

fun SharedPreferences.float(key: String, default: Float) = pref({ getFloat(key, default) }, { putFloat(key, it) })

fun SharedPreferences.string(key: String) = pref({ getString(key, null) }, { putString(key, it) })

fun SharedPreferences.stringSet(key: String) = pref({ getStringSet(key, null).orEmpty().toSet() }, { putStringSet(key, it) })
