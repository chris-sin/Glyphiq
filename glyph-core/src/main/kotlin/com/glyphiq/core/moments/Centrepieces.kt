package com.glyphiq.core.moments

import com.glyphiq.core.render.MatrixCanvas
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What sits in the middle of a moment light. [AUTO] is the receiver for calls, the app's icon for
 * notifications (a speech bubble when the app has no usable icon) and the event's own symbol for
 * phone events. Only [picks] are offered; the event symbols come after NONE so saved indices stay.
 */
enum class Centre(val label: String, val pickable: Boolean = true) {
    AUTO("Auto"),
    ICON("App icon"),
    RECEIVER("Receiver"),
    BUBBLE("Bubble"),
    BELL("Bell"),
    HEART("Heart"),
    ENVELOPE("Envelope"),
    STAR("Star"),
    NONE("None"),
    LOCK("Lock", false),
    UNLOCK("Unlock", false),
    SHAKE("Shake", false),
    TORCH("Torch", false),
    ALARM("Alarm", false),
    SPEAKER("Speaker", false);

    companion object {
        val picks = entries.filter { it.pickable }
    }
}

/**
 * The centrepiece shapes, drawn as shapes and supersampled, so turning or scaling them is smooth
 * rather than jumping from LED to LED. Shapes are in emblem units: at scale 1 about 13 LEDs wide
 * (u, v in -6.5..6.5, v down). Glyphiq's own simple drawings.
 */
object Centrepieces {
    /**
     * Draws [shape] (not AUTO or NONE) centred on ([cx], [cy]) at [scale], turned by [angle]
     * radians. [icon] (size x size, 0..255, the app's icon in its middle [ICON_SPAN] LEDs) is used
     * for [Centre.ICON].
     */
    fun draw(canvas: MatrixCanvas, shape: Centre, icon: IntArray?, cx: Double, cy: Double, scale: Double, angle: Double, brightness: Int) {
        if (scale <= 0 || brightness <= 0) return
        val n = canvas.size
        val c = cos(-angle)
        val s = sin(-angle)
        val reach = (7.5 * scale).roundToInt() + 1
        for (y in (cy - reach).roundToInt()..(cy + reach).roundToInt()) for (x in (cx - reach).roundToInt()..(cx + reach).roundToInt()) {
            var sum = 0.0
            for (sy in 0 until SS) for (sx in 0 until SS) {
                val px = x - cx + (sx + 0.5) / SS - 0.5
                val py = y - cy + (sy + 0.5) / SS - 0.5
                val u = (px * c - py * s) / scale
                val v = (px * s + py * c) / scale
                sum += if (shape == Centre.ICON && icon != null) {
                    val ix = (canvas.center + u * ICON_SPAN / 13).roundToInt()
                    val iy = (canvas.center + v * ICON_SPAN / 13).roundToInt()
                    if (ix in 0 until n && iy in 0 until n) icon[iy * n + ix] / 255.0 else 0.0
                } else if (inside(shape, u, v)) 1.0 else 0.0
            }
            if (sum > 0) canvas.light(x, y, (brightness * sum / (SS * SS)).roundToInt())
        }
    }

    /** Whether ([u], [v]) is inside [shape]. */
    fun inside(shape: Centre, u: Double, v: Double): Boolean = when (shape) {
        Centre.RECEIVER -> receiver(u, v + 1.0)
        Centre.BUBBLE -> bubble(u, v)
        Centre.BELL -> bell(u, v)
        Centre.HEART -> heart(u, v)
        Centre.ENVELOPE -> envelope(u, v)
        Centre.STAR -> star(u, v)
        Centre.LOCK -> lock(u, v, open = false)
        Centre.UNLOCK -> lock(u, v, open = true)
        Centre.SHAKE -> shake(u, v)
        Centre.TORCH -> torch(u, v)
        Centre.ALARM -> alarm(u, v)
        Centre.SPEAKER -> speaker(u, v)
        else -> false
    }

    /** A handset: earpiece and mouthpiece on a curved grip. */
    private fun receiver(u: Double, v: Double): Boolean {
        val d = hypot(u - GRIP_X, v - GRIP_Y)
        var a = Math.toDegrees(atan2(v - GRIP_Y, u - GRIP_X))
        if (a < 0) a += 360
        if (a in GRIP_FROM..GRIP_TO && abs(d - GRIP_R) <= 0.85) return true
        for ((deg, side) in listOf(GRIP_FROM to -1, GRIP_TO to 1)) {
            val r = Math.toRadians(deg)
            val px = GRIP_X + GRIP_R * cos(r) + side * 0.4
            val py = GRIP_Y + GRIP_R * sin(r) + 1.5
            // A rounded cup below each end, tipped outward.
            val tip = Math.toRadians(side * -25.0)
            val du = u - px
            val dv = v - py
            val ru = du * cos(tip) - dv * sin(tip)
            val rv = du * sin(tip) + dv * cos(tip)
            if (hypot(max(abs(ru) - 1.5, 0.0), max(abs(rv) - 0.9, 0.0)) <= 0.6) return true
        }
        return false
    }

    /** A speech bubble: a rounded box with a tail at the lower left. */
    private fun bubble(u: Double, v: Double): Boolean {
        val box = hypot(max(abs(u) - 4.2, 0.0), max(abs(v + 1.0) - 2.4, 0.0)) <= 1.6
        val tail = v in 2.0..5.6 && u in -4.2..-0.4 && (u + 4.2) >= (v - 2.0)
        return box || tail
    }

