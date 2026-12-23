package com.oxkrish.glyphiq.ringtone

import com.oxkrish.glyphiq.ui.components.settingsHint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import com.oxkrish.glyphiq.ui.GlyphController
import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.render.GlyphFrame
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.AudioAnalysis
import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.CompositionTags
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.ImportedLights
import com.glyphiq.core.ringtone.OggOpusReader
import com.glyphiq.core.ringtone.OpusFormat
import com.glyphiq.core.ringtone.OpusStream
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.LightsTooLargeException
import com.glyphiq.core.ringtone.RingtoneFormatException
import com.glyphiq.core.ringtone.RingtoneImport
import com.glyphiq.core.ringtone.RingtoneLength
import com.glyphiq.core.ringtone.RingtoneWriter
import com.glyphiq.core.ringtone.TrackGenerator
import com.glyphiq.core.ringtone.Cover
import com.oxkrish.glyphiq.live.Covers
import com.glyphiq.core.ringtone.TrimRange
import com.glyphiq.core.ringtone.VideoCrop
import com.glyphiq.core.ringtone.VideoLights
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * State and work behind the ringtone composer screen:
 * 1. pick audio and trim it (at most [RingtoneLength.MAX_MS]), 2. choose an effect, preview it on
 * screen and live on the matrix, 3. save a Glyph ringtone. From a video, a Frame step comes between
 * Trim and Lights: the picture itself becomes the lights ([VideoLights]), the soundtrack the audio.
 *
 * All state is changed on the main thread; heavy work runs on background dispatchers. Every
 * outcome reaches the user as a [Notice] (snackbar), every failure also the log, never a crash.
 * Logs carry sizes and durations, not file names or URIs (they can be personal).
 */
