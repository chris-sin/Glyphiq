package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Particles
import com.glyphiq.core.render.PathShape
import com.glyphiq.core.render.Spring
import com.glyphiq.core.render.hash01
import com.glyphiq.core.ringtone.EffectCategory.PLAYFUL
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import com.glyphiq.core.ringtone.EffectParam.Companion.count
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.ParamGroup.LOOK
import com.glyphiq.core.ringtone.ParamGroup.MUSIC
import com.glyphiq.core.ringtone.Festive.t
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hold and snap: a look (an offset up to [reach]) held until a hit after at least [minHold]
 * frames (or [maxHold] without one), then reached quickly, harder hits faster. What makes the
 * characters feel alive: still, then a dart. Seeded by the hit count, so deterministic.
 */
internal class Poser(private val reach: Double, private val minHold: Int, private val maxHold: Int = 240, private val seed: Int = 1) {
    var x = 0.0; private set
    var y = 0.0; private set
    private var tx = 0.0
    private var ty = 0.0
    private var held = 0

    fun step(m: MusicPulse) {
        held++
        if ((m.hit && held > minHold) || held > maxHold) {
            held = 0
            val k = m.beats * 7 + m.frame / maxHold
            // Back to the middle now and then, else somewhere round it.
            val home = hash01(k, seed) < 0.3
            tx = if (home) 0.0 else (hash01(k, seed + 1) * 2 - 1) * reach
            ty = if (home) 0.0 else (hash01(k, seed + 2) * 2 - 1) * reach * 0.6
        }
        val snap = 0.3 + 0.3 * m.pulse
        x += (tx - x) * snap
        y += (ty - y) * snap
    }
}

/** Blinks on beats, at most every [every] beats of the beat clock: how closed the eyes are, 0..1. */
internal class Blinker(private val every: Int = 8) {
    private var at = -1000
    private var lastClock = -1

    fun step(m: MusicPulse, on: Boolean): Double {
        if (on && m.clock != lastClock && m.clock % every == every - 1) at = m.frame
        lastClock = m.clock
        val t = m.frame - at
        return when {
            t < 5 -> t / 5.0 // closes in ~80 ms
            t < 15 -> 1 - (t - 5) / 10.0 // opens in ~170 ms
            else -> 0.0
        }
    }
}

/** Eyes of the playful characters: a dot, a heart or a star, closing to a line by [closed]. */
internal enum class EyeShape(val label: String) { DOT("Dot"), HEART("Heart"), STAR("Star") }

/** What the pixel pet does now: the picked move, or each in turn, four beats long. */
internal fun petMove(v: EffectValues, m: MusicPulse): Int = v.int("moves").let { if (it == 0) 1 + (m.clock / 4 + 1) % 4 else it }

/** The emoji face's eyes: the picked ones, or dots that turn to stars while it is [starry]. */
internal fun faceEyes(v: EffectValues, starry: Boolean): EyeShape = when (v.int("eyes")) {
    1 -> EyeShape.DOT; 2 -> EyeShape.HEART; 3 -> EyeShape.STAR
    else -> if (starry) EyeShape.STAR else EyeShape.DOT
}

/** Where the emoji face looks, up to [far] LEDs off: a paranoid one ([mood] 2) keeps glancing round. */
internal fun facePoser(far: Double, mood: Int) = Poser(far, if (mood == 2) 8 else 45, if (mood == 2) 50 else 240, seed = 5)

internal fun Field.eye(cx: Double, cy: Double, r: Double, shape: EyeShape, closed: Double, v: Double) {
    if (closed > 0.6) {
        line(cx - r, cy, cx + r, cy, v, 0.9)
        return
    }
    val squash = 1 - closed
    area(cx, cy, r + 1.5) { x, y ->
        val dx = (x - cx) / r
        val dy = (y - cy) / (r * squash.coerceAtLeast(0.2))
        v * when (shape) {
            EyeShape.DOT -> soft(1.0, hypot(dx, dy), 0.6)
            EyeShape.HEART -> (PathShape.heart(dx, dy) * 4 + 0.5).coerceIn(0.0, 1.0)
            EyeShape.STAR -> {
                val a = atan2(dy, dx) + PI / 2
                val edge = 0.55 + 0.45 * cos(5 * a).pow(2)
                soft(edge, hypot(dx, dy), 0.5)
            }
        }
    }
}

