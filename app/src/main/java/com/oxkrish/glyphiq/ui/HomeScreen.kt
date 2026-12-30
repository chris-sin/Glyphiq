package com.oxkrish.glyphiq.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.GlyphTrack
import com.oxkrish.glyphiq.design.Designs
import com.oxkrish.glyphiq.live.LiveSettings
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.oxkrish.glyphiq.ringtone.RingtoneComposer
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.show.ShowSettings
import com.oxkrish.glyphiq.toy.GlyphiqToys
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.trigger.Triggers
import com.oxkrish.glyphiq.ui.components.FeatureCard
import com.oxkrish.glyphiq.ui.components.FloatingTab
import com.oxkrish.glyphiq.ui.components.FloatingTabs
import com.oxkrish.glyphiq.ui.components.FloatingTabsClearance
import com.oxkrish.glyphiq.ui.components.GlyphiqIcons
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.rememberCompactOnScroll
import com.oxkrish.glyphiq.ui.components.rememberSetting
import com.oxkrish.glyphiq.ui.events.EventGroup
import com.oxkrish.glyphiq.ui.events.PROGRESS_SUMMARY
import com.oxkrish.glyphiq.ui.events.onLine

/** Where the app is. Home holds the two tabs; each card opens one of the others. */
enum class Destination { HOME, COMPOSER, LIVE, ANIMATIONS, TOYS, DESIGNS, CANVAS, DEVELOPER, SETTINGS, BATTERY_LIGHTS, NOTIFICATION_LIGHTS, CALL_LIGHTS, SCREEN_LIGHTS, HAND_LIGHTS, PROGRESS }

/** Home's two tabs, as in Nothing's Glyph app: the matrix's features, and sounds (ringtones and notification sounds). */
enum class HomeTab { GLYPH, SOUNDS }

private val Tabs = listOf(FloatingTab(GlyphiqIcons.Matrix, "Glyph"), FloatingTab(GlyphiqIcons.Ringtone, "Sounds"))

/**
 * Home, laid out like Nothing's Glyph app: two tabs switched by the floating pill at the bottom.
 * The Glyph tab has the settings gear, the big title, the live matrix as the hero and feature cards
 * in sections (System, Tools); the Sounds tab is where ringtones and notification sounds start (the editor,
 * opened from here, is only Trim → Lights → Save). Back on the Sounds tab returns to the Glyph tab.
 */
@Composable
fun HomeScreen(
    glyph: GlyphController,
    composer: RingtoneComposer,
    tab: HomeTab,
    onTab: (HomeTab) -> Unit,
    onNavigate: (Destination) -> Unit,
    covered: Boolean = false,
) {
    BackHandler(enabled = !covered && tab != HomeTab.GLYPH) { onTab(HomeTab.GLYPH) }
    val tabs = rememberCompactOnScroll()
    // Both tabs stay composed, so a switch only slides them (building a tab on each switch cost
    // 25-75 ms frames). Pages slide as in Nothing's Glyph app: a tab to the right comes in from the right.
    val pager = rememberPagerState(initialPage = tab.ordinal) { HomeTab.entries.size }
    LaunchedEffect(tab) {
        tabs.compact = false
        if (pager.currentPage != tab.ordinal || pager.currentPageOffsetFraction != 0f) {
            pager.animateScrollToPage(tab.ordinal, animationSpec = tween(320, easing = FastOutSlowInEasing))
        }
    }
    Box(Modifier.fillMaxSize().nestedScroll(tabs.connection)) {
        CompositionLocalProvider(LocalHomeCovered provides covered) {
            HorizontalPager(pager, userScrollEnabled = false, beyondViewportPageCount = 1, key = { it }) { page ->
                when (HomeTab.entries[page]) {
                    HomeTab.GLYPH -> GlyphTab(glyph, onNavigate)
                    HomeTab.SOUNDS -> SoundsTab(composer, onEdit = { onNavigate(Destination.COMPOSER) })
                }
            }
        }
        FloatingTabs(
            Tabs, tab.ordinal, { onTab(HomeTab.entries[it]) },
            Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            compact = tabs.compact,
        )
    }
}

