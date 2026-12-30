@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.ringtone.matches
import com.oxkrish.glyphiq.ui.LocalAppSettings
import com.oxkrish.glyphiq.ui.PickerView
import kotlinx.coroutines.launch

/**
 * Every light effect at once, each previewed as a recorded loop (or, with "Live previews" on,
 * live on the music playing or a demo beat), as a grid or a list (the choice is kept in Settings). Picking one selects it and closes the sheet.
 */
@Composable
fun <T : Tunable> EffectBrowserSheet(
    current: T,
    values: EffectValues,
    surface: MatrixSurface,
    heard: HeardSource?,
    offered: List<T>,
    previews: TilePreviews<T>,
    title: String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    saved: ((T) -> EffectValues)? = null,
    /** The light effects library, below [offered]: folded away until opened, always searched. */
    library: List<T> = emptyList(),
) {
    // Only what reads on this matrix (a small one leaves out the finest effects).
    val all = remember(offered, surface) { offered.filter { it.fits(surface) } }
    val more = remember(library, surface) { library.filter { it.fits(surface) } }
    val settings = LocalAppSettings.current
    val hub = rememberPreviewHub(surface, heard)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val pick: (T) -> Unit = { e ->
        onSelect(e)
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }
    // Stable per effect, so a recomposition never restarts a tile's animation. Text tiles show the current text.
    val defaults = remember(values.text) { (all + more).associate { it.id to (saved?.invoke(it) ?: it.defaults(values)) } }
    val valuesOf = { e: T -> if (e.id == current.id) values else defaults.getValue(e.id) }
    // Search: the list follows the query once typing pauses. It always looks through the library too.
    var query by remember { mutableStateOf("") }
    val searched = rememberDebounced(query)
    var expanded by remember { mutableStateOf(more.any { it.id == current.id }) }
    val searching = searched.isNotBlank()
    val shown = remember(all, searched) { all.filter { it.matches(searched) } }
    val shownMore = remember(more, searched, expanded) { if (expanded || searching) more.filter { it.matches(searched) } else emptyList() }
    // Sections: a heading per category, then its effects; the library's under its own row. Rows = headings and effects, in order.
    val sections = remember(shown, shownMore) {
        shown.groupBy { Heading(it.section) } + shownMore.groupBy { Heading(it.section, library = true) }
    }
    val libraryRow = more.isNotEmpty() && (!searching || shownMore.isNotEmpty())
    val rows = remember(sections, libraryRow) {
        fun rowsOf(library: Boolean) = sections.filterKeys { it.library == library }.flatMap { (heading, items) -> listOf<Any>(heading) + items }
        rowsOf(false) + (if (libraryRow) listOf(LibraryRow) else emptyList()) + rowsOf(true)
    }
    val selectedRow = remember { rows.indexOfFirst { it is Tunable && it.id == current.id }.coerceAtLeast(0) }

    var jumpTo: suspend (Int) -> Unit = {}
    var toTop: suspend () -> Unit = {}
    // A new search starts at the top of what it found (not on opening: that shows the current pick).
    var searchedBefore by remember { mutableStateOf(false) }
    LaunchedEffect(searched) {
        if (searchedBefore) toTop()
        searchedBefore = true
    }
    val live = settings.livePreviews && previews.music
    // A row of the list or grid: a section heading, the library's toggle, or an item's [tile].
    val sheetRow: @Composable (row: Any, tile: @Composable (T) -> Unit) -> Unit = { row, tile ->
        @Suppress("UNCHECKED_CAST")
        when (row) {
            is Heading -> SectionHeading(row.label, sections.getValue(row).size)
            LibraryRow -> LibraryToggle(more.size, expanded || searching, !searching) { expanded = !expanded }
            else -> tile(row as T)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(settings.title(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                SegmentedChoice(PickerView.entries, settings.pickerView, { it.label }, Modifier.width(150.dp), check = false) {
                    settings.pickerView = it
                }
            }
            if (previews.music) GroupPanel { LivePreviewsRow(hub, live) { settings.livePreviews = it } }
            SearchField(query, { query = it }, "Search ${title.lowercase()}")
            // Jump to a section.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                for ((heading, items) in sections) {
                    AssistChip(
                        onClick = { scope.launch { jumpTo(rows.indexOf(heading)) } },
                        label = { Text("${heading.label} ${items.size}") },
                    )
                }
                if (more.isNotEmpty() && !expanded && !searching) {
                    AssistChip(
                        onClick = { expanded = true; scope.launch { jumpTo(rows.indexOf(LibraryRow)) } },
                        label = { Text("More ${more.size}") },
                    )
                }
            }
        }
        // The list keeps every scroll and fling: a fast swipe never closes the sheet (drag the handle for that).
        // It fills the sheet, so the sheet keeps its height while a search narrows the list.
        Box(Modifier.fillMaxWidth().weight(1f).nestedScroll(KeepScrolls)) {
            if (rows.isEmpty()) {
                NoteText("Nothing matches \u201c${searched.trim()}\u201d. Try another word, like beat, ring or retro.", Modifier.padding(horizontal = 20.dp, vertical = 24.dp))
                return@Box
            }
            val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp)
            when (settings.pickerView) {
                PickerView.GRID -> {
                    val state = rememberLazyGridState(initialFirstVisibleItemIndex = selectedRow)
                    jumpTo = { state.animateScrollToItem(it) }
                    toTop = { state.scrollToItem(0) }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(100.dp),
                        state = state,
                        contentPadding = padding,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(rows, key = ::rowKey, span = { if (it !is Tunable) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { row ->
                            sheetRow(row) { GridTile(hub, previews, it, valuesOf(it), live, it.id == current.id) { pick(it) } }
                        }
                    }
                }
                PickerView.LIST -> {
                    val state = rememberLazyListState(initialFirstVisibleItemIndex = selectedRow)
                    jumpTo = { state.animateScrollToItem(it) }
                    toTop = { state.scrollToItem(0) }
                    LazyColumn(state = state, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(rows, key = ::rowKey) { row ->
                            sheetRow(row) { ListTile(hub, previews, it, valuesOf(it), live, it.id == current.id) { pick(it) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T : Tunable> GridTile(hub: PreviewHub, previews: TilePreviews<T>, effect: T, values: EffectValues, live: Boolean, selected: Boolean, onClick: () -> Unit) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ItemPreview(
            hub, previews, effect, values, live,
            Modifier.fillMaxWidth().border(BorderStroke(2.dp, ring), CircleShape).padding(3.dp),
        )
        Text(
            effect.title,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun <T : Tunable> ListTile(hub: PreviewHub, previews: TilePreviews<T>, effect: T, values: EffectValues, live: Boolean, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        leadingContent = { ItemPreview(hub, previews, effect, values, live, Modifier.size(64.dp)) },
        headlineContent = { Text(effect.title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { NoteText(effect.description) },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
    )
}

/**
 * The "Live previews" switch, saying where the previews' sound comes from. Its own scope: the
 * hub's hearing flag recomposes only this row.
 */
@Composable
private fun LivePreviewsRow(hub: PreviewHub, live: Boolean, onChange: (Boolean) -> Unit) {
    val hearing = live && hub.hearing
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Live previews", style = MaterialTheme.typography.titleMedium)
                if (hearing) LiveDot()
            }
        },
        supportingContent = {
            NoteText(
                when {
                    hearing -> "Following the music that's playing. Can make the phone slower and warmer."
                    live -> "On a demo beat until music plays. Can make the phone slower and warmer."
                    else -> "Off: recorded loops on a demo beat. Turn on to see every effect follow the music."
                },
                Modifier.padding(top = 2.dp),
            )
        },
        trailingContent = { Switch(checked = live, onCheckedChange = onChange) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** Eats what the list leaves over, so the sheet never sees a scroll or fling from it. */
private val KeepScrolls = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
}

/** A section heading's row in the sheet's list ([library] = one of the library's sections). */
private data class Heading(val label: String, val library: Boolean = false)

/** The row that opens the light effects library. */
private data object LibraryRow

private fun rowKey(row: Any): Any = when (row) {
    is Heading -> "section-${row.library}-${row.label}"
    LibraryRow -> "library"
    is Tunable -> row.id
    else -> row
}

/** Opens or folds the light effects library ([count] effects); while searching it only heads what was found. */
@Composable
private fun LibraryToggle(count: Int, open: Boolean, enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text("More light effects · $count", style = MaterialTheme.typography.titleMedium) },
        supportingContent = { NoteText("Every effect from the Music visualizer, played to a built-in beat") },
        trailingContent = {
            if (enabled) Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, if (open) "Fold" else "Open")
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.padding(top = 16.dp).clip(MaterialTheme.shapes.large).clickable(enabled = enabled, onClick = onClick),
    )
}

/** A section's name over its items. */
@Composable
private fun SectionHeading(label: String, count: Int) {
    Text(
        "$label · $count",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
    )
}