    /** A bell: dome, flaring body, rim, clapper and a knob on top. */
    private fun bell(u: Double, v: Double): Boolean {
        val dome = v <= -1.5 && hypot(u, v + 1.5) <= 3.8
        val body = v in -1.5..3.0 && abs(u) <= 3.8 + (v + 1.5) * 0.45
        val rim = v in 3.0..4.1 && abs(u) <= 6.0
        val clapper = hypot(u, v - 5.3) <= 1.2
        val knob = hypot(u, v + 5.9) <= 0.9
        return dome || body || rim || clapper || knob
    }

    /** A heart (the classic curve (x² + y² − 1)³ = x²y³). */
    private fun heart(u: Double, v: Double): Boolean {
        val x = u / 5.0
        val y = -v / 5.0 + 0.15
        val a = x * x + y * y - 1
        return a * a * a - x * x * y * y * y <= 0
    }

    /** An envelope: an outline with the flap's V. */
    private fun envelope(u: Double, v: Double): Boolean {
        val outer = abs(u) <= 5.9 && abs(v) <= 4.1
        val inner = abs(u) <= 4.8 && abs(v) <= 3.0
        if (outer && !inner) return true
        return segment(u, v, -5.4, -3.6, 0.0, 0.8) <= 0.55 || segment(u, v, 5.4, -3.6, 0.0, 0.8) <= 0.55
    }

    /** A five-pointed star, a point up. */
    private fun star(u: Double, v: Double): Boolean {
        val r = hypot(u, v)
        val a = atan2(u, -v) // 0 = up
        val sector = 2 * PI / 5
        val k = ((a % sector) + sector) % sector / sector // 0..1 across a point
        val f = abs(k - 0.5) * 2 // 1 at a point, 0 between
        return r <= 2.7 + (6.2 - 2.7) * f * f
    }

    /** A padlock: body with a keyhole, and a shackle (raised on one side when [open]). */
    private fun lock(u: Double, v: Double, open: Boolean): Boolean {
        val body = rounded(u, v - 2.8, 4.2, 2.8, 0.8) && !(hypot(u, v - 2.2) <= 0.9 || (abs(u) <= 0.4 && v in 2.2..4.0))
        val cy = if (open) -2.6 else -1.0
        val arc = v <= cy && abs(hypot(u, v - cy) - 2.6) <= 0.45
        val leg = abs(abs(u) - 2.6) <= 0.45 && v in cy..0.0 && (!open || u < 0 || v <= cy + 0.6)
        return body || arc || leg
    }

    /** A phone outline with motion arcs on both sides. */
    private fun shake(u: Double, v: Double): Boolean {
        val outline = rounded(u, v, 2.6, 4.8, 0.8) && !rounded(u, v, 1.7, 3.9, 0.4)
        val a = abs(atan2(v, abs(u)))
        val arcs = abs(u) > 3.2 && a <= PI / 5 && (abs(hypot(u, v) - 4.6) <= 0.45 || abs(hypot(u, v) - 6.1) <= 0.45)
        return outline || arcs
    }

    /** A bright bulb with eight rays. */
    private fun torch(u: Double, v: Double): Boolean {
        val r = hypot(u, v)
        if (r <= 2.4) return true
        val k = atan2(v, u) / (PI / 4)
        return r in 3.6..6.0 && abs(k - Math.round(k)) * r * PI / 4 <= 0.5
    }

    /** An alarm clock: face, hands and two bells on top. */
    private fun alarm(u: Double, v: Double): Boolean {
        val cy = 0.8
        val face = abs(hypot(u, v - cy) - 4.4) <= 0.6
        val hands = segment(u, v, 0.0, cy, 0.0, cy - 2.8) <= 0.45 || segment(u, v, 0.0, cy, 2.0, cy + 1.0) <= 0.45
        val bells = v <= -3.6 && (hypot(u - 3.9, v + 4.4) <= 1.5 || hypot(u + 3.9, v + 4.4) <= 1.5)
        return face || hands || bells
    }

    /** A speaker with two sound waves. */
    private fun speaker(u: Double, v: Double): Boolean {
        val box = u in -5.6..-3.4 && abs(v) <= 1.6
        val cone = u in -3.4..-0.6 && abs(v) <= 1.6 + (u + 3.4) * 1.1
        val r = hypot(u + 0.6, v)
        val waves = u > 0 && abs(atan2(v, u + 0.6)) <= PI / 4 && (abs(r - 2.9) <= 0.5 || abs(r - 5.0) <= 0.5)
        return box || cone || waves
    }

    /** Inside a box of half sizes [w], [h] with corners rounded by [r]. */
    private fun rounded(u: Double, v: Double, w: Double, h: Double, r: Double) =
        hypot(max(abs(u) - (w - r), 0.0), max(abs(v) - (h - r), 0.0)) <= r

    private fun segment(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val t = (((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        return hypot(px - ax - t * dx, py - ay - t * dy)
    }

    /** The icon fills the middle ICON_SPAN LEDs of its own square (see the app's iconPixels). */
    private const val ICON_SPAN = 17.0
    private const val SS = 3

    // The receiver's grip: an arc (centre, radius, from/to degrees; 270 = straight up).
    private const val GRIP_X = 0.0
    private const val GRIP_Y = 4.2
    private const val GRIP_R = 7.0
    private const val GRIP_FROM = 222.0
    private const val GRIP_TO = 318.0
}
