package com.glyphiq.core

import com.glyphiq.core.events.ProgressDemo
import com.glyphiq.core.events.ProgressLooks
import com.glyphiq.core.events.VolumeLook
import com.glyphiq.core.events.VolumeLooks
import com.glyphiq.core.events.VolumeScene
import com.glyphiq.core.moments.BatteryLight
import com.glyphiq.core.moments.BatteryLooks
import com.glyphiq.core.moments.Centre
import com.glyphiq.core.moments.EffectLooks
import com.glyphiq.core.moments.Moment
import com.glyphiq.core.moments.MomentKind
import com.glyphiq.core.moments.MomentLook
import com.glyphiq.core.moments.MomentLooks
import com.glyphiq.core.moments.MomentScene
import com.glyphiq.core.render.TextRasterizers
import com.glyphiq.core.ringtone.BaseSettings
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.RingtoneEffect
import com.glyphiq.core.ringtone.RingtoneEffects
import com.glyphiq.core.ringtone.Tunable
import com.glyphiq.core.scene.GlyphEvent
import com.glyphiq.core.scene.GlyphScene
import com.glyphiq.core.scene.OneShotScene
import com.glyphiq.core.scene.ScenePlayer
import com.glyphiq.core.scene.ToyScene
import com.glyphiq.core.scenes.Scenes
import com.glyphiq.core.scenes.faces.FaceScene
import com.glyphiq.core.show.ShowPlayer
import com.glyphiq.core.show.ShowSpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * Every setting a settings card shows changes the light: for each kind of light, each effect and
 * each setting, the light played at the setting's other values (a slider's ends, every choice)
 * differs from the light at its default. A setting that only acts under another ([EffectParam.needs])
 * is tried with that one turned on, as the card shows it then.
 */
class SettingsAuditTest(phone: String) : OnEveryPhone(phone) {
    private val icon = IntArray(625) { i -> val x = i % 25; val y = i / 25; if (x in 5..19 && y in 5..19 && (x + y) % 3 != 0) 220 else 0 }
    private val notify = Moment(MomentKind.NOTIFICATION, "Alex", "Messages", icon)
    private val call = Moment(MomentKind.CALL, "Alex", "Kim", icon) // a calling app's call
    private val event = Moment(MomentKind.NOTIFICATION, "Torch", emblem = Centre.TORCH)

    @Before fun fonts() { TextRasterizers.platform = AwtTextRasterizer }
    @After fun noFonts() { TextRasterizers.platform = null }

    @Test fun musicEffectsSettingsAllAct() = audit(RingtoneEffects.on(surface)) { e, v ->
        sequence {
            val p = ShowPlayer(surface, ShowSpec.Effect(e as RingtoneEffect, v))
            repeat(240) { yield(p.next().contentHashCode()) }
            p.leave()
            repeat(60) { yield(p.next().contentHashCode()) }
        }
    }

    /** A moment look as a notification, a call and a phone event: some settings act for one only. */
    @Test fun momentLooksSettingsAllAct() = audit(MomentLooks.all) { l, v ->
        scene(MomentScene(l as MomentLook, v, notify, surface)) + scene(MomentScene(l, v, call, surface), 4000) + scene(MomentScene(l, v, event, surface))
    }

    @Test fun libraryLooksSettingsAllAct() = audit(EffectLooks.on(surface)) { l, v -> scene(MomentScene(l as MomentLook, v, notify, surface)) }

    @Test fun batteryLooksSettingsAllAct() =
        audit(BatteryLight.entries.flatMap { it.own }) { l, v -> scene(BatteryLooks.scene(l, v, 50, surface)) }

    @Test fun progressLooksSettingsAllAct() =
        audit(ProgressLooks.all) { l, v -> ProgressDemo.Sample.entries.asSequence().flatMap { scene(ProgressDemo.sample(it, l as VolumeLook, v, icon)) } }

    @Test fun volumeLooksSettingsAllAct() =
        audit(VolumeLooks.all) { l, v -> scene(VolumeScene(0.5f, l as VolumeLook, v), 3500) }

