package com.oxkrish.glyphiq.toy

import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.SystemClock
import android.util.Log
import com.oxkrish.glyphiq.glyph.FrameDropLog
import com.oxkrish.glyphiq.glyph.MatrixConnection
import com.oxkrish.glyphiq.glyph.SceneRunner
import com.oxkrish.glyphiq.glyph.ThisPhone
import com.oxkrish.glyphiq.glyph.showToy
import com.glyphiq.core.device.DeviceProfile
import com.glyphiq.core.input.NodDetector
import com.glyphiq.core.input.TiltPad
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.BatteryScene
import com.glyphiq.core.scenes.FocusTimerScene
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.scenes.faces.FaceScene
import com.nothing.ketchum.GlyphMatrixManager
import com.nothing.ketchum.GlyphToy
import kotlin.math.abs

/**
 * A Glyph Toy that plays one glyph-core scene. The system binds it when the user selects the toy
 * with the Glyph Button and unbinds it when they move on.
 *
 * A new toy: a scene in glyph-core (in `Scenes.toyIds`), a subclass here, a [GlyphiqToys] entry, a
 * <service> in the manifest and its icon from `./gradlew exportToyIcons`.
 */
abstract class SceneToyService(private val sceneId: String) : Service() {

    private var connection: MatrixConnection? = null
    private var runner: SceneRunner? = null

    /** The toys' options, best scores and saved states. */
    protected val toyPrefs by lazy { ToyPrefs(this) }

    /** The toy's scene with the user's options. */
    protected open fun createScene(): GlyphScene =
        Scenes.create(sceneId).also {
            (it as? ToyScene)?.let { s ->
                toyPrefs.applyTo(sceneId, s)
                s.best = toyPrefs.best(sceneId)
            }
        }

    /** A game's best as last stored: a new best is saved the moment the game raises it. */
    private var savedBest = 0

