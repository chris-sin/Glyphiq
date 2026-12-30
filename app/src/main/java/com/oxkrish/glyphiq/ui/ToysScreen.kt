package com.oxkrish.glyphiq.ui

import android.content.Context
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.faces.FaceScene
import com.glyphiq.core.scenes.Scenes
import com.oxkrish.glyphiq.toy.GlyphiqToys
import com.oxkrish.glyphiq.toy.MediaFeed
import com.oxkrish.glyphiq.toy.SendEvent
import com.oxkrish.glyphiq.toy.ToyPrefs
import com.oxkrish.glyphiq.toy.ToySection
import com.oxkrish.glyphiq.toy.batteryFeed
import com.oxkrish.glyphiq.toy.clockFeed
import com.oxkrish.glyphiq.toy.faceFeeds
import com.oxkrish.glyphiq.toy.prepareFace
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.AllowRow
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.ExpandRow
import com.oxkrish.glyphiq.ui.components.Unfold
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SubScreen
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.frameTicks
import com.oxkrish.glyphiq.ui.components.openNotificationAccess
import com.oxkrish.glyphiq.ui.components.rememberOnResume
import com.oxkrish.glyphiq.ui.components.rememberPrefsValue

/**
 * Glyphiq's Glyph Toys, in sections ([ToySection]). Each toy is a panel: a playable preview (fed
 * the same battery, clock and music data as on the phone), a switch that shows or hides it in
 * Nothing's toy list, and a folded Customise part with every option the toy has. Changes show in
 * the preview at once and reach a toy that is open on the back live (it watches its prefs).
 */
@Composable
fun ToysScreen(glyph: GlyphController, onOpenManager: (() -> Unit)?, onBack: () -> Unit) = SubScreen(
    "Glyph Toys", onBack, if (glyph.profile.glyphButton) ToysHelp else AlwaysOnToysHelp,
) {
    val context = LocalContext.current
    val prefs = remember { ToyPrefs(context) }
    val access = rememberOnResume { Triggers.hasNotificationAccess(context) }
    val toys = GlyphiqToys.on(glyph.profile)
    for (section in ToySection.entries) {
        val inSection = toys.filter { it.section == section }
        if (inSection.isEmpty()) continue // a phone without a Glyph Button has no games
        SectionLabel(section.title)
        for (toy in inSection) ToyPanel(glyph, toy, prefs, access)
    }
    InfoNote(
        "To use a toy on the back of your phone, keep it switched on here and add it in Nothing's Glyph Toys.",
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(onClick = { onOpenManager?.invoke() }, enabled = onOpenManager != null) {
            Text(if (onOpenManager != null) "Open Nothing's Glyph Toys" else "Needs a Nothing phone")
        }
    }
}

@Composable
private fun ToyPanel(glyph: GlyphController, toy: GlyphiqToys, prefs: ToyPrefs, access: Boolean) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(toy.isEnabled(context)) }
    var open by rememberSaveable(toy) { mutableStateOf(false) }
    val scene = remember(toy) { toyScene(context, toy, prefs) }
    // The options as stored; the preview's scene gets each change at once.
    var values by remember(toy) { mutableStateOf(scene?.settings()) }
    fun set(key: String, value: Float) {
        val s = scene ?: return
        val before = s.option(key)
        s.setParam(key, value)
        if (s.option(key) == before) return // unchanged: keeps a running focus timer
        prefs.setOption(toy.sceneId, key, s.option(key))
        if (toy == GlyphiqToys.FOCUS && (key == "focus" || key == "break")) prefs.focusState = null // a fresh round
        values = s.settings()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupPanel {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (scene != null) {
                    ToyPreview(
                        glyph, toy, scene,
                        onLook = {
                            // A long press may have changed the look: keep it.
                            scene.lookKey?.let { k -> prefs.setOption(toy.sceneId, k, scene.option(k)) }
                            values = scene.settings()
                        },
                        modifier = Modifier.widthIn(max = 200.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
                    )
                }
                Text(
                    toy.previewHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TileDivider()
            SwitchRow(
                title = stringResource(toy.title),
                summary = stringResource(toy.summary).let { if (glyph.profile.glyphButton) it else withoutButton(it) },
                checked = shown,
            ) {
                toy.setEnabled(context, it)
                shown = toy.isEnabled(context)
            }
            if (scene != null && scene.scored) {
                TileDivider()
                BestScoreRow(toy, prefs, scene)
            }
            if (toy == GlyphiqToys.NOW_PLAYING && !access) {
                TileDivider()
                AllowRow("Notification access", "Needed to see what's playing") { context.openNotificationAccess() }
            }
            val shownValues = values
            if (scene != null && shownValues != null) {
                TileDivider()
                ExpandRow("Customise", summaryOf(scene, shownValues), open) { open = it }
            }
        }
        // The same settings card as every light: the toy's own settings, then Look (Brightness).
        val shownValues = values
        if (scene != null && shownValues != null) {
            Unfold(open) {
                EffectSettingsCard(
                    scene, shownValues,
                    onParam = ::set,
                    onReset = { scene.options.forEach { set(it.key, it.toParam(it.default)) } },
                )
            }
        }
    }
}

/**
 * The game's best score, kept by the app across plays (on the phone and in the preview here),
 * live: a new best on the back shows here at once. Reset asks first.
 */
@Composable
private fun BestScoreRow(toy: GlyphiqToys, prefs: ToyPrefs, scene: ToyScene) {
    val best = rememberPrefsValue(prefs.prefs, prefs.bestKey(toy.sceneId)) { prefs.best(toy.sceneId) }
    var asking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Best score", style = MaterialTheme.typography.titleMedium)
            NoteText(if (best > 0) "Kept when you switch toys" else "No score yet")
        }
        if (best > 0) {
            Text(best.toString(), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = { asking = true }) { Text("Reset") }
        }
    }
    if (asking) {
        ChoiceModal(
            title = "Reset best score?",
            message = "Your best in ${stringResource(toy.title)} goes back to zero.",
            primary = ModalAction("Reset") {
                asking = false
                prefs.clearBest(toy.sceneId)
                scene.best = 0
            },
            onDismiss = { asking = false },
        )
    }
}

