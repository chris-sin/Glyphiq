@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.theme.NothingRed

/*
 * The few building blocks every screen shares, in the style of Nothing's own Settings app (see
 * ui/theme/Theme.kt): filled groups split by thin gaps, grey sentence-case section names above
 * them, one red "live" dot. The screen frame (back arrow, collapsing title) is in ScreenFrames.kt.
 */

/** A filled group of rows or controls: the container every screen is built from. */
@Composable
fun GroupPanel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface, // not derived from surfaceContainer: would be grey
    )
    val shape = MaterialTheme.shapes.large
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) { content() }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) { content() }
    }
}

/** Section name above a group: grey, sentence case, lined up with the rows' text. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // Lined up with the text inside the cards below it, as in Nothing's Glyph app.
        modifier = modifier.padding(start = 8.dp, top = 12.dp, bottom = 6.dp),
    )
}

/** A named group of controls: the name above, the controls in a [GroupPanel]. */
@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.Bottom) {
            SectionLabel(title, Modifier.weight(1f))
            trailing()
        }
        GroupPanel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

/** A title with supporting text under it, spaced so the two don't touch. */
@Composable
fun TitleBlock(
    title: String,
    subtitle: String?,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    gap: Dp = 6.dp,
) {
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Text(title, style = titleStyle)
        if (subtitle != null) {
            Text(subtitle, style = subtitleStyle, color = subtitleColor)
        }
    }
}

/** The one red signal (as the red dot on Nothing's hardware): something is live. */
@Composable
fun LiveDot(color: Color = NothingRed) {
    Canvas(Modifier.size(8.dp)) { drawCircle(color) }
}

/**
 * One row of a settings-style list: optional icon, title, summary, and a chevron (or [trailing]).
 * Rows of one group go in one [GroupPanel], split by [TileDivider].
 */
@Composable
fun NavTile(
    title: String,
    summary: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Summary(summary) },
        leadingContent = leading,
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
    )
}

/** A row asking for a permission or access: what it is for, and Allow (the whole row asks). */
@Composable
fun AllowRow(title: String, summary: String, leading: (@Composable () -> Unit)? = null, onAllow: () -> Unit) =
    NavTile(title, summary, onAllow, leading, trailing = { OutlinedButton(onClick = onAllow) { Text("Allow") } })

/** Something Android still has to allow: what it's for, and how to ask (through Permissions.kt). */
class Allow(val icon: ImageVector, val title: String, val why: String, val ask: () -> Unit)

/**
 * What a screen still needs Android to allow, under [label] ("Allow to get started" when required,
 * "Allow" when recommended): one [AllowRow] each. Nothing missing = no section.
 */
@Composable
fun AllowSection(label: String, missing: List<Allow>) {
    if (missing.isEmpty()) return
    SectionLabel(label)
    GroupPanel {
        missing.forEachIndexed { i, m ->
            if (i > 0) TileDivider()
            AllowRow(m.title, m.why, leading = { IconBadge(m.icon) }, onAllow = m.ask)
        }
    }
}

/** A labelled switch row (title, summary, switch), styled like [NavTile]. */
@Composable
fun SwitchRow(title: String, summary: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = if (summary.isEmpty()) null else ({ Summary(summary) }),
        // The whole row toggles, as in Nothing's Settings (the switch alone is a small target).
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

/** A control that belongs to the [SwitchRow] above it (a level, a choice), indented as its text. */
@Composable
fun SwitchDetail(content: @Composable () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) { content() }
}

/** Grey supporting text: summaries, explanations under a control. */
@Composable
fun NoteText(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
    )
}

/** Supporting line of a list row, spaced off its title. */
@Composable
private fun Summary(text: String) = NoteText(text, Modifier.padding(top = 4.dp))

/** A setting's name over its choices (and an optional note), padded as a row of a [GroupPanel]. */
@Composable
fun ChoiceRow(title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
        if (note != null) NoteText(note)
    }
}