class RingtoneComposer(private val context: Context, private val glyph: GlyphController) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val surface: MatrixSurface get() = glyph.profile.surface as MatrixSurface

    /** The running job's name ("Loading song"); meaningful while [busy]. */
    var busyTitle by mutableStateOf("")
        private set
    /** What the current job is doing ("Decoding…"); meaningful while [busy]. Outcomes go to [notices]. */
    var status by mutableStateOf("")
        private set

    /** A one-off message for the user, shown as a snackbar. */
    data class Notice(val text: String, val kind: Kind = Kind.INFO, val action: Action? = null) {
        enum class Kind { INFO, SUCCESS, ERROR }
        enum class Action { SET_AS }
    }

    private val noticeFlow = MutableSharedFlow<Notice>(extraBufferCapacity = 16)
    val notices: SharedFlow<Notice> = noticeFlow

    private fun notify(text: String, kind: Notice.Kind = Notice.Kind.INFO, action: Notice.Action? = null) {
        if (!noticeFlow.tryEmit(Notice(text, kind, action))) Log.w(TAG, "Notice dropped (buffer full)")
    }
    /** Non-null while working: 0..1. */
    var progress by mutableStateOf<Float?>(null)
        private set
    var sourceName by mutableStateOf<String?>(null)
        private set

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
    private val preview = TrimPreview(scope, { trimRange }) { notify(it, Notice.Kind.ERROR) }
    val previewPlaying: Boolean get() = preview.playing
    val previewPositionMs: Double get() = preview.positionMs
    var loopPreview: Boolean by preview::loop
    val canPreview: Boolean get() = preview.available

    // ---- Step 2: lights ----

    var effect by mutableStateOf<RingtoneEffect>(RingtoneEffects.all.first())
        private set
    var values by mutableStateOf(effect.defaults())
        private set
    var track by mutableStateOf<GlyphTrack?>(null)
        private set
    var frame by mutableStateOf(GlyphFrame.blank(glyph.profile.surface))
        private set
    var positionMs by mutableDoubleStateOf(0.0)
        private set
    var durationMs by mutableDoubleStateOf(0.0)
        private set
    var playing by mutableStateOf(false)
        private set
    var mirror by mutableStateOf(false)
        private set

    // ---- Step 3: save ----

    var title by mutableStateOf("")
    /** The ringtone folder picked (Ringtones or Glyph Composer); notification sounds always go to Notifications. */
    var folder by mutableStateOf(RingtoneFolder.RINGTONES)
    val saveFolder: RingtoneFolder get() = if (use == RingtoneUse.NOTIFICATION) RingtoneFolder.NOTIFICATIONS else folder
    var savedUri by mutableStateOf<Uri?>(null)
        private set
    /** Where the last save went, e.g. "Ringtones/My tone.ogg". */
    var savedLabel by mutableStateOf("")
        private set
    private var savedTrack by mutableStateOf<GlyphTrack?>(null)
    private var savedTitle by mutableStateOf("")
    /** The last save matches what is on screen (same lights, same name). */
    val saveIsCurrent: Boolean get() = savedUri != null && savedTrack === track && savedTitle == title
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
    var crop by mutableStateOf(VideoCrop())
        private set
    /** A still of the video to frame (upright); null while loading or when the phone gives none. */
    var still by mutableStateOf<Bitmap?>(null)
        private set
    /** Where in the video [still] is from (ms in the file). */
    var stillMs by mutableDoubleStateOf(0.0)
        private set
    /** [still] under [crop] as the matrix shows it. */
    var stillFrame by mutableStateOf(GlyphFrame.blank(glyph.profile.surface))
        private set
    var videoValues by mutableStateOf(VideoLights.defaults())
        private set
    private var stillLuma: VideoDecoder.Luma? = null
    private var stillJob: Job? = null
    /** The trimmed part's picture as cell brightness, ready to become lights. */
    private var videoFrames: VideoDecoder.Frames? = null

    val busy: Boolean get() = progress != null
    /** The running job is a load that [cancelWork] can stop. */
    var canCancel by mutableStateOf(false)
        private set
    private var workJob: Job? = null
    private var cancelRequested = false
    val canMirror: Boolean get() = glyph.canMirror

    /** The live visualizer is using the matrix. */
    val glyphBusy: Boolean get() = glyph.liveOwnsMatrix

    /** The audio a save will write: PCM to encode, or the opened file's Opus packets to keep. */
    private sealed interface Source {
        class Decoded(val clip: AudioClip, val analysis: AudioAnalysis) : Source
        class Opened(val audio: OpusStream) : Source
    }

    private var source: Source? = null
    /** The input file's embedded cover, for the album-art effects (memory only). */
    private var cover: Cover? = null
    private var player: ClipPlayer? = null
    private var ticker: Job? = null
    private var generateJob: Job? = null
    private var shownIndex = Int.MIN_VALUE

    /** Step 1: reads the file once for its length and outline, then shows the trim tool. */
    fun loadAudio(uri: Uri) = work("read audio", "Loading song", "Reading the file to find its length and shape…", cancellable = true) {
        readForTrim(uri, null)
    }

    /**
     * Step 1 for a video: as [loadAudio] (its soundtrack is the ringtone's audio), and the picture
     * becomes the lights after the Frame step. A file without a picture is refused, one without
     * sound too (a ringtone needs sound).
     */
    fun loadVideo(uri: Uri) = work("read video", "Loading video", "Reading the video…", cancellable = true) {
        val info = withContext(Dispatchers.IO) { VideoDecoder.probe(context, uri) }
            ?: throw CodecException("This file has no picture. Use \"Make from a song\" for sound only")
        status = "Reading its sound to find its length and shape…"
        readForTrim(uri, info)
    }

    private suspend fun readForTrim(uri: Uri, videoInfo: VideoDecoder.Info?): Notice {
        val name = displayName(uri) ?: "file"
        val overview = withContext(Dispatchers.Default) {
            AudioDecoder.scan(context, uri, WAVEFORM_BINS, progressTo())
        }
        // Preview is a convenience: a file MediaPlayer can't play may still decode, so trimming goes on.
        val player = try {
            TrimPreview.open(context, uri)
        } catch (e: CodecException) {
            Log.w(TAG, "Trim preview unavailable", e)
            null
        }
        val art = withContext(Dispatchers.IO) { Covers.embedded(context, uri) }
        resetAll()
        cover = art
        video = videoInfo
        trimInput = TrimInput(uri, name, overview.durationMs, overview.peaks)
        trimRange = TrimRange.initial(overview.durationMs, use.startMs)
        preview.attach(player)
        trimming = true
        sourceName = name
        title = CompositionTags.cleanTitle(name.substringBeforeLast('.'))
        if (player == null) notify("This file can't be previewed here, but it can still be trimmed and used.")
        // The trim step's note explains the length limit: the banner only confirms the file.
        return Notice("Loaded $name (${secs(overview.durationMs)}).")
    }

    /** Moves the trim handles; the range always stays valid (see [TrimRange.adjust]). */
    fun setTrim(startMs: Double, endMs: Double) {
        val input = trimInput ?: return
        trimRange = TrimRange.adjust(trimRange, startMs, endMs, input.durationMs, use.maxMs)
        preview.keepInRange()
    }

    fun nudgeStart(deltaMs: Double) = setTrim(trimRange.startMs + deltaMs, trimRange.endMs)

    fun nudgeEnd(deltaMs: Double) = setTrim(trimRange.startMs, trimRange.endMs + deltaMs)

    fun togglePreview() = preview.toggle()

    /** Stop the trim preview and go back to the start of the selection. */
    fun stopPreview() = preview.stop()

    /** Tap on the waveform: move the preview there (inside the selection). */
    fun previewSeekTo(ms: Double) = preview.seekTo(ms)

    /** Step 1 → 2: decodes only the selected part and makes it the ringtone's audio. */
    fun confirmTrim() {
        val input = trimInput ?: return
        val range = trimRange
        work("prepare audio", "Preparing audio", "Decoding the part you picked…", cancellable = true) {
            preview.pause()
            val decoded = withContext(Dispatchers.Default) {
                AudioDecoder.decode(context, input.uri, range.startMs, range.endMs, progressTo(0.7f))
            }
            status = "Analysing the beat and frequencies…"
            val (clip, analysis) = withContext(Dispatchers.Default) {
                val c = decoded.resampled(OpusFormat.SAMPLE_RATE)
                c to AudioAnalysis.of(c)
            }
            resetPlayback()
            source = Source.Decoded(clip, analysis)
            imported = false
            attachPlayer(ClipPlayer(clip))
            trimming = false
            if (video != null) {
                framing = true
                loadStill(range.startMs + minOf(1000.0, range.lengthMs / 2))
                Notice("Using ${fmt(range.startMs)}–${fmt(range.endMs)} (${secs(clip.durationMs)}). Now frame the picture.")
            } else {
                generate()
                Notice("Using ${fmt(range.startMs)}–${fmt(range.endMs)} (${secs(clip.durationMs)}). Now pick an effect.")
            }
        }
    }

    /** Back to step 1 with the same file and range; no re-read. */
    fun editTrim() {
        if (trimInput == null || busy) return
        pause()
        glyph.clearGlyphs()
        framing = false
        trimming = true
    }

    // ---- Frame step (video) ----

    /** Shows the still at [ms] (in the file, kept inside the trimmed part). A newer request wins. */
    fun loadStill(ms: Double) {
        val info = video ?: return
        val uri = trimInput?.uri ?: return
        val at = ms.coerceIn(trimRange.startMs, trimRange.endMs)
        stillMs = at
        stillJob?.cancel()
        stillJob = scope.launch {
            delay(STILL_DEBOUNCE_MS)
            val (bmp, luma) = withContext(Dispatchers.IO) {
                val b = VideoDecoder.still(context, uri, info, at)
                b to b?.let { VideoDecoder.Luma.of(it) }
            }
            still = bmp
            stillLuma = luma
            if (bmp != null) crop = crop.fitted(bmp.width, bmp.height)
            else notify("This phone couldn't show a still of the video here. Framing still works.", Notice.Kind.ERROR)
            showStill()
        }
    }

    /** Drag ([dx], [dy] in still pixels) and pinch ([zoom] > 1 = closer) the circle. */
    fun moveCrop(dx: Double, dy: Double, zoom: Double) {
        val s = still ?: return
        crop = crop.moved(dx, dy, zoom, s.width, s.height)
        showStill()
    }

    /** Back to the biggest centred circle. */
    fun resetCrop() {
        val s = still
        crop = if (s != null) VideoCrop().fitted(s.width, s.height) else VideoCrop()
        showStill()
    }

    fun setVideoParam(key: String, value: Float) {
        videoValues = videoValues.with(key, value)
        afterVideoValues()
    }

    fun resetVideoParams() {
        videoValues = videoValues.cleared()
        afterVideoValues()
    }

    private fun afterVideoValues() {
        showStill()
        if (videoFrames != null) generate(debounceMs = 120)
    }

    private fun showStill() {
        val luma = stillLuma ?: return
        val row = VideoLights.still(luma.cells(crop, surface.size), surface, videoValues)
        stillFrame = GlyphTrack.preview(surface, row)
        if (framing && mirror) glyph.showRaw(row)
    }

    /** Frame → Lights: reads the trimmed part's picture under the crop and makes it the lights. */
    fun confirmFrame() {
        val info = video ?: return
        val uri = trimInput?.uri ?: return
        val range = trimRange
        val c = crop
        work("read the video", "Preparing video", "Reading the picture, frame by frame…", cancellable = true) {
            val frames = withContext(Dispatchers.Default) {
                VideoDecoder.extract(context, uri, info, range.startMs, range.endMs, c, surface.size, progressTo(0.9f))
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
        pause()
        glyph.clearGlyphs()
        framing = true
        showStill()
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
    fun importRingtone(uri: Uri) = work("open the Glyph sound", "Opening Glyph sound", "Reading its light data…", cancellable = true) {
        val name = displayName(uri) ?: "file"
        val (info, lights) = withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openInputStream(uri) ?: throw RingtoneFormatException("Could not open the file")
            val info = stream.use { OggOpusReader.read(it) }
            info to RingtoneImport.classify(info.comments, surface.channelCount)
        }
        val matrix = when (lights) {
            is ImportedLights.Matrix -> lights
            is ImportedLights.OtherPhone -> throw RingtoneFormatException(
                "this is a ${lights.phone} Glyph sound (${lights.columns} light zones), not a Phone (3) one",
            )
            ImportedLights.None -> throw RingtoneFormatException(
                "this file has no Glyph light data. Use \"Create from a song\" to make one from it",
            )
        }
        status = "Decoding its audio…"
        val clip = withContext(Dispatchers.Default) {
            AudioDecoder.decode(context, uri, 0.0, info.audio.durationMs + 1000, progressTo())
        }
        resetAll()
        source = Source.Opened(info.audio)
        imported = true
        sourceName = name
        title = CompositionTags.cleanTitle(matrix.title.ifBlank { name.substringBeforeLast('.') })
        track = matrix.track
        attachPlayer(ClipPlayer(clip))
        durationMs = info.audio.durationMs
        showAt(0.0, force = true)
        Notice("Opened $name (${secs(durationMs)}).", Notice.Kind.SUCCESS)
    }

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

    /** Re-renders the light track for the current effect; a newer request cancels an older one. */
    private fun generate(debounceMs: Long = 0) {
        val analysis = (source as? Source.Decoded)?.analysis ?: return
        val e = effect
        val v = values
        val s = surface
        val frames = videoFrames
        val vv = videoValues
        generateJob?.cancel()
        generateJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            try {
                track = withContext(Dispatchers.Default) {
                    if (frames != null) VideoLights.track(frames.cells, frames.timesMs, analysis.frameCount, s, vv)
                    else TrackGenerator.generate(analysis, s, e, v.withCover(cover))
                }
                showAt(positionMs, force = true)
            } catch (c: CancellationException) {
                throw c
            } catch (ex: Exception) {
                if (frames != null) {
                    Log.e(TAG, "Video lights failed with ${vv.toMap()}", ex)
                    notify("The video lights failed. Try other settings.", Notice.Kind.ERROR)
                } else {
                    Log.e(TAG, "Effect ${e.id} failed with ${v.toMap()}", ex)
                    notify("The ${e.title} effect failed. Try other settings.", Notice.Kind.ERROR)
                }
            }
        }
    }

    /** The music under the playhead while playing (for the effect browser's previews); null when paused. */
    fun heardNow(): com.glyphiq.core.ringtone.AudioFeatures? {
        if (!playing) return null
        val analysis = (source as? Source.Decoded)?.analysis ?: return null
        return analysis[(positionMs * 60 / 1000).toInt()]
    }

    fun togglePlay() = if (playing) pause() else play()

    fun play() {
        val p = player ?: return
        try {
            p.play()
        } catch (e: CodecException) {
            Log.e(TAG, "Playback start failed", e)
            notify(e.message ?: "Playback failed.", Notice.Kind.ERROR)
            return
        }
        playing = true
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && playing) {
                if (p.finished) {
                    if (loop) {
                        val again = try {
                            p.seek(0.0)
                            p.play() // no-op if seek already restarted it
                            true
                        } catch (e: CodecException) {
                            Log.e(TAG, "Playback loop failed", e)
                            false
                        }
                        if (again && !p.finished) continue
                    }
                    pause()
                    seek(0.0)
                    break
                }
                showAt(p.positionMs)
                delay(4)
            }
        }
    }

    fun pause() {
        player?.pause()
        playing = false
        ticker?.cancel()
    }

    fun stop() {
        pause()
        seek(0.0)
    }

    /** Start again from the top when the clip ends (steps 2–3). */
    var loop by mutableStateOf(false)

    fun seek(ms: Double) {
        val target = ms.coerceIn(0.0, durationMs.coerceAtLeast(0.0))
        try {
            player?.seek(target)
        } catch (e: CodecException) {
            Log.e(TAG, "Playback seek failed", e)
            notify(e.message ?: "Playback failed.", Notice.Kind.ERROR)
            pause()
        }
        showAt(target, force = true)
    }

    fun setMirroring(on: Boolean) {
        mirror = on && glyph.canMirror
        when {
            !mirror -> glyph.clearGlyphs()
            framing -> showStill()
            else -> showAt(positionMs, force = true)
        }
    }

    /** Encodes (or re-tags an opened ringtone) and saves it through MediaStore. */
    fun save() = work("save the ${use.noun}", "Saving ${use.noun}", "Preparing the lights…") {
        generateJob?.join() // save what the sliders show, not a track that is still being rendered
        val t = track ?: throw IllegalStateException("Nothing to save yet")
        val src = source ?: throw IllegalStateException("No audio loaded")
        val name = CompositionTags.cleanTitle(title, "Glyph ${use.noun}")
        val bytes = withContext(Dispatchers.Default) {
            val audio = when (src) {
                is Source.Opened -> src.audio // keep the opened file's audio exactly; only the tags change
                is Source.Decoded -> {
                    withContext(Dispatchers.Main) { status = "Encoding the audio…" }
                    OpusEncoder.encode(src.clip, progressTo(0.9f))
                }
            }
            ByteArrayOutputStream().also { RingtoneWriter.write(it, audio, t, glyph.profile, name, Build.DEVICE) }.toByteArray()
        }
        status = "Writing the file…"
        // MediaStore may rename it ("name (1).ogg" when the name is taken): show the name it got.
        val folder = saveFolder
        val (uri, fileName) = withContext(Dispatchers.IO) { RingtoneStore.save(context, bytes, name, folder).let { it to displayName(it) } }
        savedUri = uri
        savedTrack = t
        savedTitle = title
        savedLabel = "${folder.label}/${fileName ?: "${RingtoneStore.fileName(name)}.ogg"}"
        Notice("Saved to $savedLabel", Notice.Kind.SUCCESS, Notice.Action.SET_AS)
    }

    /** What the user is making, from the Sounds tab's half: sets the first trim and the main Save button. */
    var use by mutableStateOf(RingtoneUse.RINGTONE)

    /** A "Set as" waiting for "Modify system settings": finished (or explained) when the app comes back. */
    private var pendingSetAs: RingtoneUse? = null

    fun setAs(use: RingtoneUse) {
        val uri = savedUri ?: return
        if (!RingtoneStore.canSetRingtone(context)) {
            if (RingtoneStore.requestWriteSettings(context)) {
                pendingSetAs = use
                // Over Android's page, in its own words (a toast shows two lines at most).
                context.settingsHint("Turn on Allow modifying system settings")
            } else {
                notify("This phone has no \"Modify system settings\" screen. Choose it in Settings › Sound instead.", Notice.Kind.ERROR)
            }
            return
        }
        try {
            RingtoneStore.setAs(context, uri, use)
            notify(use.done, Notice.Kind.SUCCESS)
        } catch (e: Exception) {
            Log.e(TAG, "Setting the default ${use.name.lowercase()} sound failed", e)
            notify("Could not set it. Choose it in Settings › Sound instead.", Notice.Kind.ERROR)
        }
    }

    /** Back from Android's "Modify system settings" page: finish the "Set as", or say why it wasn't. */
    fun onResume() {
        val use = pendingSetAs ?: return
        pendingSetAs = null
        if (RingtoneStore.canSetRingtone(context)) {
            setAs(use)
        } else {
            notify("Not set: Glyphiq needs \"Modify system settings\" to change your sounds. Turn it on, then try again.", Notice.Kind.ERROR)
        }
    }

    /** Activity stopped: Nothing only lets foreground apps drive the Glyphs. */
    fun onStop() {
        pause()
        preview.pause()
        glyph.clearGlyphs()
    }

    fun close() {
        onStop()
        resetAll()
        scope.cancel()
    }

    private fun showAt(ms: Double, force: Boolean = false) {
        positionMs = ms
        val t = track ?: return
        val index = t.indexAt(ms)
        if (index == shownIndex && !force) return
        shownIndex = index
        frame = t.previewFrame(surface, index)
        if (mirror) glyph.showRaw(if (index >= 0) t.frames[index] else IntArray(t.channelCount))
    }

    private fun attachPlayer(p: ClipPlayer) {
        player?.release()
        player = p
        durationMs = p.durationMs
        positionMs = 0.0
    }

    /** Drops the composed audio and lights (step 2 and 3 state). */
    private fun resetPlayback() {
        pause()
        generateJob?.cancel()
        player?.release()
        player = null
        source = null
        savedUri = null
        savedTrack = null
        track = null
        videoFrames = null
        shownIndex = Int.MIN_VALUE
        positionMs = 0.0
        frame = GlyphFrame.blank(glyph.profile.surface)
        glyph.clearGlyphs()
    }

    /** Drops everything, including the trim step's file. */
    private fun resetAll() {
        resetPlayback()
        preview.release()
        trimInput = null
        trimming = false
        stillJob?.cancel()
        video = null
        framing = false
        still = null
        stillLuma = null
        crop = VideoCrop()
        videoValues = VideoLights.defaults()
        stillFrame = GlyphFrame.blank(glyph.profile.surface)
    }

    /** The file's name as its provider shows it, or null. */
    private fun displayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read the display name", e)
        null
    }

    /**
     * Runs [block] with a progress indicator; its result is shown as a notice. One job at a time.
     * Failures become an error notice and a log entry; cancellation is passed on.
     */
    private fun work(operation: String, title: String, start: String, cancellable: Boolean = false, block: suspend () -> Notice) {
        if (busy) return
        busyTitle = title
        status = start
        progress = 0f
        canCancel = cancellable
        workJob = scope.launch {
            val began = System.currentTimeMillis()
            try {
                val n = block()
                notify(n.text, n.kind, n.action)
                Log.i(TAG, "$operation done in ${System.currentTimeMillis() - began} ms")
            } catch (c: CancellationException) {
                if (cancelRequested) {
                    Log.i(TAG, "$operation cancelled")
                    notify("Cancelled.")
                }
                throw c
            } catch (e: AudioDecoder.TooLong) {
                Log.w(TAG, "$operation: input longer than ${e.seconds} s")
                notify("That file is longer than ${e.seconds / 60} minutes. Shorten it first.", Notice.Kind.ERROR)
            } catch (e: LightsTooLargeException) {
                Log.w(TAG, "$operation: lights over the phone's limit (${e.authorChars} of ${e.budget})")
                notify(tooDetailed(), Notice.Kind.ERROR)
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "$operation ran out of memory", e)
                notify("Could not $operation: not enough memory. Try a shorter part.", Notice.Kind.ERROR)
            } catch (e: Exception) {
                Log.e(TAG, "$operation failed", e)
                notify("Could not $operation: ${userMessage(e)}", Notice.Kind.ERROR)
            } finally {
                progress = null
                canCancel = false
                cancelRequested = false
                workJob = null
            }
        }
    }

    /** Stops the running load (reading, decoding, opening). Nothing changes: the previous state stays. */
    fun cancelWork() {
        if (!canCancel) return
        cancelRequested = true
        workJob?.cancel()
    }

    /**
     * Progress callback for the blocking codec loops (on a background thread): shows [scale] ×
     * progress, posted to the main thread in whole percent, and throws when the job is cancelled,
     * which stops the loop (the codec and extractor are released on the way out).
     */
    private suspend fun progressTo(scale: Float = 1f): (Float) -> Unit {
        val job = currentCoroutineContext()
        var shown = -1
        return { p ->
            job.ensureActive()
            val percent = (p * scale * 100).toInt()
            if (percent != shown) {
                shown = percent
                // Queued before the job's end on the main thread, and ignored once it's over.
                scope.launch { if (progress != null) progress = percent / 100f }
            }
        }
    }

    /** Messages we wrote ourselves are safe to show; others (may contain paths) get a generic text. */
    /**
     * Why a save was refused when the lights can't fit what the phone reads ([LightsTooLargeException]):
     * plain advice for what was made (opened file, video or song), then the reason for the curious.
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

    private fun userMessage(e: Exception): String = when (e) {
        is RingtoneFormatException, is CodecException -> e.message ?: "invalid file"
        is SecurityException -> "permission to read the file was denied"
        is java.io.IOException -> "the file could not be read or written"
        else -> "unexpected error (${e.javaClass.simpleName})"
    }

    companion object {
        private const val TAG = "RingtoneComposer"
        private const val WAVEFORM_BINS = 240
        private const val STILL_DEBOUNCE_MS = 150L

        /** m:ss.s */
        fun fmt(ms: Double): String {
            val s = (ms / 1000).coerceAtLeast(0.0)
            return "%d:%04.1f".format((s / 60).toInt(), s % 60)
        }

        /** "12.3 s", or m:ss.s from a minute up. */
        fun secs(ms: Double): String = if (ms >= 60_000) fmt(ms) else "%.1f s".format(ms / 1000)
    }
}
