package com.oxkrish.glyphiq.toy

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.oxkrish.glyphiq.prefs.string
import com.glyphiq.core.scene.ToyScene

/** The toys' options (prefs `toys`, keys `<sceneId>.<option>`), the games' best scores and the focus timer's state while closed. */
class ToyPrefs(context: Context) {
    val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("toys", Context.MODE_PRIVATE)

    fun setOption(sceneId: String, key: String, value: Int) = prefs.edit { putInt(optionKey(sceneId, key), value) }

    /** Gives [scene] every option the user has set for it. */
    fun applyTo(sceneId: String, scene: ToyScene) {
        for (o in scene.options) {
            val k = optionKey(sceneId, o.key)
            if (prefs.contains(k)) scene.setOption(o.key, prefs.getInt(k, o.default))
        }
        // Brightness was a Soft/Medium/Full choice: its pick stands until a level is set.
        val level = optionKey(sceneId, ToyScene.BRIGHTNESS.key)
        val old = optionKey(sceneId, ToyScene.OLD_BRIGHTNESS)
        if (!prefs.contains(level) && prefs.contains(old)) scene.setOption(ToyScene.BRIGHTNESS.key, ToyScene.oldBrightness(prefs.getInt(old, 2)))
    }

    /** True if [prefKey] is one of [sceneId]'s options. */
    fun isOptionOf(sceneId: String, prefKey: String?): Boolean = prefKey?.startsWith("$sceneId.") == true

    /** A game's best score (key `best.<sceneId>`, so it is never taken for an option). */
    fun best(sceneId: String): Int = prefs.getInt(bestKey(sceneId), 0)

    /** Stores [score] if it beats the stored best. */
    fun offerBest(sceneId: String, score: Int) {
        if (score > best(sceneId)) prefs.edit { putInt(bestKey(sceneId), score) }
    }

    fun clearBest(sceneId: String) = prefs.edit { remove(bestKey(sceneId)) }

    fun bestKey(sceneId: String) = "best.$sceneId"

    var focusState by prefs.string("focus_state")

    private fun optionKey(sceneId: String, key: String) = "$sceneId.$key"
}