@Composable
private fun GlyphTab(glyph: GlyphController, onNavigate: (Destination) -> Unit) {
    val context = LocalContext.current
    val live by LiveVisualizer.status.collectAsStateWithLifecycle()
    val playing = rememberShowPlaying()
    val showOn = playing != null
    val connected = glyph.offBack() == null
    val liveSettings = remember { LiveSettings(context) }
    val triggers = remember { TriggerSettings(context) }
    val covered = LocalHomeCovered.current
    LaunchedEffect(covered) { glyph.heroShown = !covered }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = FloatingTabsClearance),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = { onNavigate(Destination.SETTINGS) }) {
                Icon(GlyphiqIcons.Gear, contentDescription = "Settings", Modifier.size(26.dp))
            }
        }
        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(LocalAppSettings.current.title("Glyphiq"), style = MaterialTheme.typography.displaySmall)
            if (glyph.profile.beta) BetaBadge(Modifier.padding(start = 12.dp))
        }
        BetaBanner(glyph.profile, Modifier.padding(top = 16.dp))

        // The hero: a live matrix (tap for Animations).
        HeroMatrix(
            glyph, live.running, showOn,
            Modifier
                .padding(top = 28.dp, bottom = 8.dp)
                .widthIn(max = 250.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .clip(CircleShape)
                .clickable(onClickLabel = "Live animation") { onNavigate(Destination.ANIMATIONS) },
        )
        StatusLine(glyph.status, glyph.simulated, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp))

        // As in Nothing's Glyph app: each section leads with one wide tile, the rest are half width.
        SectionLabel("System")
        FeatureCard(
            title = "Music visualizer",
            summary = if (live.running) "On · ${liveSettings.effect.title} · follows any app's music" else "Lights the matrix to whatever music is playing",
            onClick = { onNavigate(Destination.LIVE) },
            checked = live.running,
            toggleEnabled = connected || live.running,
            onCheckedChange = { on ->
                when {
                    !on -> LiveVisualizer.stop(context)
                    // First time: the Live page asks for audio access, then starts.
                    !LiveVisualizer.hasAudioPermission(context) -> onNavigate(Destination.LIVE)
                    else -> LiveVisualizer.start(context)
                }
            },
        ) { Icon(GlyphiqIcons.Levels, null, cardIcon) }
        var callsOn by rememberSetting(triggers::calls)
        var notifyOn by rememberSetting(triggers::notify)
        var batteryOn by remember { mutableStateOf(triggers.anyBattery) }
        val picks = notifyPicks(triggers)
        CardPair(
            {
                FeatureCard(
                    title = "Call lights",
                    summary = if (callsOn) "On · shows who's calling" else "Shows who's calling",
                    onClick = { onNavigate(Destination.CALL_LIGHTS) },
                    modifier = it,
                    checked = callsOn,
                    onCheckedChange = { on ->
                        // First time: the page explains and asks for notification access.
                        if (on && (!Triggers.hasNotificationAccess(context) || !triggers.callNoteSeen)) {
                            onNavigate(Destination.CALL_LIGHTS)
                        } else {
                            callsOn = on
                        }
                    },
                ) { Icon(GlyphiqIcons.Call, null, cardIcon) }
            },
            {
                FeatureCard(
                    title = "Notification lights",
                    summary = if (notifyOn) "On · ${picks ?: "nothing picked yet"}" else "A light for the apps and people you pick",
                    onClick = { onNavigate(Destination.NOTIFICATION_LIGHTS) },
                    modifier = it,
                    checked = notifyOn,
                    onCheckedChange = { on ->
                        // First time: the page explains and asks for notification access.
                        if (on && (!Triggers.hasNotificationAccess(context) || picks == null)) {
                            onNavigate(Destination.NOTIFICATION_LIGHTS)
                        } else {
                            notifyOn = on
                        }
                    },
                ) { Icon(GlyphiqIcons.Bell, null, cardIcon) }
            },
        )
        CardPair(
            {
                FeatureCard(
                    title = "Battery lights",
                    summary = if (batteryOn) "On · plugging in, low and charged" else "Plugging in, low and charged",
                    onClick = { onNavigate(Destination.BATTERY_LIGHTS) },
                    modifier = it,
                    checked = batteryOn,
                    onCheckedChange = { on ->
                        triggers.charging = on
                        triggers.low = on
                        triggers.charged = on
                        batteryOn = triggers.anyBattery
                        Triggers.sync(context)
                    },
                ) { Icon(GlyphiqIcons.Battery, null, cardIcon) }
            },
            { EventGroupCard(EventGroup.SCREEN, Destination.SCREEN_LIGHTS, GlyphiqIcons.Phone, triggers, onNavigate, it) },
        )
        var progressOn by remember { mutableStateOf(triggers.lights(PhoneEvent.PROGRESS)) }
        CardPair(
            { EventGroupCard(EventGroup.HANDS, Destination.HAND_LIGHTS, GlyphiqIcons.Volume, triggers, onNavigate, it) },
            {
                FeatureCard(
                    title = PhoneEvent.PROGRESS.title,
                    summary = if (progressOn) onLine(PROGRESS_SUMMARY) else PROGRESS_SUMMARY,
                    onClick = { onNavigate(Destination.PROGRESS) },
                    modifier = it,
                    checked = progressOn,
                    onCheckedChange = { on ->
                        // First time: the page explains and asks for notification access.
                        if (on && !Triggers.hasNotificationAccess(context)) {
                            onNavigate(Destination.PROGRESS)
                        } else {
                            triggers.setLights(PhoneEvent.PROGRESS, on)
                            progressOn = on
                        }
                    },
                ) { Icon(GlyphiqIcons.Progress, null, cardIcon) }
            },
        )

        Spacer(Modifier.size(12.dp))
        SectionLabel("Tools")
        val offeredToys = GlyphiqToys.on(glyph.profile)
        var toysOn by remember(offeredToys) { mutableStateOf(offeredToys.associateWith { it.isEnabled(context) }) }
        FeatureCard(
            title = "Glyph Toys",
            summary = if (glyph.profile.glyphButton) "Battery, clock, focus timer, dice and games" else "Clock faces, battery and time for always-on",
            onClick = { onNavigate(Destination.TOYS) },
            checked = toysOn.values.any { it },
            onCheckedChange = { on ->
                offeredToys.forEach { it.setEnabled(context, on) }
                toysOn = offeredToys.associateWith { it.isEnabled(context) }
            },
        ) { ToyCircles(toysOn) }
        CardPair(
            {
                ShowCard(
                    ShowMode.ANIMATION, playing, "Live animation", "Your name or a pattern, looping until you stop it",
                    Destination.ANIMATIONS, connected, onNavigate, it, ready = { true },
                ) { Icon(GlyphiqIcons.Animation, null, cardIcon) }
            },
            {
                ShowCard(
                    ShowMode.DESIGN, playing, "Designs", "Your pictures and GIFs on the back",
                    Destination.DESIGNS, connected, onNavigate, it,
                    ready = { ShowSettings(context).design?.let { Designs.exists(context, it) } == true },
                ) { Icon(GlyphiqIcons.Design, null, cardIcon) }
            },
        )
        CardPair(
            {
                FeatureCard(
                    title = "Canvas",
                    summary = "Draw on the back, live; keep it in Designs",
                    onClick = { onNavigate(Destination.CANVAS) },
                    modifier = it,
                ) { Icon(GlyphiqIcons.Canvas, null, cardIcon) }
            },
            if (DeveloperMode.unlocked) {
                {
                    FeatureCard(
                        title = "Developer options",
                        summary = "Test patterns, levels, LED map",
                        onClick = { onNavigate(Destination.DEVELOPER) },
                        modifier = it,
                    ) { Icon(Icons.Outlined.Build, null, cardIcon) }
                }
            } else null,
        )

        Spacer(Modifier.size(8.dp))
        InfoNote(
            "Glyphiq lights the Glyph Matrix on the back of your phone. Flashing lights may not be safe for " +
                "people with epilepsy or other sensitivity to light.",
            more = HomeHelp,
        )
    }
}

