package com.glyphiq.core.scenes

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.ToyOption
import com.glyphiq.core.ringtone.DT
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

    override fun wants(event: GlyphEvent) = event is GlyphEvent.Press || event is GlyphEvent.LongPress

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

    private val speed: Double get() = min(MAX_SPEED, START_SPEED + ACCEL * runSeconds) * PACES[option("pace")]

    private fun jump() {
        if (y <= 0.0) {
            vy = JUMP_V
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
            vy -= GRAVITY * DT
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
        if (SPAWN_X - lastX >= nextGap) {
            val w = if (random() < 0.25) 2 else 1
            val h = if (random() < 0.3 && runSeconds > 8) 3 else 2
            posts += Post(SPAWN_X, w, h)
            // Spaced so a jump over one post lands before the next (air time × speed, plus room).
            nextGap = 10 + random() * 7 + speed * 0.75
        }
        score = (distance / 4).toInt()
        // The demo jumps by itself, just in time.
        if (mode == Mode.DEMO) {
            val ahead = posts.firstOrNull { it.x + it.w > RUNNER_X }
            if (ahead != null && y == 0.0 && ahead.x - (RUNNER_X + RUNNER_W) < speed * 0.17 + 0.5) jump()
        }
        // Collision: the runner's box against each post.
        val feet = y
        for (p in posts) {
            val overlapX = p.x < RUNNER_X + RUNNER_W - 0.3 && p.x + p.w > RUNNER_X + 0.3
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
            // A post waiting ahead, and an arrow bobbing up over the runner: "nod to jump".
            canvas.rect(16, ground - 2, 1, 2, brightness = 190)
            val bob = if ((timeMs / 500) % 2 == 0L) 0 else -1
            canvas.sprite(ARROW, RUNNER_X - 1, ground - RUNNER_H - ARROW.size - 2 + bob, brightness = 150)
        }
        if (!blink) {
            val top = ground - RUNNER_H - y.roundToInt()
            val legs = if (y > 0.0) LEGS_AIR else if ((distance / 2).toInt() % 2 == 0) LEGS_A else LEGS_B
            canvas.sprite(BODY + legs, RUNNER_X, top, brightness = 255)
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
        private const val RUNNER_X = 5
        private const val RUNNER_W = 3
        private const val RUNNER_H = 4
        private const val SPAWN_X = 24.0
        private const val START_SPEED = 9.0 // LEDs per second
        private const val MAX_SPEED = 20.0
        private const val ACCEL = 0.25 // LEDs per second, per second
        // About 6 LEDs high and 0.95 s in the air: room to react, and a nod's small delay doesn't hurt.
        private const val JUMP_V = 25.0
        private const val GRAVITY = 52.0
        private const val JUMP_BUFFER_S = 0.2
        private const val OVER_S = 3.0
        private const val RESTART_GUARD_S = 0.6

        // An original figure: round head, body, two legs that alternate while running.
        private val BODY = listOf(".#.", "###", ".#.")
        private val LEGS_A = listOf("#.#")
        private val LEGS_B = listOf(".#.")
        private val LEGS_AIR = listOf("#.#")
        private val ARROW = listOf("..#..", ".###.", "#.#.#", "..#..", "..#..")
    }
}
