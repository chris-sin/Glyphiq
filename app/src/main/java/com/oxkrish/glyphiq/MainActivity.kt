package com.oxkrish.glyphiq

import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.oxkrish.glyphiq.ui.LocalMatrix
import androidx.compose.runtime.CompositionLocalProvider
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.oxkrish.glyphiq.glyph.GlyphBackends
import com.oxkrish.glyphiq.glyph.MatrixOwners
import com.oxkrish.glyphiq.glyph.ThisPhone
import com.oxkrish.glyphiq.ringtone.ComposerNotices
import com.oxkrish.glyphiq.ringtone.RingtoneComposer
import com.oxkrish.glyphiq.ringtone.RingtoneComposerScreen
import com.oxkrish.glyphiq.ui.AnimationsScreen
import com.oxkrish.glyphiq.ui.AppIdentity
import com.oxkrish.glyphiq.ui.AppSettings
import com.oxkrish.glyphiq.ui.BatteryLightsScreen
import com.oxkrish.glyphiq.ui.CallLightsScreen
import com.oxkrish.glyphiq.ui.Destination
import com.oxkrish.glyphiq.ui.DeveloperMode
import com.oxkrish.glyphiq.ui.DeveloperScreen
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.HomeScreen
import com.oxkrish.glyphiq.ui.HomeTab
import com.oxkrish.glyphiq.ui.LiveScreen
import com.oxkrish.glyphiq.ui.NotificationLightsScreen
import com.oxkrish.glyphiq.ui.OnboardingScreen
import com.oxkrish.glyphiq.ui.PhoneNote
import com.oxkrish.glyphiq.ui.SettingsScreen
import com.oxkrish.glyphiq.ui.ToysScreen
import com.oxkrish.glyphiq.ui.components.FloatingTabsHeight
import com.oxkrish.glyphiq.ui.components.ScreenSlide
import com.oxkrish.glyphiq.ui.designs.CanvasScreen
import com.oxkrish.glyphiq.ui.designs.DesignsScreen
import com.oxkrish.glyphiq.ui.events.EventGroup
import com.oxkrish.glyphiq.ui.events.EventGroupScreen
import com.oxkrish.glyphiq.ui.events.ProgressScreen
import com.oxkrish.glyphiq.ui.theme.GlyphiqTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch


class MainActivity : ComponentActivity() {

    private val model: AppModel by viewModels { viewModelFactory { initializer { AppModel(application) } } }
    private val glyph: GlyphController get() = model.glyph
    private val composer: RingtoneComposer get() = model.composer
    private lateinit var settings: AppSettings

