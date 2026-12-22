package com.glyphiq.core.design

/**
 * Undo and redo over immutable values. [commit] records a finished change (a whole stroke, not
 * every dab); [undo] and [redo] return the value to show, or null when there is nothing to go back
 * or forward to. At most [limit] steps are kept.
 */
class History<T>(initial: T, private val limit: Int = 100) {
    var current: T = initial
        private set
    private val undos = ArrayDeque<T>()
    private val redos = ArrayDeque<T>()

    val canUndo get() = undos.isNotEmpty()
    val canRedo get() = redos.isNotEmpty()

    fun commit(value: T) {
        if (value == current) return
        undos.addLast(current)
        if (undos.size > limit) undos.removeFirst()
        redos.clear()
        current = value
    }

    fun undo(): T? = undos.removeLastOrNull()?.also { redos.addLast(current); current = it }

    fun redo(): T? = redos.removeLastOrNull()?.also { undos.addLast(current); current = it }
}
