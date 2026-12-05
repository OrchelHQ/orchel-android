package com.orchel.core.flow

import com.orchel.core.profile.Finding

/**
 * The native back stack of one flow (state-scopes-and-flow; FR-K-07): at most [maxDepth]
 * entries, the bottom one the flow's root. Pushing leaves the entries below unchanged; popping
 * removes the top one only, and never the root, so back at the root is the host's own back. The
 * stack holds entries only; each entry's view model and surface scope belong to its host.
 */
class BackStack<E>(val maxDepth: Int = MAX_DEPTH) {
    init {
        require(maxDepth in 1..MAX_DEPTH) { "a flow's depth is 1..$MAX_DEPTH" }
    }

    private val entries = ArrayList<E>(maxDepth)

    val depth: Int get() = entries.size
    val top: E? get() = entries.lastOrNull()
    val root: E? get() = entries.firstOrNull()
    fun toList(): List<E> = entries.toList()

    sealed interface Push<out E> {
        data class Pushed<E>(val entry: E) : Push<E>
        /** The stack is full: nothing changed, the top stays (FLOW_STACK_LIMIT). */
        data object Refused : Push<Nothing> {
            val finding: Finding get() = Finding.FLOW_STACK_LIMIT
        }
    }

    fun push(entry: E): Push<E> {
        if (entries.size >= maxDepth) return Push.Refused
        entries += entry
        return Push.Pushed(entry)
    }

    /** The popped entry, or null at the root: back there belongs to the host. */
    fun pop(): E? = if (entries.size > 1) entries.removeAt(entries.lastIndex) else null

    /** Sign-out and session loss: every entry goes, the root included. */
    fun clear(): List<E> = entries.toList().also { entries.clear() }

    companion object {
        const val MAX_DEPTH = 8
    }
}
