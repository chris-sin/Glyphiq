package com.oxkrish.glyphiq.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The switch under the Glyph app's Sounds title (Notifications | Ringtones): a round track a shade
 * off the page, the chosen half a darker pill that slides across. No outlines or check marks.
 * Measured on the phone: track #1E2122 and pill #292929 on the #181C1E page, 36 dp tall.
 */
@Composable
fun <T> PillTabs(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, enabled: Boolean = true, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val track = lerp(scheme.surfaceContainerLowest, scheme.onSurface, 0.03f)
    val pill = lerp(scheme.surfaceContainerLowest, scheme.onSurface, 0.07f)
    BoxWithConstraints(modifier.fillMaxWidth().height(40.dp).clip(CircleShape).background(track).padding(2.dp)) {
        val width = maxWidth / options.size
        val x by animateDpAsState(
            width * options.indexOf(selected).coerceAtLeast(0),
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "pill",
        )
        Box(Modifier.offset(x = x).width(width).fillMaxHeight().clip(CircleShape).background(pill))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            options.forEach { option ->
                val on = option == selected
                val color by animateColorAsState(if (on) scheme.onSurface else scheme.onSurfaceVariant, label = "pill text")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .selectable(on, enabled = enabled, role = Role.Tab, onClick = { onSelect(option) }),
                    contentAlignment = Alignment.Center,
                ) { Text(label(option), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = color) }
            }
        }
    }
}
