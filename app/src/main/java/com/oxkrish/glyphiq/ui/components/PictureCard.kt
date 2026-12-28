package com.oxkrish.glyphiq.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glyphiq.core.ringtone.DemoGroove
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.LiveLights
import com.glyphiq.core.ringtone.RingtoneEffect
import com.oxkrish.glyphiq.design.MyPicture
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.LocalMatrix
import kotlinx.coroutines.launch
import java.io.IOException

/** Picks the picture an effect of the user's own picture shows, with how it looks on the matrix beside it. */
@Composable
internal fun PictureCard(effect: RingtoneEffect, values: EffectValues) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val surface = LocalMatrix.current
    val picture by MyPicture.cover.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        problem = null
        scope.launch {
            try {
                MyPicture.pick(context, uri)
            } catch (e: IOException) {
                problem = e.message
            } finally {
                busy = false
            }
        }
    }
    SectionCard("Picture") {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            // The picture standing still, before the music moves it.
            val still = remember(effect, values, picture, surface) {
                GlyphTrack.preview(surface, LiveLights(surface, effect, values.withCover(picture)).next(DemoGroove.at(0)))
            }
            GlyphSurfacePreview(still, Modifier.size(96.dp))
            Column(Modifier.weight(1f)) {
                OutlinedButton(onClick = { open.launch(arrayOf("image/*")) }, enabled = !busy) {
                    Text(if (picture == null) "Choose a picture" else "Change picture")
                }
                if (picture != null) TextButton(onClick = { scope.launch { MyPicture.clear(context) } }, enabled = !busy) { Text("Use the sample cat") }
            }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        NoteText("Simple shapes with strong light and dark work best: a logo, a face, a pet. It stays on your phone. Follow, under Music sync, picks what sets it off.")
    }
}
