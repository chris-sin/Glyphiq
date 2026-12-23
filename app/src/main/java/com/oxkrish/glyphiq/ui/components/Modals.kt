package com.oxkrish.glyphiq.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oxkrish.glyphiq.ui.LocalAppSettings
import kotlin.math.roundToInt

/*
 * The app's modals, in one style: a flat rounded card, a dot-matrix title, a grey message, then
 * the dialog's own content and its buttons stacked full width (pill buttons, primary on top).
 */

/** The shared frame of every modal. Tapping outside never dismisses; Back calls [onBack] if given. */
@Composable
fun NothingModal(
    title: String,
    message: String?,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = { onBack?.invoke() },
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = onBack != null),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(LocalAppSettings.current.title(title), style = MaterialTheme.typography.titleLarge)
                    if (message != null) {
                        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                content()
            }
        }
    }
}

/**
 * A long job in progress: [title] names it, [message] says the current step, and a bar with a
 * small live percentage at its right shows how far it is ([progress] 0..1; 0 = not measurable yet). With
 * [onCancel] it has a Cancel button, and Back cancels too; without it, it can't be dismissed.
 */
@Composable
fun ProgressModal(title: String, message: String, progress: Float, onCancel: (() -> Unit)?) {
    NothingModal(title, message, onBack = onCancel) {
        val shown by animateFloatAsState(progress.coerceIn(0f, 1f), label = "progress")
        // The bar with the percentage at its right, small and in tabular figures so it doesn't jitter.
        Row(verticalAlignment = Alignment.CenterVertically) {
            val barModifier = Modifier.weight(1f).height(4.dp)
            if (progress > 0f) {
                LinearProgressIndicator(progress = { shown }, modifier = barModifier, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
            } else {
                LinearProgressIndicator(barModifier, strokeCap = StrokeCap.Round, gapSize = 0.dp)
            }
            Text(
                if (progress > 0f) "${(shown * 100).roundToInt()}%" else "",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 48.dp).padding(start = 12.dp),
            )
        }
        if (onCancel != null) {
            TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
        }
    }
}

/** One button of a [ChoiceModal]. */
class ModalAction(val label: String, val onClick: () -> Unit)

/**
 * A question with up to three answers: [primary] (filled), [secondary] (outlined), then a quiet
 * Cancel that calls [onDismiss], as Back does. [content] goes between the message and the buttons.
 */
@Composable
fun ChoiceModal(
    title: String,
    message: String?,
    primary: ModalAction,
    secondary: ModalAction? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    NothingModal(title, message, onBack = onDismiss) {
        content()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = primary.onClick, modifier = Modifier.fillMaxWidth()) { Text(primary.label) }
            if (secondary != null) {
                OutlinedButton(onClick = secondary.onClick, modifier = Modifier.fillMaxWidth()) { Text(secondary.label) }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel", textAlign = TextAlign.Center)
            }
        }
    }
}
