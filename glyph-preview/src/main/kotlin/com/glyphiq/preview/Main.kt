package com.glyphiq.preview

import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scene.supports
import com.glyphiq.core.scenes.Scenes
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.system.exitProcess

/**
 *   ./gradlew :glyph-preview:run                         live desktop previewer
 *   ./gradlew exportGlyphPreviews                        PNG + GIF for every scene and light, per phone
 *   ./gradlew exportLightGallery                         one HTML page playing every light on every phone
 *   ./gradlew exportToyIcons                             Glyph Toy preview drawables into app/src/main/res
 */
fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "export" -> export(File(args.getOrElse(1) { "build/glyph-previews" }))
        "toy-icons" -> exportToyIcons(File(args.getOrElse(1) { "app/src/main/res/drawable" }))
        "gallery" -> exportGallery(File(args.getOrElse(1) { "tmp/light-gallery.html" }))
        null, "live" -> SwingUtilities.invokeLater { LiveViewer().show() }
        else -> {
            System.err.println("usage: [live] | export <dir> | gallery [file] | toy-icons [dir]")
            exitProcess(2)
        }
    }
}

private val catalogue: Set<GlyphScene> by lazy { Catalogue.scenes().toSet() }

/** Every scene, then the whole catalogue of lights ([Catalogue]). */
private fun allScenes(): List<GlyphScene> = Scenes.createAll() + catalogue

/**
 * `GLYPH_EXPORT_PROFILE=25111p` exports one phone only, `GLYPH_EXPORT_ONLY=fx-,call-` only ids
 * starting with one of those. Lights get a sheet of stills (one every 2/3 s) to compare at a glance.
 */
private fun export(dir: File) {
    val only = System.getenv("GLYPH_EXPORT_PROFILE")
    val prefixes = System.getenv("GLYPH_EXPORT_ONLY")?.split(',')?.filter { it.isNotBlank() }
    for (profile in DeviceProfiles.all.filter { only == null || it.id == only }) {
      val sheets = ArrayList<Pair<String, java.awt.image.BufferedImage>>()
      for (scene in allScenes()) {
        if (prefixes != null && prefixes.none { scene.id.startsWith(it) }) continue
        if (!scene.supports(profile)) continue
        val light = scene in catalogue
        val step = if (light) 1000L / 30 else scene.frameIntervalMs.takeIf { it > 0 } ?: 100
        val events = if (light) emptyList() else listOf(GlyphEvent.Press(500), GlyphEvent.Press(1500), GlyphEvent.LongPress(2500))
        scene.reset()
        val frames = ScenePlayer.record(scene, profile.surface, if (light) 6000 else 4000, step, events)
        val base = File(dir, "${profile.id}/${scene.id}")
        base.parentFile.mkdirs()
        val still = if (light) FrameImage.sheet(frames.filterIndexed { i, _ -> i % 20 == 10 }, cell = 216 / (profile.surface.width.toInt() + 2)) else FrameImage.render(frames.first())
        if (light) sheets += scene.id to still
        ImageIO.write(still, "png", File("$base.png"))
        GifWriter.write(File("$base.gif"), frames.map { FrameImage.render(it, cell = 10) }, step)
        println("wrote $base.{png,gif}  (${frames.size} frames, ${profile.displayName})")
      }
      // Review pages: every light's sheet under its name, 12 to a page.
      sheets.chunked(12).forEachIndexed { page, rows ->
          val file = File(dir, "${profile.id}/review-${page + 1}.png")
          ImageIO.write(FrameImage.page(rows), "png", file)
          println("wrote $file")
      }
    }
}

/** One icon per toy scene, from the frame at the scene's [GlyphScene.iconAtMs]. */
private fun exportToyIcons(dir: File) {
    val profile = DeviceProfiles.PHONE_3
    for (scene in Scenes.toyIds.map(Scenes::create)) {
        if (!scene.supports(profile)) continue
        val frame = ScenePlayer.record(scene, profile.surface, scene.iconAtMs, 10, scene.iconPresses.map { GlyphEvent.Press(it) }).last()
        val file = File(dir, "toy_preview_${scene.id.replace('-', '_')}.xml")
        ToyIcon.write(file, frame)
        println("wrote $file")
    }
}