    /**
     * Every Glyph Toy option changes the toy, in one of a few everyday situations ([toySituations]).
     * An option that needs another ([ToyOption.needs]) is tried with that one set.
     */
    @Test fun toyOptionsAllAct() {
        val only = System.getenv("AUDIT_ONLY")?.split(',')
        val dead = java.util.concurrent.ConcurrentLinkedQueue<String>()
        Scenes.toyIds.filter { only == null || it in only }.parallelStream().forEach { id ->
            val probe = Scenes.create(id) as ToyScene
            for (o in probe.optionsOn(surface)) {
                fun play(v: Int?) = toySituations.asSequence().flatMap { (events, ms, step, setup) ->
                    val toy = (Scenes.create(id) as ToyScene).apply {
                        setup(this)
                        o.needs?.let { (key, value) -> setOption(key, value) }
                        if (v != null) setOption(o.key, v)
                    }
                    ScenePlayer.record(toy, surface, ms, step, events).map { it.toIntArray().contentHashCode() }
                }
                for (v in o.samples) if (v != o.default && same(play(null), play(v))) dead += "$id.${o.key}=${o.format(v)}"
            }
        }
        assertTrue("Toy options that change nothing:\n" + dead.joinToString("\n"), dead.isEmpty())
    }

    /** Toys show the lights' settings card: every option round-trips as a setting, Brightness sits in Look, and a setting that needs another shows only with it. */
    @Test fun toyOptionsAreSettings() {
        for (id in Scenes.toyIds) {
            val toy = Scenes.create(id) as ToyScene
            for (o in toy.options) for (v in o.samples) {
                toy.setParam(o.key, o.toParam(v))
                assertEquals("$id.${o.key}", v, toy.option(o.key))
                assertEquals("$id.${o.key} as a setting", v, o.fromParam(toy.settings()[o.key]))
            }
            assertEquals(id, BaseSettings.Card.LOOK, BaseSettings.cardOf(toy.params.single { it.key == ToyScene.BRIGHTNESS.key }))
        }
        val dice = Scenes.create("dice") as ToyScene
        dice.setOption("dice", 0)
        assertTrue(dice.shown(dice.settings()).none { it.key == "total" })
        dice.setOption("dice", 1)
        assertTrue(dice.shown(dice.settings()).any { it.key == "total" })
    }

    private data class Situation(val events: List<GlyphEvent>, val ms: Long, val step: Long, val setup: (ToyScene) -> Unit = {})

    /** Charging and low with a song playing, pressed and tilted; full, quiet, a 12-hour phone; a long run of nods and gentle tilts, low and draining. */
    private val toySituations = listOf(
        Situation(
            listOf(
                GlyphEvent.Clock(0, 9 * 3_600_000L + 41 * 60_000L), GlyphEvent.Battery(0, 15, true),
                GlyphEvent.NextAlarm(0, 13 * 3_600_000L),
                GlyphEvent.Media(0, 30_000, 180_000, true, "A rather long song title"), GlyphEvent.Press(100), GlyphEvent.Release(180),
                GlyphEvent.Tilt(1000, -0.8f, 0.5f), GlyphEvent.Press(2500), GlyphEvent.Release(2580), GlyphEvent.Tilt(3000, 0.8f, -0.5f),
            ),
            6000, 50,
        ),
        Situation(
            // 23 December: the day and month differ, so the date's order shows.
            listOf(GlyphEvent.Clock(0, LocalDate.of(2026, 12, 23).toEpochDay() * 86_400_000L + 21 * 3_600_000L + 5 * 60_000L), GlyphEvent.Battery(0, 100, false), GlyphEvent.Media(0, 0, 0, false, active = false),
                GlyphEvent.NextAlarm(0, null),
            ),
            3000, 50, { (it as? FaceScene)?.systemH24 = false; it.best = 7 },
        ),
        Situation(
            listOf(GlyphEvent.Clock(0, 9 * 3_600_000L), GlyphEvent.Battery(0, 10, false)) +
                // An odd number of nods: the focus timer ends up running.
                (0 until 7).flatMap { i -> listOf(GlyphEvent.Press(100L + i * 1500), GlyphEvent.Release(180L + i * 1500)) } +
                // Then ten slower ones, each landing before the next (an even number keeps the timer running).
                (0 until 10).flatMap { i -> listOf(GlyphEvent.Press(20_000L + i * 4000), GlyphEvent.Release(20_080L + i * 4000)) } +
                // Tilts between the steering thresholds, mostly forward and back.
                (1..24).map { i -> val (x, y) = GENTLE_TILTS[i % GENTLE_TILTS.size]; GlyphEvent.Tilt(i * 700L, x, y) },
            30 * 60_000L, 250,
        ),
    )

