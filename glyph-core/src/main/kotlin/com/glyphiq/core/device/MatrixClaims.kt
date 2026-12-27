package com.glyphiq.core.device

/**
 * Who has lights on the matrix. All of the app's lights share one app matrix, and while it is open
 * the phone's own lights (its timer, Flip to Glyph) stay hidden, even under a dark frame. So
 * whoever draws holds a claim, and the last to let go hands the matrix back. A mode that is on but
 * idle holds none. Thread-safe.
 */
class MatrixClaims {
    private val holders = HashSet<Any>()

    /** [who] has lights to show. */
    @Synchronized
    fun hold(who: Any) {
        holders += who
    }

    /** [who] is done; true if the matrix must now be handed back: it had a claim, and nobody else does. */
    @Synchronized
    fun letGo(who: Any): Boolean = holders.remove(who) && holders.isEmpty()
}