/**
 * The Playful section: characters and toys that dance to the music, Glyphiq's own designs. The
 * characters share [Poser] (hold-and-snap glances), [Blinker] and [eye]; everything bounces through
 * springs ([Spring]) and the [Particles] pool.
 */
object PlayfulEffects {
    /** A little creature dancing a different move each bar, jumping on hits and dozing off in silence. */
    val pixelPet = fieldEffect(
        "pixel-pet", "Pixel pet", "A little creature that dances a new move every bar, jumps on hits and dozes off when it goes quiet",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(),
        choice("creature", "Creature", listOf("Blob", "Ghost", "Sprout"), 0),
        choice("moves", "Moves", listOf("Mix", "Bounce", "Sway", "Hop", "Wiggle"), 0),
        p("size", "Size", 0.6f, 1f, 0.85f, unit = "%"),
        toggle("blink", "Blink", true, LOOK),
        small = PlayfulSmall::pet,
    ) { g, v ->
        val creature = v.int("creature")
        val squash = Spring(1.0, 0.18, 0.7)
        val hop = Spring(0.0, 0.1, 0.8)
        val gaze = Poser(1.0, 40, seed = 3)
        val blink = Blinker(6)
        var quiet = 0
        val size = g.s(7.0) * v["size"];
        { m ->
            val move = petMove(v, m)
            if (m.hit) {
                squash.kick(-0.1)
                if (move == 3) hop.kick(-1.6)
            }
            squash.step(); hop.step()
            gaze.step(m)
            quiet = if (m.energy < 0.04f) quiet + 1 else 0
            val asleep = quiet > 2 * FPS
            val beat = m.t
            val groove = max(m.pulse, m.energy * 0.5f).toDouble() // dances harder when the beat is in
            val bx = g.c + when (move) { 2 -> sin(beat * PI) * g.s(3.0) * groove; else -> 0.0 }
            val by = g.c + g.s(2.0) + hop.value + when (move) { 1 -> -abs(sin(beat * PI)) * g.s(2.5) * groove; else -> 0.0 }
            val sy = (squash.value * (if (move == 4) 1 + 0.1 * sin(beat * PI) else 1.0)).coerceIn(0.8, 1.2)
            val rx = size / sy
            val ry = size * sy
            val bright = 0.06 + 0.2 * m.pulse
            area(bx, by, max(rx, ry) + g.s(3.0)) { x, y ->
                val dx = (x - bx) / rx
                val dy = (y - by) / ry
                val inside = when (creature) {
                    1 -> if (dy < 0) 1 - hypot(dx, dy) else 1 - abs(dx) - max(0.0, dy - 0.75 - 0.15 * sin(dx * 9 + m.frame * 0.2)) * 4
                    2 -> max(1 - hypot(dx, dy), soft(0.25, hypot(dx - 0.25, dy + 1.35), 0.5) - 1) // a leaf on top
                    else -> 1 - hypot(dx, dy * 1.1)
                }
                when {
                    inside < 0 -> 0.0
                    inside < 0.18 -> 0.45 + 0.55 * m.pulse // the outline
                    else -> bright
                }
            }
            if (creature == 2) line(bx, by - ry, bx + g.s(0.6), by - ry - g.s(1.6), 0.7)
            val closed = if (asleep) 1.0 else blink.step(m, v.flag("blink"))
            for (side in listOf(-1, 1)) eye(bx + side * rx * 0.38 + gaze.x, by - ry * 0.15 + gaze.y, g.s(1.4), EyeShape.DOT, closed, 1.0)
            if (asleep) for (k in 0 until 3) {
                val t = ((m.frame / 50.0) + k / 3.0) % 1.0
                dot(bx + rx * 0.8 + t * g.s(3.0), by - ry - t * g.s(4.0), 0.5, 0.6 * (1 - t))
            }
        }
    }

