package com.oxkrish.glyphiq.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** One tab of [FloatingTabs]: an icon, and its name for accessibility. */
class FloatingTab(val icon: ImageVector, val label: String)

/**
 * The floating tab bar of Nothing's Glyph app: a small pill of the card colour, icons only, the
 * current tab a circle of page colour that slides to the tab you pick. Place it over the content, bottom centre; leave room under
 * the content so the last card can scroll above it. [compact] shrinks it (while the page scrolls
 * down, see [rememberCompactOnScroll]); it grows back, animated, when the page scrolls up.
 */
@Composable
fun FloatingTabs(
    tabs: List<FloatingTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val spring = spring<Dp>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
    val tabSize by animateDpAsState(if (compact) 44.dp else 56.dp, spring, label = "tab size")
    val iconSize by animateDpAsState(if (compact) 20.dp else 24.dp, spring, label = "icon size")
    val inset by animateDpAsState(if (compact) 3.dp else 4.dp, spring, label = "inset")
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 0.dp,
    ) {
        // One selected circle behind the icons slides from tab to tab (as in Nothing's Glyph app),
        // rather than each tab fading its own background.
        val gap = 2.dp
        val slide by animateDpAsState((tabSize + gap) * selected, spring, label = "tab indicator")
        Box(Modifier.padding(inset)) {
            Box(
                Modifier
                    .offset(x = slide)
                    .size(tabSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background),
            )
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                tabs.forEachIndexed { i, tab ->
                    val on = i == selected
                    val tint by animateColorAsState(
                        if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "tab tint",
                    )
                    Box(
                        Modifier
                            .size(tabSize)
                            .clip(CircleShape)
                            .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(iconSize), tint = tint)
                    }
                }
            }
        }
    }
}

/**
 * Watches a page's scrolling (attach with `Modifier.nestedScroll(it.connection)`): [CompactOnScroll.compact]
 * turns true while the content scrolls down and false when it scrolls back up.
 */
class CompactOnScroll {
    var compact by mutableStateOf(false)

    val connection = object : NestedScrollConnection {
        // Only what the page really scrolled counts: on a page that can't scroll, the pill stays as it is.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y < -1f) compact = true else if (consumed.y > 1f || available.y > 1f) compact = false
            return Offset.Zero
        }
    }
}

@Composable
fun rememberCompactOnScroll(): CompactOnScroll = remember { CompactOnScroll() }

/** How far the floating tabs, with their margin, reach up from the bottom (e.g. to place snackbars above them). */
val FloatingTabsHeight = 84.dp

/** Room to leave under a scrolling page so its end clears the floating tabs. */
val FloatingTabsClearance = FloatingTabsHeight + 12.dp
