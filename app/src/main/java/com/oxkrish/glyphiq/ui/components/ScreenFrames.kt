@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.LocalAppSettings

// The frame of every screen, as in Nothing's Settings: a plain back arrow and a big title that
// collapses beside it on scroll.

/** Nothing's back control: a plain arrow, no circle behind it. */
@Composable
fun BackArrow(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
}

private val barColors
    @Composable get() = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
        scrolledContainerColor = MaterialTheme.colorScheme.background,
    )

/**
 * Nothing Settings' header: back arrow on top, a big dot-matrix title under it that slides up
 * beside the arrow as the page scrolls ([scrollBehavior] = exitUntilCollapsed).
 */
@Composable
internal fun LargeNothingTopBar(
    title: String,
    onBack: (() -> Unit)?,
    scrollBehavior: TopAppBarScrollBehavior,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val shown = LocalAppSettings.current.title(title)
    LargeTopAppBar(
        windowInsets = WindowInsets(0),
        navigationIcon = { if (onBack != null) BackArrow(onBack) },
        title = { Text(shown, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            actions()
            Spacer(Modifier.width(8.dp))
        },
        colors = barColors,
        scrollBehavior = scrollBehavior,
    )
}

/** Compact bar (screens with their own pinned header): dot-matrix title, optional subtitle, back arrow. */
@Composable
fun NothingTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        windowInsets = WindowInsets(0),
        colors = barColors,
        navigationIcon = { if (onBack != null) BackArrow(onBack) },
        title = {
            TitleBlock(
                LocalAppSettings.current.title(title), subtitle,
                MaterialTheme.typography.titleLarge, MaterialTheme.typography.labelMedium,
            )
        },
        actions = {
            actions()
            Spacer(Modifier.width(8.dp)) // keep the last action off the screen edge
        },
    )
}

/** How screens and tabs slide, as in Nothing's apps. */
val ScreenSlide = tween<IntOffset>(320, easing = FastOutSlowInEasing)

/**
 * Frame for every sub-screen, as in Nothing's Settings: back arrow, big title that collapses
 * beside it on scroll, scrolling content. System back (with its predictive animation) is handled
 * in MainActivity. [help] adds an ⓘ to the bar that explains the screen.
 */
@Composable
fun SubScreen(title: String, onBack: () -> Unit, help: Help? = null, content: @Composable ColumnScope.() -> Unit) {
    SubScreenFrame(title, onBack, help) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/**
 * [SubScreen]'s header around content that does its own scrolling (e.g. a [PinnedPreviewPane]).
 * The title collapses first, then the content scrolls.
 */
@Composable
fun SubScreenFrame(title: String, onBack: () -> Unit, help: Help? = null, content: @Composable ColumnScope.() -> Unit) {
    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(Modifier.fillMaxSize().nestedScroll(bar.nestedScrollConnection)) {
        LargeNothingTopBar(title, onBack, bar, actions = { if (help != null) HelpButton(help) })
        content()
    }
}
