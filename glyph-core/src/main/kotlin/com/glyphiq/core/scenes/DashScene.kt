package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.PixelFont
import com.glyphiq.core.ringtone.DT
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Nod Dash: an endless runner. A small figure runs along a scrolling ground and jumps over
 * posts; the pace rises the longer it survives. A crash shows the score.
 *
 * As a game ([autoplay] false, the Glyph Toy) it waits, standing still under a bobbing "jump"
 * arrow, until the first [GlyphEvent.Press] (the toy sends one per nod of the phone); after a
 * crash it waits again. With [autoplay] it is a show: the figure jumps by itself, forever
 * (Animations), and a press takes over.
 *
 * A small matrix has its own runner, posts and pace ([Track]): it sees less far ahead.
 *
 * Input: [GlyphEvent.Press] jumps (and starts a game), [GlyphEvent.LongPress] restarts.
 */
class DashScene(private val autoplay: Boolean = false) : GameScene() {
    override val id = if (autoplay) "dash-demo" else "dash"
    override val title = if (autoplay) "Nod Dash (demo)" else "Nod Dash"
    override val toyOptions = listOf(
        PACE,
        ToyOption.toggle("best", "Show best score", summary = "Your best run, dim above the runner while waiting"),
    )

    /** READY: waiting for the first nod (game). DEMO: playing itself (show). */
    private enum class Mode { READY, DEMO, PLAY, OVER }

    private class Post(var x: Double, val w: Int, val h: Int)

    /** The numbers that depend on the matrix: LEDs, LEDs per second (and per second²). */
    private class Track(
        val runnerX: Int, val runnerW: Int, val spawnX: Double,
        val startSpeed: Double, val maxSpeed: Double, val accel: Double,
        val jumpV: Double, val gravity: Double,
    )

    private var track = BIG
    private val small get() = track === SMALL

    private val idle get() = if (autoplay) Mode.DEMO else Mode.READY
    private var mode = idle
    private val posts = ArrayList<Post>()
    private var y = 0.0 // the runner's height above the ground, LEDs
    private var vy = 0.0
    private var runSeconds = 0.0
    private var distance = 0.0
    private var overAt = 0.0 // runSeconds when the crash happened
    private var nextGap = 0.0
    private var bufferedJump = 0.0 // a press just before landing still jumps

    // For tests.
    internal val points: Int get() = score
    internal val playing: Boolean get() = mode == Mode.PLAY
    internal val over: Boolean get() = mode == Mode.OVER

    /** True when a jump now would carry the runner over the next post with its middle right above it. */
    internal val timeToJump: Boolean
        get() {
            val ahead = posts.firstOrNull { it.x + it.w > track.runnerX } ?: return false
            val apart = ahead.x + ahead.w / 2.0 - (track.runnerX + track.runnerW / 2.0)
            return y == 0.0 && apart <= speed * track.jumpV / track.gravity
        }

    override fun wants(event: GlyphEvent) = event is GlyphEvent.Press || event is GlyphEvent.LongPress

    /** Before the first game since the toy was opened (a crash also comes back to READY, but then rounds > 0). */
    override val waitsForFirstNod get() = mode == Mode.READY && rounds == 0

    override fun reset() {
        mode = idle
        super.reset()
    }

    init {
        newRound()
    }

    override fun newRound() {
        posts.clear()
        y = 0.0
        vy = 0.0
        runSeconds = 0.0
        distance = 0.0
        score = 0
        bufferedJump = 0.0
        seed(0x9E3779B97F4A7C15uL.toLong() xor (rounds * 0x5851F42D4C957F2DL))
        nextGap = 10.0
    }

    private val speed: Double get() = min(track.maxSpeed, track.startSpeed + track.accel * runSeconds) * PACES[option("pace")]

    private fun jump() {
        if (y <= 0.0) {
            vy = track.jumpV
            bufferedJump = 0.0
        } else {
            bufferedJump = JUMP_BUFFER_S
        }
    }

    /** Starts a new game; [go] also jumps. */
    private fun restart(go: Boolean) {
        rounds++
        newRound()
        if (go) {
            mode = Mode.PLAY
            jump()
        }
    }

