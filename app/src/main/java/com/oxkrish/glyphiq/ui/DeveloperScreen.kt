@file:OptIn(ExperimentalLayoutApi::class)

package com.oxkrish.glyphiq.ui

import com.oxkrish.glyphiq.ui.components.NothingModal
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Button
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.device.DeviceProfiles
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.glyphiq.core.debug.PatternKind
import com.glyphiq.core.debug.PatternSpec
import com.glyphiq.core.debug.TestPattern
import com.glyphiq.core.device.GlyphBrightness
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.oxkrish.glyphiq.live.LiveVisualizer
import com.oxkrish.glyphiq.show.GlyphShow
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.DefaultSlider
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.SectionCard
import com.oxkrish.glyphiq.ui.components.SectionLabel
import com.oxkrish.glyphiq.ui.components.SegmentedChoice
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.StatusText
import com.oxkrish.glyphiq.ui.components.SubScreenFrame
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.TileDivider
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.oxkrish.glyphiq.ui.theme.NothingRed
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val FULL_SCALES = listOf(1023, 2047, 4095, 8191, 16383, 32767, 65535, 131071, 262143)

/**
 * Developer options (hidden until unlocked, see [DeveloperMode]): drives the matrix with raw
 * test patterns ([TestPattern], core) to see how the Glyph Matrix really behaves: levels and
 * linearity, full scale, LED positions and the SDK index map, orientation, refresh and send rate.
 * The app hands the matrix over to this screen while it's open, like the ringtone composer.
 */
