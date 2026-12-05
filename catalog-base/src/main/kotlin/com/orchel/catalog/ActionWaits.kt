package com.orchel.catalog

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What an action a component raised still waits on (catalog-gaps): a Button is busy by itself while
 * a declared action it raised waits for the trust zone's answer, so a screen needs no flag for the
 * common case. The renderer provides it, tying the wait to the one dispatch the component made; a
 * navigate, a local action, a refused invocation or a renderer with no host starts no wait.
 */
fun interface ActionWaits {
    /**
     * Dispatches the component's [action] through [dispatch] (the renderer may mark the copy it
     * dispatches, to know the action again when it arrives) and answers its wait at once: waiting
     * until the renderer has the action, then while the declared action it started is queued, in
     * flight or (consequential) open for approval; never waiting when it started none.
     */
    fun raise(action: Map<String, Any?>, dispatch: (Map<String, Any?>) -> Unit): ActionWait?

    companion object {
        /** No renderer: every action is dispatched as written and nothing waits. */
        val NONE = ActionWaits { action, dispatch -> dispatch(action); null }
    }
}

/** One raised action's wait. [waiting] reads snapshot state, so a composition that reads it redraws when it ends. */
fun interface ActionWait {
    fun waiting(): Boolean
}

/** The waits of the surface being drawn. */
val LocalActionWaits = staticCompositionLocalOf { ActionWaits.NONE }
