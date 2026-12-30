package com.oxkrish.glyphiq.ringtone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glyphiq.core.ringtone.VideoLights
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.NothingSlider
import com.oxkrish.glyphiq.ui.components.SectionCard
import kotlin.math.roundToInt

/**
 * The Frame step: a still of the video with the circle that goes onto the matrix (drag to move,
 * pinch to zoom), what the matrix makes of it beside a slider to pick the still, and the video
 * look settings, tuned on the still before the whole part is read.
 */
@Composable
internal fun FramePane(composer: RingtoneComposer) = StepColumn {
    val range = composer.trimRange
    val step = composer.frameStep
    SectionCard("Frame the picture", trailing = {
        TextButton(onClick = step::resetCrop, enabled = step.still != null) { Text("Fit") }
    }) {
        CropView(step, Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GlyphSurfacePreview({ step.stillFrame }, composer.surface, Modifier.width(120.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("On the matrix", style = MaterialTheme.typography.titleSmall)
                NoteText("Drag the circle to move it, pinch to zoom. Simple, bright shapes read best on 489 dots.")
            }
        }
        Text("Still from ${RingtoneComposer.fmt(step.stillMs)}", style = MaterialTheme.typography.labelLarge)
        NothingSlider(
            value = step.stillMs.toFloat(),
            onValueChange = { composer.loadStill(it.toDouble()) },
            valueRange = range.startMs.toFloat()..range.endMs.toFloat().coerceAtLeast(range.startMs.toFloat() + 1f),
            label = "Still",
            valueText = RingtoneComposer.fmt(step.stillMs),
        )
    }
    GroupPanel { MirrorRow(composer) }
    VideoLookCard(step)
    InfoNote(
        "The matrix shows brightness only, in a circle of 489 dots. Outline and Two-tone help busy or " +
            "low-contrast videos. Fast cuts are softened, so the lights never strobe.",
    )
    NextButton("Use this framing", !composer.busy, composer::confirmFrame)
}

/** The video's look settings, in the Frame step and in Lights. */
@Composable
internal fun VideoLookCard(step: FrameStep) =
    EffectSettingsCard(VideoLights, step.values, step::setParam, step::resetParams)

/** The still with everything outside the circle dimmed. The crop is read while drawing only. */
@Composable
private fun CropView(step: FrameStep, modifier: Modifier) {
    val bmp = step.still
    if (bmp == null) {
        Box(modifier.height(220.dp), contentAlignment = Alignment.Center) {
            Text("Loading the picture…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val image = remember(bmp) { bmp.asImageBitmap() }
    val ring = MaterialTheme.colorScheme.primary
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ratio = bmp.width.toFloat() / bmp.height
        val w = minOf(maxWidth, 420.dp * ratio)
        Canvas(
            Modifier
                .width(w)
                .aspectRatio(ratio)
                .clip(MaterialTheme.shapes.medium)
                .pointerInput(bmp) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val k = bmp.width / size.width.toDouble()
                        step.moveCrop(pan.x * k, pan.y * k, zoom.toDouble())
                    }
                },
        ) {
            drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            val c = step.crop
            val r = (c.size * minOf(size.width, size.height) / 2).toFloat()
            val centre = Offset((c.cx * size.width).toFloat(), (c.cy * size.height).toFloat())
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addOval(Rect(centre, r))
            }
            drawPath(outside, Color.Black.copy(alpha = 0.6f))
            drawCircle(ring, r, centre, style = Stroke(2.dp.toPx()))
        }
    }
}
