package com.oxkrish.glyphiq.ui.designs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glyphiq.core.design.DesignEdits
import com.glyphiq.core.design.DesignEdits.cleared
import com.glyphiq.core.design.DesignEdits.flipped
import com.glyphiq.core.design.DesignEdits.inverted
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.SegmentedChoice
import com.oxkrish.glyphiq.ui.components.TileDivider

private val LEVELS = listOf(64 to "25 %", 128 to "50 %", 191 to "75 %", 255 to "100 %")
private val BRUSHES = (1..DesignEdits.MAX_BRUSH).zip(listOf("Small", "Medium", "Large"))

/** The tool and how it draws, then edits of the whole frame. */
@Composable
fun DesignTools(editor: DesignEditor) {
    val surface = editor.design.surface
    GroupPanel {
        Column(Modifier.padding(16.dp)) {
            SegmentedChoice(DrawTool.entries, editor.tool, { it.label }, check = false) { editor.tool = it }
        }
        if (editor.tool != DrawTool.ERASER) {
            TileDivider()
            ChoiceRow("Brightness") { ChipRow(LEVELS, editor.level) { editor.level = it } }
        }
        if (editor.tool != DrawTool.FILL) {
            TileDivider()
            ChoiceRow("Brush") { ChipRow(BRUSHES, editor.brush) { editor.brush = it } }
        }
        TileDivider()
        ChoiceRow("This frame") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editor.editFrame { cleared() } }, Modifier.weight(1f)) { Text("Clear") }
                OutlinedButton(onClick = { editor.editFrame { inverted(surface) } }, Modifier.weight(1f)) { Text("Invert") }
                OutlinedButton(onClick = { editor.editFrame { flipped(surface) } }, Modifier.weight(1f)) { Text("Flip") }
            }
        }
    }
}