    /** A screen asked for from outside (a notification: live visualizer, animation, battery lights). */
    private var requested by mutableStateOf<Destination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A quick fade from the splash into the app instead of a hard cut.
        splashScreen.setOnExitAnimationListener { view ->
            view.animate().alpha(0f).setDuration(SPLASH_FADE_MS).withEndAction { view.remove() }.start()
        }
        enableEdgeToEdge()
        // A fresh open never simulates; Android rebuilding the screen keeps it. (A quick reopen gets here before the old onDestroy.)
        if (savedInstanceState == null) ThisPhone.simulated = null
        settings = AppSettings(this)
        settings.applyNightMode()
        updateSplashTheme()
        if (savedInstanceState == null) requested = destinationOf(intent)
        // App screens stay off the matrix while a background mode owns it.
        lifecycleScope.launch { MatrixOwners.backgroundFlow.collect(glyph::onLiveVisualizer) }
        setContent { GlyphiqTheme(settings) { CompositionLocalProvider(LocalMatrix provides glyph.matrix) { AppContent() } } }
    }

    @Composable
    private fun AppContent() {
        var screen by rememberSaveable { mutableStateOf(Destination.HOME) }
        LaunchedEffect(requested) {
            requested?.let { screen = it }
            requested = null
        }
        var homeTab by rememberSaveable { mutableStateOf(HomeTab.GLYPH) }
        val homeScreen: @Composable (covered: Boolean) -> Unit = { covered ->
            HomeScreen(glyph, composer, homeTab, { homeTab = it }, onNavigate = { screen = it }, covered = covered)
        }
        // The composer drives the matrix while it is open; scenes resume when it closes.
        // So do the developer page, with its test patterns, and the introduction.
        val inComposer = screen == Destination.COMPOSER
        val intro = !settings.introSeen
        val handedOver = inComposer || screen == Destination.DEVELOPER || intro
        // Developer options are locked again (new process, or closed): don't reopen the page.
        if (screen == Destination.DEVELOPER && !DeveloperMode.unlocked) screen = Destination.HOME
        LaunchedEffect(inComposer, handedOver) {
            if (handedOver) {
                glyph.handOver()
            } else {
                model.composerIfMade?.onStop()
                glyph.takeBack()
            }
        }
        // First run (or replayed from Settings): the introduction, then the app slides in.
        AnimatedContent(
            intro,
            transitionSpec = {
                if (targetState) {
                    slideInHorizontally(ScreenSlide) { it } togetherWith slideOutHorizontally(ScreenSlide) { -it / 4 }
                } else {
                    slideInHorizontally(ScreenSlide) { it / 4 } togetherWith slideOutHorizontally(ScreenSlide) { -it }
                }
            },
            label = "intro",
        ) { showIntro ->
            if (showIntro) {
                OnboardingScreen(glyph) {
                    settings.introSeen = true
                    screen = Destination.HOME
                }
            } else {
                Scaffold(
                    Modifier.fillMaxSize(),
                    // The ringtone editor's messages, app-wide: on Home they sit above the floating tabs.
                    snackbarHost = {
                        ComposerNotices(composer, Modifier.padding(bottom = if (screen == Destination.HOME) FloatingTabsHeight else 0.dp))
                    },
                ) { padding ->
                    // Edge-to-edge ignores adjustResize: make room for the keyboard here, once, for every
                    // screen, so a focused text field is scrolled into view instead of hidden.
                    Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
                        Screens(screen, homeScreen) { screen = it }
                    }
                    PhoneNote(settings)
                }
            }
        }
    }

    /**
     * The current screen, with predictive back: while the back gesture is dragged, Home shows
     * underneath and the screen shrinks and slides with the finger, as Android's own screens do.
     */
    @Composable
    private fun Screens(screen: Destination, homeScreen: @Composable (covered: Boolean) -> Unit, go: (Destination) -> Unit) {
        val home = { go(Destination.HOME) }
        val back = remember { Animatable(0f) }
        var backEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
        val backScope = rememberCoroutineScope()
        // A finished back gesture has animated the page away already: no slide after it.
        var gestureBack by remember { mutableStateOf(false) }
        LaunchedEffect(screen) { gestureBack = false }
        PredictiveBackHandler(enabled = screen != Destination.HOME) { events ->
            try {
                events.collect { e ->
                    backEdge = e.swipeEdge
                    back.snapTo(e.progress)
                }
                gestureBack = true
                home()
                back.snapTo(0f)
            } catch (e: CancellationException) {
                backScope.launch { back.animateTo(0f) } // gesture let go: spring back
                throw e
            }
        }
        // Home stays composed under every screen (building it again on each Back cost a 50-65 ms
        // frame). It drifts a quarter left while a screen slides over it and, once covered, is
        // neither drawn nor touchable. While the back gesture is dragged it shows underneath.
        val onHome = screen == Destination.HOME
        val fromGesture = gestureBack
        val drift = remember { Animatable(if (onHome) 0f else 1f) }
        LaunchedEffect(onHome) {
            val to = if (onHome) 0f else 1f
            if (fromGesture) drift.snapTo(to) else drift.animateTo(to, tween(320, easing = FastOutSlowInEasing))
        }
        val shownScreen by rememberUpdatedState(screen)
        val covered by remember {
            derivedStateOf { shownScreen != Destination.HOME && drift.value == 1f && back.value == 0f }
        }
        Box(
            Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        if (!covered) placeable.placeRelativeWithLayer(0, 0) {
                            translationX = -size.width / 4 * drift.value * (1f - back.value)
                        }
                    }
                }
                .background(MaterialTheme.colorScheme.background),
        ) { homeScreen(covered) }
        val corner = with(LocalDensity.current) { 32.dp.toPx() }
        Box(
            Modifier
                .graphicsLayer {
                    val p = back.value
                    if (p > 0f) {
                        val scale = 1f - 0.1f * p
                        scaleX = scale
                        scaleY = scale
                        val dir = if (backEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                        translationX = dir * p * size.width * 0.06f
                        shape = RoundedCornerShape(corner * p)
                        clip = true
                    }
                },
        ) {
            // Screens slide as in Nothing's apps: a new one comes in from the right edge, and Back
            // slides it out to the right.
            AnimatedContent(
                screen,
                transitionSpec = {
                    when {
                        gestureBack -> EnterTransition.None togetherWith ExitTransition.None
                        targetState == Destination.HOME ->
                            (EnterTransition.None togetherWith slideOutHorizontally(ScreenSlide) { it })
                                .apply { targetContentZIndex = -1f }
                        initialState == Destination.HOME ->
                            slideInHorizontally(ScreenSlide) { it } togetherWith ExitTransition.None
                        else -> slideInHorizontally(ScreenSlide) { it } togetherWith slideOutHorizontally(ScreenSlide) { -it / 4 }
                    }
                },
                label = "screen",
            ) { shown ->
                if (shown == Destination.HOME) {
                    Box(Modifier.fillMaxSize()) // Home itself is underneath
                    return@AnimatedContent
                }
                // Touches on a screen's empty parts must not reach Home underneath.
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) {}) {
                    when (shown) {
                        Destination.HOME -> Unit
                        Destination.COMPOSER -> RingtoneComposerScreen(composer, onBack = home)
                        Destination.LIVE -> LiveScreen(glyph, onBack = home)
                        Destination.ANIMATIONS -> AnimationsScreen(glyph, onBack = home)
                        Destination.TOYS -> ToysScreen(
                            glyph,
                            onOpenManager = if (GlyphBackends.isNothingPhone) ::openToysManager else null,
                            onBack = home,
                        )
                        Destination.DESIGNS -> DesignsScreen(glyph, onBack = home)
                        Destination.CANVAS -> CanvasScreen(glyph, onBack = home, onSaved = { go(Destination.DESIGNS) })
                        Destination.DEVELOPER -> DeveloperScreen(glyph, onBack = home)
                        Destination.SETTINGS -> SettingsScreen(settings, onBack = home)
                        Destination.BATTERY_LIGHTS -> BatteryLightsScreen(glyph, onBack = home)
                        Destination.SCREEN_LIGHTS -> EventGroupScreen(glyph, EventGroup.SCREEN, onBack = home)
                        Destination.HAND_LIGHTS -> EventGroupScreen(glyph, EventGroup.HANDS, onBack = home)
                        Destination.NOTIFICATION_LIGHTS -> NotificationLightsScreen(glyph, onBack = home)
                        Destination.PROGRESS -> ProgressScreen(glyph, onBack = home)
                        Destination.CALL_LIGHTS -> CallLightsScreen(glyph, onBack = home)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        destinationOf(intent)?.let { requested = it }
    }

    override fun onStart() {
        super.onStart()
        glyph.onStart()
        // If Android couldn't restart a mode in the background, opening the app does.
        BackgroundModes.resumeAll(this)
    }

    override fun onResume() {
        super.onResume()
        // Back from a settings page the app opened (e.g. "Modify system settings" for "Set as").
        model.composerIfMade?.onResume()
    }

    /** A picker or page the app opens itself isn't the user leaving: without this flag Android calls [onUserLeaveHint] for it too. */
    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) =
        super.startActivityForResult(intent.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION), requestCode, options)

    /** The user is leaving (Home, Recents): a "Later" icon and name change is applied now. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        AppIdentity.applyPending(this)
    }

    /**
     * The splash for the next launch: the chosen app icon (or the one applied when leaving) on the
     * app's background, black with "Pure black". Android keeps it for later launches.
     */
    private fun updateSplashTheme() {
        val identity = AppIdentity.pending(this) ?: AppIdentity.current(this)
        val style = if (settings.pureBlack) identity.splashBlack else identity.splash
        runCatching { splashScreen.setSplashScreenTheme(style) }
    }

    override fun onStop() {
        updateSplashTheme()
        model.composerIfMade?.onStop()
        glyph.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) {
            AppIdentity.applyPending(this) // backed out of the app
            DeveloperMode.lock() // developer options are hidden again next time
            glyph.simulate(null) // and lights still running go back to this phone's size
        }
        super.onDestroy()
    }

    private fun destinationOf(intent: Intent?): Destination? = when (intent?.getStringExtra(EXTRA_DESTINATION)) {
        DESTINATION_LIVE -> Destination.LIVE
        DESTINATION_ANIMATIONS -> Destination.ANIMATIONS
        DESTINATION_DESIGNS -> Destination.DESIGNS
        DESTINATION_BATTERY_LIGHTS -> Destination.BATTERY_LIGHTS
        else -> null
    }

    companion object {
        const val EXTRA_DESTINATION = "destination"
        const val DESTINATION_LIVE = "live"
        private const val SPLASH_FADE_MS = 200L
        const val DESTINATION_ANIMATIONS = "animations"
        const val DESTINATION_DESIGNS = "designs"
        const val DESTINATION_BATTERY_LIGHTS = "battery_lights"
    }

    /** Nothing's screen for adding our toys to the Glyph Button carousel (system 20250829+). */
    private fun openToysManager() {
        val intent = Intent().setComponent(
            ComponentName("com.nothing.thirdparty", "com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity")
        )
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Glyph Toys manager not available on this phone", Toast.LENGTH_LONG).show() }
    }
}
