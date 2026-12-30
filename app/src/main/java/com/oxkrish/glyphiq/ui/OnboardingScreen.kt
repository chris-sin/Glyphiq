package com.oxkrish.glyphiq.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.events.PhoneEvent
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowPresets
import com.glyphiq.core.show.ShowSpec
import com.glyphiq.core.show.heartDrawing
import com.oxkrish.glyphiq.ui.components.EffectTiles
import com.oxkrish.glyphiq.ui.components.GlyphiqIcons
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.ItemPreview
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberPreviewHub
import kotlinx.coroutines.launch

/** One page of the introduction: what a part of the app does, where it is, and a matrix showing it. */
private class IntroPage(
    val where: String,
    val title: String,
    val body: String,
    val points: List<Pair<ImageVector, String>>,
    /** Many small matrices instead of one, each with its name; the back plays them in turn. */
    val gallery: List<Pair<String, RingtoneEffect>> = emptyList(),
    val show: (MatrixSurface) -> ShowSpec = { ShowSpec.Cycle(gallery.map { (_, e) -> ShowSpec.Effect(e, e.defaults()) }, 3) },
)

private fun effect(id: String): ShowSpec = light(id).let { ShowSpec.Effect(it, it.defaults()) }

private fun light(id: String) = RingtoneEffects.byId(id)!!

private fun gallery(vararg lights: Pair<String, String>) = lights.map { (name, id) -> name to light(id) }

/** "More than 200", from the effects there are. */
private val manyEffects = "More than ${(RingtoneEffects.all.size - 1) / 10 * 10}"

/** The pages for a phone: one per part of the app, in Home's order, with Home's names and icons. */
private fun pages(profile: DeviceProfile) = listOf(
    IntroPage(
        "Welcome",
        "Glyphiq",
        "Lights for the Glyph Matrix on the back of your Nothing phone.",
        listOf(
            GlyphiqIcons.Phone to "Turn your phone over: what plays here plays on the back too",
            Icons.AutoMirrored.Filled.ArrowForward to "Swipe to see what's inside",
        ),
    ) { effect("tomoe") },
    IntroPage(
        "Home · System",
        "Music visualizer",
        "The matrix moves to whatever your phone plays: Spotify, YouTube, Instagram, any app.",
        listOf(
            GlyphiqIcons.Levels to "$manyEffects light effects, each one yours to tune",
            Icons.Filled.PlayArrow to "Start it once and it keeps going, even with the screen off",
            Icons.Outlined.Lock to "Audio access only measures the sound. Nothing is recorded.",
        ),
    ) { effect("spectrum") },
    IntroPage(
        "Home · System",
        "Lights for moments",
        "A short light on the back when something happens.",
        listOf(
            GlyphiqIcons.Call to "Who's calling, and while you're on a call",
            GlyphiqIcons.Bell to "The apps, people and words you pick",
            GlyphiqIcons.Battery to "Plugging in, running low, fully charged",
            GlyphiqIcons.Phone to "Unlocking, locking, alarms and timers",
            GlyphiqIcons.Volume to "Volume, torch and a shake",
        ),
    ) { ShowSpec.Scene("call") },
    IntroPage(
        "Home · System",
        PhoneEvent.PROGRESS.title,
        "How far along things are, on the back until they're done.",
        listOf(
            GlyphiqIcons.Progress to "A timer's time left, a download's percentage",
            Icons.AutoMirrored.Filled.ArrowForward to "Directions: the next turn, and how far it is",
            GlyphiqIcons.Tune to "Pick the apps, and an effect for each",
        ),
    ) { ShowSpec.Cycle(listOf("timer", "download", "turn").map { ShowSpec.Scene("progress-$it") }, 7) },
    if (profile.glyphButton) IntroPage(
        "Home · Tools",
        "Glyph Toys",
        "Little apps for the Glyph Button: clocks, a focus timer, what's playing, dice and games.",
        listOf(
            GlyphiqIcons.Animation to "Games you play by nodding or tilting your phone",
            GlyphiqIcons.Matrix to "Ten clock faces that can stay on the back, always on",
            GlyphiqIcons.Tune to "Pick your toys and their looks, then press the Glyph Button to switch between them",
        ),
    ) { ShowSpec.Scene("dash-demo") }
    else IntroPage(
        "Home · Tools",
        "Glyph Toys",
        "Clocks, the date and the battery, staying on the back of your phone.",
        listOf(
            GlyphiqIcons.Matrix to "Ten clock faces, made for always-on",
            GlyphiqIcons.Tune to "Pick your toys and their looks, then choose one in Nothing's Glyph settings",
        ),
    ) { ShowSpec.Scene("clock") },
    IntroPage(
        "Home · Tools",
        "Live animation",
        "Lights that play on their own, no music needed.",
        listOf(
            Icons.Filled.Refresh to "Shuffle through them, at the tempo you like",
            Icons.Filled.PlayArrow to "They play with the app closed, until you stop them or the sleep timer does",
        ),
        gallery(
            "Motion" to "warp-2", "Popular" to "trend-blood-smile", "Dancers" to "dance-pair",
            "Retro" to "turntable", "City" to "night-city", "Playful" to "fireworks-2",
            "Eyes" to "watching-eye", "Car wheels" to "wheel-sport", "Text" to "text-letters",
        ),
    ),
    IntroPage(
        "Home · Tools",
        "For every occasion",
        "Holidays, festivals and flags from around the world, ready when their day comes.",
        listOf(GlyphiqIcons.Levels to "Every light also moves to your music, and works in your ringtones"),
        gallery(
            "Lunar Year" to "lunar-new-year-lion", "Valentine's" to "valentine-arrow", "Holi" to "holi-hands",
            "Easter" to "easter-bunny", "Eid" to "eid-lantern", "Halloween" to "halloween-pumpkin",
            "Diwali" to "diwali-diya", "Christmas" to "christmas-tree", "Flags" to "flag-india",
        ),
    ),
    IntroPage(
        "Home · Tools",
        "Designs and Canvas",
        "Your own pictures and animations on the back.",
        listOf(
            GlyphiqIcons.Canvas to "Draw dot by dot and watch it appear on the back",
            GlyphiqIcons.Design to "Bring in a picture, a GIF or a design someone shared",
        ),
    ) { ShowSpec.Design(heartDrawing(it)) },
    IntroPage(
        "Home · Sounds tab",
        "Glyph sounds",
        "Ringtones and notification sounds whose lights play on the matrix.",
        listOf(
            GlyphiqIcons.Ringtone to "Start from a song and choose a light effect",
            GlyphiqIcons.Video to "Or from a video: its picture becomes the lights",
        ),
    ) { ShowPresets.byId("drops")!!.spec() },
    IntroPage(
        "Ready",
        "Make it yours",
        "That's the tour. Everything starts from Home.",
        listOf(
            Icons.Outlined.Info to "Tap ⓘ at the top of a page to see how it works",
            GlyphiqIcons.Gear to "Settings has the theme, title font and app icon, and this introduction again",
        ),
    ) { ShowPresets.byId("words")!!.spec("Hi!") },
)

