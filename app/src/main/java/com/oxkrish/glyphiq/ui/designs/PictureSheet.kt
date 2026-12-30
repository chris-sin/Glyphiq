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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.EffectValues
import com.oxkrish.glyphiq.design.Imported
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A picture or GIF on its way into the library: the same look settings as video lights (style,
 * invert, contrast...), previewed at once, then saved as a design.
 */
@Composable
fun PictureSheet(picture: Imported.Picture, surface: MatrixSurface, onClose: () -> Unit, onSave: (GlyphDesign) -> Unit) {
    var values by remember { mutableStateOf(PictureLook.defaults()) }
    var title by remember { mutableStateOf(picture.title) }
    // Off the main thread: a GIF has up to a thousand frames. The one before stays up meanwhile.
    val made by produceState<Pair<EffectValues, GlyphDesign>?>(null, values) {
        val v = values
        value = withContext(Dispatchers.Default) { v to GlyphDesign(surface, DesignPictures.frames(picture.cells, picture.ms, surface, v)) }
    }
    val design = made?.second

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(if (picture.cells.size > 1) "New design from a GIF" else "New design from a picture", style = MaterialTheme.typography.titleLarge)
            val face = Modifier.widthIn(max = 260.dp).align(Alignment.CenterHorizontally)
            if (design != null) DesignMatrix(design, face) else GlyphSurfacePreview(GlyphFrame.blank(surface), face)
            DesignNameField(title, { title = it })
            EffectSettingsCard(
                PictureLook, values,
                onParam = { key, v -> values = values.with(key, v) },
                onReset = { values = PictureLook.defaults() },
            )
            Button(
                onClick = { design?.let { onSave(it.copy(meta = DesignMeta(title = title.trim()))) } },
                Modifier.fillMaxWidth(), enabled = made?.first === values,
            ) { Text("Save") }
        }
    }
}