    override fun apply(event: GlyphEvent) {
        when (mode) {
            Mode.READY, Mode.DEMO -> restart(go = true)
            Mode.PLAY -> if (event is GlyphEvent.LongPress) restart(go = false) else jump()
            Mode.OVER -> if (runSeconds - overAt > RESTART_GUARD_S) restart(go = true)
        }
    }

    override fun step() {
        runSeconds += DT
        if (mode == Mode.OVER) {
            if (runSeconds - overAt > OVER_S) {
                mode = idle
                newRound()
            }
            return
        }
        if (mode == Mode.READY) return // nothing moves until the first nod
        // Physics.
        if (y > 0.0 || vy > 0.0) {
            vy -= track.gravity * DT
            y = max(0.0, y + vy * DT)
            if (y == 0.0) {
                vy = 0.0
                if (bufferedJump > 0.0) jump()
            }
        }
        bufferedJump = max(0.0, bufferedJump - DT)
        // World.
        val dx = speed * DT
        distance += dx
        posts.forEach { it.x -= dx }
        posts.removeAll { it.x + it.w < -1 }
        val lastX = posts.lastOrNull()?.x ?: -100.0
        if (small) spawnSmall(lastX) else if (track.spawnX - lastX >= nextGap) {
            val w = if (random() < 0.25) 2 else 1
            val h = if (random() < 0.3 && runSeconds > 8) 3 else 2
            posts += Post(track.spawnX, w, h)
            // Spaced so a jump over one post lands before the next (air time × speed, plus room).
            nextGap = 10 + random() * 7 + speed * 0.75
        }
        score = (distance / 4).toInt()
        // The demo jumps by itself, just in time.
        if (mode == Mode.DEMO) {
            val ahead = posts.firstOrNull { it.x + it.w > track.runnerX }
            val now = if (small) timeToJump else ahead != null && y == 0.0 && ahead.x - (track.runnerX + track.runnerW) < speed * 0.17 + 0.5
            if (now) jump()
        }
        // Collision: the runner's box against each post.
        val feet = y
        for (p in posts) {
            val grace = if (small) 1.0 else 0.3 // small: only its middle column counts, as its legs are drawn up in the air
            val overlapX = p.x < track.runnerX + track.runnerW - grace && p.x + p.w > track.runnerX + grace
            if (overlapX && feet < p.h - 0.15) {
                if (mode == Mode.PLAY) {
                    mode = Mode.OVER
                    overAt = runSeconds
                    endRound()
                }
                break
            }
        }
    }

    /** Small matrix: a post, or a wide low step, or later a tall post; the next comes once a jump over this one has landed. */
    private fun spawnSmall(lastX: Double) {
        if (distance < FIRST_POST || track.spawnX - lastX < nextGap) return
        val kind = random()
        posts += when {
            kind < 0.3 -> Post(track.spawnX, 2, 1)
            kind > 0.75 && runSeconds > 15 -> Post(track.spawnX, 1, 3)
            else -> Post(track.spawnX, 1, 2)
        }
        nextGap = 5 + random() * 6 + speed * 2 * track.jumpV / track.gravity
    }

    override fun paintCompact(canvas: MatrixCanvas, timeMs: Long): Boolean {
        track = SMALL
        advance(timeMs)
        val since = runSeconds - overAt
        if (mode == Mode.OVER && since > CRASH_S) {
            drawSmallResult(canvas, since - CRASH_S)
            return true
        }
        val ground = 10
        // An unbroken line whose brighter marks scroll past, so the speed shows.
        val scroll = floor(distance).toInt()
        for (x in 0 until canvas.size) canvas.light(x, ground, if ((x + scroll) % 4 == 0) SMALL_MARK else SMALL_MID)
        for (p in posts) canvas.rect(p.x.roundToInt(), ground - p.h, p.w, p.h)
        if (mode == Mode.READY) canvas.rect(9, ground - 2, 1, 2)
        if (mode != Mode.OVER || (since * 8).toInt() % 2 == 0) {
            val pose = if (y > 0.0) SMALL_JUMP else BODY + if ((distance / 2).toInt() % 2 == 0) LEGS_A else SMALL_STEP
            canvas.sprite(pose, track.runnerX, ground - RUNNER_H - y.roundToInt())
        }
        when (mode) {
            Mode.PLAY, Mode.OVER -> drawSmallProgress(canvas, score / 10)
            Mode.READY, Mode.DEMO -> if (on("best") && best > 0) {
                // Beside the runner's head: up to the right, or across the top when it has three digits.
                val text = best.toString()
                if (text.length > 2) canvas.textCentered(text, 1, SMALL_MID) else canvas.text(text, 12 - PixelFont.width(text), 2, SMALL_MID)
            }
        }
        return true
    }

