package com.oxkrish.glyphiq.ringtone

import com.oxkrish.glyphiq.glyph.composerDevice
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.CompositionTags
import com.glyphiq.core.ringtone.Cover
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.ImportedLights
import com.glyphiq.core.ringtone.OggOpusReader
import com.glyphiq.core.ringtone.OpusFormat
import com.glyphiq.core.ringtone.OpusStream
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.RingtoneFormatException
import com.glyphiq.core.ringtone.RingtoneImport
import com.glyphiq.core.ringtone.RingtoneLength
import com.glyphiq.core.ringtone.RingtoneWriter
import com.glyphiq.core.ringtone.TrackGenerator
import com.glyphiq.core.ringtone.TrimRange
import com.glyphiq.core.ringtone.VideoLights
import com.oxkrish.glyphiq.design.MyPicture
import com.oxkrish.glyphiq.live.Covers
import com.oxkrish.glyphiq.ui.GlyphController
import com.oxkrish.glyphiq.ui.components.settingsHint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * State and work behind the ringtone composer screen:
 * 1. pick audio and trim it (at most [RingtoneLength.MAX_MS]), 2. choose an effect, preview it on
 * screen and live on the matrix, 3. save a Glyph ringtone. From a video, a Frame step ([frameStep])
 * comes between Trim and Lights: the picture itself becomes the lights ([VideoLights]), the
 * soundtrack the audio.
 *
 * All state is changed on the main thread; heavy work runs on background dispatchers ([jobs]).
 * Every outcome reaches the user as a [Notice] (snackbar), every failure also the log, never a
 * crash. Logs carry sizes and durations, not file names or URIs (they can be personal).
 * [context] is the app's: this outlives a screen that Android builds again.
 */
