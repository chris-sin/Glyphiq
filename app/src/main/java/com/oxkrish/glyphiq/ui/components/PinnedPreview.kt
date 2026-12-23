@file:OptIn(ExperimentalLayoutApi::class)

package com.oxkrish.glyphiq.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val MINI_PREVIEW = 64.dp
private val JUMP_BUTTON = 40.dp

/** What the pinned header's shortcut button offers; see [PinnedPreviewPane]. */
enum class SettingsJump(val label: String) { SETTINGS("Settings"), EDIT_TEXT("Edit text") }

/**
 * Lets a [PinnedPreviewPane] jump to its settings: the screen marks where they start with
 * [settingsTarget], and a text effect's field takes [textFocus].
 */
@Stable
class PinnedPreviewState {
    internal val scroll = ScrollState(0)
    internal var viewport: LayoutCoordinates? = null
    internal var target: LayoutCoordinates? = null
    internal var collapse: suspend () -> Unit = {}

    /** The settings start in the top half of the scrolling area (or above it): the jump button isn't needed. */
    internal var atSettings by mutableStateOf(false)

    internal fun track() {
        val v = viewport
        val t = target
        atSettings = v != null && t != null && v.isAttached && t.isAttached &&
            v.localPositionOf(t, Offset.Zero).y < v.size.height / 2f
    }

    /** Attach to the text field that [SettingsJump.EDIT_TEXT] should open. */
    val textFocus = FocusRequester()

    /** Shrinks the preview into the mini player, scrolls the settings to the top and, for text, opens the keyboard. */
    suspend fun jumpToSettings(editText: Boolean) {
        collapse()
        withFrameNanos { } // let the smaller header lay out first
        val v = viewport
        val t = target
        if (v != null && t != null && v.isAttached && t.isAttached) {
            val dy = v.localPositionOf(t, Offset.Zero).y
            scroll.animateScrollTo((scroll.value + dy).roundToInt().coerceAtLeast(0))
        }
        if (editText) runCatching { textFocus.requestFocus() }
    }
}

@Composable
fun rememberPinnedPreviewState() = remember { PinnedPreviewState() }

/** Marks where a [PinnedPreviewPane]'s settings start, for its settings button. */
fun Modifier.settingsTarget(state: PinnedPreviewState) = onGloballyPositioned {
    state.target = it
    state.track() // called again whenever scrolling moves it
}

/**
 * The layout of every screen built around the matrix preview (ringtone composer, live visualizer):
 * the preview and its [controls] stay pinned on top while [content] scrolls under them. Scrolling
 * the content up first shrinks the preview into a mini player (small preview left, controls
 * beside it); scrolling back to the top grows it again. [caption] shows under the big preview
 * only. While the keyboard is up the header stays small, so a focused field has room.
 *
 * With [jump] set, a small button (sliders, or a pencil for text) sits in the full-size preview's
 * corner, outside the round matrix: it jumps to the part the screen marked with [settingsTarget].
 * It hides as soon as the preview shrinks (so never in the mini player) and returns at full size. Every screen with a preview and settings should offer it.
 */
