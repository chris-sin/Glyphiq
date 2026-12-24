package com.oxkrish.glyphiq.glyph

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.glyphiq.core.device.GlyphSurface
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphOutput
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.ScenePlayer

/** Runs a scene on the Android main thread, timed from when [start] was called; [surface] is asked before each frame. */
class SceneRunner(scene: GlyphScene, private val surface: () -> GlyphSurface, output: GlyphOutput) {

    private val handler = Handler(Looper.getMainLooper())
    private val player = ScenePlayer(scene, surface(), output)
    private var startedAt = 0L
    private var running = false

    val scene: GlyphScene get() = player.scene

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            player.surface = surface()
            player.tick(SystemClock.uptimeMillis() - startedAt)
            val interval = player.scene.frameIntervalMs
            if (interval > 0) handler.postDelayed(this, interval)
        }
    }

    fun start() {
        if (running) return
        running = true
        startedAt = SystemClock.uptimeMillis()
        player.restart()
        handler.post(loop)
    }

    fun send(event: (Long) -> GlyphEvent) {
        player.surface = surface()
        player.send(event(SystemClock.uptimeMillis() - startedAt))
    }

    fun stop() {
        running = false
        handler.removeCallbacks(loop)
    }
}