class RingtoneComposer(private val context: Context, private val glyph: GlyphController) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** The phone this ringtone is for: fixed when its file is loaded, whatever is simulated afterwards. */
    var madeFor by mutableStateOf(glyph.profile)
        private set
    val surface: MatrixSurface get() = madeFor.surface as MatrixSurface
    /** Why these lights can't show on the back of this phone; null when they can. */
    val offBack: String? get() = glyph.offBack(madeFor)

    private val noticeFlow = MutableSharedFlow<Notice>(extraBufferCapacity = 16)
    val notices: SharedFlow<Notice> = noticeFlow

    private fun notify(n: Notice) {
        if (!noticeFlow.tryEmit(n)) Log.w(TAG, "Notice dropped (buffer full)")
    }

    private fun showError(text: String) = notify(Notice(text, Notice.Kind.ERROR))

    val jobs = ComposerJobs(scope, ::notify, ::tooDetailed)
    val busy: Boolean get() = jobs.busy

    var sourceName by mutableStateOf<String?>(null)
        private set

    /** What the user is making, from the Sounds tab's half: sets the first trim and the main Save button. */
    var use: RingtoneUse
        get() = pickedUse
        set(value) {
            pickedUse = value
            fitTrim()
        }
    private var pickedUse by mutableStateOf(RingtoneUse.RINGTONE)

    // ---- Step 1: trim ----

    /** The picked file and its outline. Null before a pick and for opened ringtones. */
    class TrimInput(val uri: Uri, val name: String, val durationMs: Double, val peaks: FloatArray)

    var trimInput by mutableStateOf<TrimInput?>(null)
        private set
    var trimRange by mutableStateOf(TrimRange(0.0, 0.0))
        private set
    /** Step 1 is on screen. */
    var trimming by mutableStateOf(false)
        private set
    internal val preview = TrimPreview(scope, PreviewFocus(context), { trimRange }, ::showError)

    // ---- Step 2: lights ----

    var effect by mutableStateOf<RingtoneEffect>(RingtoneEffects.all.first())
        private set
    var values by mutableStateOf(effect.defaults())
        private set
    var track by mutableStateOf<GlyphTrack?>(null)
        private set
    var frame by mutableStateOf(GlyphFrame.blank(surface))
        private set
    var mirror by mutableStateOf(false)
        private set
    val playback = LightsPlayback(scope, PreviewFocus(context), ::showError, ::showAt)

    // ---- Step 3: save ----

    var title by mutableStateOf("")
    /** The ringtone folder picked (Ringtones or Glyph Composer); notification sounds always go to Notifications. */
    var folder by mutableStateOf(RingtoneFolder.RINGTONES)
    val saveFolder: RingtoneFolder get() = if (use == RingtoneUse.NOTIFICATION) RingtoneFolder.NOTIFICATIONS else folder
    /** The title used when the name is left blank. */
    val defaultTitle: String get() = "Glyph ${use.noun}"
    var savedUri by mutableStateOf<Uri?>(null)
        private set
    /** Where the last save went, e.g. "Ringtones/My tone.ogg". */
    var savedLabel by mutableStateOf("")
        private set
    private var savedTrack by mutableStateOf<GlyphTrack?>(null)
    private var savedTitle by mutableStateOf("")
    private var savedFolder by mutableStateOf<RingtoneFolder?>(null)
    /** The last save matches what is on screen (same lights, name and folder). */
    val saveIsCurrent: Boolean get() = savedUri != null && savedTrack === track && savedTitle == title && savedFolder == saveFolder
    /** Light data came from an opened ringtone: effects are off, saving re-tags the original audio. */
    var imported by mutableStateOf(false)
        private set

    // ---- Video: the Frame step ----

    /** The picked video; null when making from a song. */
    var video by mutableStateOf<VideoDecoder.Info?>(null)
        private set
    /** The Frame step is on screen. */
    var framing by mutableStateOf(false)
        private set
    val frameStep = FrameStep(
        context, scope, { surface }, ::showError,
        onRow = { if (framing && mirror) glyph.showRaw(it) },
        onValues = { if (videoFrames != null) generate(debounceMs = 120) },
    )
    /** The trimmed part's picture as cell brightness, ready to become lights. */
    private var videoFrames: VideoDecoder.Frames? = null

    val canMirror: Boolean get() = glyph.canMirror && offBack == null

    /** The audio a save will write: PCM to encode, or the opened file's Opus packets to keep. */
    private sealed interface Source {
        class Decoded(val clip: AudioClip, val analysis: AudioAnalysis) : Source
        class Opened(val audio: OpusStream) : Source
    }

    private var source: Source? = null
    /** The input file's embedded cover, for the album-art effects (memory only). */
    private var cover: Cover? = null
    private var generateJob: Job? = null
    private var shownIndex = Int.MIN_VALUE

    /** Step 1: reads the file once for its length and outline, then shows the trim tool. */
    fun loadAudio(uri: Uri) = jobs.run("read audio", "Loading song", "Reading the file to find its length and shape…", cancellable = true) {
        readForTrim(uri, null)
    }

    /**
     * Step 1 for a video: as [loadAudio] (its soundtrack is the ringtone's audio), and the picture
     * becomes the lights after the Frame step. A file without a picture is refused, one without
     * sound too (a ringtone needs sound).
     */
    fun loadVideo(uri: Uri) = jobs.run("read video", "Loading video", "Reading the video…", cancellable = true) {
        val info = withContext(Dispatchers.IO) { VideoDecoder.probe(context, uri) }
            ?: throw CodecException("This file has no picture. Use \"Make from a song\" for sound only")
        jobs.status = "Reading its sound to find its length and shape…"
        readForTrim(uri, info)
    }

    private suspend fun readForTrim(uri: Uri, videoInfo: VideoDecoder.Info?): Notice {
        val name = context.displayName(uri) ?: "file"
        val overview = withContext(Dispatchers.Default) {
            AudioDecoder.scan(context, uri, WAVEFORM_BINS, jobs.progressTo())
        }
        val art = withContext(Dispatchers.IO) { Covers.embedded(context, uri) }
        // Last, so nothing can cancel between opening the player and [TrimPreview.attach], which releases it.
        // Preview is a convenience: a file MediaPlayer can't play may still decode, so trimming goes on.
        val player = try {
            TrimPreview.open(context, uri)
        } catch (e: CodecException) {
            Log.w(TAG, "Trim preview unavailable", e)
            null
        }
        resetAll()
        cover = art
        video = videoInfo
        trimInput = TrimInput(uri, name, overview.durationMs, overview.peaks)
        trimRange = TrimRange.initial(overview.durationMs, use.startMs)
        preview.attach(player)
        trimming = true
        sourceName = name
        title = CompositionTags.cleanTitle(name.substringBeforeLast('.'))
        if (player == null) notify(Notice("This file can't be previewed here, but it can still be trimmed and used."))
        // The trim step's note explains the length limit: the banner only confirms the file.
        return Notice("Loaded $name (${secs(overview.durationMs)}).")
    }

    /** Moves the trim handles; the range always stays valid (see [TrimRange.adjust]). */
    fun setTrim(startMs: Double, endMs: Double) {
        val input = trimInput ?: return
        trimRange = TrimRange.adjust(trimRange, startMs, endMs, input.durationMs, use.maxMs)
        preview.keepInRange()
    }

    /** After [use] changed: a part too long for it is cut, back in step 1. */
    private fun fitTrim() {
        val input = trimInput ?: return
        if (busy || trimRange.lengthMs <= use.maxMs) return
        if (!trimming) editTrim()
        trimRange = TrimRange.adjust(trimRange, trimRange.startMs, trimRange.startMs + use.maxMs, input.durationMs, use.maxMs)
        preview.keepInRange()
    }

    fun nudgeStart(deltaMs: Double) = setTrim(trimRange.startMs + deltaMs, trimRange.endMs)

    fun nudgeEnd(deltaMs: Double) = setTrim(trimRange.startMs, trimRange.endMs + deltaMs)

    /** Step 1 → 2: decodes only the selected part and makes it the ringtone's audio. */
    fun confirmTrim() {
        val input = trimInput ?: return
        val range = trimRange
        jobs.run("prepare audio", "Preparing audio", "Decoding the part you picked…", cancellable = true) {
            preview.pause()
            val decoded = withContext(Dispatchers.Default) {
                AudioDecoder.decode(context, input.uri, range.startMs, range.endMs, jobs.progressTo(0.7f))
            }
            jobs.status = "Analysing the beat and frequencies…"
            val (clip, analysis) = withContext(Dispatchers.Default) {
                val c = decoded.resampled(OpusFormat.SAMPLE_RATE)
                c to AudioAnalysis.of(c)
            }
            resetPlayback()
            source = Source.Decoded(clip, analysis)
            imported = false
            playback.attach(ClipPlayer(clip))
            trimming = false
            val using = "Using ${fmt(range.startMs)}–${fmt(range.endMs)} (${secs(clip.durationMs)})."
            if (video != null) {
                framing = true
                loadStill(range.startMs + minOf(1000.0, range.lengthMs / 2))
                Notice("$using Now frame the picture.")
            } else {
                generate()
                Notice("$using Now pick an effect.")
            }
        }
    }

    /** Back to step 1 with the same file and range; no re-read. */
    fun editTrim() {
        if (trimInput == null || busy) return
        leaveLights()
        framing = false
        trimming = true
    }

    // ---- Frame step (video) ----

    /** Shows the still at [ms] (in the file, kept inside the trimmed part). */
    fun loadStill(ms: Double) {
        val info = video ?: return
        val uri = trimInput?.uri ?: return
        frameStep.load(uri, info, ms.coerceIn(trimRange.startMs, trimRange.endMs))
    }

    /** Frame → Lights: reads the trimmed part's picture under the crop and makes it the lights. */
    fun confirmFrame() {
        val info = video ?: return
        val uri = trimInput?.uri ?: return
        val range = trimRange
        val crop = frameStep.crop
        jobs.run("read the video", "Preparing video", "Reading the picture, frame by frame…", cancellable = true) {
            val frames = withContext(Dispatchers.Default) {
                VideoDecoder.extract(context, uri, info, range.startMs, range.endMs, crop, surface.size, jobs.progressTo(0.9f))
            }
            videoFrames = frames
            framing = false
            generate()
            Notice("Your video is on the matrix. Tune it, then save.")
        }
    }

    /** Lights → Frame (video): the same still and crop; confirming reads the picture again. */
    fun editFrame() {
        if (video == null || busy) return
        leaveLights()
        framing = true
        frameStep.show()
    }

    private fun leaveLights() {
        playback.pause()
        glyph.clearGlyphs()
    }

    /** Something is loaded: back goes to a previous step rather than out of the composer. */
    val hasContent: Boolean get() = trimInput != null || track != null

    /** Generated lights that would be lost by [startOver]. */
    val hasUnsavedLights: Boolean get() = !imported && track != null && !saveIsCurrent

    /** What back does next: one step back, or [BackStep.START] to drop the file. */
    enum class BackStep { FRAME, TRIM, START }

    val nextBackStep: BackStep get() = when {
        trimming || trimInput == null -> BackStep.START
        video != null && !framing -> BackStep.FRAME
        else -> BackStep.TRIM
    }

    /** Drops the file and everything made from it: back to "create or open". */
    fun startOver() {
        if (busy) return
        resetAll()
        sourceName = null
        title = ""
        imported = false
    }

    /**
     * Opens a Glyph ringtone (ours or any other Phone (3) one) to preview, mirror or save
     * again. Light data is recognised by its width, so files without CUSTOM2 still open; files for
     * another phone, or with no light data, are refused with a message. Its audio is kept as is,
     * whatever its length: it already is a ringtone.
     */
    fun importRingtone(uri: Uri) = jobs.run("open the Glyph sound", "Opening Glyph sound", "Reading its light data…", cancellable = true) {
        val name = context.displayName(uri) ?: "file"
        val (info, lights) = withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openInputStream(uri) ?: throw RingtoneFormatException("Could not open the file")
            val info = stream.use { OggOpusReader.read(it) }
            info to RingtoneImport.classify(info.comments, glyph.matrix.channelCount)
        }
        val matrix = when (lights) {
            is ImportedLights.Matrix -> lights
            is ImportedLights.OtherPhone -> throw RingtoneFormatException(
                "this is a ${lights.phone} Glyph sound (${lights.columns} light zones), not a ${glyph.profile.displayName} one",
            )
            ImportedLights.None -> throw RingtoneFormatException(
                "this file has no Glyph light data. Use \"Create from a song\" to make one from it",
            )
        }
        jobs.status = "Decoding its audio…"
        val clip = withContext(Dispatchers.Default) {
            AudioDecoder.decode(context, uri, 0.0, info.audio.durationMs + 1000, jobs.progressTo())
        }
        resetAll()
        source = Source.Opened(info.audio)
        imported = true
        sourceName = name
        title = CompositionTags.cleanTitle(matrix.title.ifBlank { name.substringBeforeLast('.') })
        track = matrix.track
        playback.attach(ClipPlayer(clip), info.audio.durationMs)
        showAt(0.0, force = true)
        Notice("Opened $name (${secs(info.audio.durationMs)}).", Notice.Kind.SUCCESS)
    }

    // ---- Lights ----

    fun selectEffect(e: RingtoneEffect) {
        // A text effect keeps the text typed so far; Brightness, Speed and In and out stay (BaseSettings).
        values = BaseSettings.withPerLight(e, e.defaults(values), BaseSettings.kept(effect, values, emptyMap()))
        effect = e
        generate()
    }

    fun setParam(key: String, value: Float) {
        values = values.with(key, value)
        generate(debounceMs = 120)
    }

    fun resetParams() {
        values = values.cleared()
        generate()
    }

    /** The words of a text effect; re-rendered once typing pauses. */
    fun setText(text: String) {
        values = values.withText(text)
        generate(debounceMs = 300)
    }

    /** The user picked another picture: the lights that show it are made again. */
    fun pictureChanged() {
        if (effect.ownPicture) generate()
    }

    /** Re-renders the light track for the current effect; a newer request cancels an older one. */
    private fun generate(debounceMs: Long = 0) {
        val analysis = (source as? Source.Decoded)?.analysis ?: return
        val e = effect
        val v = values
        val s = surface
        val frames = videoFrames
        val vv = frameStep.values
        generateJob?.cancel()
        generateJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            try {
                track = withContext(Dispatchers.Default) {
                    if (frames != null) VideoLights.track(frames.cells, frames.timesMs, analysis.frameCount, s, vv) { ensureActive() }
                    else TrackGenerator.generate(analysis, s, e, MyPicture.on(e, v.withCover(cover))) { ensureActive() }
                }
                showAt(playback.positionMs, force = true)
            } catch (c: CancellationException) {
                throw c
            } catch (ex: Exception) {
                if (frames != null) {
                    Log.e(TAG, "Video lights failed with ${vv.toMap()}", ex)
                    showError("The video lights failed. Try other settings.")
                } else {
                    Log.e(TAG, "Effect ${e.id} failed with ${v.toMap()}", ex)
                    showError("The ${e.title} effect failed. Try other settings.")
                }
            }
        }
    }

    /** The music under the playhead while playing (for the effect browser's previews); null when paused. */
    fun heardNow(): AudioFeatures? {
        if (!playback.playing) return null
        val analysis = (source as? Source.Decoded)?.analysis ?: return null
        return analysis[(playback.positionMs * 60 / 1000).toInt()]
    }

    fun setMirroring(on: Boolean) {
        mirror = on && canMirror
        when {
            !mirror -> glyph.clearGlyphs()
            framing -> frameStep.show()
            else -> showAt(playback.positionMs, force = true)
        }
    }

    private fun showAt(ms: Double, force: Boolean = false) {
        val t = track ?: return
        val index = t.indexAt(ms)
        if (index == shownIndex && !force) return
        shownIndex = index
        frame = t.previewFrame(surface, index)
        // A late render must not cover the trim or framing step.
        if (mirror && !trimming && !framing) glyph.showRaw(if (index >= 0) t.frames[index] else IntArray(t.channelCount))
    }

    // ---- Save ----

    /** Encodes (or re-tags an opened ringtone) and saves it through MediaStore. */
    fun save() = jobs.run("save the ${use.noun}", "Saving ${use.noun}", "Preparing the lights…") {
        generateJob?.join() // save what the sliders show, not a track that is still being rendered
        val t = track ?: throw IllegalStateException("Nothing to save yet")
        val src = source ?: throw IllegalStateException("No audio loaded")
        val name = CompositionTags.cleanTitle(title, defaultTitle)
        val bytes = withContext(Dispatchers.Default) {
            val audio = when (src) {
                is Source.Opened -> src.audio // keep the opened file's audio exactly; only the tags change
                is Source.Decoded -> {
                    withContext(Dispatchers.Main) { jobs.status = "Encoding the audio…" }
                    OpusEncoder.encode(src.clip, jobs.progressTo(0.9f))
                }
            }
            ByteArrayOutputStream().also { RingtoneWriter.write(it, audio, t, madeFor, name, madeFor.composerDevice()) }.toByteArray()
        }
        jobs.status = "Writing the file…"
        // MediaStore may rename it ("name (1).ogg" when the name is taken): show the name it got.
        val folder = saveFolder
        val (uri, fileName) = withContext(Dispatchers.IO) { RingtoneStore.save(context, bytes, name, folder).let { it to context.displayName(it) } }
        savedUri = uri
        savedTrack = t
        savedTitle = title
        savedFolder = folder
        savedLabel = "${folder.label}/${fileName ?: RingtoneStore.oggName(name)}"
        Notice("Saved to $savedLabel", Notice.Kind.SUCCESS, Notice.Action.SET_AS)
    }

    /** A "Set as" waiting for "Modify system settings": finished (or explained) when the app comes back. */
    private var pendingSetAs: RingtoneUse? = null

    /** [screen]: the page this is asked from, which Android's settings page then opens over (and goes back to). */
    fun setAs(screen: Context, use: RingtoneUse) {
        val uri = savedUri ?: return
        if (!RingtoneStore.canSetRingtone(context)) {
            if (RingtoneStore.requestWriteSettings(screen)) {
                pendingSetAs = use
                // Over Android's page, in its own words (a toast shows two lines at most).
                context.settingsHint("Turn on Allow modifying system settings")
            } else {
                showError("This phone has no \"Modify system settings\" screen. Choose it in Settings › Sound instead.")
            }
            return
        }
        try {
            RingtoneStore.setAs(context, uri, use)
            notify(Notice(use.done, Notice.Kind.SUCCESS))
        } catch (e: Exception) {
            Log.e(TAG, "Setting the default ${use.name.lowercase()} sound failed", e)
            showError("Could not set it. Choose it in Settings › Sound instead.")
        }
    }

    /** Back from Android's "Modify system settings" page: finish the "Set as", or say why it wasn't. */
    fun onResume() {
        val use = pendingSetAs ?: return
        pendingSetAs = null
        if (RingtoneStore.canSetRingtone(context)) {
            setAs(context, use)
        } else {
            showError("Not set: Glyphiq needs \"Modify system settings\" to change your sounds. Turn it on, then try again.")
        }
    }

    /**
     * Why a save was refused when the lights can't fit what the phone reads: plain advice for what
     * was made (opened file, video or song), then the reason for the curious.
     */
    private fun tooDetailed(): String {
        val advice = when {
            source is Source.Opened -> "Try a shorter one."
            video != null -> "Choose a shorter part, or a simpler look (Outline, or more smoothing), then save again."
            else -> "Choose a shorter part or a calmer effect, then save again."
        }
        return "Can't save: these lights are too detailed for your phone to play. $advice " +
            "(Android limits how much light data a sound file can carry.)"
    }

    // ---- Lifecycle ----

    /** Activity stopped: Nothing only lets foreground apps drive the Glyphs. */
    fun onStop() {
        playback.pause()
        preview.pause()
        glyph.clearGlyphs()
    }

    fun close() {
        onStop()
        resetAll()
        scope.cancel()
    }

    /** Drops the composed audio and lights (step 2 and 3 state). */
    private fun resetPlayback() {
        generateJob?.cancel()
        playback.release()
        source = null
        savedUri = null
        savedTrack = null
        track = null
        videoFrames = null
        shownIndex = Int.MIN_VALUE
        frame = GlyphFrame.blank(surface)
        glyph.clearGlyphs()
    }

    /** Drops everything, including the trim step's file. */
    private fun resetAll() {
        madeFor = glyph.profile
        resetPlayback()
        preview.release()
        trimInput = null
        trimming = false
        video = null
        framing = false
        frameStep.clear()
    }

    companion object {
        private const val TAG = "RingtoneComposer"
        private const val WAVEFORM_BINS = 240

        /** m:ss.s */
        fun fmt(ms: Double): String {
            val s = (ms / 1000).coerceAtLeast(0.0)
            return "%d:%04.1f".format((s / 60).toInt(), s % 60)
        }

        /** "12.3 s", or m:ss.s from a minute up. */
        fun secs(ms: Double): String = if (ms >= 60_000) fmt(ms) else "%.1f s".format(ms / 1000)
    }
}
