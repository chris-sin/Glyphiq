package com.oxkrish.glyphiq.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Glyphiq's own line icons, drawn here (not taken from any app) in the thin, round-capped Nothing style. */
object GlyphiqIcons {

    /**
     * Settings: a thin wheel with 12 short rounded teeth and three spokes to a small hub, like a
     * watch gear. Tinted by [androidx.compose.material3.Icon].
     */
    val Gear: ImageVector by lazy {
        val c = 12f
        ImageVector.Builder("GlyphiqGear", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round) {
                circle(c, c, RIM)
                circle(c, c, HUB)
                for (i in 0 until TEETH) ray(c, c, i * 360f / TEETH, TOOTH_IN, TOOTH_OUT)
                for (a in listOf(0f, 120f, 240f)) ray(c, c, a, HUB, RIM)
            }
        }.build()
    }

    /** Settings of what's on show: three sliders with round knobs at different places. */
    val Tune: ImageVector by lazy {
        ImageVector.Builder("GlyphiqTune", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                for ((y, knob) in listOf(6f to 15.5f, 12f to 8.5f, 18f to 13f)) {
                    moveTo(3.5f, y)
                    lineTo(knob - 2.4f, y)
                    moveTo(knob + 2.4f, y)
                    lineTo(20.5f, y)
                    circle(knob, y, 2.4f)
                }
            }
        }.build()
    }

    /** Battery lights: an upright cell with a bolt. */
    val Battery: ImageVector by lazy {
        ImageVector.Builder("GlyphiqBattery", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 2.8f)
                lineTo(14.5f, 2.8f)
                moveTo(8f, 4.8f)
                lineTo(16f, 4.8f)
                quadTo(17.5f, 4.8f, 17.5f, 6.3f)
                lineTo(17.5f, 19.7f)
                quadTo(17.5f, 21.2f, 16f, 21.2f)
                lineTo(8f, 21.2f)
                quadTo(6.5f, 21.2f, 6.5f, 19.7f)
                lineTo(6.5f, 6.3f)
                quadTo(6.5f, 4.8f, 8f, 4.8f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12.8f, 7.6f)
                lineTo(9.4f, 13.4f)
                lineTo(11.8f, 13.4f)
                lineTo(11.2f, 18.4f)
                lineTo(14.6f, 12.4f)
                lineTo(12.2f, 12.4f)
                close()
            }
        }.build()
    }

    /** Notification lights: a bell with dots of light around it. */
    val Bell: ImageVector by lazy {
        ImageVector.Builder("GlyphiqBell", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
                moveTo(7f, 16.5f)
                lineTo(7f, 11f)
                quadTo(7f, 6f, 12f, 6f)
                quadTo(17f, 6f, 17f, 11f)
                lineTo(17f, 16.5f)
                lineTo(18.5f, 18f)
                lineTo(5.5f, 18f)
                close()
                moveTo(10.2f, 20.4f)
                quadTo(12f, 21.8f, 13.8f, 20.4f)
            }
            path(fill = SolidColor(Color.Black)) {
                for ((x, y) in listOf(3f to 9f, 21f to 9f, 4.2f to 4.5f, 19.8f to 4.5f)) circle(x, y, 1.1f)
            }
        }.build()
    }

    /** Call lights: a handset with dots ringing out from it. Glyphiq's own drawing. */
    val Call: ImageVector by lazy {
        ImageVector.Builder("GlyphiqCall", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
                // Earpiece top left, a curved grip, mouthpiece bottom right.
                moveTo(5.5f, 4.5f)
                lineTo(8.5f, 4.5f)
                lineTo(10f, 8.5f)
                lineTo(8f, 10f)
                quadTo(9.5f, 13.5f, 14f, 16f)
                lineTo(15.5f, 14f)
                lineTo(19.5f, 15.5f)
                lineTo(19.5f, 18.5f)
                quadTo(19.5f, 20f, 18f, 20f)
                quadTo(4f, 19f, 4f, 6f)
                quadTo(4f, 4.5f, 5.5f, 4.5f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                for ((x, y) in listOf(14.5f to 3.5f, 17.5f to 6.5f, 20.5f to 9.5f)) circle(x, y, 1.1f)
            }
        }.build()
    }

    /** The Glyph tab: a diamond of nine square dots, a little piece of the matrix. */
    val Matrix: ImageVector by lazy {
        val cell = 3.4f
        val half = 1.45f
        ImageVector.Builder("GlyphiqMatrix", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                for (dx in -2..2) for (dy in -2..2) {
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 2 || (dx + dy) % 2 != 0) continue
                    val x = 12 + dx * cell
                    val y = 12 + dy * cell
                    moveTo(x - half, y - half)
                    lineTo(x + half, y - half)
                    lineTo(x + half, y + half)
                    lineTo(x - half, y + half)
                    close()
                }
            }
        }.build()
    }

    /** A video: a rounded frame with a play triangle (for "Make from a video"). */
    val Video: ImageVector by lazy {
        ImageVector.Builder("GlyphiqVideo", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 5.5f); lineTo(18.5f, 5.5f)
                arcTo(2f, 2f, 0f, false, true, 20.5f, 7.5f); lineTo(20.5f, 16.5f)
                arcTo(2f, 2f, 0f, false, true, 18.5f, 18.5f); lineTo(5.5f, 18.5f)
                arcTo(2f, 2f, 0f, false, true, 3.5f, 16.5f); lineTo(3.5f, 7.5f)
                arcTo(2f, 2f, 0f, false, true, 5.5f, 5.5f); close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(10f, 9f); lineTo(15.5f, 12f); lineTo(10f, 15f); close()
            }
        }.build()
    }

    /** Animations: a ball's bouncing path in dots, growing towards the ball: the classic sign of motion. */
    val Animation: ImageVector by lazy {
        ImageVector.Builder("GlyphiqAnimation", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                val dots = 7
                for (i in 0 until dots) {
                    val t = i / (dots - 1f)
                    circle(3.5f + 15f * t, 18.5f - 13f * sin(PI.toFloat() * (0.15f + 0.85f * t)), 1f + 1.7f * t * t)
                }
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(3f, 22.2f)
                lineTo(21f, 22.2f)
            }
        }.build()
    }

    /** Designs: a heart drawn in dots, as a design is drawn on the matrix. */
    val Design: ImageVector by lazy {
        ImageVector.Builder("GlyphiqDesign", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                listOf(".X.X.", "XXXXX", "XXXXX", ".XXX.", "..X..").forEachIndexed { y, row ->
                    row.forEachIndexed { x, c -> if (c == 'X') circle(4f + 4f * x, 4f + 4f * y, 1.6f) }
                }
            }
        }.build()
    }

    /** Screen lights: a phone, its screen lit by a small spark. */
    val Phone: ImageVector by lazy {
        ImageVector.Builder("GlyphiqPhone", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
                moveTo(8.5f, 2.8f); lineTo(15.5f, 2.8f)
                arcTo(2f, 2f, 0f, false, true, 17.5f, 4.8f); lineTo(17.5f, 19.2f)
                arcTo(2f, 2f, 0f, false, true, 15.5f, 21.2f); lineTo(8.5f, 21.2f)
                arcTo(2f, 2f, 0f, false, true, 6.5f, 19.2f); lineTo(6.5f, 4.8f)
                arcTo(2f, 2f, 0f, false, true, 8.5f, 2.8f); close()
                moveTo(10.8f, 18.4f); lineTo(13.2f, 18.4f)
            }
            path(fill = SolidColor(Color.Black)) {
                val (cx, cy, r) = Triple(12f, 10.5f, 3.6f)
                val w = r * 0.22f
                moveTo(cx, cy - r)
                quadTo(cx + w, cy - w, cx + r, cy)
                quadTo(cx + w, cy + w, cx, cy + r)
                quadTo(cx - w, cy + w, cx - r, cy)
                quadTo(cx - w, cy - w, cx, cy - r)
                close()
            }
        }.build()
    }

    /** Progress indicators: a ring filling up. */
    val Progress: ImageVector by lazy {
        ImageVector.Builder("GlyphiqProgress", 24.dp, 24.dp, 24f, 24f).apply {
            // Three quarters full, and the last quarter as dots.
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                for (a in listOf(3.6f, 4.15f)) {
                    moveTo(12f + 8.5f * cos(a), 12f + 8.5f * sin(a)); lineToRelative(0.01f, 0f)
                }
            }
        }.build()
    }

    /** Volume and torch: a speaker sending out two sound waves. */
    val Volume: ImageVector by lazy {
        ImageVector.Builder("GlyphiqVolume", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
                moveTo(3.5f, 9.5f); lineTo(7f, 9.5f); lineTo(11.5f, 5.5f); lineTo(11.5f, 18.5f); lineTo(7f, 14.5f); lineTo(3.5f, 14.5f); close()
                for (r in listOf(3.5f, 7f)) {
                    moveTo(12f + r * cos(-0.9f), 12f + r * sin(-0.9f))
                    arcTo(r, r, 0f, false, true, 12f + r * cos(0.9f), 12f + r * sin(0.9f))
                }
            }
        }.build()
    }

    /** Canvas: a dotted circle with a pen stroke across it, drawing on the matrix. */
    val Canvas: ImageVector by lazy {
        ImageVector.Builder("GlyphiqCanvas", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                for (i in 0 until 12) {
                    val a = 2 * PI.toFloat() * i / 12
                    circle(12f + 9.5f * cos(a), 12f + 9.5f * sin(a), 1.1f)
                }
            }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(7.5f, 16.5f)
                lineTo(16.5f, 7.5f)
            }
        }.build()
    }

    /** Undo and redo: a hooked arrow, back to the left or on to the right. */
    val Undo: ImageVector by lazy { hookArrow("GlyphiqUndo", mirror = false) }
    val Redo: ImageVector by lazy { hookArrow("GlyphiqRedo", mirror = true) }

    private fun hookArrow(name: String, mirror: Boolean): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            fun x(v: Float) = if (mirror) 24f - v else v
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(x(8.5f), 5f)
                lineTo(x(4f), 9.5f)
                lineTo(x(8.5f), 14f)
                moveTo(x(4f), 9.5f)
                lineTo(x(14.5f), 9.5f)
                for (i in 1..12) {
                    val a = -PI.toFloat() / 2 + PI.toFloat() * i / 12
                    lineTo(x(14.5f + 5f * cos(a)), 14.5f + 5f * sin(a))
                }
                lineTo(x(8f), 19.5f)
            }
        }.build()

    /** Music visualizer: level bars of different heights, like the lights following a song. */
    val Levels: ImageVector by lazy {
        ImageVector.Builder("GlyphiqLevels", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                for ((x, h) in listOf(4.5f to 4f, 8.25f to 10f, 12f to 15f, 15.75f to 8f, 19.5f to 12f)) {
                    moveTo(x, 12 - h / 2)
                    lineTo(x, 12 + h / 2)
                }
            }
        }.build()
    }

    /** The Sounds tab: a note with two sound waves rising from it. */
    val Ringtone: ImageVector by lazy {
        ImageVector.Builder("GlyphiqRingtone", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) { circle(14.6f, 16.6f, 2.9f) }
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(17.5f, 16.6f)
                lineTo(17.5f, 5.2f)
                lineTo(20.2f, 5.2f)
                arc(14.0f, 15.0f, 5.6f, 195f, 262f)
                arc(14.0f, 15.0f, 9.2f, 195f, 255f)
            }
        }.build()
    }

    private fun PathBuilder.arc(cx: Float, cy: Float, r: Float, fromDeg: Float, toDeg: Float) {
        val steps = 12
        for (i in 0..steps) {
            val a = (fromDeg + (toDeg - fromDeg) * i / steps) * PI.toFloat() / 180f
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }

    // As in Nothing's Glyph app: a big thin ring with short round nubs.
    private const val RIM = 7.2f
    private const val HUB = 1.8f
    private const val TOOTH_IN = 8.4f
    private const val TOOTH_OUT = 9.6f
    private const val TEETH = 12

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, isMoreThanHalf = true, isPositiveArc = false, dx1 = 2 * r, dy1 = 0f)
        arcToRelative(r, r, 0f, isMoreThanHalf = true, isPositiveArc = false, dx1 = -2 * r, dy1 = 0f)
        close()
    }

    private fun PathBuilder.ray(cx: Float, cy: Float, degrees: Float, from: Float, to: Float) {
        val a = degrees * PI.toFloat() / 180f
        moveTo(cx + cos(a) * from, cy + sin(a) * from)
        lineTo(cx + cos(a) * to, cy + sin(a) * to)
    }
}