/** Home is hidden under another screen (it stays composed, so going back is quick). */
private val LocalHomeCovered = compositionLocalOf { false }

/**
 * The hero: what is on the real matrix (the live visualizer's or the animation's frames), else the
 * idle pulse. Frames are read only while drawing, so they redraw the matrix without recomposing
 * the Home page (that made scrolling and tab changes stutter).
 */
@Composable
private fun HeroMatrix(glyph: GlyphController, liveOn: Boolean, showOn: Boolean, modifier: Modifier) {
    val surface = glyph.profile.surface
    // Home stays composed under other screens: don't keep the players publishing frames for it then.
    val covered = LocalHomeCovered.current
    if (covered) {
        GlyphSurfacePreview({ glyph.frame }, surface, modifier)
        return
    }
    // Collected while shown; the frame itself is read in the draw phase.
    val liveRow = if (liveOn) LiveVisualizer.preview.collectAsStateWithLifecycle() else null
    val showRow = if (!liveOn && showOn) GlyphShow.preview.collectAsStateWithLifecycle() else null
    val frame: () -> GlyphFrame = {
        val row = when {
            liveRow != null -> liveRow.value
            showRow != null -> showRow.value
            else -> null
        }
        when {
            row != null -> GlyphTrack.preview(surface, row)
            liveRow != null || showRow != null -> GlyphFrame.blank(surface)
            else -> glyph.frame
        }
    }
    GlyphSurfacePreview(frame, surface, modifier)
}

