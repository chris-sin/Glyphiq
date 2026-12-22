@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui.designs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glyphiq.core.design.DesignMeta
import com.glyphiq.core.design.DesignPictures
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.design.DesignPictures.PictureLook
import com.oxkrish.glyphiq.design.Imported
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard

/**
 * A picture or GIF on its way into the library: the same look settings as video lights (style,
 * invert, contrast...), previewed at once, then saved as a design.
 */
@Composable
fun PictureSheet(picture: Imported.Picture, surface: MatrixSurface, onClose: () -> Unit, onSave: (GlyphDesign) -> Unit) {
    var values by remember { mutableStateOf(PictureLook.defaults()) }
    var title by remember { mutableStateOf(picture.title) }
    val design = remember(values) { GlyphDesign(surface, DesignPictures.frames(picture.cells, picture.ms, surface, values)) }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(if (picture.cells.size > 1) "New design from a GIF" else "New design from a picture", style = MaterialTheme.typography.titleLarge)
            DesignMatrix(design, Modifier.widthIn(max = 260.dp).align(Alignment.CenterHorizontally))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(DesignMeta.TITLE_MAX) },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            EffectSettingsCard(
                PictureLook, values,
                onParam = { key, v -> values = values.with(key, v) },
                onReset = { values = PictureLook.defaults() },
            )
            Button(onClick = { onSave(design.copy(meta = DesignMeta(title = title.trim()))) }, Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
}