@Composable
fun PinnedPreviewPane(
    preview: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    caption: @Composable () -> Unit = {},
    state: PinnedPreviewState = rememberPinnedPreviewState(),
    jump: SettingsJump? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val maxPx = with(density) { minOf(maxWidth - 32.dp, maxHeight * 0.42f, 300.dp).toPx() }
        val minPx = with(density) { MINI_PREVIEW.toPx() }
        var previewPx by remember { mutableFloatStateOf(maxPx) }
        val collapse = remember(maxPx, minPx) {
            object : NestedScrollConnection {
                // Scrolling up: shrink the preview before the content moves.
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y >= 0) return Offset.Zero
                    val next = (previewPx + available.y).coerceAtLeast(minPx)
                    val used = next - previewPx
                    previewPx = next
                    return Offset(0f, used)
                }

                // Scrolling down: grow it back once the content is at the top.
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0) return Offset.Zero
                    val next = (previewPx + available.y).coerceAtMost(maxPx)
                    val used = next - previewPx
                    previewPx = next
                    return Offset(0f, used)
                }
            }
        }
        state.collapse = {
            animate(previewPx, minPx, animationSpec = tween(220)) { v, _ -> previewPx = v }
        }
        val imeVisible = WindowInsets.isImeVisible
        LaunchedEffect(imeVisible) { if (imeVisible) previewPx = minPx }
        val fraction = if (maxPx > minPx) ((previewPx - minPx) / (maxPx - minPx)).coerceIn(0f, 1f) else 1f

        Column(Modifier.fillMaxSize().nestedScroll(collapse)) {
            val action: (@Composable () -> Unit)? = jump?.let { j ->
                {
                    // Only on the full-size preview: tapping it shrinks the preview, which hides it, and it comes back
                    // when the preview is full size again. Also hidden while the settings are already on screen.
                    AnimatedVisibility(fraction > 0.98f && !state.atSettings, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                        FilledTonalIconButton(
                            onClick = { scope.launch { state.jumpToSettings(editText = j == SettingsJump.EDIT_TEXT) } },
                            modifier = Modifier.size(JUMP_BUTTON),
                        ) {
                            Icon(
                                if (j == SettingsJump.EDIT_TEXT) Icons.Outlined.Edit else GlyphiqIcons.Tune,
                                contentDescription = j.label,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            PreviewHeader(previewPx, fraction, preview, controls, caption, action)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 1f - fraction))
            Column(
                Modifier.fillMaxSize()
                    .onGloballyPositioned {
                        state.viewport = it
                        state.track()
                    }
                    .verticalScroll(state.scroll)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
                Spacer(Modifier.height(72.dp)) // room above a snackbar
            }
        }
    }
}

/**
 * Expanded: big preview centred, caption, controls below. Collapsed: small preview at the left
 * with the controls beside it. Positions interpolate with [fraction] (1 = expanded).
 */
@Composable
private fun PreviewHeader(
    previewPx: Float,
    fraction: Float,
    preview: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    caption: @Composable () -> Unit,
    action: (@Composable () -> Unit)?,
) {
    val density = LocalDensity.current
    Layout(
        content = {
            Box { preview() }
            Box { controls() }
            Box(Modifier.alpha(fraction)) { caption() }
            Box { action?.invoke() }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val pad = with(density) { 16.dp.roundToPx() }
        val gap = with(density) { 8.dp.roundToPx() }
        val p = previewPx.roundToInt()
        val shown = measurables[0].measure(Constraints.fixed(p, p))
        val miniP = with(density) { MINI_PREVIEW.roundToPx() }
        val ctrlX = lerp(pad + miniP + pad, pad, fraction)
        val act = measurables[3].measure(Constraints())
        val ctrl = measurables[1].measure(Constraints.fixedWidth((w - ctrlX - pad).coerceAtLeast(0)))
        val info = measurables[2].measure(Constraints(maxWidth = w))
        val collapsedH = gap + maxOf(p, ctrl.height) + gap
        val expandedH = gap + p + gap + info.height + ctrl.height + gap
        val h = lerp(collapsedH, expandedH, fraction)
        layout(w, h) {
            shown.place(lerp(pad, (w - p) / 2, fraction), gap)
            val ctrlY = lerp(gap + (p - ctrl.height) / 2, gap + p + gap + info.height, fraction)
            ctrl.place(ctrlX, ctrlY.coerceAtLeast(gap))
            if (fraction > 0.05f) info.place((w - info.width) / 2, gap + p + gap / 2)
            // The preview square's bottom-right corner, clear of the round matrix (shown only at full size).
            act.place(lerp(pad, (w - p) / 2, fraction) + p - act.width, gap + p - act.height)
        }
    }
}

private fun lerp(a: Int, b: Int, f: Float): Int = (a + (b - a) * f).roundToInt()