private class LiveViewer {
    private var profile: DeviceProfile = DeviceProfiles.default
    private val scenes = allScenes()
    private var scene: GlyphScene = scenes.first { it.supports(profile) }
    private var frame: GlyphFrame = GlyphFrame.blank(profile.surface)
    private var player = newPlayer()
    private val startNs = System.nanoTime()
    private var sceneStartMs = 0L

    private val status = JLabel()
    private val canvas = object : JPanel() {
        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            val cell = minOf(width, height) / (frame.surface.width.toInt() + 2)
            FrameImage.draw(g as Graphics2D, frame, cell, cell)
        }
    }.apply { preferredSize = Dimension(540, 540) }

    private fun sinceStartMs() = (System.nanoTime() - startNs) / 1_000_000

    private fun nowMs() = sinceStartMs() - sceneStartMs

    private fun newPlayer() = ScenePlayer(scene, profile.surface) { frame = it; canvas.repaint() }

    private fun switchScene(next: GlyphScene) {
        scene = next
        sceneStartMs = sinceStartMs()
        player = newPlayer()
        player.restart()
    }

    fun show() {
        val sceneBox = JComboBox(scenes.map { it.id }.toTypedArray()).apply {
            addActionListener { switchScene(scenes.first { it.id == selectedItem }.also { it.reset() }) }
        }
        val deviceBox = JComboBox(DeviceProfiles.all.map { it.displayName }.toTypedArray()).apply {
            addActionListener {
                profile = DeviceProfiles.all[selectedIndex]
                switchScene(scene.also { it.reset() })
            }
        }
        // Each action has a button and a key (Space also sends a release when let go).
        val actions = listOf<Triple<String, Int, () -> Unit>>(
            Triple("Press", KeyEvent.VK_SPACE) { player.send { GlyphEvent.Press(it) } },
            Triple("Long press", KeyEvent.VK_L) { player.send { GlyphEvent.LongPress(it) } },
            Triple("AOD tick", KeyEvent.VK_A) { player.send { GlyphEvent.AodTick(it) } },
            Triple("Restart", KeyEvent.VK_R) { switchScene(scene.also { it.reset() }) },
        )
        val controls = JPanel(FlowLayout(FlowLayout.LEFT)).apply {
            add(deviceBox); add(sceneBox)
            for ((label, _, run) in actions) add(JButton(label).apply { isFocusable = false; addActionListener { run() } })
        }

        JFrame("Glyphiq preview").apply {
            defaultCloseOperation = JFrame.EXIT_ON_CLOSE
            contentPane.background = Color.BLACK
            add(controls, BorderLayout.NORTH)
            add(canvas, BorderLayout.CENTER)
            add(status, BorderLayout.SOUTH)
            addKeyListener(object : KeyAdapter() {
                private var down = false
                override fun keyPressed(e: KeyEvent) {
                    if (e.keyCode == KeyEvent.VK_SPACE) { if (down) return; down = true }
                    actions.firstOrNull { it.second == e.keyCode }?.third?.invoke()
                }
                override fun keyReleased(e: KeyEvent) {
                    if (e.keyCode == KeyEvent.VK_SPACE) { down = false; player.send { GlyphEvent.Release(it) } }
                }
            })
            isFocusable = true
            pack()
            setLocationRelativeTo(null)
            isVisible = true
        }
        canvas.background = Color.BLACK

        Timer(16) {
            val interval = scene.frameIntervalMs
            if (interval > 0 || player.lastFrame == null) player.tick(nowMs())
            status.text = "  ${profile.displayName} · ${scene.title} · ${frame.litCount}/${profile.surface.leds.size} LEDs lit" +
                "   [Space] press  [L] long press  [A] AOD tick  [R] restart"
        }.start()
    }
}
