package com.oxkrish.glyphiq.ringtone

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/** A one-off message from the ringtone editor, shown as a snackbar. */
data class Notice(val text: String, val kind: Kind = Kind.INFO, val action: Action? = null) {
    enum class Kind { INFO, SUCCESS, ERROR }
    enum class Action { SET_AS }
}

/**
 * The ringtone editor's outcomes ("Saved", errors, "Cancelled") as Nothing-style snackbars. Shown
 * at app level, not inside the editor, because the editor closes itself when a load fails or is
 * cancelled, and the message must still be seen (on the Sounds tab).
 */
@Composable
fun ComposerNotices(composer: RingtoneComposer, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(composer) {
        composer.notices.collect { n ->
            snackbar.currentSnackbarData?.dismiss() // the newest message wins; no queue of stale ones
            scope.launch {
                val use = composer.use
                val r = snackbar.showSnackbar(NoticeVisuals(n, use.action))
                if (r == SnackbarResult.ActionPerformed && n.action == Notice.Action.SET_AS) composer.setAs(context, use)
            }
        }
    }
    SnackbarHost(snackbar, modifier) { data ->
        val error = (data.visuals as? NoticeVisuals)?.notice?.kind == Notice.Kind.ERROR
        Snackbar(
            data,
            // Nothing-style toast: dark pill, white text; red only for errors.
            containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.inverseSurface,
            contentColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inverseOnSurface,
            // The snackbar is inverse-coloured: primary (white on dark) would vanish on it.
            actionColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.inverseOnSurface,
            dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

private class NoticeVisuals(val notice: Notice, setAs: String) : SnackbarVisuals {
    override val message: String = notice.text
    override val actionLabel: String? = if (notice.action == Notice.Action.SET_AS) setAs else null
    override val withDismissAction: Boolean = true
    override val duration: SnackbarDuration =
        if (notice.action != null || notice.kind == Notice.Kind.ERROR || notice.text.length > 80) {
            SnackbarDuration.Long
        } else {
            SnackbarDuration.Short
        }
}
