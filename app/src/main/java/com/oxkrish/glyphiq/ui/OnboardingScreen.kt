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
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowPresets
import com.glyphiq.core.show.ShowSpec
import kotlinx.coroutines.launch

/** One page of the introduction: what a part of the app does, where it is, and a matrix showing it. */
private class IntroPage(
    val where: String,
    val title: String,
    val body: String,
    val points: List<String>,
    val show: () -> ShowSpec,
)

private val pages = listOf(
    IntroPage(
        "Welcome",
        "Glyphiq",
        "Lights for the Glyph Matrix on the back of your Nothing Phone (3): music lights, animations, games, " +
            "alerts and ringtones.",
        listOf(
            "What you see in the circle here shows on the back of your phone too. Turn it over and have a look.",
            "Swipe to see what's inside.",
        ),
    ) { ShowPresets.byId("watcher")!!.spec() },
    IntroPage(
        "Home · System",
        "Music visualizer",
        "The matrix moves to whatever your phone plays: Spotify, YouTube, Instagram, any app.",
        listOf(
            "Start it once and it keeps going in the background, even with the screen off.",
            "Dozens of light effects, each one yours to tune.",
            "It needs audio access only to measure the sound. Nothing is recorded.",
        ),
    ) { RingtoneEffects.all.first().let { ShowSpec.Effect(it, it.defaults()) } },
    IntroPage(
        "Home · System",
        "Live animation",
        "Light loops that play on the back on their own, no music needed.",
        listOf(
            "Pick an effect, set the tempo and press Start.",
            "Shuffle through them, and set a sleep timer.",
            "They keep playing with the app closed, until you stop them.",
        ),
    ) { ShowPresets.byId("radar")!!.spec() },
    IntroPage(
        "Home · Tools",
        "Glyph Toys",
        "Little apps for the Glyph Button: a clock, battery, focus timer, dice, what's playing, and games.",
        listOf(
            "Play the games by nodding or tilting your phone.",
            "Change each toy's look on the Glyph Toys page. Your best scores are kept.",
            "Add them to Nothing's Glyph Toys list, then press the Glyph Button to switch between them.",
        ),
    ) { ShowSpec.Scene("dash-demo") },
    IntroPage(
        "Home · System",
        "Lights for moments",
        "Short lights on the back when something happens.",
        listOf(
            "Call lights show who's calling.",
            "Notification lights for the apps, people and words you choose.",
            "Battery lights when you plug in, run low or are fully charged.",
        ),
    ) { ShowSpec.Scene("call") },
    IntroPage(
        "Home · Sounds tab",
        "Glyph sounds",
        "Turn a song or a video into a ringtone or notification sound whose lights play on the matrix.",
        listOf(
            "Pick a song or video and trim the part you like, up to 30 seconds.",
            "Choose a light effect, or frame the video's own picture.",
            "Save it as your ringtone or notification sound.",
        ),
    ) { ShowPresets.byId("drops")!!.spec() },
    IntroPage(
        "Ready",
        "Make it yours",
        "That's the tour. Everything starts from Home.",
        listOf(
            "Every page has an ⓘ at the top that explains it.",
            "The gear on Home opens Settings: theme, title font and app icon.",
            "You can see this introduction again from Settings.",
        ),
    ) { ShowPresets.byId("words")!!.spec("Hi!") },
)

/**
 * The introduction for first-time users ([AppSettings.introSeen]; replayed from Settings): one page
 * per part of the app, swiped (or Next) through, each with its own animation in the matrix. The
 * page in view also plays on the real matrix (MainActivity hands it over, as for the composer).
 * Skip or Get started ends it.
 */
@Composable
fun OnboardingScreen(glyph: GlyphController, onDone: () -> Unit) {
    val surface = glyph.matrix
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
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { index ->
                val page = pages[index]
                val settled = pager.settledPage == index
                IntroPageContent(page, index) { m ->
                    ShowMatrix(
                        remember { ShowPlayer(surface, page.show()) }, surface, m,
                        // Only the page in view (or coming into view) animates; only a settled one drives the matrix.
                        playing = settled || pager.targetPage == index,
                        onRow = if (settled) glyph::showRaw else null,
                    )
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
private fun IntroPageContent(page: IntroPage, index: Int, matrix: @Composable (Modifier) -> Unit) {
    val title = LocalAppSettings.current.title(page.title)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The matrix as big as fits beside the text, never huge on a tall screen.
        val size = minOf(maxWidth * 0.72f, maxHeight * 0.42f, 300.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { matrix(Modifier.size(size)) }
            Spacer(Modifier.height(20.dp))
            Text(
                "${(index + 1).toString().padStart(2, '0')} / ${pages.size.toString().padStart(2, '0')} · ${page.where}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Text(page.body, style = MaterialTheme.typography.bodyLarge)
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (p in page.points) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(p, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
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
