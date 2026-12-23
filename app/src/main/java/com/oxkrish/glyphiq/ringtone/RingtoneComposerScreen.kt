@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.oxkrish.glyphiq.ringtone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.oxkrish.glyphiq.ui.components.SettingsJump
import com.oxkrish.glyphiq.ui.components.rememberPinnedPreviewState
import com.oxkrish.glyphiq.ui.components.settingsTarget
import com.oxkrish.glyphiq.ui.components.HelpButton
import com.oxkrish.glyphiq.ui.components.Help
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntSize
import com.oxkrish.glyphiq.ui.components.NothingSlider
import com.glyphiq.core.ringtone.VideoLights
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.GlyphSurfacePreview
import com.oxkrish.glyphiq.ui.components.InfoNote
import com.oxkrish.glyphiq.ui.components.MediaTransport
import com.oxkrish.glyphiq.ui.components.NavTile
import com.oxkrish.glyphiq.ui.components.SwitchRow
import com.oxkrish.glyphiq.ui.components.NothingTopBar
import com.oxkrish.glyphiq.ui.components.GroupPanel
import com.oxkrish.glyphiq.ui.components.SectionCard
import com.oxkrish.glyphiq.ui.components.EffectPickerCard
import com.oxkrish.glyphiq.ui.components.PinnedPreviewPane
import com.oxkrish.glyphiq.ui.components.ProgressModal
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.EffectSettingsCard
import com.oxkrish.glyphiq.ui.components.TitleBlock
import com.oxkrish.glyphiq.ui.components.NoteText
import com.oxkrish.glyphiq.ui.components.PillTabs
import com.oxkrish.glyphiq.ui.NEEDS_PHONE
import com.oxkrish.glyphiq.ui.theme.NothingRed
import com.glyphiq.core.ringtone.TrimRange
import kotlin.math.roundToInt

/**
 * The ringtone editor (Phone (3)): Trim → Lights → Save for a song, or preview and save
 * for an opened ringtone. It is opened by Home's Sounds tab (which picks the file and starts the
 * load) and has no front page of its own: once there is nothing to edit (back past Trim, a load
 * cancelled or failed) it closes. Outcomes appear as snackbars at app level ([ComposerNotices]);
 * while editing, the matrix preview and transport stay pinned on top and shrink into a mini player.
 */
@Composable
fun RingtoneComposerScreen(
    composer: RingtoneComposer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Back walks the steps: Lights → (Frame →) Trim → out to the Sounds tab. Unsaved lights are confirmed first.
    var confirmDiscard by remember { mutableStateOf(false) }
    val goBack: () -> Unit = {
        when {
            !composer.hasContent -> onBack()
            composer.busy -> composer.cancelWork() // a load stops; other jobs (saving) finish first
            composer.nextBackStep == RingtoneComposer.BackStep.FRAME -> composer.editFrame()
            composer.nextBackStep == RingtoneComposer.BackStep.TRIM -> composer.editTrim()
            composer.hasUnsavedLights -> confirmDiscard = true
            else -> composer.startOver()
        }
    }
    // Back walks the editor's steps (and cancels a load); with nothing loaded, MainActivity's predictive back leaves.
    BackHandler(enabled = composer.hasContent || composer.busy, onBack = goBack)
    if (confirmDiscard) {
        ChoiceModal(
            title = "Discard this ${composer.use.noun}?",
            message = "Its lights aren't saved yet. Going back to the start drops them.",
            primary = ModalAction("Discard") { confirmDiscard = false; composer.startOver() },
            onDismiss = { confirmDiscard = false },
        )
    }
    // Nothing left to edit and nothing loading: back to the Sounds tab.
    val idle = !composer.hasContent && !composer.busy
    LaunchedEffect(idle) { if (idle) onBack() }

    val hasContent = composer.hasContent
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            NothingTopBar(
                title = if (composer.imported) "Glyph ${composer.use.noun}" else "New ${composer.use.noun}",
                subtitle = composer.sourceName,
                onBack = goBack,
                actions = { HelpButton(composerHelp(composer.use)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            BusyDialog(composer)
            if (hasContent && composer.trimInput != null) Steps(composer)
            when {
                !hasContent -> Unit // loading (the busy modal shows); closes when done or cancelled
                composer.trimming -> composer.trimInput?.let { TrimPane(composer, it) }
                composer.framing -> FramePane(composer)
                else -> ComposePane(composer)
            }
        }
    }
}

// ---------------------------------------------------------------- shared pieces

/** The running job as a modal: its name, current step, live percentage, and Cancel for loads. */
@Composable
private fun BusyDialog(composer: RingtoneComposer) {
    val p = composer.progress ?: return
    ProgressModal(
        title = composer.busyTitle,
        message = composer.status,
        progress = p,
        onCancel = if (composer.canCancel) composer::cancelWork else null,
    )
}

/** 1 Trim · (2 Frame ·) Lights · Save. Tapping a finished step goes back to it. */
@Composable
private fun Steps(composer: RingtoneComposer) {
    val trimming = composer.trimming
    val framing = composer.framing
    val video = composer.video != null
    val lights = !trimming && !framing
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (video) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepPill(1, "Trim", active = trimming, done = !trimming, onClick = if (!trimming && !composer.busy) composer::editTrim else null)
        StepLine(video)
        if (video) {
            StepPill(2, "Frame", active = framing, done = lights, onClick = if (lights && !composer.busy) composer::editFrame else null)
            StepLine(video)
        }
        val n = if (video) 3 else 2
        StepPill(n, "Lights", active = lights && !composer.saveIsCurrent, done = composer.saveIsCurrent, onClick = null)
        StepLine(video)
        StepPill(n + 1, "Save", active = false, done = composer.saveIsCurrent, onClick = null)
    }
}

