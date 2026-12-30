@file:OptIn(ExperimentalLayoutApi::class)

package com.oxkrish.glyphiq.ui.designs

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glyphiq.core.design.DesignFormat
import com.glyphiq.core.design.DesignEdits.duplicated
import com.glyphiq.core.design.DesignEdits.moved
import com.glyphiq.core.design.DesignEdits.timed
import com.glyphiq.core.design.DesignEdits.withFrame
import com.glyphiq.core.design.DesignEdits.without
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.TileDivider

private val THUMB = 56.dp
private val FRAME_TIMES = listOf(40 to "40 ms", 80 to "80 ms", 100 to "0.1 s", 150 to "0.15 s", 250 to "0.25 s", 500 to "0.5 s", 1000 to "1 s")

/** Every frame in order (tap to draw on it) and a + that copies the one picked. */
@Composable
fun FrameStrip(editor: DesignEditor) {
    val surface = editor.design.surface
    val list = rememberLazyListState()
    LaunchedEffect(editor.frame) { list.animateScrollToItem(editor.frame) }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
        itemsIndexed(editor.design.frames) { i, f ->
            val picked = i == editor.frame && !editor.playing
            GlyphSurfacePreview(
                GlyphFrame(surface, f.leds),
                Modifier.size(THUMB).clip(CircleShape)
                    .pickedBorder(picked, CircleShape)
                    .selectable(picked, role = Role.RadioButton) {
                        editor.playing = false
                        editor.frame = i
                    }
                    .semantics { contentDescription = "Frame ${i + 1}" },
            )
        }
        item {
            Box(
                Modifier.size(THUMB).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { addFrame(editor) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Add, "Add a frame") }
        }
    }
}

private fun addFrame(editor: DesignEditor) {
    if (editor.design.frames.size >= DesignFormat.MAX_FRAMES) return
    editor.playing = false
    editor.edit { it.duplicated(editor.frame) }
    editor.frame++
}

/** Play, copy, delete and move the picked frame, and how long it shows. */
@Composable
fun FrameControls(editor: DesignEditor) {
    val d = editor.design
    val i = editor.frame
    GroupPanel {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Text(
                if (d.animated) "Frame ${i + 1} of ${d.frames.size}" else "One frame: add more to animate",
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (d.animated) TextButton(onClick = { editor.playing = !editor.playing }) { Text(if (editor.playing) "Stop" else "Play") }
                TextButton(onClick = { addFrame(editor) }, enabled = d.frames.size < DesignFormat.MAX_FRAMES) { Text("Copy") }
                TextButton(onClick = { editor.edit { it.without(i) } }, enabled = d.animated) { Text("Delete") }
                TextButton(onClick = { editor.edit { it.moved(i, i - 1) }; editor.frame = i - 1 }, enabled = i > 0) { Text("‹ Move") }
                TextButton(onClick = { editor.edit { it.moved(i, i + 1) }; editor.frame = i + 1 }, enabled = i < d.frames.lastIndex) { Text("Move ›") }
            }
        }
        if (d.animated) {
            TileDivider()
            ChoiceRow("Frame time") {
                ChipRow(FRAME_TIMES, editor.current.ms) { ms -> editor.edit { it.withFrame(i, it.frames[i].withMs(ms)) } }
                OutlinedButton(onClick = { editor.edit { it.timed(editor.current.ms) } }) { Text("Use for every frame") }
            }
        }
    }
}