/** "Ring · 70%": the chosen looks (and a changed level) in one line, for the folded Customise row. */
private fun summaryOf(scene: ToyScene, values: EffectValues): String =
    scene.options.map { o -> o to o.fromParam(values[o.key]) }
        .filter { (o, v) -> !o.isToggle && !(o.isSlider && v == o.default) }
        .joinToString(" · ") { (o, v) -> o.format(v) }

/** A toy's text for a phone without a Glyph Button: its long-press sentence points to Customise instead. */
private fun withoutButton(text: String): String {
    val cut = text.indexOf("Long press the Glyph Button")
    return if (cut < 0) text else text.substring(0, cut) + "Choose the look under Customise."
}

/** Help on a phone without a Glyph Button (Phone (4a) Pro): toys show only on the always-on display. */
private val AlwaysOnToysHelp = Help(
    "Glyph Toys",
    "On this phone" to "This phone has no Glyph Button, so Glyph Toys show while the screen is off: the " +
        "battery, the clock and the clock faces. Pick one in Nothing's Always-on Glyph Toy setting. It changes " +
        "about once a minute.",
    "Customise" to "Open Customise under a toy to choose its look and details: clock faces, seconds and hour " +
        "marks, battery looks and brightness. The preview changes as you choose, and the toy on the back " +
        "changes too.",
    "Switching off" to "A toy switched off here disappears from Nothing's list.",
)

private val ToysHelp = Help(
    "Glyph Toys",
    "Adding a toy" to "Keep the toy switched on here, then open Nothing's Glyph Toys (button below) and " +
        "add it to your list.",
    "Customise" to "Open Customise under a toy to choose its look and details: clock faces, seconds and hour " +
        "marks, battery looks, timer lengths, dice and coin faces, game pace, and brightness. The preview " +
        "changes as you choose, and a toy that's open on the back changes too.",
    "Using them" to "Press the Glyph Button on the back to go through your toys and stop on one. Then use " +
        "the phone's motion: nod it (tip the top toward or away from you, and back) to jump in Nod Dash, roll " +
        "the dice, flip the coin or start the focus timer; tilt it left or right to steer in Tilt Dodge; tilt it any " +
        "way to turn Tilt Snake or aim in Bug Zap (up: tip the top edge away from you, down: toward you; Customise " +
        "can swap that). Gentle moves are enough: no need to shake it.",
    "Best scores" to "Each game keeps your best score, on the phone and in the previews here. It stays when " +
        "you switch toys or close the app; Reset under the game clears it.",
    "Why motion" to "A short press of the Glyph Button always moves on to the next toy (that's Nothing OS), " +
        "so the toys use the phone's motion instead.",
    "Long press" to "A long press of the Glyph Button changes the look (battery, clock), switches one or two " +
        "dice, resets the focus timer, plays or pauses music in Now playing, and restarts a game.",
    "Always on" to "Battery, Clock and every clock face can stay on with the screen off: pick one in " +
        "Nothing's Always-on Glyph Toy setting.",
    "Focus timer" to "It keeps counting while you use other toys or put the phone down; a break starts by itself " +
        "when the work time is up (you can turn that off).",
    "Switching off" to "A toy switched off here disappears from Nothing's list and from the Glyph Button.",
)

