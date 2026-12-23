package com.oxkrish.glyphiq.ringtone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.glyphiq.core.ringtone.TrimRange
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.MediaTransport
import com.oxkrish.glyphiq.ui.components.SectionCard
import com.oxkrish.glyphiq.ui.theme.NothingRed
import kotlin.math.roundToInt

private const val NUDGE_MS = 100.0

/** Step 1: the waveform with the part to use, its start and end, and the preview player. */
@Composable
internal fun TrimPane(composer: RingtoneComposer, input: RingtoneComposer.TrimInput) = StepColumn {
    val range = composer.trimRange
    val maxS = (composer.use.maxMs / 1000).roundToInt()
    SectionCard("Choose the part to use") {
        Waveform(
            input.peaks,
            input.durationMs,
            range,
            { composer.preview.positionMs },
            Modifier.fillMaxWidth().height(110.dp),
            onTap = composer.preview::seekTo,
        )
        RangeSlider(
            value = range.startMs.toFloat()..range.endMs.toFloat(),
            onValueChange = { composer.setTrim(it.start.toDouble(), it.endInclusive.toDouble()) },
            valueRange = 0f..input.durationMs.toFloat().coerceAtLeast(1f),
            enabled = !composer.busy,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TimeNudge("Start", range.startMs, composer::nudgeStart, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(RingtoneComposer.secs(range.lengthMs), style = MaterialTheme.typography.titleMedium)
                Text(
                    "of max $maxS s",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (range.lengthMs >= composer.use.maxMs) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TimeNudge("End", range.endMs, composer::nudgeEnd, Modifier.weight(1f), alignEnd = true)
        }
        TrimTransport(composer, range)
    }
    InfoNote(
        if (composer.use == RingtoneUse.RINGTONE) {
            "A ringtone can be up to $maxS s. Calls usually go to voicemail after 20–30 s, so a longer one is " +
                "rarely heard, and the phone loops a shorter one by itself. Tap the waveform to listen from there."
        } else {
            "A notification sound is best kept to a few seconds (up to $maxS s). Its lights play with each " +
                "notification while the screen is off. Tap the waveform to listen from there."
        },
    )
    NextButton("Use this part · ${RingtoneComposer.secs(range.lengthMs)}", !composer.busy, composer::confirmTrim)
}

@Composable
private fun TimeNudge(label: String, ms: Double, nudge: (Double) -> Unit, modifier: Modifier, alignEnd: Boolean = false) {
    Column(modifier, horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nudge(-NUDGE_MS) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "$label 0.1 s earlier")
            }
            Text(RingtoneComposer.fmt(ms), style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = { nudge(NUDGE_MS) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "$label 0.1 s later")
            }
        }
    }
}

/** Its own composable, so the moving playhead recomposes only the transport. */
@Composable
private fun TrimTransport(composer: RingtoneComposer, range: TrimRange) {
    val preview = composer.preview
    MediaTransport(
        playing = preview.playing,
        positionMs = preview.positionMs,
        startMs = range.startMs,
        endMs = range.endMs,
        loop = preview.loop,
        onPlayPause = preview::toggle,
        onStop = preview::stop,
        onSeek = preview::seekTo,
        onLoop = { preview.loop = it },
        enabled = preview.available && !composer.busy,
    )
}

/** Peaks as bars; the part outside the selection is dimmed; the line is the preview position. */
@Composable
private fun Waveform(
    peaks: FloatArray,
    durationMs: Double,
    range: TrimRange,
    positionMs: () -> Double, // read while drawing, so playback only redraws the line
    modifier: Modifier,
    onTap: (Double) -> Unit,
) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val head = NothingRed
    Canvas(
        modifier.pointerInput(durationMs) {
            detectTapGestures { o -> if (size.width > 0) onTap(o.x / size.width * durationMs) }
        },
    ) {
        if (peaks.isEmpty() || durationMs <= 0) return@Canvas
        val barW = size.width / peaks.size
        val mid = size.height / 2
        for (i in peaks.indices) {
            val tMs = (i + 0.5) / peaks.size * durationMs
            val h = maxOf(2f, peaks[i] * size.height * 0.95f)
            drawRect(
                color = if (tMs in range.startMs..range.endMs) on else off,
                topLeft = Offset(i * barW, mid - h / 2),
                size = Size(maxOf(1f, barW - 1f), h),
            )
        }
        val x = (positionMs() / durationMs * size.width).toFloat().coerceIn(0f, size.width)
        drawLine(head, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
    }
}
