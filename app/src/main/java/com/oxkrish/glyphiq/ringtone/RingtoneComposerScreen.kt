package com.oxkrish.glyphiq.ringtone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.ui.NEEDS_PHONE
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.Help
import com.oxkrish.glyphiq.ui.components.HelpButton
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NothingTopBar
import com.oxkrish.glyphiq.ui.components.ProgressModal
import com.oxkrish.glyphiq.ui.components.SwitchRow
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
            composer.busy -> composer.jobs.cancel() // a load stops; other jobs (saving) finish first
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
                title = if (composer.imported) composer.defaultTitle else "New ${composer.use.noun}",
                subtitle = composer.sourceName,
                onBack = goBack,
                actions = { HelpButton(composerHelp(composer.use)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            BusyDialog(composer.jobs)
            if (hasContent && composer.trimInput != null) Steps(composer)
            when {
                !hasContent -> Unit // loading (the busy modal shows); closes when done or cancelled
                composer.trimming -> composer.trimInput?.let { TrimPane(composer, it) }
                composer.framing -> FramePane(composer)
                else -> LightsPane(composer)
            }
        }
    }
}

/** The running job as a modal: its name, current step, live percentage, and Cancel for loads. */
@Composable
private fun BusyDialog(jobs: ComposerJobs) {
    val p = jobs.progress ?: return
    ProgressModal(
        title = jobs.title,
        message = jobs.status,
        progress = p,
        onCancel = if (jobs.canCancel) jobs::cancel else null,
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

/** A full-width button to the next step. */
@Composable
internal fun NextButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(label)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

/** A scrolling step (Trim, Frame). */
@Composable
internal fun StepColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

/** Mirrors what is being edited (the still while framing, else the lights) to the real matrix. */
@Composable
internal fun MirrorRow(composer: RingtoneComposer) = SwitchRow(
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
