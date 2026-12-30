package com.oxkrish.glyphiq.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A labelled slider that knows its default value:
 * - Dragging near the default snaps onto it, with a haptic tick (as Android's own settings do),
 *   so the default is easy to find again by feel. A small mark on the track shows where it is.
 * - A small reset button beside the value puts it back to the default; it is hidden while the
 *   value already is the default (its space stays, so the row doesn't jump).
 * - Stepped sliders give a light tick on every step.
 *
 * [step] > 0 makes a stepped slider (whole steps from [range]'s start); it ticks on the default
 * step without snapping.
 */
@Composable
fun DefaultSlider(
    label: String,
    value: Float,
    default: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 0f,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val atDefault = isDefault(value, default, range)
    val interaction = remember { MutableInteractionSource() }
    val dragging by interaction.collectIsDraggedAsState()
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onChange(default)
                },
                enabled = enabled && !atDefault,
                modifier = Modifier.size(32.dp).alpha(if (atDefault) 0f else 1f),
            ) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = "Reset $label",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                valueText,
                // Tabular digits, so the number doesn't wobble while dragging; brighter while dragging.
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = if (dragging || !enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
            )
        }
        val steps = if (step > 0f) (((range.endInclusive - range.start) / step).roundToInt() - 1).coerceAtLeast(0) else 0
        NothingSlider(
            value = value,
            onValueChange = { raw ->
                var v = if (step > 0f) range.start + ((raw - range.start) / step).roundToInt() * step else raw
                if (step <= 0f && abs(v - default) <= (range.endInclusive - range.start) * SNAP) v = default
                v = v.coerceIn(range.start, range.endInclusive)
                when {
                    // A firm tick when the value arrives on the default, a light one per step.
                    isDefault(v, default, range) && !atDefault -> haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    step > 0f && abs(v - value) >= step / 2 -> haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                }
                onChange(v)
            },
            valueRange = range,
            enabled = enabled,
            steps = steps,
            marker = default,
            interaction = interaction,
            label = label,
            valueText = valueText,
        )
    }
}

/**
 * The app's slider, in Nothing's style: a thin track, a round thumb that grows while held, step
 * dots only when there are few steps, and an optional [marker] (e.g. the default) on the track.
 * Behaviour (dragging, tapping, accessibility, keyboard) is Material's [Slider]. [label] and [valueText] are for
 * screen readers: what it sets, and its value in words.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NothingSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    steps: Int = 0,
    marker: Float? = null,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    label: String,
    valueText: String,
) {
    val dragging by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scheme = MaterialTheme.colorScheme
    val active = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = 0.38f)
    val inactive = scheme.onSurface.copy(alpha = if (enabled) 0.16f else 0.08f)
    val markColor = scheme.onSurfaceVariant.copy(alpha = if (enabled) 0.7f else 0.3f)
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.height(THUMB_BOX).semantics {
            contentDescription = label
            stateDescription = valueText
        },
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        interactionSource = interaction,
        thumb = {
            val size by animateDpAsState(if (dragging || pressed) 24.dp else 16.dp, spring(), label = "thumb")
            Box(Modifier.size(THUMB_BOX), contentAlignment = Alignment.Center) {
                Box(Modifier.size(size).background(active, CircleShape))
            }
        },
        track = {
            Canvas(Modifier.fillMaxWidth().height(THUMB_BOX)) {
                val y = size.height / 2
                val stroke = TRACK.toPx()
                val at = ((value - valueRange.start) / span).coerceIn(0f, 1f) * size.width
                drawLine(inactive, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
                if (at > 0f) drawLine(active, Offset(0f, y), Offset(at, y), stroke, StrokeCap.Round)
                // Step dots only when they help: dozens of dots just look like a dotted line.
                if (steps in 1..MAX_DOTS) {
                    for (i in 0..steps + 1) {
                        val x = size.width * i / (steps + 1)
                        drawCircle(if (x <= at) scheme.onPrimary.copy(alpha = 0.6f) else markColor, 1.5.dp.toPx(), Offset(x, y))
                    }
                }
                marker?.let { m ->
                    val x = ((m - valueRange.start) / span).coerceIn(0f, 1f) * size.width
                    val h = 6.dp.toPx()
                    drawLine(markColor, Offset(x, y - h - stroke / 2), Offset(x, y - stroke), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(markColor, Offset(x, y + stroke), Offset(x, y + h + stroke / 2), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        },
    )
}

private val THUMB_BOX = 28.dp
private val TRACK = 4.dp
private const val MAX_DOTS = 12

/** Share of the range around the default that snaps onto it. */
private const val SNAP = 0.03f

private fun isDefault(value: Float, default: Float, range: ClosedFloatingPointRange<Float>) =
    abs(value - default) <= (range.endInclusive - range.start) * 1e-4f