@Composable
private fun StepPill(n: Int, label: String, active: Boolean, done: Boolean, onClick: (() -> Unit)?) {
    val c = MaterialTheme.colorScheme
    val bg = when {
        done -> c.primary
        active -> c.primaryContainer
        else -> c.surfaceVariant
    }
    val fg = when {
        done -> c.onPrimary
        active -> c.onPrimaryContainer
        else -> c.onSurfaceVariant
    }
    Row(
        Modifier.let { if (onClick != null) it.clickable(onClick = onClick) else it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape, color = bg, contentColor = fg, modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                if (done) Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) else Text("$n", style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (active || done) c.onSurface else c.onSurfaceVariant,
        )
    }
}

@Composable
private fun StepLine(short: Boolean = false) {
    HorizontalDivider(Modifier.width(if (short) 12.dp else 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
}


// ---------------------------------------------------------------- step 1: trim

@Composable
private fun TrimPane(composer: RingtoneComposer, input: RingtoneComposer.TrimInput) {
    val range = composer.trimRange
    val maxS = (composer.use.maxMs / 1000).roundToInt()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("Choose the part to use") {
            Waveform(
                input.peaks,
                input.durationMs,
                range,
                { composer.previewPositionMs },
                Modifier.fillMaxWidth().height(110.dp),
                onTap = composer::previewSeekTo,
            )
            RangeSlider(
                value = range.startMs.toFloat()..range.endMs.toFloat(),
                onValueChange = { composer.setTrim(it.start.toDouble(), it.endInclusive.toDouble()) },
                valueRange = 0f..input.durationMs.toFloat().coerceAtLeast(1f),
                enabled = !composer.busy,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TimeNudge("Start", range.startMs, composer::nudgeStart, Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(RingtoneComposer.secs(range.lengthMs), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "of max $maxS s",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (range.lengthMs >= composer.use.maxMs) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TimeNudge("End", range.endMs, composer::nudgeEnd, Modifier.weight(1f), alignEnd = true)
            }
            TrimTransport(composer, range)
        }
        InfoNote(
            if (composer.use == RingtoneUse.RINGTONE) {
                "A ringtone can be up to $maxS s. Calls usually go to voicemail after 20–30 s, so a longer one is " +
                    "rarely heard, and the phone loops a shorter one by itself. Tap the waveform to listen from there."
            } else {
                "A notification sound is best kept to a few seconds (up to $maxS s). Its lights play with each " +
                    "notification while the screen is off. Tap the waveform to listen from there."
            },
        )
        Button(
            onClick = composer::confirmTrim,
            enabled = !composer.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Use this part · ${RingtoneComposer.secs(range.lengthMs)}")
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun TimeNudge(label: String, ms: Double, nudge: (Double) -> Unit, modifier: Modifier, alignEnd: Boolean = false) {
    Column(modifier, horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nudge(-NUDGE_MS) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "$label 0.1 s earlier")
            }
            Text(RingtoneComposer.fmt(ms), style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = { nudge(NUDGE_MS) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "$label 0.1 s later")
            }
        }
    }
}

/** Its own composable, so the moving playhead recomposes only the transport. */
@Composable
private fun TrimTransport(composer: RingtoneComposer, range: TrimRange) = MediaTransport(
    playing = composer.previewPlaying,
    positionMs = composer.previewPositionMs,
    startMs = range.startMs,
    endMs = range.endMs,
    loop = composer.loopPreview,
    onPlayPause = composer::togglePreview,
    onStop = composer::stopPreview,
    onSeek = composer::previewSeekTo,
    onLoop = { composer.loopPreview = it },
    enabled = composer.canPreview && !composer.busy,
)

/** Peaks as bars; the part outside the selection is dimmed; the line is the preview position. */
@Composable
private fun Waveform(
    peaks: FloatArray,
    durationMs: Double,
    range: TrimRange,
    positionMs: () -> Double, // read while drawing, so playback only redraws the line
    modifier: Modifier,
    onTap: (Double) -> Unit,
) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val head = NothingRed
    Canvas(
        modifier.pointerInput(durationMs) {
            detectTapGestures { o -> if (size.width > 0) onTap(o.x / size.width * durationMs) }
        },
    ) {
        if (peaks.isEmpty() || durationMs <= 0) return@Canvas
        val barW = size.width / peaks.size
        val mid = size.height / 2
        for (i in peaks.indices) {
            val tMs = (i + 0.5) / peaks.size * durationMs
            val h = maxOf(2f, peaks[i] * size.height * 0.95f)
            drawRect(
                color = if (tMs in range.startMs..range.endMs) on else off,
                topLeft = Offset(i * barW, mid - h / 2),
                size = Size(maxOf(1f, barW - 1f), h),
            )
        }
        val x = (positionMs() / durationMs * size.width).toFloat().coerceIn(0f, size.width)
        drawLine(head, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
    }
}

// ---------------------------------------------------------------- video: frame

/**
 * The Frame step: a still of the video with the circle that goes onto the matrix (drag to move,
 * pinch to zoom), what the matrix makes of it beside a slider to pick the still, and the video
 * look settings, tuned on the still before the whole part is read.
 */
@Composable
private fun FramePane(composer: RingtoneComposer) {
    val range = composer.trimRange
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionCard("Frame the picture", trailing = {
            TextButton(onClick = composer::resetCrop, enabled = composer.still != null) { Text("Fit") }
        }) {
            CropView(composer, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                GlyphSurfacePreview({ composer.stillFrame }, composer.surface, Modifier.width(120.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("On the matrix", style = MaterialTheme.typography.titleSmall)
                    NoteText("Drag the circle to move it, pinch to zoom. Simple, bright shapes read best on 489 dots.")
                }
            }
            Text("Still from ${RingtoneComposer.fmt(composer.stillMs)}", style = MaterialTheme.typography.labelLarge)
            NothingSlider(
                value = composer.stillMs.toFloat(),
                onValueChange = { composer.loadStill(it.toDouble()) },
                valueRange = range.startMs.toFloat()..range.endMs.toFloat().coerceAtLeast(range.startMs.toFloat() + 1f),
            )
        }
        GroupPanel { MirrorRow(composer) }
        EffectSettingsCard(VideoLights, composer.videoValues, composer::setVideoParam, composer::resetVideoParams)
        InfoNote(
            "The matrix shows brightness only, in a circle of 489 dots. Outline and Two-tone help busy or " +
                "low-contrast videos. Fast cuts are softened, so the lights never strobe.",
        )
        Button(
            onClick = composer::confirmFrame,
            enabled = !composer.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Use this framing")
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

/** The still with everything outside the circle dimmed. The crop is read while drawing only. */
@Composable
private fun CropView(composer: RingtoneComposer, modifier: Modifier) {
    val bmp = composer.still
    if (bmp == null) {
        Box(modifier.height(220.dp), contentAlignment = Alignment.Center) {
            Text("Loading the picture…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val image = remember(bmp) { bmp.asImageBitmap() }
    val ring = MaterialTheme.colorScheme.primary
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ratio = bmp.width.toFloat() / bmp.height
        val w = minOf(maxWidth, 420.dp * ratio)
        Canvas(
            Modifier
                .width(w)
                .aspectRatio(ratio)
                .clip(MaterialTheme.shapes.medium)
                .pointerInput(bmp) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val k = bmp.width / size.width.toDouble()
                        composer.moveCrop(pan.x * k, pan.y * k, zoom.toDouble())
                    }
                },
        ) {
            drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            val c = composer.crop
            val r = (c.size * minOf(size.width, size.height) / 2).toFloat()
            val centre = Offset((c.cx * size.width).toFloat(), (c.cy * size.height).toFloat())
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(Offset.Zero, size))
                addOval(Rect(centre, r))
            }
            drawPath(outside, Color.Black.copy(alpha = 0.6f))
            drawCircle(ring, r, centre, style = Stroke(2.dp.toPx()))
        }
    }
}

// ---------------------------------------------------------------- steps 2 and 3

/** Pinned preview + transport (a mini player once scrolled), over the effect and save cards. */
@Composable
private fun ComposePane(composer: RingtoneComposer) = rememberPinnedPreviewState().let { pane ->
  PinnedPreviewPane(
    state = pane,
    // An opened ringtone has no effect to change: nothing to jump to.
    jump = when {
        composer.imported -> null
        composer.video == null && composer.effect.defaultText != null -> SettingsJump.EDIT_TEXT
        else -> SettingsJump.SETTINGS
    },
    preview = { GlyphSurfacePreview({ composer.frame }, composer.frame.surface, Modifier.fillMaxSize()) },
    controls = { Transport(composer) },
    caption = {
        Text(
            "${composer.frame.litCount} LEDs lit · 60 fps",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    },
) {
    GroupPanel { MirrorRow(composer) }
    when {
      composer.imported -> ImportedCard()
      composer.video != null -> {
        GroupPanel(Modifier.settingsTarget(pane)) {
            NavTile(
                title = "Framing",
                summary = "Move or zoom the circle on the video",
                onClick = composer::editFrame,
                leading = { Icon(Icons.Filled.Edit, null) },
                enabled = !composer.busy,
            )
        }
        EffectSettingsCard(VideoLights, composer.videoValues, composer::setVideoParam, composer::resetVideoParams)
      }
      else -> {
        EffectPickerCard(
            composer.effect, composer.values, composer::heardNow, composer.surface,
            Modifier.settingsTarget(pane), composer::selectEffect,
        )
        EffectSettingsCard(
            composer.effect, composer.values, composer::setParam, composer::resetParams, composer::setText,
            textFocus = pane.textFocus,
            perLight = true,
        )
      }
    }
    SaveCard(composer)
  }
}

@Composable
private fun MirrorRow(composer: RingtoneComposer) = SwitchRow(
    title = "Show on the Glyph Matrix",
    summary = when {
        composer.canMirror -> "Plays the lights on the back of your phone too while you edit"
        composer.glyphBusy -> "The music visualizer or an animation is using the matrix. Stop it to show the lights here."
        else -> NEEDS_PHONE
    },
    checked = composer.mirror && composer.canMirror,
    enabled = composer.canMirror,
    onChange = composer::setMirroring,
)

@Composable
private fun Transport(composer: RingtoneComposer) = MediaTransport(
    playing = composer.playing,
    positionMs = composer.positionMs,
    endMs = composer.durationMs,
    loop = composer.loop,
    onPlayPause = composer::togglePlay,
    onStop = composer::stop,
    onSeek = composer::seek,
    onLoop = { composer.loop = it },
    enabled = composer.track != null,
)

@Composable
private fun ImportedCard() {
    SectionCard("Opened Glyph sound") {
        InfoNote(
            "These are the file's own lights. Saving keeps its audio exactly and only rewrites the name and tags. " +
                "To make new lights, go back and create a new one from its audio.",
        )
    }
}

@Composable
private fun SaveCard(composer: RingtoneComposer) {
    val focus = LocalFocusManager.current
    SectionCard("Save") {
        OutlinedTextField(
            value = composer.title,
            onValueChange = { composer.title = it },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }), // ✓ closes the keyboard
            supportingText = { Text("${composer.saveFolder.label}/${RingtoneStore.fileName(composer.title.ifBlank { "Glyph ${composer.use.noun}" })}.ogg") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (composer.use == RingtoneUse.NOTIFICATION) {
            NoteText("Saved in Notifications, so it's listed with your notification sounds.")
        } else {
            Text("Folder", style = MaterialTheme.typography.labelLarge)
            PillTabs(listOf(RingtoneFolder.RINGTONES, RingtoneFolder.COMPOSITIONS), composer.folder, { if (it == RingtoneFolder.RINGTONES) "Ringtones" else "Glyph Composer" }) {
                composer.folder = it
            }
            NoteText(
                if (composer.folder == RingtoneFolder.RINGTONES) {
                    "Shows up in Settings › Sound with your ringtones."
                } else {
                    "Ringtones/Compositions: also appears in Nothing's Glyph Composer library."
                },
            )
        }

        if (composer.saveIsCurrent) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null)
                        Spacer(Modifier.width(8.dp))
                        TitleBlock("Saved", composer.savedLabel, MaterialTheme.typography.titleSmall, subtitleColor = LocalContentColor.current)
                    }
                    // What the user set out to make comes first; the other use stays one tap away.
                    val uses = RingtoneUse.entries.sortedBy { it != composer.use }
                    uses.forEachIndexed { i, use ->
                        val content: @Composable RowScope.() -> Unit = {
                            Icon(if (use == RingtoneUse.RINGTONE) Icons.Filled.Call else Icons.Filled.Notifications, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(use.action)
                        }
                        if (i == 0) {
                            Button({ composer.setAs(use) }, Modifier.fillMaxWidth(), enabled = !composer.busy, content = content)
                        } else {
                            FilledTonalButton({ composer.setAs(use) }, Modifier.fillMaxWidth(), enabled = !composer.busy, content = content)
                        }
                    }
                    Text(
                        "Call your phone to see a ringtone's Glyphs. A notification sound's lights play while the screen is off.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        } else {
            if (composer.savedUri != null) {
                Text(
                    "Changed since the last save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Button(
                onClick = composer::save,
                enabled = !composer.busy && composer.track != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (composer.savedUri != null) "Save again" else "Save ${composer.use.noun}") }
        }
    }
}

private const val NUDGE_MS = 100.0

/** mp3, ogg (some file managers label it application/ogg), m4a, wav, flac, and video soundtracks. */
internal val INPUT_TYPES = arrayOf("audio/*", "video/*", "application/ogg", "application/x-ogg")
internal val VIDEO_TYPES = arrayOf("video/*")
internal val RINGTONE_TYPES = arrayOf("audio/ogg", "application/ogg", "audio/*")

/** The editor's help, worded for what is being made (the Sounds tab's half). */
internal fun composerHelp(use: RingtoneUse): Help {
    val ringtone = use == RingtoneUse.RINGTONE
    val maxS = (use.maxMs / 1000).roundToInt()
    return Help(
        if (ringtone) "Glyph ringtones" else "Glyph notification sounds",
        "What it makes" to "A Glyph ${use.noun}: a sound file that also carries lights. " + if (ringtone) {
            "When someone calls, the Phone (3) plays the lights on the matrix with the sound."
        } else {
            "When a notification arrives with it as its sound, the Phone (3) plays the lights with it while the " +
                "screen is off, for about the first 3 seconds."
        },
        "Trim" to "Choose a song or video and keep up to $maxS seconds. " + if (ringtone) {
            "Calls usually go to voicemail after 20–30 s, and the phone loops a shorter ringtone."
        } else {
            "A few seconds is best: the phone plays only the first seconds of a notification's lights."
        },
        "Frame (videos)" to "The video's picture becomes the lights. Drag and pinch the circle over the part to " +
            "show, and tune its look on a still. The video's own audio is what you'll hear.",
        "Lights" to "Pick an effect (or, for a video, tune its look) while it plays. Show on the Glyph Matrix " +
            "plays it on the back of the phone too.",
        "Save" to "Name it and save, then tap \"${use.action}\", or choose it later in Android's sound settings.",
        "Open a Glyph sound" to "Preview a Phone (3) Glyph ringtone or notification sound, rename it or save a " +
            "copy. Its audio is kept exactly as it is.",
        "Size limit" to "The phone can read only so much light data from a sound file (an Android limit). Long " +
            "or very busy lights are simplified slightly so they fit; if they still don't, Glyphiq won't save " +
            "and tells you what to shorten.",
    )
}
