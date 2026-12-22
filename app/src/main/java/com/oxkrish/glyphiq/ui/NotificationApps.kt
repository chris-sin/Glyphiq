package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.ui.components.SearchField
import com.oxkrish.glyphiq.ui.components.rememberDebounced

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.oxkrish.glyphiq.trigger.GlyphNotificationListener
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.glyphiq.core.device.DeviceProfiles
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.oxkrish.glyphiq.ui.components.EffectBrowserSheet
import com.glyphiq.core.moments.MomentLooks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The app picker of Notification lights: all apps or chosen ones, each with its own look.

/** An app that can be picked: package, name and icon. */
internal class PickableApp(val pkg: String, val label: String, val icon: ImageBitmap)

/** The launcher apps (not us), loaded once in the background. */
@Composable
internal fun rememberInstalledApps(): List<PickableApp>? {
    val context = LocalContext.current
    var all by remember { mutableStateOf<List<PickableApp>?>(null) }
    LaunchedEffect(Unit) {
        all = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != context.packageName }
                .map { info ->
                    PickableApp(info.packageName, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info).toBitmap(72, 72).asImageBitmap())
                }
                .sortedBy { it.label.lowercase() }
        }
    }
    return all
}

/** All apps or chosen ones, the lit apps' icons, and a sheet to choose. */
@Composable
internal fun AppsPanel(
    installed: List<PickableApp>?,
    allApps: Boolean,
    apps: Set<String>,
    except: Set<String>,
    onAll: (Boolean) -> Unit,
    onApps: (Set<String>) -> Unit,
    onExcept: (Set<String>) -> Unit,
    s: TriggerSettings,
) {
    var sheet by remember { mutableStateOf(false) }
    GroupPanel {
        val lit = installed?.filter { if (allApps) it.pkg !in except else it.pkg in apps }.orEmpty()
        Column(Modifier.padding(16.dp)) {
            ChipRow(listOf(false to "Apps I choose", true to "All apps"), allApps, onAll)
        }
        TileDivider()
        Row(
            Modifier.fillMaxWidth().clickable(enabled = installed != null) { sheet = true }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        allApps && except.isEmpty() -> "Every app lights up"
                        allApps -> "Every app but ${except.size} lights up"
                        apps.isEmpty() -> "No apps yet"
                        else -> plural(apps.size, "app lights up", "apps light up")
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (!allApps && lit.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        lit.take(6).forEach { Image(it.icon, null, Modifier.size(24.dp)) }
                        if (lit.size > 6) {
                            Text("+${lit.size - 6}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else if (allApps) {
                    NoteText("Silent and ongoing notifications never light up.")
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                if (allApps) "Leave out" else "Choose",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.material3.Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (sheet && installed != null) {
        AppSheet(installed, allApps, apps, except, onApps, onExcept, s) { sheet = false }
    }
}

/**
 * Every app with a switch (on = it lights up), recently notifying ones first, with search and
 * select all / none over what's shown. With All apps, switching one off leaves it out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSheet(
    installed: List<PickableApp>,
    allApps: Boolean,
    apps: Set<String>,
    except: Set<String>,
    onApps: (Set<String>) -> Unit,
    onExcept: (Set<String>) -> Unit,
    s: TriggerSettings,
    onClose: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var looks by remember { mutableStateOf(installed.associate { it.pkg to s.appLook(it.pkg) }) }
    val recent = remember { GlyphNotificationListener.Recent.apps() }
    fun lit(pkg: String) = if (allApps) pkg !in except else pkg in apps
    fun set(pkgs: Collection<String>, light: Boolean) {
        if (allApps) onExcept(if (light) except - pkgs.toSet() else except + pkgs) else onApps(if (light) apps + pkgs else apps - pkgs.toSet())
    }
    val searched = rememberDebounced(query)
    val shown = remember(installed, searched) { installed.filter { searched.isBlank() || it.label.contains(searched.trim(), ignoreCase = true) } }
    val byPkg = shown.associateBy { it.pkg }
    val recentShown = recent.mapNotNull { byPkg[it] }.take(8)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = state) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                LocalAppSettings.current.title(if (allApps) "Apps to leave out" else "Apps that light up"),
                style = MaterialTheme.typography.titleLarge,
            )
            SearchField(query, { query = it }, "Search apps")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${shown.count { lit(it.pkg) }} of ${shown.size} light up",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { set(shown.map { it.pkg }, true) }, enabled = shown.any { !lit(it.pkg) }) { Text("Select all") }
                TextButton(onClick = { set(shown.map { it.pkg }, false) }, enabled = shown.any { lit(it.pkg) }) { Text("None") }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
            if (recentShown.isNotEmpty()) {
                item { SheetHeading("Recently notified") }
                items(recentShown, key = { "r" + it.pkg }) { app ->
                    AppRow(app, lit(app.pkg), looks[app.pkg], { set(listOf(app.pkg), it) }) { look ->
                        s.setAppLook(app.pkg, look)
                        looks = looks + (app.pkg to look)
                    }
                }
                item { SheetHeading("All apps") }
            }
            items(shown, key = { it.pkg }) { app ->
                AppRow(app, lit(app.pkg), looks[app.pkg], { set(listOf(app.pkg), it) }) { look ->
                    s.setAppLook(app.pkg, look)
                    looks = looks + (app.pkg to look)
                }
            }
            if (shown.isEmpty()) {
                item { NoteText("No app matches.", Modifier.padding(16.dp)) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SheetHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun AppRow(app: PickableApp, lit: Boolean, look: MomentLook?, onLit: (Boolean) -> Unit, onLook: (MomentLook?) -> Unit) {
    ListItem(
        leadingContent = { Image(app.icon, contentDescription = null, modifier = Modifier.size(36.dp)) },
        headlineContent = { Text(app.label, style = MaterialTheme.typography.titleMedium) },
        supportingContent = if (lit) {
            { LookMenu(look, onLook) }
        } else {
            null
        },
        trailingContent = { Switch(checked = lit, onCheckedChange = onLit) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { onLit(!lit) },
    )
}

/**
 * "Effect: Default ▾": an app's or person's own light effect (with that effect's settings), or the
 * default (null). "Choose…" opens the same picker as the page's, library included.
 */
@Composable
internal fun LookMenu(look: MomentLook?, onLook: (MomentLook?) -> Unit) {
    val context = LocalContext.current
    val s = remember { TriggerSettings(context) }
    var open by remember { mutableStateOf(false) }
    var browsing by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("Effect: " + (look?.title ?: "Default") + " ▾", style = MaterialTheme.typography.bodySmall)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Default") }, onClick = { onLook(null); open = false })
            DropdownMenuItem(text = { Text("Choose an effect…") }, onClick = { browsing = true; open = false })
        }
    }
    if (browsing) {
        val shown = look ?: s.notifyLook
        val sample = remember { Moment(MomentKind.NOTIFICATION, "Alex", "Glyphiq") }
        EffectBrowserSheet(
            shown, s.momentValues(MomentKind.NOTIFICATION, shown), DeviceProfiles.PHONE_3.surface as MatrixSurface, null,
            MomentLooks.all, remember { MomentTiles(MomentKind.NOTIFICATION, sample) }, "Light effects",
            onSelect = onLook, onDismiss = { browsing = false },
            saved = { s.momentValues(MomentKind.NOTIFICATION, it) }, more = EffectLooks.all,
        )
    }
}
