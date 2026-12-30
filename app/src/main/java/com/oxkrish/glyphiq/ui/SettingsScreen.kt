@file:OptIn(ExperimentalMaterial3Api::class)

package com.oxkrish.glyphiq.ui

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NavTile
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SegmentedChoice
import com.oxkrish.glyphiq.ui.components.SubScreen
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.theme.isDark
import com.oxkrish.glyphiq.ui.theme.titleFamily

/** The app's own settings: theme, title font, home-screen icon, effect picker view. */
@Composable
fun SettingsScreen(settings: AppSettings, onBack: () -> Unit) = SubScreen("Settings", onBack) {
    SectionLabel("Theme")
    GroupPanel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SegmentedChoice(ThemeMode.entries, settings.theme, { it.label }) { settings.theme = it }
        }
        TileDivider()
        val dark = settings.isDark()
        SwitchRow(
            title = "Pure black",
            summary = if (dark) "True black background in dark mode" else "Applies in dark mode",
            checked = settings.pureBlack,
            enabled = dark,
            onChange = { settings.pureBlack = it },
        )
    }

    SectionLabel("Title font")
    GroupPanel {
        TitleFont.entries.forEachIndexed { i, font ->
            if (i > 0) TileDivider()
            ListItem(
                headlineContent = {
                    Text(settings.title("Glyphiq"), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = titleFamily(font)))
                },
                supportingContent = { NoteText(font.summary) },
                trailingContent = { RadioButton(selected = settings.titleFont == font, onClick = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().selectable(settings.titleFont == font, role = Role.RadioButton) { settings.titleFont = font },
            )
        }
        TileDivider()
        SwitchRow(
            title = "Capital titles",
            summary = "Write screen titles in capitals",
            checked = settings.uppercaseTitles,
            onChange = { settings.uppercaseTitles = it },
        )
    }

    SectionLabel("App icon")
    IdentityPicker()

    SectionLabel("Effect picker")
    GroupPanel {
        ChoiceRow("Show default effects as") {
            SegmentedChoice(PickerView.entries, settings.pickerView, { it.label }) { settings.pickerView = it }
        }
    }

    SectionLabel("About")
    GroupPanel {
        val context = LocalContext.current
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
        var toast by remember { mutableStateOf<Toast?>(null) }
        fun say(text: String) {
            toast?.cancel()
            toast = Toast.makeText(context, text, Toast.LENGTH_SHORT).also { it.show() }
        }
        // Tapping the version 7 times in a row shows Developer options on Home until the app closes.
        NavTile("Glyphiq", "Version ${version ?: "?"} · NP(3)", trailing = {}, onClick = {
            when (val left = DeveloperMode.tap()) {
                null -> say("Developer options are already on")
                0 -> say("Developer options are on until Glyphiq closes")
                in 1..4 -> say(if (left == 1) "1 tap away from developer options" else "$left taps away from developer options")
            }
        })
        TileDivider()
        NavTile("Show the introduction", "A quick tour of what Glyphiq does and where things are", onClick = { settings.introSeen = false })
    }
}

/**
 * The home-screen icon. Picking one asks to restart now or apply it when the user
 * leaves the app (switching can make Android close the app, so it never happens unannounced).
 */
@Composable
private fun IdentityPicker() {
    val context = LocalContext.current
    val current = remember { AppIdentity.current(context) }
    var pending by remember { mutableStateOf(AppIdentity.pending(context)) }
    var asking by remember { mutableStateOf<AppIdentity?>(null) }
    val chosen = pending ?: current
    GroupPanel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIdentity.entries.chunked(AppIdentity.DESIGNS).forEachIndexed { i, row ->
                NoteText(if (i == 0) "Dark" else "Light")
                Row(Modifier.fillMaxWidth()) {
                    for (identity in row) {
                        Column(
                            Modifier.weight(1f).selectable(identity == chosen, role = Role.RadioButton) { if (identity != chosen) asking = identity },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LauncherIcon(identity, selected = identity == chosen)
                            Text(identity.title, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            val waiting = pending
            if (waiting != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NoteText("The ${waiting.title} icon applies when you leave the app.", Modifier.weight(1f))
                    TextButton(onClick = { (context as? Activity)?.let { AppIdentity.applyAndRestart(it, waiting) } }) {
                        Text("Restart now")
                    }
                }
            } else {
                NoteText("The icon on your home screen. Glyphiq restarts to apply a new one.")
            }
        }
    }
    asking?.let { identity ->
        ChoiceModal(
            title = "Use the ${identity.title} icon?",
            message = "Glyphiq restarts to change its home-screen icon. Your settings stay. The new icon can take a " +
                "few seconds to appear, and you may need to put it back on your home screen.",
            primary = ModalAction("Restart now") {
                asking = null
                (context as? Activity)?.let { AppIdentity.applyAndRestart(it, identity) }
            },
            secondary = ModalAction("Later, when I leave the app") {
                asking = null
                if (identity == current) {
                    AppIdentity.setPending(context, null)
                    pending = null
                } else {
                    AppIdentity.setPending(context, identity)
                    pending = identity
                }
            },
            onDismiss = { asking = null },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LauncherIcon(identity, selected = false)
                Column {
                    Text(identity.title, style = MaterialTheme.typography.titleMedium)
                    NoteText(identity.summary)
                }
            }
        }
    }
}

/** A launcher icon as the home screen shows it: the adaptive layers' middle, in a circle. */
@Composable
private fun LauncherIcon(identity: AppIdentity, selected: Boolean) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Box(
        // A hairline round the icon, so a light one stands out on a light page (and a dark one on a dark page).
        Modifier.size(60.dp).border(2.dp, ring, CircleShape).padding(4.dp).clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        // Adaptive icons show the middle 72 of their 108 units: scale up by 1.5 to match.
        val layer = Modifier.fillMaxSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)
        Image(painterResource(identity.background), null, layer)
        Image(painterResource(identity.foreground), null, layer)
    }
}