/** What each part of the app is for: the first thing a new user may want. */
private val HomeHelp = Help(
    "Getting started",
    "Music visualizer" to "Plays along with whatever music your phone is playing, in any app. Pick a look, press " +
        "Start, then go back to your music app. It keeps going in the background.",
    "Live animation" to "Patterns, eyes, your own words and more, playing on a built-in beat with no music. " +
        "Pick one and press Start; it stays on until you stop it or the sleep timer ends.",
    "Glyph Toys" to "Battery, clock, focus timer, now playing, dice, a coin and games, living in Nothing's Glyph " +
        "Toys. Add them in Nothing's Glyph Toys page, then press the Glyph Button on the back to reach them.",
    "Designs" to "Your own pictures and animations: draw one, import a picture, a GIF or a design file " +
        "someone shared, then show it on the back.",
    "Canvas" to "Draw dot by dot and watch it appear on the back as you go. Save keeps it in Designs.",
    "Lights for moments" to "Short lights when something happens, with Glyphiq closed: who's calling and " +
        "being on a call, a notification from an app, person or group you picked, plugging in, a low battery " +
        "or a full charge, unlocking and locking, an alarm, the volume, the torch and a shake.",
    "Progress indicators" to "A timer, directions, a download or a delivery fills a gauge on the back for as long " +
        "as it takes, read from the app's notification.",
    "Sounds" to "The second tab (bottom right) makes ringtones and notification sounds whose lights " +
        "play on the matrix: pick Notifications or Ringtones at the top. Start from a song (pick a light effect) or a video (its picture becomes the lights).",
    "Quick switches" to "The switches on the Music visualizer and Live animation cards turn them on and off " +
        "right away; Live animation plays the one you picked last. The Glyph Toys switch adds or removes " +
        "Glyphiq's toys in Nothing's list.",
    "One at a time" to "Only one thing can light the matrix: starting the visualizer stops an animation and " +
        "the other way round. A trigger's light plays over them for a few seconds. A Glyph Toy you open with " +
        "the Glyph Button covers all of them until you leave it.",
    "Safety" to "Glyphiq limits big flashes to three a second, but if bright or flashing light bothers you, " +
        "lower the brightness in an effect's settings or stop it.",
)
