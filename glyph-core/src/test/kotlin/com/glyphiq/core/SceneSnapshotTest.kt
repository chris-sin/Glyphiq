package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scenes.Scenes
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Golden snapshots: each scene is rendered at fixed times and compared with a text file in
 * src/test/snapshots. A changed LED fails the test and the diff shows where.
 *
 * Accept intended changes with:  ./gradlew :glyph-core:test -Psnapshot.record
 */
class SceneSnapshotTest {

    private val surface = DeviceProfiles.PHONE_3.surface
    private val record = System.getProperty("snapshot.record") == "true"
    private val dir = File(System.getProperty("snapshot.dir") ?: "src/test/snapshots")

    @Test
    fun pulse() = check("pulse", times = listOf(0, 600, 1200), events = listOf(GlyphEvent.Press(500)))

    @Test
    fun counter() = check(
        "counter",
        times = listOf(0, 100),
        events = listOf(GlyphEvent.Press(10), GlyphEvent.Press(20), GlyphEvent.Press(30)),
    )

    @Test
    fun marquee() = check("marquee", times = listOf(0, 900, 1800))

    @Test
    fun levels() = check("levels", times = listOf(0))

    @Test
    fun `scenes are deterministic`() {
        for (id in Scenes.ids) {
            val a = ScenePlayer.record(Scenes.create(id), surface, 2000)
            val b = ScenePlayer.record(Scenes.create(id), surface, 2000)
            assertEquals("$id rendered differently on a second run", a, b)
        }
    }

    private fun check(id: String, times: List<Long>, events: List<GlyphEvent> = emptyList()) {
        val scene = Scenes.create(id)
        val step = 10L
        val frames = ScenePlayer.record(scene, surface, times.max(), step, events)
        val actual = times.joinToString("\n") { t -> "@${t}ms\n" + frames[(t / step).toInt()].toAscii() }

        val file = File(dir, "$id.txt")
        if (record || !file.exists()) {
            file.parentFile.mkdirs()
            file.writeText(actual)
            if (!record) fail("Wrote new snapshot ${file.path}; review it and run again")
            return
        }
        assertEquals("Snapshot ${file.name} changed (record with -Psnapshot.record)", file.readText(), actual)
    }

}