    /** A round face whose mood follows the music: glances, bops on beats, winks, star eyes on a drop. */
    val emojiFace = fieldEffect(
        "emoji-face", "Emoji face", "A face that feels the music: it bops on beats, glances around, winks, sings with the bass and gets star eyes on a drop",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(),
        choice("mood", "Mood", listOf("Chill", "Hyped", "Paranoid"), 1),
        choice("eyes", "Eyes", listOf("Auto", "Dot", "Heart", "Star"), 0),
        toggle("wink", "Wink on beats", true, MUSIC),
        pct("sing", "Sings with the bass", 0.6f, MUSIC),
        small = PlayfulSmall::face,
    ) { g, v ->
        val mood = v.int("mood")
        val bop = Spring(0.0, 0.15, 0.75)
        val gaze = facePoser(g.s(1.3), mood)
        val blink = Blinker(8)
        var starry = 0;
        { m ->
            if (m.hit) bop.kick(if (mood == 1) -0.9 else -0.4)
            bop.step()
            gaze.step(m)
            if (m.pulse > 0.9f && m.energy > 0.7f) starry = FPS
            if (starry > 0) starry--
            val cy = g.c + bop.value
            val tremble = if (mood == 2) (hash01(m.frame, 9) - 0.5) * m.treble else 0.0
            ring(g.c + tremble, cy, g.r - 0.6, 0.45 + 0.55 * m.pulse, 1.2)
            val shape = faceEyes(v, starry > 0)
            val closed = blink.step(m, true)
            val wink = v.flag("wink") && m.clock % 4 == 3 && m.phase < 0.3f
            for (side in listOf(-1, 1)) {
                val c = if (wink && side == 1) 1.0 else closed
                eye(g.c + side * g.s(4.2) + gaze.x + tremble, cy - g.s(3.0) + gaze.y, g.s(if (shape == EyeShape.DOT) 1.3 else 2.2), shape, c, 1.0)
            }
            // The mouth: a smile that opens into song with the bass.
            val open = v["sing"] * m.bass
            val my = cy + g.s(4.0)
            if (open > 0.3) {
                area(g.c, my, g.s(4.0)) { x, y -> 0.8 * soft(1.0, hypot((x - g.c) / g.s(3.0), (y - my) / (g.s(1.0) + g.s(2.0) * open)), 0.4) }
            } else {
                for (k in 0..12) {
                    val a = PI * (0.15 + 0.7 * k / 12)
                    dot(g.c + cos(a) * g.s(4.5), my - g.s(2.5) + sin(a) * g.s(3.0), 0.45, 0.7 + 0.3 * m.pulse, 0.6)
                }
            }
        }
    }