    private fun scene(s: GlyphScene, ms: Long = (s as? OneShotScene)?.durationMs ?: 3500): Sequence<Int> =
        sequenceOf(ms.toInt()) + (0..ms step 33).asSequence().map { s.render(surface, it).toIntArray().contentHashCode() }

    /** The values a setting is tried at besides its default. */
    private fun others(p: EffectParam): List<Float> {
        val all = if (p.options != null || p.toggle) (0..p.max.toInt()).map { it.toFloat() } else listOf(p.min, p.max)
        // A small matrix's fades never come on faster than 0.3 s (Transitions.Spec), so times below that play the same.
        fun played(v: Float) = if (surface.compact && p.key == "intro_s") maxOf(v, 0.3f) else v
        return all.distinct().filter { played(it) != played(p.default) }
    }

    /** [play] gives a light's frames lazily: two lights are compared only up to their first difference. Looks run in parallel. */
    private fun audit(looks: List<Tunable>, play: (Tunable, EffectValues) -> Sequence<Int>) {
        val only = System.getenv("AUDIT_ONLY")?.split(',')
        val dead = looks.filter { only == null || it.id in only }.parallelStream().flatMap { look ->
            look.params.filter { it.fits(surface) }.flatMap { p ->
                val base = parentsOn(look, p)
                others(p).map { v -> "${look.id}.${p.key}=${p.format(v)}" to v }
                    .filter { (name, v) -> name !in SAME_ON_THE_DEMO_BEAT && same(play(look, base), play(look, base.with(p.key, v))) }
                    .map { it.first }
            }.stream()
        }.toList()
        assertTrue("Settings that change nothing:\n" + dead.joinToString("\n"), dead.isEmpty())
    }

    private fun same(a: Sequence<Int>, b: Sequence<Int>): Boolean {
        val other = b.iterator()
        return a.all { other.hasNext() && it == other.next() } && !other.hasNext()
    }

    companion object {
        private val GENTLE_TILTS = listOf(0f to 0.3f, 0.3f to 0f, 0f to -0.3f, -0.2f to 0f, 0f to 0f, 0.1f to 0.3f)

        /** Choices that only differ with real music, not on the built-in beat these lights play. */
        private val SAME_ON_THE_DEMO_BEAT = setOf(
            "strobe.follow=Bass", // its beats are its kicks
            // The beat is 120 BPM: Tempo spins at 45, the default.
            "turntable.rpm=Tempo", "cover-spin.rpm=Tempo", "fx:turntable.rpm=Tempo",
        )
    }

    /** A value of [parent] that lets [child] act: a choice's first option on (a transition's Fade), a slider's top. */
    private fun on(parent: EffectParam, child: EffectParam): Float {
        val first = if (parent.options != null || parent.toggle) 1f else parent.max
        return if (child.actsWith(first)) first else 0f
    }

    /** Defaults, with whatever [p] needs turned on. */
    private fun parentsOn(look: Tunable, p: EffectParam): EffectValues {
        var values = look.defaults()
        var need = p
        while (true) {
            val key = need.needs ?: return values
            val parent = look.params.first { it.key == key }
            if (!need.actsWith(values[key])) values = values.with(key, on(parent, need))
            need = parent
        }
    }
}