/** Which way names and words read on the matrix. */
@Composable
fun ReadingDirectionRow(rtl: Boolean, onChange: (Boolean) -> Unit) = ChoiceRow("Reading direction") {
    ChipRow(listOf(false to "Left to right", true to "Right to left"), rtl, onChange)
}

/** A status line: small grey text ([color]), after a dot of [dot]'s colour when given. */
@Composable
fun StatusText(
    text: String,
    modifier: Modifier = Modifier,
    dot: Color? = null,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) {
            LiveDot(dot)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/**
 * The pinned controls of a screen whose lights run as a service (Live visualizer, Animations):
 * an optional [title], the [status] line (red dot while [live], red text for a [problem]), and
 * Start or Stop. Triggers and toys, which arm something, get switches instead.
 */
@Composable
fun ServiceControls(
    title: String?,
    status: String,
    live: Boolean,
    problem: Boolean,
    running: Boolean,
    supported: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            StatusText(
                status,
                dot = if (live) NothingRed else null,
                color = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (running) {
            OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
        } else {
            Button(onClick = onStart, enabled = supported, modifier = Modifier.fillMaxWidth()) { Text("Start") }
        }
    }
}

/** One height for every card on Home, measured from Nothing's Glyph app; room for a two-line summary. */
private val FeatureCardHeight = 139.dp

/**
 * A roomy card as on the home page of Nothing's Glyph app: a line icon on top, then title and
 * summary, with air below. [checked] puts a switch in the top-right corner (turn the feature on or
 * off right from the card). Every card, wide or half, is [FeatureCardHeight] tall; only large system text makes
 * one taller, and cards side by side in a `Row(Modifier.height(IntrinsicSize.Min))` still match.
 */
@Composable
fun FeatureCard(
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    onCheckedChange: (Boolean) -> Unit = {},
    toggleEnabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    GroupPanel(modifier, onClick = onClick) {
        Column(Modifier.fillMaxSize().heightIn(min = FeatureCardHeight).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.weight(1f))
                if (checked != null) Switch(checked, onCheckedChange, Modifier.semantics { contentDescription = title }, enabled = toggleEnabled)
            }
            Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
            TitleBlock(title, summary, subtitleStyle = MaterialTheme.typography.bodySmall, gap = 2.dp)
        }
    }
}

/** White disc with a black icon: the leading mark of a [NavTile]. */
@Composable
fun IconBadge(icon: ImageVector) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) }
    }
}

/** The split between rows of a group, as in Nothing's Settings: a thin gap of page background. */
@Composable
fun TileDivider() {
    Spacer(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.background))
}

/** A single choice among a few values, as chips that wrap. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun <T> ChipRow(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((v, label) in choices) {
            androidx.compose.material3.FilterChip(selected = selected == v, onClick = { onSelect(v) }, label = { Text(label) })
        }
    }
}

/** A single choice among two or three values, as a row of pill segments ([check] marks the chosen one). */
@Composable
fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    check: Boolean = true,
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = { if (check) SegmentedButtonDefaults.Icon(option == selected) },
            ) { Text(label(option)) }
        }
    }
}

/**
 * A row that opens a section ([Unfold]) in place (Customise under a toy): tap it and the arrow turns.
 * Use these two for any section that opens in place, so they all move the same way.
 */
@Composable
fun ExpandRow(title: String, summary: String?, open: Boolean, onOpenChange: (Boolean) -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = if (open) "Hide" else title) { onOpenChange(!open) }
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!summary.isNullOrEmpty()) NoteText(summary)
        }
        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What an [ExpandRow] opens: it unrolls downward from its top edge at full width, fading in, and rolls back up. */
@Composable
fun Unfold(open: Boolean, content: @Composable ColumnScope.() -> Unit) = AnimatedVisibility(
    visible = open,
    enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
    exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
