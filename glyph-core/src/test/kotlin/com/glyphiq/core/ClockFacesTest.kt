package com.glyphiq.core

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.render.BigDigits
import com.glyphiq.core.render.BoldDigits
import com.glyphiq.core.render.DigitFont
import com.glyphiq.core.render.SlimDigits
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.scenes.faces.FaceScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * The always-on clock faces: every letter and digit lands on real LEDs (nothing is cut by the
 * round edge) at every minute of the day, on every day of a year, with every option; each face
 * follows the clock and stays still between minutes. `GLYPH_PRINT_FACES=1` prints each face.
 */
class ClockFacesTest {
    /** Every matrix: the Phone (3)'s faces and the Phone (4a) Pro's small layouts. */
    private val surfaces = DeviceProfiles.all.map { it.surface }
    private var surface = surfaces.first()

    /** Runs [block] once per matrix. */
    private fun onEvery(block: () -> Unit) = surfaces.forEach { surface = it; block() }
    private val day = 86_400_000L
    private val ANALOG = setOf("face-dial", "face-sweep")
    private val faces = Scenes.faceIds

    private fun face(id: String, values: Map<String, Int> = emptyMap(), h24: Boolean = true) =
        (Scenes.create(id) as FaceScene).apply {
            systemH24 = h24
            values.forEach { (k, v) -> setOption(k, v) }
        }

    /** Every combination of the face's own options (not Brightness). */
    private fun combos(id: String): List<Map<String, Int>> =
        (Scenes.create(id) as ToyScene).options.filter { it.key != ToyScene.BRIGHTNESS.key }
            .fold(listOf(emptyMap())) { acc, o -> acc.flatMap { m -> o.samples.map { m + (o.key to it) } } }

    private fun render(f: FaceScene, wall: Long, events: List<GlyphEvent> = emptyList(), at: Long = 0) =
        f.run {
            reset()
            onEvent(GlyphEvent.Clock(0, wall))
            events.forEach(::onEvent)
            render(surface, at)
        }

    @Test fun `no text is cut by the edge at any minute, with any option`() = onEvery {
        val lost = mutableListOf<String>()
        val situations = listOf(
            emptyList(),
            listOf(GlyphEvent.Battery(0, 100, true), GlyphEvent.NextAlarm(0, 23 * 3_600_000L + 59 * 60_000L)),
            listOf(GlyphEvent.Battery(0, 100, false), GlyphEvent.NextAlarm(0, 5 * day)),
            listOf(GlyphEvent.Battery(0, 3, true), GlyphEvent.NextAlarm(0, null)),
        )
        for (id in faces) for (values in combos(id)) for (h24 in listOf(true, false)) for (events in situations) {
            val f = face(id, values, h24)
            for (minute in 0 until 24 * 60) {
                render(f, minute * 60_000L, events)
                if (f.lostText > 0) lost += "${surface.width.toInt()}: $id $values h24=$h24 at ${minute / 60}:${minute % 60}: ${f.lostText} LEDs"
            }
        }
        assertTrue(lost.take(20).joinToString("\n"), lost.isEmpty())
    }

    @Test fun `no date is cut by the edge on any day`() = onEvery {
        val start = LocalDate.of(2027, 1, 1).toEpochDay() * day
        for (id in faces) for (values in combos(id)) {
            val f = face(id, values)
            for (d in 0 until 366) {
                render(f, start + d * day + 23 * 3_600_000L + 58 * 60_000L)
                assertEquals("${surface.width.toInt()}: $id $values on day $d", 0, f.lostText)
            }
        }
    }

    @Test fun `every face follows the clock and keeps still within a minute`() = onEvery {
        for (id in faces) {
            val evening = 23 * 3_600_000L + 59 * 60_000L
            // On 13×13 a hand moves about half an LED a minute: analog faces show the time to a few minutes.
            val step = if ((surface as MatrixSurface).compact && id in ANALOG) 5 * 60_000L else 60_000L
            assertNotEquals("$id at midnight", render(face(id), evening + 60_000 - step).toIntArray().toList(), render(face(id), evening + 60_000).toIntArray().toList())
            val early = render(face(id), evening, at = 0).toIntArray().toList()
            val late = render(face(id), evening, at = 50_000).toIntArray().toList()
            assertEquals("$id moves within a minute", early, late)
        }
    }

    @Test fun `every digit of each font is its own`() {
        for (font in listOf<DigitFont>(BigDigits, SlimDigits, BoldDigits)) {
            val glyphs = ('0'..'9').map { font.pixels(it.toString(), 0, 10.0) }
            assertEquals(10, glyphs.toSet().size)
            for (g in glyphs) assertTrue(g.all { (x, y) -> y in 0 until font.glyphHeight && x - g.minOf { it.first } < font.glyphWidth })
        }
    }

    @Test fun `print faces`() {
        if (System.getenv("GLYPH_PRINT_FACES") != "1") return
        val at = LocalDate.of(2026, 12, 23).toEpochDay() * day + 21 * 3_600_000L + 47 * 60_000L
        surfaces.forEach { s ->
            surface = s
            // On 13×13 a face's pages take turns by the minute.
            for (id in faces) for (minute in if ((s as MatrixSurface).compact) 0..4 else 0..0) {
                val f = render(face(id), at + minute * 60_000L, listOf(GlyphEvent.Battery(0, 64, false), GlyphEvent.NextAlarm(0, at + 9 * 3_600_000L)))
                println("== $id +$minute\n${f.toAscii()}")
            }
        }
    }

    @Test fun `an alarm after a clock change shows its own local time`() = onEvery {
        val hour = 3_600_000
        // Asked in winter time (UTC+1) for 07:00 in summer time (UTC+2), i.e. 05:00 UTC: as an alarm at 06:00 UTC without the change.
        fun shown(at: Long, offset: Int?) = face("face-alarm").run {
            reset()
            onEvent(GlyphEvent.Clock(0, 20L * hour, hour))
            onEvent(GlyphEvent.NextAlarm(0, at, offset))
            alarmForTest()
        }
        assertEquals(shown(day + 6L * hour, null), shown(day + 5L * hour, 2 * hour))
    }
}