/** The toy's scene as the phone builds it, with the user's options. */
private fun toyScene(context: Context, toy: GlyphiqToys, prefs: ToyPrefs): ToyScene? =
    (Scenes.create(toy.sceneId) as? ToyScene)?.also { s ->
        prefs.applyTo(toy.sceneId, s)
        prepareFace(context, s)
    }

/**
 * The toy's scene running on screen at 30 fps. Tap = press (the nod), long press = the toy's long
 * press ([onLook] then stores a changed look); for steering toys a sideways drag stands in for
 * tilting the phone (letting go levels it).
 */
@Composable
private fun ToyPreview(glyph: GlyphController, toy: GlyphiqToys, scene: ToyScene, onLook: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val surface = glyph.profile.surface
    var frame by remember { mutableStateOf(GlyphFrame.blank(surface)) }
    var now by remember { mutableLongStateOf(0L) }
    // The same outside data the toy gets on the phone (only while this preview is on screen).
    DisposableEffect(scene) {
        val send: SendEvent = { make -> scene.onEvent(make(now)) }
        val feeds = when {
            scene is FaceScene -> faceFeeds(context, scene, send)
            toy == GlyphiqToys.BATTERY -> listOf(batteryFeed(context, send))
            toy == GlyphiqToys.FOCUS -> listOf(clockFeed(send))
            toy == GlyphiqToys.NOW_PLAYING -> listOf(MediaFeed(context, send))
            else -> emptyList()
        }
        onDispose { feeds.forEach { it.stop() } }
    }
    // Animates only while on screen: the page holds every toy at once. The toy's clock pauses
    // while it is scrolled away, so it carries on where it was.
    var shown by remember { mutableStateOf(false) }
    val elapsed = remember(scene) { longArrayOf(0L) }
    var bestSeen = remember(scene) { scene.best }
    // A preview left alone still scores (blocks miss a paddle that doesn't move): only a game the
    // user played here may set a best.
    val played = remember(scene) { booleanArrayOf(false) }
    LaunchedEffect(scene, shown) {
        if (!shown) return@LaunchedEffect
        val base = elapsed[0]
        frameTicks { ms ->
            val t = base + ms
            elapsed[0] = t
            now = t
            frame = scene.render(surface, t)
            if (scene.best < bestSeen) bestSeen = scene.best // reset
            if (played[0] && scene.scored && scene.best > bestSeen) {
                bestSeen = scene.best
                ToyPrefs(context).offerBest(toy.sceneId, bestSeen)
            }
        }
    }
    val steer = if (toy.steerBothWays) {
        Modifier.pointerInput(scene) {
            var x = 0f
            var y = 0f
            detectDragGestures(
                onDragStart = { x = 0f; y = 0f; played[0] = true },
                onDragEnd = { scene.onEvent(GlyphEvent.Tilt(now, 0f, 0f)) },
                onDragCancel = { scene.onEvent(GlyphEvent.Tilt(now, 0f, 0f)) },
            ) { change, d ->
                change.consume()
                x = (x + d.x / (size.width * 1.5f)).coerceIn(-1f, 1f)
                y = (y + d.y / (size.height * 1.5f)).coerceIn(-1f, 1f)
                // As the game reads the phone: its "up is" option flips the tilt, so flip the drag back.
                val flip = if (scene.options.any { it.key == "updown" } && scene.option("updown") == 1) -1f else 1f
                scene.onEvent(GlyphEvent.Tilt(now, x, y * flip))
            }
        }
    } else if (toy.steer) {
        Modifier.pointerInput(scene) {
            var x = 0f
            detectHorizontalDragGestures(
                onDragStart = { x = 0f; played[0] = true },
                onDragEnd = { scene.onEvent(GlyphEvent.Tilt(now, 0f)) },
                onDragCancel = { scene.onEvent(GlyphEvent.Tilt(now, 0f)) },
            ) { _, dx ->
                x = (x + dx / (size.width * 1.5f)).coerceIn(-1f, 1f)
                scene.onEvent(GlyphEvent.Tilt(now, x))
            }
        }
    } else {
        Modifier
    }
    GlyphSurfacePreview(
        { frame },
        surface,
        modifier.onVisibilityChanged { shown = it }.then(steer).pointerInput(scene) {
            detectTapGestures(
                onTap = {
                    played[0] = true
                    if (!toy.steer) scene.onEvent(GlyphEvent.Press(now))
                },
                onLongPress = {
                    played[0] = true
                    scene.onEvent(GlyphEvent.LongPress(now))
                    onLook()
                },
            )
        },
    )
}
