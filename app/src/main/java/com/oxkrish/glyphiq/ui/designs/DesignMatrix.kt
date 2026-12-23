package com.oxkrish.glyphiq.ui.designs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onVisibilityChanged
import com.glyphiq.core.design.GlyphDesign
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.components.frameTicks

/**
 * A design looping as it will on the back, while on screen. The frame index is read only while
 * drawing (no recomposition per frame).
 */
@Composable
fun DesignMatrix(design: GlyphDesign, modifier: Modifier = Modifier) {
    val frames = remember(design) { design.frames.map { GlyphFrame(design.surface, it.leds) } }
    var index by remember(design) { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    if (design.animated && shown) LaunchedEffect(design) { frameTicks { index = design.indexAt(it) } }
    GlyphSurfacePreview({ frames[index] }, design.surface, modifier.onVisibilityChanged { shown = it })
}

/** The outline that marks the picked design or frame (kept, see-through, when not picked, so nothing moves). */
@Composable
internal fun Modifier.pickedBorder(picked: Boolean, shape: Shape): Modifier =
    border(2.dp, if (picked) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