@Composable
fun DeveloperScreen(glyph: GlyphController, onBack: () -> Unit) = SubScreenFrame("Developer", onBack, DeveloperHelp) {
    val context = LocalContext.current
    val surface = glyph.matrix
    val n = surface.size
    var spec by remember { mutableStateOf(PatternSpec()) }
    var send by remember { mutableStateOf(true) }
    var tooBig by rememberSaveable { mutableStateOf(false) }
    var fps by remember { mutableFloatStateOf(30f) }
    // Per surface: simulating another phone changes the matrix size under a running loop.
    var raw by remember(surface) { mutableStateOf(IntArray(surface.channelCount)) }
    LaunchedEffect(surface) { spec = spec.copy(x = n / 2, y = n / 2) }
    var sentPerSecond by remember { mutableIntStateOf(0) }
    val liveOn by LiveVisualizer.status.collectAsStateWithLifecycle()
    val showOn by GlyphShow.running.collectAsStateWithLifecycle()
    val fullScale = glyph.fullScale
    val sending = send && glyph.canMirror

    // One loop: render the pattern, preview it and (if sending) push changed frames at the chosen rate.
    val currentSpec by rememberUpdatedState(spec)
    // Only while on screen; back on it, the pattern is sent again (leaving gave the matrix back).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(surface, sending, fps, fullScale) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
        val start = SystemClock.uptimeMillis()
        var last: IntArray? = null
        var count = 0
        var windowStart = start
        while (true) {
            val now = SystemClock.uptimeMillis()
            val frame = TestPattern.raw(surface, currentSpec, now - start, fullScale)
            raw = frame
            if (sending && (last == null || !frame.contentEquals(last))) {
                glyph.showRaw(frame)
                last = frame
                count++
            }
            if (now - windowStart >= 1000) {
                sentPerSecond = count
                count = 0
                windowStart = now
            }
            delay((1000 / fps).toLong().coerceAtLeast(1))
        }
    } }
    LaunchedEffect(sending) { if (!sending) glyph.clearGlyphs() }

    val cursorCh = spec.y * n + spec.x
    val pane = rememberPinnedPreviewState()
    PinnedPreviewPane(
        state = pane,
        jump = SettingsJump.SETTINGS,
        preview = {
            // Tap or drag on the preview to move the cursor (Cursor and Crosshair patterns, and the readout).
            var box by remember { mutableStateOf(IntSize.Zero) }
            fun pick(o: Offset) {
                if (box.width == 0) return
                val cell = box.width / (n + 2f)
                val x = (o.x / cell).toInt() - 1
                val y = (o.y / cell).toInt() - 1
                if (x in 0 until n && y in 0 until n) spec = spec.copy(x = x, y = y)
            }
            GlyphSurfacePreview(
                { previewFrame(surface, raw, fullScale) },
                surface,
                Modifier
                    .fillMaxSize()
                    .pointerInput(n) {
                        box = size
                        detectTapGestures { pick(it) }
                    }
                    .pointerInput(n) { detectDragGestures { change, _ -> pick(change.position) } },
            )
        },
        controls = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusText(
                    when {
                        glyph.status !is DeviceStatus.Connected -> "Preview only · no Glyph Matrix connected"
                        glyph.liveOwnsMatrix -> "The music visualizer or an animation has the matrix"
                        sending -> "Sending · $sentPerSecond frames/s"
                        else -> "Preview only"
                    },
                    dot = if (sending) NothingRed else null,
                )
                PatternReadout(surface, spec, cursorCh) { raw }
            }
        },
    ) {
        if (glyph.liveOwnsMatrix && (liveOn.running || showOn)) {
            GroupPanel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoNote("Background lights own the matrix, so patterns only show in the preview.")
                    OutlinedButton(onClick = {
                        if (liveOn.running) LiveVisualizer.stop(context)
                        if (showOn) GlyphShow.stop(context)
                    }) { Text("Stop background lights") }
                }
            }
        }

        PatternSection(spec, { spec = it }, Modifier.settingsTarget(pane))

        LevelSection(spec, { spec = it }, n, glyph.fullScale)

        PositionSection(spec, { spec = it }, n)

        TimingSection(spec, { spec = it }, fps, { fps = it })

        FullScaleSection(glyph)

        SectionLabel("Output")
        GroupPanel {
            SwitchRow(
                "Send to the matrix",
                glyph.offBack() ?: if (glyph.canMirror) "Off = preview only" else "Another light is on the back: stop it first",
                send, glyph.canMirror,
            ) { send = it }
        }

        SectionLabel("Simulate a phone")
        GroupPanel {
            ChoiceRow(
                "Draw for",
                "Every preview, effect list and light page then draws at that phone's matrix size, until the app " +
                    "closes. A smaller phone's lights show in the middle of the back; a bigger one's only on screen.",
            ) {
                SegmentedChoice(DeviceProfiles.all, glyph.profile, { it.displayName }) {
                    glyph.simulate(it)
                    tooBig = glyph.connected && glyph.offBack() != null
                }
            }
        }
        if (tooBig) TooBigNote(glyph.profile, glyph.phone) { tooBig = false }

        DeviceSection(glyph, background = if (liveOn.running) "Music visualizer" else if (showOn) "Animation" else "None")
    }
}

/** Which test pattern. */
@Composable
private fun PatternSection(spec: PatternSpec, onSpec: (PatternSpec) -> Unit, modifier: Modifier) {
    SectionCard("Pattern", modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (k in PatternKind.entries) {
                FilterChip(selected = spec.kind == k, onClick = { onSpec(spec.copy(kind = k)) }, label = { Text(k.label) })
            }
        }
        InfoNote(spec.kind.help)
    }
}

/** How bright, and in how many steps. */
@Composable
private fun LevelSection(spec: PatternSpec, onSpec: (PatternSpec) -> Unit, n: Int, fullScale: Int) {
    SectionCard("Level", trailing = {
        OutlinedButton(onClick = { onSpec(PatternSpec(kind = spec.kind, x = spec.x, y = spec.y)) }) { Text("Reset all") }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultSlider(
                "Level", spec.level, 1f, 0f..1f,
                "${(spec.level * fullScale).roundToInt()} raw · ${(spec.level * 100).roundToInt()} %",
                { onSpec(spec.copy(level = it)) },
            )
            DefaultSlider(
                "Floor (dark parts)", spec.floor, 0f, 0f..0.5f,
                "${(spec.floor * fullScale).roundToInt()} raw",
                { onSpec(spec.copy(floor = it.coerceAtMost(spec.level))) },
            )
            DefaultSlider(
                "Gamma", spec.gamma, 1f, 0.2f..4f, "%.2f".format(spec.gamma),
                { onSpec(spec.copy(gamma = it)) },
            )
            DefaultSlider(
                "Steps", spec.steps.toFloat(), 8f, 2f..n.toFloat(), "${spec.steps}",
                { onSpec(spec.copy(steps = it.roundToInt())) }, step = 1f,
            )
        }
        InfoNote(
            "Values are raw SDK units: level × full scale. Gamma bends the pattern before the level " +
                "(below 1 brightens the lows).",
        )
    }
}