/**
 * The introduction for first-time users ([AppSettings.introSeen]; replayed from Settings): one page
 * per part of the app, swiped (or Next) through, each with its own animation in the matrix, or a gallery of them. The
 * page in view also plays on the real matrix (MainActivity hands it over, as for the composer).
 * Skip or Get started ends it.
 */
@Composable
fun OnboardingScreen(glyph: GlyphController, onDone: () -> Unit) {
    val surface = glyph.matrix
    val pages = remember(glyph.profile) { pages(glyph.profile) }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    // Back walks back through the pages (an inner step, as in the composer); on the first it leaves the app.
    BackHandler(enabled = pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }

    // A Surface, not just a background: it also sets the content colour (onBackground) that plain
    // Text uses. This screen sits outside the app's Scaffold, which otherwise provides it.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                if (!last) TextButton(onClick = onDone) { Text("Skip") }
            }
            // A page ahead is ready, so a gallery's loops are recorded before it comes into view.
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { index ->
                val page = pages[index]
                val settled = pager.settledPage == index
                val player = remember { ShowPlayer(surface, page.show(surface)) }
                // Only the page in view (or coming into view) animates; only a settled one drives the matrix.
                val playing = settled || pager.targetPage == index
                val onRow: ((IntArray) -> Unit)? = if (settled) glyph::showRaw else null
                IntroPageContent(page, index, pages.size) { size ->
                    if (page.gallery.isEmpty()) {
                        ShowMatrix(player, surface, Modifier.size(size), playing, onRow)
                    } else {
                        PlayShow(player, surface, playing, onRow)
                        Gallery(page.gallery, surface)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PageDots(pages.size, pager.currentPage, Modifier.weight(1f))
                Button(onClick = {
                    if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                }) { Text(if (last) "Get started" else "Next") }
            }
        }
    }
}

@Composable
private fun IntroPageContent(page: IntroPage, index: Int, count: Int, matrix: @Composable (size: Dp) -> Unit) {
    val title = LocalAppSettings.current.title(page.title)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The matrix as big as fits beside the text, never huge on a tall screen.
        val size = minOf(maxWidth * 0.72f, maxHeight * 0.42f, 300.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { matrix(size) }
            Spacer(Modifier.height(20.dp))
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "${(index + 1).toString().padStart(2, '0')} / ${count.toString().padStart(2, '0')} · ${page.where}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(title, style = MaterialTheme.typography.headlineMedium)
                Text(page.body, style = MaterialTheme.typography.bodyLarge)
            }
            // The points as a group of rows, as everywhere in the app.
            GroupPanel(Modifier.padding(top = 8.dp)) {
                Column {
                    page.points.forEachIndexed { i, (icon, text) ->
                        if (i > 0) TileDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, Modifier.size(24.dp))
                            Spacer(Modifier.width(16.dp))
                            Text(text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Small matrices three to a row, each playing its effect, with its name under it. */
@Composable
private fun Gallery(lights: List<Pair<String, RingtoneEffect>>, surface: MatrixSurface) {
    val hub = rememberPreviewHub(surface, null)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (row in lights.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((name, effect) in row) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ItemPreview(hub, EffectTiles, effect, remember(effect) { effect.defaults() }, live = false, Modifier.fillMaxWidth())
                        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Where we are: a dot per page, the current one a longer bar. */
@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val on = i == current
            val w by animateDpAsState(if (on) 20.dp else 6.dp, label = "dot")
            val a by animateFloatAsState(if (on) 1f else 0.3f, label = "dotAlpha")
            Box(Modifier.size(width = w, height = 6.dp).clip(CircleShape).alpha(a).background(MaterialTheme.colorScheme.onSurface))
        }
    }
}