    /** Options changed in the app reach the toy while it's open (listening from [start] to [onUnbind]). */
    private var listening = false
    private val optionsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (!listening || !toyPrefs.isOptionOf(sceneId, key)) return@OnSharedPreferenceChangeListener
        val r = runner ?: return@OnSharedPreferenceChangeListener
        (r.scene as? ToyScene)?.let { toyPrefs.applyTo(sceneId, it) }
        updateSensors(r.scene)
    }

    /**
     * True: a nod of the phone (a quick tip of its top edge toward or away from you, and back;
     * [NodDetector]) counts as a Glyph Button press. A gentle rotation read from the gravity
     * sensor, not a jolt, so the camera's stabiliser isn't knocked about.
     */
    protected open val nodPresses: Boolean = false

    /** True: the phone's tilt (sideways, and up/down via [TiltPad]) is sent as [GlyphEvent.Tilt] (steering games). */
    protected open val tiltInput: Boolean = false

    /** Whether tilt is wanted for [scene] as it is now (e.g. only one look uses it). */
    protected open fun wantsTilt(scene: GlyphScene): Boolean = tiltInput

    /** Outside data the scene shows (clock, battery, music): started with the scene, stopped with it. */
    protected open fun startFeeds(scene: GlyphScene, send: SendEvent): List<ToyFeed> = emptyList()

    /** The Glyph Button's long press; return true to handle it here instead of in the scene. */
    protected open fun onLongPress(): Boolean = false

    /** The toy is closing: keep whatever the scene should remember. */
    protected open fun onClosing(scene: GlyphScene) = Unit

    private var feeds: List<ToyFeed> = emptyList()
    private var tilting = false

    private var sensors: SensorManager? = null
    private val nods = NodDetector()
    private val tiltPad = TiltPad()
    private var lastTilt = Float.NaN
    private var lastTiltY = Float.NaN
    private var lastTiltAt = 0L

    /**
     * One gravity listener for both inputs. Gravity along the phone's x axis gives the sideways
     * tilt: seen from the back (where the matrix is), +x points left, so +x rising means the
     * viewer's right side went down: tilt to the right. Its y and z give the pitch the nod detector
     * and the up/down tilt ([TiltPad]) watch.
     */
    private val gravity = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val now = SystemClock.uptimeMillis()
            if (nodPresses && nods.update(now, e.values[1], e.values[2])) runner?.send { GlyphEvent.Press(it) }
            if (!tilting) return
            val tilt = tiltPad.update(now, e.values[0], e.values[1], e.values[2])
            if (now - lastTiltAt < TILT_INTERVAL_MS) return
            if (!lastTilt.isNaN() && abs(tilt.x - lastTilt) < TILT_STEP && abs(tilt.y - lastTiltY) < TILT_STEP) return
            lastTilt = tilt.x
            lastTiltY = tilt.y
            lastTiltAt = now
            runner?.send { GlyphEvent.Tilt(it, tilt.x, tilt.y) }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val events = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (msg.what != GlyphToy.MSG_GLYPH_TOY) return super.handleMessage(msg)
            val event = msg.data?.getString(GlyphToy.MSG_GLYPH_TOY_DATA)
            Log.d(TAG, "$sceneId event: $event")
            val r = runner ?: return
            when (event) {
                GlyphToy.EVENT_ACTION_DOWN -> r.send { GlyphEvent.Press(it) }
                GlyphToy.EVENT_ACTION_UP -> r.send { GlyphEvent.Release(it) }
                GlyphToy.EVENT_CHANGE -> if (!onLongPress()) {
                    tiltPad.reset() // a restart also takes the way the phone is held now as level
                    r.send { GlyphEvent.LongPress(it) }
                    // A long press may change the toy's look: keep it, and the sensors it needs.
                    (r.scene as? ToyScene)?.let { s -> s.lookKey?.let { toyPrefs.setOption(sceneId, it, s.option(it)) } }
                    updateSensors(r.scene)
                }
                GlyphToy.EVENT_AOD -> r.send { GlyphEvent.AodTick(it) }
            }
        }
    }
    private val messenger = Messenger(events)

    override fun onBind(intent: Intent?): IBinder {
        connection = MatrixConnection(
            applicationContext, owner = "toy $sceneId",
            onReady = { gm, profile -> start(gm, profile) },
            onError = { message -> Log.e(TAG, "$sceneId not shown: $message") },
        ).also { it.open() }
        return messenger.binder
    }

    /** Also called again when the Glyph service comes back after a disconnect. */
    private fun start(gm: GlyphMatrixManager, profile: DeviceProfile) {
        end()
        val scene = try {
            createScene()
        } catch (e: Exception) {
            Log.e(TAG, "$sceneId: could not create scene", e)
            return
        }
        val drops = FrameDropLog("toy $sceneId")
        val game = (scene as? ToyScene)?.takeIf { it.scored }
        savedBest = game?.best ?: 0
        // A simulated phone's size applies at once (an always-on toy may stay open for hours); a game
        // keeps the board it started on.
        val opened = ThisPhone.drawsFor(profile).surface
        runner = SceneRunner(scene, { if (game != null) opened else ThisPhone.drawsFor(profile).surface }) { frame ->
            if (game != null && game.best > savedBest) {
                savedBest = game.best
                toyPrefs.offerBest(sceneId, savedBest)
            }
            try {
                gm.showToy(profile, frame.toHardware(profile))
            } catch (e: Exception) {
                drops.dropped(e)
            }
        }.also { it.start() }
        updateSensors(scene)
        toyPrefs.prefs.registerOnSharedPreferenceChangeListener(optionsChanged)
        listening = true
        val r = runner
        feeds = startFeeds(scene) { event -> r?.send(event) }
        Log.i(TAG, "$sceneId started on ${profile.displayName}")
    }

    /** The gravity sensor runs only while a nod or tilt is wanted. */
    private fun updateSensors(scene: GlyphScene) {
        val want = nodPresses || wantsTilt(scene)
        tilting = wantsTilt(scene)
        if (want && sensors == null) {
            nods.reset()
            tiltPad.reset()
            lastTilt = Float.NaN
            lastTiltY = Float.NaN
            sensors = getSystemService(SensorManager::class.java)?.also { sm ->
                sm.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sm.registerListener(gravity, it, SensorManager.SENSOR_DELAY_GAME) }
            }
        } else if (!want && sensors != null) {
            sensors?.unregisterListener(gravity)
            sensors = null
        }
    }

    /** Stops what [start] started, keeping what the scene should remember. */
    private fun end() {
        if (listening) toyPrefs.prefs.unregisterOnSharedPreferenceChangeListener(optionsChanged)
        listening = false
        sensors?.unregisterListener(gravity)
        sensors = null
        feeds.forEach { it.stop() }
        feeds = emptyList()
        runner?.let { onClosing(it.scene) }
        runner?.stop()
        runner = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        end()
        connection?.close(turnOff = true)
        connection = null
        Log.i(TAG, "$sceneId stopped")
        return false
    }

    private companion object {
        const val TAG = "GlyphToy"
        const val TILT_INTERVAL_MS = 33L
        const val TILT_STEP = 0.01f
    }
}

