package com.oxkrish.glyphiq.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.glyphiq.core.device.DeviceProfile
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.NoteText

/** A small outlined "BETA" pill, beside Home's title on a phone whose support is in beta. */
@Composable
fun BetaBadge(modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = modifier,
    ) {
        Text(
            "BETA",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/**
 * On a phone whose support is in beta ([DeviceProfile.beta], also while simulated), a note at the
 * top of Home: what may not work yet. The close button hides it until the next time the app opens
 * (kept only in saved state, never in settings), so it is seen once per open, not once ever.
 */
@Composable
fun BetaBanner(profile: DeviceProfile, modifier: Modifier = Modifier) {
    var closed by rememberSaveable { mutableStateOf(false) }
    if (!profile.beta || closed) return
    GroupPanel(modifier) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${profile.displayName} support", style = MaterialTheme.typography.titleSmall)
                    BetaBadge()
                }
                NoteText(
                    "Glyphiq on the ${profile.displayName} is in beta testing and hasn't been checked on the phone " +
                        "yet, so some lights may not show or may look different. The previews show what's meant to " +
                        "light up.",
                )
            }
            IconButton(onClick = { closed = true }) {
                Icon(Icons.Filled.Close, contentDescription = "Close", Modifier.size(20.dp))
            }
        }
    }
}
