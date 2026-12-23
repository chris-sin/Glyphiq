package com.oxkrish.glyphiq.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Developer options stay hidden until the version number in Settings → About is tapped
 * [TAPS] times in a row (as in Android's own "build number"). Never saved: it lives in memory,
 * and [lock] runs when the app is closed, so the section is hidden again on the next start.
 */
object DeveloperMode {
    const val TAPS = 7
    private const val GAP_MS = 1500L

    var unlocked by mutableStateOf(false)
        private set
    private var taps = 0
    private var lastTap = 0L

    /** One tap on the version. Returns the taps still needed (0 = now unlocked), or null if already on. */
    fun tap(): Int? {
        if (unlocked) return null
        val now = SystemClock.elapsedRealtime()
        taps = if (now - lastTap > GAP_MS) 1 else taps + 1
        lastTap = now
        if (taps >= TAPS) {
            unlocked = true
            taps = 0
            return 0
        }
        return TAPS - taps
    }

    fun lock() {
        unlocked = false
        taps = 0
    }
}
