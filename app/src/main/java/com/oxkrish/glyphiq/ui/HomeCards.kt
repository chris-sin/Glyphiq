package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.glyph.holds
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.glyphiq.core.device.DeviceProfile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.design.Designs
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.show.ShowSettings
import com.oxkrish.glyphiq.toy.GlyphiqToys
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.FeatureCard
import com.oxkrish.glyphiq.ui.components.StatusText
import com.oxkrish.glyphiq.ui.events.EventGroup
import com.oxkrish.glyphiq.ui.events.onLine
import com.oxkrish.glyphiq.ui.theme.NothingRed

// The pieces of Home's Glyph tab: its cards and status line.

/**
 * The toys as small round previews, as on the Glyph Toys card of Nothing's Glyph app. A toy that's
 * switched off (hidden from Nothing's list) shows faded.
 */
@Composable
internal fun ToyCircles(enabled: Map<GlyphiqToys, Boolean>) {
    // Switched-on toys first; as many as fit in one row, then a count of the rest.
    val toys = enabled.keys.sortedByDescending { enabled[it] == true }
    val shown = toys.take(MAX_CIRCLES)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (toy in shown) {
            val on = enabled[toy] == true
            Image(
                painterResource(toy.icon),
                contentDescription = null,
                modifier = Modifier.size(40.dp).alpha(if (on) 1f else 0.35f),
            )
        }
        if (toys.size > shown.size) {
            Text(
                "+${toys.size - shown.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

private const val MAX_CIRCLES = 5

/** The icons of Home's cards: 26 dp, as the Glyph app's. */
internal val cardIcon = Modifier.size(26.dp)

/**
 * A card for one [mode] of the shared player (Live animation, Designs): its switch starts or stops
 * it from Home; with nothing to play yet ([ready] false) it opens the [page] instead.
 */
@Composable
internal fun ShowCard(
    mode: ShowMode,
    playing: ShowMode?,
    title: String,
    idle: String,
    page: Destination,
    connected: Boolean,
    onNavigate: (Destination) -> Unit,
    modifier: Modifier,
    ready: () -> Boolean,
    icon: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val on = playing == mode
    FeatureCard(
        title = title,
        summary = if (on) "On · ${remember(on, LocalHomeCovered.current) { ShowSettings(context).summary }}" else idle,
        onClick = { onNavigate(page) },
        modifier = modifier,
        checked = on,
        toggleEnabled = connected || on, // what plays can always be switched off
        onCheckedChange = { start ->
            when {
                !start -> GlyphShow.stop(context)
                !ready() -> onNavigate(page)
                else -> GlyphShow.start(context, design = mode == ShowMode.DESIGN)
            }
        },
        icon = icon,
    )
}

/**
 * A card for lights that wait for something to happen: its switch [read]s and [write]s whether they are on. The first
 * time ([ready] false) it opens the [page] instead, which explains them and asks for what they need.
 */
@Composable
internal fun LightCard(
    title: String,
    summary: String,
    page: Destination,
    icon: ImageVector,
    onNavigate: (Destination) -> Unit,
    modifier: Modifier,
    read: () -> Boolean,
    write: (Boolean) -> Unit,
    ready: () -> Boolean = { true },
    whenOn: String = onLine(summary),
) {
    // Home stays composed under the pages that change these settings: read them again on the way back.
    var on by remember(LocalHomeCovered.current) { mutableStateOf(read()) }
    FeatureCard(
        title = title,
        summary = if (on) whenOn else summary,
        onClick = { onNavigate(page) },
        modifier = modifier,
        checked = on,
        onCheckedChange = { want ->
            if (want && !ready()) {
                onNavigate(page)
            } else {
                write(want)
                on = read()
            }
        },
    ) { Icon(icon, null, cardIcon) }
}

/** A group of event lights ([EventGroup]): its switch turns all its events on or off, as Battery lights' does. */
@Composable
internal fun EventGroupCard(
    group: EventGroup,
    page: Destination,
    icon: ImageVector,
    triggers: TriggerSettings,
    onNavigate: (Destination) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    LightCard(
        group.title, group.summary, page, icon, onNavigate, modifier,
        read = { group.on(triggers) },
        write = { on ->
            group.events.forEach { triggers.setLights(it, on) }
            Triggers.sync(context)
        },
    )
}

/** Two half-width [FeatureCard]s side by side, as tall as the taller one; without [second], half the row stays empty. */
@Composable
internal fun CardPair(first: @Composable (Modifier) -> Unit, second: (@Composable (Modifier) -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        if (second != null) second(Modifier.weight(1f).fillMaxHeight()) else Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun StatusLine(status: DeviceStatus, simulated: DeviceProfile?, modifier: Modifier = Modifier) {
    val (dot, text) = when (status) {
        DeviceStatus.PreviewOnly -> MaterialTheme.colorScheme.outline to
            (simulated?.let { "${it.displayName} (simulated) · Preview only" } ?: "Preview only · not a Nothing phone")
        DeviceStatus.Connecting -> MaterialTheme.colorScheme.outline to "Starting the Glyph Matrix…"
        is DeviceStatus.Connected -> MaterialTheme.colorScheme.onSurface to when {
            simulated == null -> "${status.profile.displayName} · Glyph Matrix ready"
            status.profile.holds(simulated) -> "${simulated.displayName} (simulated) · Glyph Matrix ready"
            else -> "${simulated.displayName} (simulated) · On screen only"
        }
        is DeviceStatus.Failed -> NothingRed to "Glyph unavailable · ${status.reason}"
    }
    StatusText(text, modifier, dot)
}
