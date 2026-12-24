package com.glyphiq.core

import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.SmallText
import com.glyphiq.core.render.TextFont
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.scenes.TextScene
import com.glyphiq.core.scenes.TextStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Letters on the Phone (4a) Pro's 13×13 matrix: whole LEDs, whole letters. */
class SmallTextTest {
    private val surface = DeviceProfiles.PHONE_4A_PRO.surface as MatrixSurface

    @Before fun fonts() { TextRasterizers.platform = AwtTextRasterizer }
    @After fun noFonts() { TextRasterizers.platform = null }

    @Test
    fun `every letter is on or off and fits the circle, in every font`() {
        for (font in TextFont.entries) for (c in ('A'..'Z') + ('0'..'9') + "!?&.,-+/%'".toList()) {
            for (size in SmallText.Size.entries) {
                val b = SmallText.render(c.toString(), font, size)
                assertTrue("$font $c $size lights", b.coverage.any { it == 1f })
                assertTrue("$font $c $size is crisp", b.coverage.all { it == 0f || it == 1f })
            }
            val lit = SmallText.render(c.toString(), font, SmallText.Size.BIG).coverage.count { it == 1f }
            val shown = TextScene(c.toString(), TextStyle.ONE_BY_ONE, 5, font).render(surface, 100)
            assertEquals("$font $c is whole", lit, shown.litCount)
            val four = TextScene("$c$c$c$c", TextStyle.FOUR_UP, 5, font).render(surface, 100)
            assertEquals("$font $c is whole four times", 4 * SmallText.render(c.toString(), font, SmallText.Size.QUARTER).coverage.count { it == 1f }, four.litCount)
        }
    }

    @Test
    fun `other scripts come from the platform's font, cut crisp, and accents are dropped`() {
        val zh = SmallText.render("Ж", TextFont.SANS, SmallText.Size.LINE)
        assertTrue(zh.coverage.any { it == 1f } && zh.coverage.all { it == 0f || it == 1f })
        assertTrue(SmallText.render("é", TextFont.SANS, SmallText.Size.LINE).coverage.contentEquals(SmallText.render("E", TextFont.SANS, SmallText.Size.LINE).coverage))
    }

    @Test
    fun `text looks are lit from the first frame, for names of any length`() {
        for (look in MomentLooks.all.filter { it.named && it.id != "rain" }) for ((a, b) in listOf("Jo" to "", "Lili" to "O'Neil", "Alexandra Maria" to "Lopez-Fernandez", "" to "")) {
            for (rtl in listOf(false, true)) {
                val s = MomentScene(look, look.defaults().with("intro", 0f), Moment(MomentKind.CALL, a, b, rtl = rtl), surface)
                if (a.isNotEmpty()) assertTrue("${look.id} \"$a $b\" starts lit", s.render(surface, 0).litCount >= 3)
                for (t in 0L..30_000L step 170) s.render(surface, t)
            }
        }
    }
}
