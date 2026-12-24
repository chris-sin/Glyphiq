package com.glyphiq.core.moments

import com.glyphiq.core.moments.MomentLooks.look
import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.hourglass
import com.glyphiq.core.render.smooth
import com.glyphiq.core.render.vinyl
import com.glyphiq.core.render.window
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.SHAPE
import com.glyphiq.core.ringtone.ParamGroup.TIMING
import kotlin.math.PI

/** Playful moment looks: whole objects in motion, drawn in `render/Props.kt` (the volume uses them too). */
internal object PlayfulLooks {
    val hourglass = look(
        "hourglass", "Hourglass", "Glinting sand pours through an hourglass, then it flips over and starts again",
        MomentSection.PLAYFUL,
        LookParams.GLASS,
        EffectParam("pour", "Pour time", 1.5f, 6f, 3.4f, group = TIMING, unit = " s"),
        centre = false, pass = { pour(it) + FLIP_MS }, small = ::pouring, draw = ::pouring,
    )

    private fun pouring(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val pour = pour(m)
        val p = t % (pour + FLIP_MS)
        val drained = window(p, 0, pour)
        val flip = smooth(window(p, pour, pour + FLIP_MS))
        c.hourglass(1 - drained, drained, t, falling = drained < 1, glass = if (m.flag("glass")) 110 else 0, angle = PI * flip)
    }

    val vinyl = look(
        "vinyl", "Vinyl", "A clean record spins, a gap in its grooves turning round; the tonearm can swing in",
        MomentSection.PLAYFUL,
        EffectParam("rings", "Grooves", 1f, 3f, 2f, 1f, group = SHAPE),
        EffectParam.toggle("arm", "Tonearm", false, LOOK),
        EffectParam("rpm", "Spin", 20f, 80f, 45f, 1f, group = SHAPE, unit = " rpm"),
        centre = false, pass = { 3200 }, small = ::spinning, draw = ::spinning,
    )

    private fun spinning(c: MatrixCanvas, t: Long, m: MomentFrame) {
        val arm = if (m.flag("arm")) 0.4 * smooth(window(t, 0, 900)) else null
        c.vinyl(t / 60_000.0 * m.num("rpm"), 1.0, 0, arm, m.num("rings", 2f).toInt())
    }

    private const val FLIP_MS = 600L
    private fun pour(m: MomentFrame) = (m.num("pour") * 1000).toLong()
}
