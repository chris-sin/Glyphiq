package com.oxkrish.glyphiq.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToLong

/**
 * The app's one media player control, used wherever the user plays audio (ringtone composer,
 * trim preview): play/pause, a seek bar with the time, stop, and loop.
 *
 * The bar covers [startMs]..[endMs] (e.g. just the trimmed selection); times show from
 * [startMs]. Stop pauses and goes back to [startMs] (the owner does that in [onStop]).
 */
@Composable
fun MediaTransport(
    playing: Boolean,
    positionMs: Double,
    endMs: Double,
    loop: Boolean,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Double) -> Unit,
    onLoop: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    startMs: Double = 0.0,
    enabled: Boolean = true,
) {
    val span = (endMs - startMs).toFloat().coerceAtLeast(1f)
    val at = (positionMs - startMs).toFloat().coerceIn(0f, span)
    // Everything sits on one centre line: the buttons' centres and the seek track. The times hang
    // under the track, balanced by an equal empty band above it.
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(onClick = onPlayPause, enabled = enabled, modifier = Modifier.size(48.dp)) {
            TransportGlyph(
                if (playing) TransportIcon.PAUSE else TransportIcon.PLAY,
                if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                if (playing) "Pause" else "Play",
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Spacer(Modifier.height(TIME_BAND))
            NothingSlider(
                value = at,
                onValueChange = { onSeek(startMs + it) },
                valueRange = 0f..span,
                enabled = enabled,
                modifier = Modifier.height(32.dp),
                label = "Position",
                valueText = "${clock(at.toDouble())} of ${clock(span.toDouble())}",
            )
            Row(Modifier.height(TIME_BAND).padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
                val style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Text(clock(at.toDouble()), style = style, color = color)
                Spacer(Modifier.weight(1f))
                Text(clock(span.toDouble()), style = style, color = color)
            }
        }
        IconButton(onClick = onStop, enabled = enabled) {
            TransportGlyph(TransportIcon.STOP, MaterialTheme.colorScheme.onSurface, "Stop", iconSize = 18.dp)
        }
        LoopButton(loop, onLoop, enabled)
    }
}

/** Height of the times under the seek track (and of the matching empty band above it). */
private val TIME_BAND = 14.dp

/**
 * Repeat-one, as music players show it: the repeat arrows with a small "1" in subscript (this
 * clip again and again), highlighted with a dot underneath when on.
 */
@Composable
private fun LoopButton(loop: Boolean, onLoop: (Boolean) -> Unit, enabled: Boolean) {
    IconToggleButton(
        checked = loop,
        onCheckedChange = onLoop,
        enabled = enabled,
        colors = IconButtonDefaults.iconToggleButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            checkedContentColor = MaterialTheme.colorScheme.primary,
        ),
    ) {
        // The arrows stay on the centre line; the subscript "1" and the "on" dot hang off it.
        Box(contentAlignment = Alignment.Center) {
            Icon(RepeatIcon, if (loop) "Repeat: on" else "Repeat: off", Modifier.size(22.dp))
            Text(
                "1",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = LocalContentColor.current,
                modifier = Modifier.offset(x = 10.dp, y = 7.dp),
            )
            Box(Modifier.offset(y = 16.dp).size(4.dp).alpha(if (loop) 1f else 0f).background(LocalContentColor.current, CircleShape))
        }
    }
}

/** Material's "repeat" icon (Apache 2.0): not in material-icons-core. */
private val RepeatIcon: ImageVector = ImageVector.Builder("Repeat", 24.dp, 24.dp, 24f, 24f)
    .addPath(
        PathParser().parsePathString("M7,7h10v3l4,-4 -4,-4v3H5v6h2V7zM17,17H7v-3l-4,4 4,4v-3h12v-6h-2v4z").toNodes(),
        fill = SolidColor(Color.Black),
    )
    .build()

/** m:ss.s */
private fun clock(ms: Double): String {
    val tenths = (ms.coerceAtLeast(0.0) / 100).roundToLong()
    return "%d:%02d.%d".format(tenths / 600, tenths / 10 % 60, tenths % 10)
}

private enum class TransportIcon { PLAY, PAUSE, STOP }

/** Play, pause and stop, drawn (the core icon set has no pause or stop). */
@Composable
private fun TransportGlyph(kind: TransportIcon, color: Color, name: String, iconSize: Dp = 20.dp) {
    Canvas(Modifier.size(iconSize).semantics { contentDescription = name }) {
        val w = size.width
        val h = size.height
        when (kind) {
            TransportIcon.PLAY -> drawPath(
                // Shifted right of the box centre so the triangle's mass (its centroid) looks centred.
                Path().apply { moveTo(w * 0.27f, h * 0.12f); lineTo(w * 0.89f, h * 0.5f); lineTo(w * 0.27f, h * 0.88f); close() },
                color,
            )
            TransportIcon.PAUSE -> {
                drawRect(color, Offset(w * 0.2f, h * 0.15f), Size(w * 0.2f, h * 0.7f))
                drawRect(color, Offset(w * 0.6f, h * 0.15f), Size(w * 0.2f, h * 0.7f))
            }
            TransportIcon.STOP -> drawRect(color, Offset(w * 0.2f, h * 0.2f), Size(w * 0.6f, h * 0.6f))
        }
    }
}
