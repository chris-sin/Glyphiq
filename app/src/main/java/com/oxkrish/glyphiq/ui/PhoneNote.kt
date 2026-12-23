package com.oxkrish.glyphiq.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.glyph.isSupportedPhone
import com.oxkrish.glyphiq.ui.components.NothingModal

/**
 * On any phone but the Phone (3) (other Nothing phones too: their Glyph lights differ), a note each
 * time the app opens: everything works on screen, but nothing lights on the back; ringtones made
 * here still play on a Phone (3).
 * OK closes it until the next open, "Don't remind me again" for good.
 */
@Composable
fun PhoneNote(settings: AppSettings) {
    val supported = remember { isSupportedPhone() }
    var shown by rememberSaveable { mutableStateOf(false) }
    if (supported || shown || settings.phoneNoteOff) return
    val close = { shown = true }
    NothingModal(
        title = "Made for the Glyph Matrix",
        message = "Glyphiq lights the Glyph Matrix of the Phone (3) and the Phone (4a) Pro. Other phones' Glyph " +
            "lights, Nothing's own included, are laid out differently, so nothing lights up on the back of this one. " +
            "You can still use the whole app and its previews, and make Glyph ringtones and notification sounds " +
            "for a Phone (3).",
        onBack = close,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("OK") }
            OutlinedButton(onClick = { settings.phoneNoteOff = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Don't remind me again")
            }
        }
    }
}
