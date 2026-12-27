package com.glyphiq.core.progress

/** What a notification says about how far along it is. */
sealed interface Reading {
    /** The part done, 0..1 (a download, a delivery), and the time [left] if it is given too (directions). */
    data class Done(val share: Float, val left: Left? = null) : Reading

    /** The time left: a countdown that runs on by itself ([ticking]) or is paused, or an estimate that holds until the next one ("12 min"; not [exact]). */
    data class Left(val ms: Long, val ticking: Boolean, val exact: Boolean = ticking) : Reading
}

/** How far the next turn is, as the app words it: "170" "M", "1.2" "KM". */
data class Distance(val number: String, val unit: String)

/** One notification's progress. Time left becomes a share of the longest time seen, since no app says how long it was. */
class Progress internal constructor(val key: String, val app: String, private val navigation: Boolean, private val since: Long) {
    private var done = 0f
    private var doneLeft: Reading.Left? = null
    private var total = 0L
    private var left = 0L

    private var readAt = 0L
    private var exact = false

    /** The way to the next turn (directions). */
    var distance: Distance? = null
        internal set

    /** It moves without a new notification. */
    var ticking = false
        private set

    private fun leftAt(now: Long) = (if (ticking) left - (now - readAt) else left).coerceAtLeast(0)

    /** The part done at [now], 0..1. */
    fun level(now: Long): Float = if (total > 0) (1f - leftAt(now).toFloat() / total).coerceIn(0f, 1f) else done

    /** The time left at [now], or null if no time is given. */
    fun left(now: Long): Reading.Left? = if (total > 0) Reading.Left(leftAt(now), ticking, exact) else doneLeft

    /** Whether [r] carries on from here after its notification was away (a clock app hides it while it's open), running or paused. */
    internal fun carriesOn(r: Reading, now: Long): Boolean {
        if (r !is Reading.Left || total == 0L) return false
        val slack = if (r.exact) JITTER_MS else ESTIMATE_SLACK_MS
        return r.ms in left - (now - readAt) - slack..left + slack
    }

    /** [back]: it [carriesOn] after being away, so it is as long as it was. */
    internal fun read(r: Reading, now: Long, back: Boolean = false) {
        when (r) {
            is Reading.Done -> {
                done = r.share.coerceIn(0f, 1f)
                doneLeft = r.left
                total = 0
                ticking = false
            }
            is Reading.Left -> {
                val before = leftAt(now)
                val new = r.ms.coerceAtLeast(0)
                total = when {
                    back -> total
                    before == 0L -> new // the first one, or a new timer after one that ended
                    r.ticking && new > before + JITTER_MS -> total + new - before // minutes added
                    else -> maxOf(total, new)
                }.coerceAtLeast(1)
                left = new
                readAt = now
                ticking = r.ticking
                exact = r.exact
            }
        }
    }

    /** A countdown that reached its end. */
    fun ended(now: Long): Boolean = exact && total > 0 && leftAt(now) == 0L

    /**
     * Whether it got to its end when its notification went, or was [replaced] by one with nothing
     * under way ("Download complete"): updates come seconds apart, so the last one may be short of all.
     */
    fun finished(now: Long, replaced: Boolean): Boolean = if (exact && total > 0) ended(now) else level(now) >= if (replaced) 0.8f else 0.95f

    /** Holds still: a paused timer, directions being worked out again. */
    internal fun hold(now: Long) {
        left = leftAt(now)
        readAt = now
        ticking = false
    }

    internal companion object {
        const val JITTER_MS = 1_500L
        const val ESTIMATE_SLACK_MS = 120_000L
        /** Directions first, then whatever started last. */
        val ORDER = compareBy<Progress>({ it.navigation }, { it.since })
    }
}

/** Every progress under way, and the one to show. Times are the caller's clock in ms. */
class ProgressBoard {
    private val all = LinkedHashMap<String, Progress>()
    /** Time left whose notification went: it may come back. */
    private val away = HashMap<String, Progress>()

    /** A notification came or changed; without a [reading] one already under way holds still, also directions that say nothing yet (under 1 % and no distance, as they start or look for the way). */
    fun update(key: String, app: String, navigation: Boolean, reading: Reading?, now: Long, distance: Distance? = null) {
        if (hasOwnLight(app)) return
        if (reading == null || navigation && distance == null && reading is Reading.Done && reading.left == null && reading.share < 0.01f) {
            all[key]?.hold(now)
            return
        }
        val back = away.remove(key)?.takeIf { it.carriesOn(reading, now) }
        all.getOrPut(key) { back ?: Progress(key, app, navigation, now) }.let {
            it.read(reading, now, back != null)
            it.distance = distance
        }
    }

    operator fun get(key: String): Progress? = all[key]

    companion object {
        /** Whether [app] lights the matrix for its own progress (Nothing's Glyph app, with its Glyph Timer): ours would hide it. */
        fun hasOwnLight(app: String) = app == "com.nothing.glyph"
    }

    fun remove(key: String): Progress? = all.remove(key)?.also { away[key] = it }

    fun clear() {
        all.clear()
        away.clear()
    }

    /** A countdown at its end is over: its app may keep the notification up while it rings. */
    fun top(now: Long, allowed: (app: String) -> Boolean): Progress? = all.values.filter { allowed(it.app) && !it.ended(now) }.maxWithOrNull(Progress.ORDER)
}

/** Progress that is only in words: "45 %", "12 min", "1 hr 5 min", "170 m". */
object ProgressText {
    private val PERCENT = Regex("""(?<![\d.,])(\d{1,3})(?:[.,]\d+)?\s?%""")
    private val TIME = Regex("""(?<![\d.,])(?:(\d{1,2})\s?(?:h|hr|hrs|hours?)\b\.?\s*)?(\d{1,3})\s?(?:min|mins|minutes?)\b""", RegexOption.IGNORE_CASE)
    private val HOURS = Regex("""(?<![\d.,])(\d{1,2})\s?(?:h|hr|hrs|hours?)\b""", RegexOption.IGNORE_CASE)

    private val DISTANCE = Regex("""(?<![\d.,:])(\d+(?:[.,]\d+)?)\s?(km|mi|ft|yd|m)\b""", RegexOption.IGNORE_CASE)

    fun distance(texts: List<String>): Distance? =
        texts.firstNotNullOfOrNull(DISTANCE::find)?.destructured?.let { (n, unit) -> Distance(n.replace(',', '.'), unit.uppercase()) }

    fun read(texts: List<String>): Reading? =
        texts.firstNotNullOfOrNull { t -> PERCENT.find(t)?.groupValues?.get(1)?.toInt()?.takeIf { it <= 100 }?.let { Reading.Done(it / 100f) } }
            ?: texts.firstNotNullOfOrNull(::minutes)?.let { Reading.Left(it * 60_000L, ticking = false) }

    private fun minutes(t: String): Int? =
        TIME.find(t)?.destructured?.let { (h, m) -> (h.toIntOrNull() ?: 0) * 60 + m.toInt() } ?: HOURS.find(t)?.let { it.groupValues[1].toInt() * 60 }
}