    override fun paint(canvas: MatrixCanvas, timeMs: Long) {
        advance(timeMs)
        val n = canvas.surface.size
        val ground = floor(n * GROUND_FRACTION).toInt()
        // Ground: a dim line with brighter dots scrolling past, so the speed shows.
        val scroll = floor(distance).toInt()
        for (x in 0 until n) canvas.set(x, ground, if ((x + scroll) % 4 == 0) 110 else 40)

        val crashed = mode == Mode.OVER
        val blink = crashed && ((runSeconds - overAt) * 6).toInt() % 2 == 1
        for (p in posts) {
            val px = p.x.roundToInt()
            canvas.rect(px, ground - p.h, p.w, p.h, brightness = 190)
        }
        if (mode == Mode.READY) {
            // A post waiting ahead: nothing moves until the first nod.
            canvas.rect(16, ground - 2, 1, 2, brightness = 190)
        }
        if (!blink) {
            val top = ground - RUNNER_H - y.roundToInt()
            val legs = if (y > 0.0) LEGS_AIR else if ((distance / 2).toInt() % 2 == 0) LEGS_A else LEGS_B
            canvas.sprite(BODY + legs, track.runnerX, top, brightness = 255)
        }
        when {
            crashed && runSeconds - overAt > 0.5 -> drawResult(canvas, runSeconds - overAt, scoreY = 4, bestY = 9)
            mode == Mode.PLAY && score > 0 -> {
                // Progress dots along the top edge: one per 10 points, up to 9.
                for (i in 0 until min(9, score / 10)) canvas.light(8 + i, 3, 120)
            }
            !on("best") -> Unit
            mode == Mode.DEMO && best > 0 -> canvas.textCentered(best.toString(), y = 4, brightness = 70)
            mode == Mode.READY && best > 0 -> canvas.textCentered(best.toString(), y = 2, brightness = 70)
        }
    }

    companion object {
        private val PACES = doubleArrayOf(0.8, 1.0, 1.25)
        private const val GROUND_FRACTION = 0.72
        private const val RUNNER_H = 4

        // The jump: about 6 LEDs high and 0.95 s in the air: room to react, and a nod's small delay doesn't hurt.
        private val BIG = Track(runnerX = 5, runnerW = 3, spawnX = 24.0, startSpeed = 9.0, maxSpeed = 20.0, accel = 0.25, jumpV = 25.0, gravity = 52.0)

        // 13 LEDs: a post is in sight for a second before it arrives, at top speed over half a second; 4.6 LEDs high, 0.9 s.
        private val SMALL = Track(runnerX = 2, runnerW = 3, spawnX = 13.0, startSpeed = 7.5, maxSpeed = 13.0, accel = 0.1, jumpV = 20.4, gravity = 45.4)
        private const val FIRST_POST = 5.0 // LEDs run before the first post, so the starting jump lands first
        private const val CRASH_S = 0.6 // the crash blinks this long, then the score
        private const val JUMP_BUFFER_S = 0.2
        private const val OVER_S = 3.0
        private const val RESTART_GUARD_S = 0.6

        // An original figure: round head, body, two legs that alternate while running.
        private val BODY = listOf(".#.", "###", ".#.")
        private val LEGS_A = listOf("#.#")
        private val LEGS_B = listOf(".#.")
        private val SMALL_STEP = listOf(".##")
        private val SMALL_JUMP = listOf(".#.", "###", "#.#")
        private val LEGS_AIR = listOf("#.#")
    }
}