    /** A jelly blob that squashes on the bass, sloshes, and throws droplets that fall back in. */
    val slime = fieldEffect(
        "slime", "Slime", "A wobbly jelly blob: it squashes on the bass, sloshes about and splashes droplets on hits that fall back in",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.2f),
        pct("wobble", "Wobbliness", 0.6f),
        p("size", "Size", 0.6f, 1f, 0.85f, unit = "%"),
        toggle("eyes", "Eyes", true, LOOK),
        pct("splash", "Droplets", 0.6f, MUSIC),
        small = PlayfulSmall::slime,
    ) { g, v ->
        val modes = List(3) { Spring(0.0, 0.06 + 0.03 * it, 0.9) }
        val squash = Spring(1.0, 0.12, 0.8)
        val drops = Particles(24)
        val blink = Blinker(8)
        val wobble = v["wobble"].toDouble();
        { m ->
            if (m.hit) {
                squash.kick(-0.06 - 0.05 * m.bass)
                modes.forEachIndexed { i, s -> s.kick(0.08 * wobble * (if ((m.beats + i) % 2 == 0) 1 else -1)) }
                val n = (6 * v["splash"]).toInt()
                for (k in 0 until n) {
                    val a = -PI / 2 + (hash01(m.beats, k) - 0.5) * 1.6
                    val sp = g.s(0.35) + g.s(0.25) * hash01(k, m.beats)
                    drops.spawn(g.c + cos(a) * g.s(4.0), g.c - g.s(1.0), cos(a) * sp, sin(a) * sp, 0.6, 0)
                }
            }
            modes.forEach { it.step() }
            squash.step()
            drops.step(0.012, g.s(0.03), 0.99)
            val sy = squash.value
            val r0 = g.s(8.0) * v["size"]
            val by = g.last - g.s(3.0) // resting on the floor: the centre of its base
            val cx = g.c + sin(m.frame * 0.02) * g.s(0.8) * m.energy
            area(cx, by - r0, r0 * 1.6) { x, y ->
                val dx = (x - cx) * sy // flatter is wider
                val dy = (y - by) / (r0 * sy) // 0 at the floor, -1 at the top
                if (dy > 0.05) return@area 0.0
                val a = atan2(dy, dx / r0)
                var r = 1.0
                modes.forEachIndexed { i, s -> r += s.value * cos((i + 2) * a + m.frame * 0.05) }
                val d = hypot(dx / r0, dy + 0.0) / r
                val dome = soft(1.0, d * 1.0 + 0.0, 0.12)
                val shine = PathShape.sphere(dx, (dy + 0.5) * r0, r0, -0.5, -0.6)
                dome * (0.15 + 0.3 * shine + 0.55 * m.pulse)
            }
            drops.forEach { i ->
                if (drops.vy[i] > 0 && drops.y[i] > by - r0 * sy * 0.8) drops.kill(i) else dot(drops.x[i], drops.y[i], 0.5, 0.9)
            }
            if (v.flag("eyes")) {
                val closed = blink.step(m, true)
                for (side in listOf(-1, 1)) {
                    val ex = cx + side * r0 * 0.32; val ey = by - r0 * sy * 0.55
                    // Dark eyes on the bright jelly (drawn over it, not added), with a glint.
                    val open = (1 - closed * 0.8).coerceAtLeast(0.2)
                    for (y in (ey - 1).toInt()..(ey + 1).toInt()) for (x in (ex - 1).toInt()..(ex + 1).toInt())
                        if (x in 0 until g.n && y in 0 until g.n && hypot(x - ex, (y - ey) / open) < 1.2) out[y * g.n + x] = 0.05f
                    if (closed < 0.5) put((ex - 0.5).toInt(), (ey - 0.6).toInt(), 0.9)
                }
            }
        }
    }

    /** Bubbles rising, bigger on the bass; hits pop them into rings; the treble fizzes. */
    val bubbles = fieldEffect(
        "bubbles", "Bubbles", "Bubbles float up, bigger on the bass; every hit pops a few into rings and the treble fizzes",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 240f), LookDefaults(contrast = 1.1f),
        p("amount", "Amount", 0.2f, 1f, 0.6f, unit = "%"),
        p("size", "Size", 0.5f, 1.5f, 1f),
        pct("pop", "Pop on hits", 0.7f, MUSIC),
        small = PlayfulSmall::bubbles,
    ) { g, v ->
        val bubbles = Particles(18)
        val pops = Particles(10)
        val fizz = Particles(20)
        var made = 0;
        { m ->
            if (m.frame == 0 || hash01(m.frame, 21) < v["amount"] * (0.04 + 0.05 * m.energy)) {
                val r = g.s(1.6 + 2.0 * m.bass) * v["size"]
                bubbles.spawn(g.c + (hash01(made, 2) - 0.5) * g.s(16.0), g.last + r - if (m.frame == 0) g.s(8.0) else 0.0, 0.0, -g.s(0.17 + 0.1 * hash01(made, 4)), r)
                made++
            }
            if (hash01(m.frame, 23) < 0.15 * m.treble) fizz.spawn(g.c + (hash01(m.frame, 24) - 0.5) * g.s(18.0), g.last.toDouble(), 0.0, -g.s(0.3), 0.4)
            if (m.hit) {
                // Pop the highest ones: Pop on hits is the share of them.
                var popped = 0
                val pop = if (v["pop"] > 0f) max(1, (bubbles.count() * v["pop"]).roundToInt()) else 0
                while (popped < pop) {
                    var top = -1
                    // Only ones that have risen into view: the low ones get their turn.
                    bubbles.forEach { i -> if (bubbles.y[i] < g.s(15.0) && (top < 0 || bubbles.y[i] < bubbles.y[top])) top = i }
                    if (top < 0) break
                    pops.spawn(bubbles.x[top], bubbles.y[top], size = bubbles.size[top])
                    bubbles.kill(top)
                    popped++
                }
            }
            // They rise in surges with the beat.
            val surge = 0.3 + 1.4 * m.pulse
            bubbles.forEach { i -> bubbles.y[i] += bubbles.vy[i] * (surge - 1) }
            bubbles.step(0.002, drag = 1.0)
            pops.step(0.06)
            fizz.step(0.03)
            bubbles.forEach { i ->
                bubbles.x[i] += sin(m.frame * 0.05 + i) * 0.04
                if (bubbles.y[i] < -bubbles.size[i] - 1) bubbles.kill(i)
                dot(bubbles.x[i], bubbles.y[i], bubbles.size[i], 0.06)
                ring(bubbles.x[i], bubbles.y[i], bubbles.size[i], 0.3 + 0.7 * m.pulse, 1.0)
                put((bubbles.x[i] - bubbles.size[i] * 0.4).toInt(), (bubbles.y[i] - bubbles.size[i] * 0.4).toInt(), 0.9)
            }
            pops.forEach { i -> ring(pops.x[i], pops.y[i], pops.size[i] + (1 - pops.life[i]) * g.s(3.0), pops.life[i], 0.8) }
            fizz.forEach { i -> put(fizz.x[i].toInt(), fizz.y[i].toInt(), 0.6 * fizz.life[i]) }
        }
    }

    /** A heart beating on the kick; hits crack it, and every few bars it breaks apart and mends. */
    val heartbreak = fieldEffect(
        "heartbreak", "Heartbreak", "A heart that beats with the kick, cracks a little on each hit, breaks apart on the drop and mends again",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 220f), LookDefaults(contrast = 1.2f),
        choice("style", "Style", listOf("Filled", "Outline"), 0),
        pct("beat", "Beat", 0.6f, MUSIC),
        count("breakEvery", "Breaks every", 8, 32, 16),
        small = PlayfulSmall::heart,
    ) { g, v ->
        val apart = Spring(0.0, 0.05, 0.85)
        var cracks = 0
        val outline = v.int("style") == 1;
        { m ->
            if (m.hit) {
                cracks = (cracks + 1) % v.int("breakEvery")
                if (cracks == 0) apart.kick(g.s(1.2))
            }
            apart.step()
            val scale = g.s(8.5) * (1 + 0.14 * v["beat"] * m.pulse)
            val crack = cracks.toDouble() / v.int("breakEvery")
            for (y in 0 until g.n) for (x in 0 until g.n) {
                val side = if (x < g.c) -1 else 1
                val hx = (x - g.c - side * max(0.0, apart.value)) / scale
                val hy = (y - g.c) / scale
                val h = PathShape.heart(hx, hy)
                var b = if (outline) (1 - abs(h) * 6).coerceAtLeast(0.0) else (h * 5).coerceIn(0.0, 1.0)
                // The crack: a zigzag down the middle, longer with each hit.
                val zig = g.c + sin(y * 1.7) * 0.9
                if (abs(x - zig) < 0.7 && (y - g.c + scale * 0.9) / (scale * 1.9) < crack) b *= 0.1
                put(x, y, b * (0.45 + 0.55 * max(m.pulse, m.energy * 0.5f)))
            }
        }
    }

    /** Each beat launches a shell; louder beats fly higher and burst bigger; the treble crackles. */
    val fireworks = fieldEffect(
        "fireworks", "Fireworks 1", "Every beat launches a firework: louder beats fly higher and burst bigger, and the treble makes the sparks crackle",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        choice("burst", "Burst", listOf("Peony", "Ring", "Willow"), 0),
        count("sparks", "Sparks", 8, 24, 18),
        pct("trail", "Trail", 0.5f, LOOK),
        small = PlayfulSmall::fireworks,
    ) { g, v ->
        val rockets = Particles(6)
        val sparks = Particles(80)
        val burst = v.int("burst")
        val trail = FloatArray(g.n * g.n);
        { m ->
            if (m.hit || m.frame == 0) {
                val x = g.c + (hash01(m.beats, 31) - 0.5) * g.s(12.0)
                rockets.spawn(x, g.last.toDouble(), (g.c - x) * 0.01, -g.s(0.42 + 0.22 * max(m.energy, 0.4f)), tag = m.beats)
            }
            rockets.step(0.0, g.s(0.012))
            rockets.forEach { i ->
                if (rockets.vy[i] >= -0.02) {
                    val n = v.int("sparks")
                    for (k in 0 until n) {
                        val a = TAU * k / n + hash01(rockets.tag[i], k) * 0.3
                        val sp = g.s(if (burst == 1) 0.62 else 0.28 + 0.42 * hash01(k, rockets.tag[i]))
                        sparks.spawn(rockets.x[i], rockets.y[i], cos(a) * sp, sin(a) * sp, tag = k)
                    }
                    rockets.kill(i)
                }
            }
            val willow = burst == 2
            sparks.step(if (willow) 0.012 else 0.022, g.s(if (willow) 0.012 else 0.006), if (willow) 0.95 else 0.93)
            val keep = 0.6f + 0.35f * v["trail"]
            for (i in trail.indices) out[i] = trail[i] * keep
            rockets.forEach { i -> dot(rockets.x[i], rockets.y[i], 0.8, 1.0) }
            sparks.forEach { i ->
                val crackle = if (hash01(i, m.frame) < 0.3 * m.treble) 0.4 else 1.0
                dot(sparks.x[i], sparks.y[i], 0.9, sparks.life[i].pow(0.6) * crackle * (0.5 + 0.5 * m.pulse))
            }
            out.copyInto(trail)
        }
    }

    val chrysanthemum = wholeEffect(
        "fireworks-2", "Fireworks 2", "One big burst on every beat, as wide as the matrix, with long tails and a second burst inside",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        count("rays", "Rays", 12, 24, 16),
        pct("trail", "Trail", 0.6f, LOOK),
        toggle("inner", "Second burst", true, LOOK),
        draw = WholeLeds.chrysanthemum,
    )

    val finale = wholeEffect(
        "fireworks-3", "Fireworks 3", "The finale: small bursts all over the sky, a few after every beat",
        PLAYFUL, SyncDefaults(Follow.BEAT, fadeMs = 260f), LookDefaults(contrast = 1.1f),
        count("bursts", "Bursts a beat", 1, 4, 3),
        pct("trail", "Trail", 0.7f, LOOK),
        draw = WholeLeds.finale,
    )

    val all: List<RingtoneEffect> = listOf(pixelPet, emojiFace, NoveltyEffects.coolFace, slime, bubbles, heartbreak, fireworks, chrysanthemum, finale)
}