/** Where the cursor is and which way up the pattern lies. */
@Composable
private fun PositionSection(spec: PatternSpec, onSpec: (PatternSpec) -> Unit, n: Int) {
    SectionCard("Position and orientation") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultSlider("X", spec.x.toFloat(), (n / 2).toFloat(), 0f..(n - 1f), "${spec.x}", { onSpec(spec.copy(x = it.roundToInt())) }, step = 1f)
            DefaultSlider("Y", spec.y.toFloat(), (n / 2).toFloat(), 0f..(n - 1f), "${spec.y}", { onSpec(spec.copy(y = it.roundToInt())) }, step = 1f)
            Text("Rotate", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in listOf(0, 90, 180, 270)) {
                    FilterChip(selected = spec.rotate == r, onClick = { onSpec(spec.copy(rotate = r)) }, label = { Text("$r°") })
                }
            }
        }
        TileDivider()
        SwitchRow("Mirror", "Flip left and right", spec.mirror, true) { onSpec(spec.copy(mirror = it)) }
        TileDivider()
        SwitchRow("Invert", "Swap lit and dark", spec.invert, true) { onSpec(spec.copy(invert = it)) }
        InfoNote("Tap or drag on the preview to move X and Y. Channel = y × $n + x, the index in the SDK's int array.")
    }
}

/** How fast it moves, blinks and is sent. */
@Composable
private fun TimingSection(spec: PatternSpec, onSpec: (PatternSpec) -> Unit, fps: Float, onFps: (Float) -> Unit) {
    SectionCard("Motion and timing") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultSlider(
                "Pattern speed", spec.speed, 4f, 0.5f..30f, "%.1f steps/s".format(spec.speed),
                { onSpec(spec.copy(speed = it)) },
            )
            DefaultSlider(
                "Blink", spec.blinkHz, 0f, 0f..10f,
                if (spec.blinkHz == 0f) "Off" else "%.1f Hz".format(spec.blinkHz),
                { onSpec(spec.copy(blinkHz = (it * 2).roundToInt() / 2f)) }, step = 0.5f,
            )
            DefaultSlider(
                "Send rate", fps, 30f, 1f..60f, "${fps.roundToInt()} fps",
                { onFps(it.roundToInt().toFloat()) }, step = 1f,
            )
        }
        InfoNote(
            "Only changed frames are sent, so a still pattern sends nothing after its first frame. " +
                "Blinking faster than 3 Hz can trigger photosensitive reactions: keep it brief.",
        )
    }
}

/** The raw value for full brightness. */
@Composable
private fun FullScaleSection(glyph: GlyphController) {
    val fullScale = glyph.fullScale
    SectionCard("Full scale") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$fullScale", style = MaterialTheme.typography.headlineMedium)
            val sdkMax = log2(GlyphBrightness.SDK_MAX.toFloat())
            DefaultSlider(
                label = "Raw value for full brightness (log)",
                value = log2(fullScale.toFloat().coerceAtLeast(1f)),
                default = sdkMax,
                range = 0f..20f,
                valueText = if (fullScale == GlyphBrightness.SDK_MAX) "SDK default" else "$fullScale",
                onChange = { v ->
                    glyph.applyFullScale(if (v == sdkMax) GlyphBrightness.SDK_MAX else 2f.pow(v).roundToInt().coerceIn(1, GlyphBrightness.CALIBRATION_MAX))
                },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (v in FULL_SCALES) {
                    FilterChip(selected = fullScale == v, onClick = { glyph.applyFullScale(v) }, label = { Text("$v") })
                }
            }
        }
        InfoNote(
            "4095 is what the SDK itself sends for full brightness, and what ringtones use. Pick Compare halves, " +
                "then raise this until both halves look the same. Values above 4095 may overdrive the LEDs: " +
                "measure, don't keep them. It goes back to 4095 when the app closes.",
        )
    }
}