/** Nod Dash, the endless runner: nod the phone (or hold the Glyph Button) to jump. */
class DashToyService : SceneToyService("dash") {
    override val nodPresses = true
}

/** Tilt Dodge: tilt the phone left or right to steer around falling blocks. */
class DodgeToyService : SceneToyService("dodge") {
    override val tiltInput = true
}

/** Tilt Snake: tilt the phone to turn the snake toward the fruit. */
class SnakeToyService : SceneToyService("snake") {
    override val tiltInput = true
}

/** Bug Zap: tilt the phone to aim the crosshair at the crawling bug. */
class ZapToyService : SceneToyService("zap") {
    override val tiltInput = true
}

/** Battery level in the chosen look; the Liquid look sloshes as the phone tilts. */
class BatteryToyService : SceneToyService("battery") {
    override fun wantsTilt(scene: GlyphScene) = (scene as? BatteryScene)?.option(BatteryScene.LOOK) == LIQUID
    override fun startFeeds(scene: GlyphScene, send: SendEvent) = listOf(batteryFeed(this, send))

    private companion object {
        /** The Liquid look's index in [BatteryScene.LOOK]'s choices. */
        const val LIQUID = 2
    }
}

/** A clock face (the Clock toy and the always-on faces): fed the clock, and the battery or alarm it shows. */
open class FaceToyService(sceneId: String) : SceneToyService(sceneId) {
    override fun createScene(): GlyphScene = super.createScene().also { prepareFace(this, it) }
    override fun startFeeds(scene: GlyphScene, send: SendEvent) = (scene as? FaceScene)?.let { faceFeeds(this, it, send) }.orEmpty()
}

/** The time in the chosen face. */
class ClockToyService : FaceToyService("clock")

// The always-on clock faces, one service each so Nothing lists each one.
class BoldFaceToyService : FaceToyService("face-bold")
class SlimFaceToyService : FaceToyService("face-slim")
class DialFaceToyService : FaceToyService("face-dial")
class FlipFaceToyService : FaceToyService("face-flip")
class SweepFaceToyService : FaceToyService("face-sweep")
class DateFaceToyService : FaceToyService("face-date")
class BatteryFaceToyService : FaceToyService("face-battery")
class CalendarFaceToyService : FaceToyService("face-calendar")
class AlarmFaceToyService : FaceToyService("face-alarm")
class GlanceFaceToyService : FaceToyService("face-glance")

/** Focus timer: nod to start or pause; it keeps time while closed. */
class FocusToyService : SceneToyService("focus") {
    override val nodPresses = true

    /** Restored here, after the runner's start (which resets the scene). */
    override fun startFeeds(scene: GlyphScene, send: SendEvent): List<ToyFeed> {
        toyPrefs.focusState?.let { (scene as? FocusTimerScene)?.restore(it) }
        return listOf(clockFeed(send))
    }

    override fun onClosing(scene: GlyphScene) {
        (scene as? FocusTimerScene)?.let { toyPrefs.focusState = it.save() }
    }
}

/** What's playing; long press plays or pauses it. */
class NowPlayingToyService : SceneToyService("now-playing") {
    private var media: MediaFeed? = null
    override fun startFeeds(scene: GlyphScene, send: SendEvent) = listOf(MediaFeed(this, send).also { media = it })
    override fun onLongPress(): Boolean {
        media?.togglePlay()
        return true
    }
}

/** Dice: nod to roll; long press switches between one and two dice. */
class DiceToyService : SceneToyService("dice") {
    override val nodPresses = true
}

/** Coin flip: nod to flip. */
class CoinToyService : SceneToyService("coin") {
    override val nodPresses = true
}