/** What the phone and the SDK say. */
@Composable
private fun DeviceSection(glyph: GlyphController, background: String) {
    val surface = glyph.matrix
    val n = surface.size
    SectionCard("Device") {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val p = glyph.profile
            for ((k, v) in listOf(
                "Connection" to when (val s = glyph.status) {
                    is DeviceStatus.Connected -> "Connected"
                    is DeviceStatus.Failed -> "Failed · ${s.reason}"
                    DeviceStatus.Connecting -> "Connecting"
                    DeviceStatus.PreviewOnly -> "Not a Nothing phone"
                },
                "Profile" to "${p.displayName} (${p.id})",
                "Build.DEVICE" to Build.DEVICE,
                "Model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "Matrix" to "$n × $n, LED radius ${surface.ledRadius}",
                "Channels" to "${surface.channelCount} in the array, ${surface.leds.size} LEDs",
                "Profile full scale" to "${p.hardwareMaxBrightness}",
                "Measured max (Phone (3))" to "${GlyphBrightness.PHONE_3_MEASURED_MAX}",
                "Background lights" to background,
            )) {
                Row(Modifier.fillMaxWidth()) {
                    Text(k, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(v, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Picked a phone whose matrix is bigger than this one's: what still works, and what stays on screen. */
@Composable
private fun TooBigNote(simulated: DeviceProfile, phone: DeviceProfile, onClose: () -> Unit) {
    fun size(p: DeviceProfile) = (p.surface as MatrixSurface).size.let { "$it × $it" }
    NothingModal(
        title = "${simulated.displayName}, on screen only",
        message = "Its Glyph Matrix has ${size(simulated)} lights and this phone's has ${size(phone)}, so they can't " +
            "show on the back. Every preview and effect in the app now looks as on a ${simulated.displayName}.\n\n" +
            "Lights you've switched on, such as calls and notifications, keep playing on the back at this phone's own size.",
        onBack = onClose,
    ) { Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("OK") } }
}

/** Numbers about the frame being sent. Its own scope: new frames recompose only this text. */
@Composable
private fun PatternReadout(surface: MatrixSurface, spec: PatternSpec, cursorCh: Int, raw: () -> IntArray) {
    val values = raw()
    if (values.size != surface.channelCount) return
    val lit = surface.leds.count { values[it.channel] > 0 }
    val max = values.max()
    val mean = surface.leds.sumOf { values[it.channel].toLong() } / surface.leds.size.coerceAtLeast(1)
    Text(
        "${spec.kind.label} · lit $lit/${surface.leds.size} · max $max · mean $mean\n" +
            "LED (${spec.x}, ${spec.y}) · channel $cursorCh" +
            (if (surface.isLed(spec.x, spec.y)) " · raw ${values[cursorCh]}" else " · no LED"),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The raw values as the preview's 0..255, relative to the current full scale. */
private fun previewFrame(surface: MatrixSurface, raw: IntArray, fullScale: Int) =
    if (raw.size != surface.channelCount) {
        GlyphFrame.blank(surface) // a frame from before the simulated phone changed
    } else {
        GlyphFrame(surface, IntArray(raw.size) { GlyphBrightness.rawToCore(raw[it], fullScale) })
    }

private val DeveloperHelp = Help(
    "Developer options",
    "What this is" to "Tools for studying the Glyph Matrix itself: raw test patterns sent straight to the " +
        "LEDs, with every value shown. Not needed for everyday use.",
    "Sending" to "Patterns show in the preview and, while Send is on, on the matrix. Background lights " +
        "(visualizer, animations) must be stopped first.",
    "Full scale" to "The raw value that means full brightness. 4095 is the SDK's own; higher values are " +
        "for measuring only.",
    "Hiding it again" to "Developer options lock again when Glyphiq is closed.",
)
